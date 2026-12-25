package io.github.venth.vpmcp.http;

import com.google.gson.Gson;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramImageExportDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ErrorResponse;
import io.github.venth.vpmcp.domain.ExportDiagramImageRequest;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.ModelTreeDto;
import io.github.venth.vpmcp.domain.OrphanAuditResultDto;
import io.github.venth.vpmcp.domain.PackageListDto;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.domain.TraceabilityGraphDto;
import io.github.venth.vpmcp.domain.linter.DiagramLinter;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpGatewayTimeoutException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpPayloadTooLargeException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class LoopbackHttpServer implements AutoCloseable {

  public static final int DEFAULT_PORT = 19876;
  public static final String PORT_PROPERTY = "vp.bridge.port";
  public static final String MCP_PORT_ENV = "VP_MCP_PORT";
  public static final String PORT_ENV = "VP_BRIDGE_PORT";
  public static final String SHUTDOWN_TOKEN_HEADER = "X-VP-Bridge-Shutdown-Token";
  public static final int MAX_BODY_BYTES = 1_048_576;

  private static final int WORKER_THREADS = 4;
  private static final int MAX_HEADER_BYTES = 16_384;
  private static final int SOCKET_READ_TIMEOUT_MS = 5_000;
  private static final int DRAIN_TIMEOUT_MS = 250;
  private static final int MAX_DRAIN_BYTES = MAX_BODY_BYTES * 2;
  private static final String JSON_CONTENT_TYPE = "application/json; charset=utf-8";
  private static final String DIAGRAMS_PREFIX = "/diagrams/";
  private static final String ELEMENTS_PREFIX = "/elements/";
  private static final String SHUTDOWN_PATH = "/shutdown";
  private static final String SHUTDOWN_TOKEN_HEADER_LOWER =
      SHUTDOWN_TOKEN_HEADER.toLowerCase(Locale.ROOT);
  private static final int DEFAULT_SEARCH_LIMIT = 50;
  private static final int MAX_SEARCH_LIMIT = 200;
  private static final int DEFAULT_PACKAGE_MAX_DEPTH = 5;
  private static final int MAX_PACKAGE_MAX_DEPTH = 20;
  private static final int DEFAULT_TREE_MAX_DEPTH = 3;
  private static final int MAX_TREE_MAX_DEPTH = 10;
  private static final int DEFAULT_TREE_MAX_NODES = 500;
  private static final int MAX_TREE_MAX_NODES = 2000;
  private static final int DEFAULT_TRACEABILITY_MAX_DEPTH = 1;
  private static final int MAX_TRACEABILITY_MAX_DEPTH = 5;
  private static final int DEFAULT_TRACEABILITY_MAX_NODES = 200;
  private static final int MAX_TRACEABILITY_MAX_NODES = 1000;

  private final VpGateway gateway;
  private final WriteRequestHandler writeHandler;
  private final int configuredPort;
  private final String shutdownToken;
  private final Runnable shutdownCallback;
  private final Gson gson;

  private volatile boolean running;
  private ServerSocket serverSocket;
  private ExecutorService executor;
  private Thread acceptorThread;

  public LoopbackHttpServer(VpGateway gateway) {
    this(gateway, null, resolvePort(), null, null);
  }

  public LoopbackHttpServer(VpGateway gateway, int port) {
    this(gateway, null, port, null, null);
  }

  public LoopbackHttpServer(
      VpGateway gateway, int port, String shutdownToken, Runnable shutdownCallback) {
    this(gateway, null, port, shutdownToken, shutdownCallback);
  }

  public LoopbackHttpServer(VpGateway gateway, VpWriteGateway writeGateway) {
    this(gateway, writeGateway, resolvePort(), null, null);
  }

  public LoopbackHttpServer(VpGateway gateway, VpWriteGateway writeGateway, int port) {
    this(gateway, writeGateway, port, null, null);
  }

  public LoopbackHttpServer(
      VpGateway gateway,
      VpWriteGateway writeGateway,
      int port,
      String shutdownToken,
      Runnable shutdownCallback) {
    this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    this.writeHandler = writeGateway != null ? new WriteRequestHandler(writeGateway) : null;
    if (port < 0 || port > 65535) {
      throw new IllegalArgumentException("Port must be between 0 and 65535, got: " + port);
    }
    this.configuredPort = port;
    if (shutdownToken != null && !shutdownToken.isBlank()) {
      this.shutdownToken = shutdownToken;
      this.shutdownCallback =
          Objects.requireNonNull(
              shutdownCallback, "shutdownCallback must not be null when shutdownToken is set");
    } else {
      this.shutdownToken = null;
      this.shutdownCallback = null;
    }
    this.gson = new Gson();
  }

  public static int resolvePort() {
    return resolvePort(
        System.getProperty(PORT_PROPERTY), System.getenv(MCP_PORT_ENV), System.getenv(PORT_ENV));
  }

  static int resolvePort(String propertyValue, String envValue) {
    return resolvePort(propertyValue, null, envValue);
  }

  static int resolvePort(String propertyValue, String mcpPortEnvValue, String bridgePortEnvValue) {
    if (propertyValue != null && !propertyValue.isBlank()) {
      return parseConfiguredPort(propertyValue.trim(), PORT_PROPERTY);
    }
    if (mcpPortEnvValue != null && !mcpPortEnvValue.isBlank()) {
      return parseConfiguredPort(mcpPortEnvValue.trim(), MCP_PORT_ENV);
    }
    if (bridgePortEnvValue != null && !bridgePortEnvValue.isBlank()) {
      return parseConfiguredPort(bridgePortEnvValue.trim(), PORT_ENV);
    }
    return DEFAULT_PORT;
  }

  private static int parseConfiguredPort(String rawPort, String source) {
    try {
      int port = Integer.parseInt(rawPort);
      if (port < 1 || port > 65535) {
        throw new IllegalArgumentException(
            "Port from " + source + " must be between 1 and 65535, got: " + port);
      }
      return port;
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(
          "Invalid port value in " + source + ": '" + rawPort + "'", e);
    }
  }

  public synchronized void start() throws IOException {
    if (serverSocket != null) {
      throw new IllegalStateException("LoopbackHttpServer is already started");
    }
    ServerSocket socket = new ServerSocket();
    try {
      socket.setReuseAddress(true);
      socket.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), configuredPort));
    } catch (IOException e) {
      closeQuietly(socket);
      throw e;
    }

    ExecutorService pool = Executors.newFixedThreadPool(WORKER_THREADS, new DaemonThreadFactory());
    this.running = true;
    this.serverSocket = socket;
    this.executor = pool;

    Thread acceptor = new Thread(() -> acceptLoop(socket, pool), "vp-mcp-bridge-acceptor");
    acceptor.setDaemon(true);
    this.acceptorThread = acceptor;
    acceptor.start();
  }

  public synchronized InetSocketAddress getBoundAddress() {
    if (serverSocket == null) {
      throw new IllegalStateException("LoopbackHttpServer is not running");
    }
    return new InetSocketAddress(serverSocket.getInetAddress(), serverSocket.getLocalPort());
  }

  public synchronized int getPort() {
    return getBoundAddress().getPort();
  }

  public void stop() {
    ServerSocket socketToClose;
    ExecutorService poolToStop;
    Thread acceptorToJoin;

    synchronized (this) {
      running = false;
      socketToClose = this.serverSocket;
      poolToStop = this.executor;
      acceptorToJoin = this.acceptorThread;
      this.serverSocket = null;
      this.executor = null;
      this.acceptorThread = null;
    }

    if (socketToClose != null) {
      closeQuietly(socketToClose);
    }
    if (poolToStop != null) {
      poolToStop.shutdownNow();
      try {
        poolToStop.awaitTermination(1, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    if (acceptorToJoin != null) {
      try {
        acceptorToJoin.join(1_000);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }

  @Override
  public void close() {
    stop();
  }

  private void acceptLoop(ServerSocket socket, ExecutorService pool) {
    while (running) {
      Socket client;
      try {
        client = socket.accept();
      } catch (SocketException e) {
        if (!running || socket.isClosed()) {
          return;
        }
        continue;
      } catch (IOException e) {
        if (!running) {
          return;
        }
        continue;
      }

      try {
        pool.execute(() -> handleConnection(client));
      } catch (RejectedExecutionException e) {
        closeQuietly(client);
      }
    }
  }

  private void handleConnection(Socket client) {
    try (Socket socket = client) {
      socket.setSoTimeout(SOCKET_READ_TIMEOUT_MS);
      socket.setTcpNoDelay(true);

      BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
      OutputStream out = socket.getOutputStream();

      ParsedHttpRequest request;
      try {
        request = parseRequest(in);
      } catch (BadRequestException e) {
        writeErrorResponse(
            socket, in, out, 400, "Bad Request", e.getMessage(), Collections.emptyMap());
        return;
      }

      if (request == null) {
        return;
      }

      handleParsedRequest(socket, in, out, request);
    } catch (IOException ignored) {
      // Client disconnected or socket closed during shutdown
    }
  }

  private void handleParsedRequest(
      Socket socket, BufferedInputStream in, OutputStream out, ParsedHttpRequest request)
      throws IOException {
    try {
      if (request.headers.containsKey("origin")) {
        writeErrorResponse(
            socket,
            in,
            out,
            403,
            "Forbidden",
            "Requests with Origin header are not permitted",
            Collections.emptyMap());
        return;
      }

      if (request.contentLength > MAX_BODY_BYTES) {
        writeErrorResponse(
            socket,
            in,
            out,
            413,
            "Payload Too Large",
            "Request body exceeds maximum limit of 1 MB",
            Collections.emptyMap());
        return;
      }

      if ("/health".equals(request.rawPath)) {
        if (!requireGet(socket, in, out, request.method, "/health")) {
          return;
        }
        HealthStatus health = gateway.getHealth();
        writeJsonResponse(socket, in, out, 200, "OK", health, Collections.emptyMap());
        return;
      }

      if ("/project".equals(request.rawPath)) {
        if (!requireGet(socket, in, out, request.method, "/project")) {
          return;
        }
        ProjectInfoDto projectInfo = gateway.getProjectInfo();
        writeJsonResponse(socket, in, out, 200, "OK", projectInfo, Collections.emptyMap());
        return;
      }

      if (writeHandler != null && "/project/save".equals(request.rawPath)) {
        if (!requireMethod(socket, in, out, request.method, "POST", "/project/save")) {
          return;
        }
        WriteRequestHandler.WriteResponse res = writeHandler.handleSaveProject();
        writeJsonResponse(
            socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
        return;
      }

      if (writeHandler != null && "/batch".equals(request.rawPath)) {
        if (!requireMethod(socket, in, out, request.method, "POST", "/batch")) {
          return;
        }
        String body = readRequestBody(in, request);
        WriteRequestHandler.WriteResponse res = writeHandler.handleBatchMutate(body);
        writeJsonResponse(
            socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
        return;
      }

      if ("/packages".equals(request.rawPath)) {
        if (!requireGet(socket, in, out, request.method, "/packages")) {
          return;
        }
        Map<String, String> queryParams = parseQueryParams(request.rawQuery);
        String rootElementId = queryParams.get("rootElementId");
        int maxDepth =
            parseIntParam(
                queryParams, "maxDepth", DEFAULT_PACKAGE_MAX_DEPTH, 1, MAX_PACKAGE_MAX_DEPTH);
        PackageListDto packages = gateway.listPackages(rootElementId, maxDepth);
        writeJsonResponse(socket, in, out, 200, "OK", packages, Collections.emptyMap());
        return;
      }

      if ("/model-tree".equals(request.rawPath)) {
        if (!requireGet(socket, in, out, request.method, "/model-tree")) {
          return;
        }
        Map<String, String> queryParams = parseQueryParams(request.rawQuery);
        String rootElementId = queryParams.get("rootElementId");
        int maxDepth =
            parseIntParam(queryParams, "maxDepth", DEFAULT_TREE_MAX_DEPTH, 1, MAX_TREE_MAX_DEPTH);
        List<String> types = parseCsvParam(queryParams, "types");
        boolean offDiagramOnly = parseBooleanParam(queryParams, "offDiagramOnly", false);
        int maxNodes =
            parseIntParam(queryParams, "maxNodes", DEFAULT_TREE_MAX_NODES, 1, MAX_TREE_MAX_NODES);
        ModelTreeDto tree =
            gateway.getModelTree(rootElementId, maxDepth, types, offDiagramOnly, maxNodes);
        writeJsonResponse(socket, in, out, 200, "OK", tree, Collections.emptyMap());
        return;
      }

      if ("/orphans".equals(request.rawPath)) {
        if (!requireGet(socket, in, out, request.method, "/orphans")) {
          return;
        }
        Map<String, String> queryParams = parseQueryParams(request.rawQuery);
        String rootElementId = queryParams.get("rootElementId");
        List<String> types = parseCsvParam(queryParams, "types");
        boolean includeDuplicates = parseBooleanParam(queryParams, "includeDuplicates", true);
        String duplicateScope = queryParams.get("duplicateScope");
        OrphanAuditResultDto audit =
            gateway.findOrphanElements(rootElementId, types, includeDuplicates, duplicateScope);
        writeJsonResponse(socket, in, out, 200, "OK", audit, Collections.emptyMap());
        return;
      }

      if (SHUTDOWN_PATH.equals(request.rawPath) && shutdownToken != null) {
        if (!"POST".equals(request.method)) {
          writeErrorResponse(
              socket,
              in,
              out,
              405,
              "Method Not Allowed",
              "Only POST is supported for " + SHUTDOWN_PATH,
              Collections.singletonMap("Allow", "POST"));
          return;
        }
        if (!hasValidShutdownToken(request.headers)) {
          writeErrorResponse(
              socket,
              in,
              out,
              403,
              "Forbidden",
              "Invalid or missing shutdown token",
              Collections.emptyMap());
          return;
        }
        writeJsonResponse(
            socket,
            in,
            out,
            200,
            "OK",
            Collections.singletonMap("status", "stopping"),
            Collections.emptyMap());
        shutdownCallback.run();
        return;
      }

      if ("/diagrams".equals(request.rawPath)) {
        if ("GET".equals(request.method)) {
          List<DiagramSummary> diagrams = gateway.listDiagrams();
          writeJsonResponse(socket, in, out, 200, "OK", diagrams, Collections.emptyMap());
          return;
        }
        if (writeHandler != null && "POST".equals(request.method)) {
          String body = readRequestBody(in, request);
          WriteRequestHandler.WriteResponse res = writeHandler.handleCreateDiagram(body);
          writeJsonResponse(
              socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
          return;
        }
        if (writeHandler != null) {
          writeErrorResponse(
              socket,
              in,
              out,
              405,
              "Method Not Allowed",
              "Only GET, POST are supported for /diagrams",
              Collections.singletonMap("Allow", "GET, POST"));
          return;
        }
        requireGet(socket, in, out, request.method, "/diagrams");
        return;
      }

      if ("/diagrams/active".equals(request.rawPath)) {
        if (!requireGet(socket, in, out, request.method, "/diagrams/active")) {
          return;
        }
        Map<String, String> queryParams = parseQueryParams(request.rawQuery);
        boolean includeBounds = parseBooleanParam(queryParams, "includeBounds", false);
        boolean includeDocs = parseBooleanParam(queryParams, "includeDocs", false);

        Optional<DiagramGraph> diagram = gateway.getActiveDiagram(includeBounds, includeDocs);
        if (diagram.isEmpty()) {
          writeErrorResponse(
              socket,
              in,
              out,
              404,
              "Not Found",
              "No active diagram is open",
              Collections.emptyMap());
          return;
        }
        writeJsonResponse(socket, in, out, 200, "OK", diagram.get(), Collections.emptyMap());
        return;
      }

      if (request.rawPath.startsWith(DIAGRAMS_PREFIX)) {
        String rawSegment = request.rawPath.substring(DIAGRAMS_PREFIX.length());
        if (rawSegment.indexOf('/') < 0) {
          if (!requireGet(socket, in, out, request.method, "/diagrams/{id}")) {
            return;
          }
          String diagramId = decodePercentComponent(rawSegment);
          if (!IdValidator.isValid(diagramId)) {
            throw new BadRequestException("Invalid diagram identifier");
          }
          Map<String, String> queryParams = parseQueryParams(request.rawQuery);
          boolean includeBounds = parseBooleanParam(queryParams, "includeBounds", false);
          boolean includeDocs = parseBooleanParam(queryParams, "includeDocs", false);

          Optional<DiagramGraph> diagram =
              gateway.getDiagram(diagramId, includeBounds, includeDocs);
          if (diagram.isEmpty()) {
            writeErrorResponse(
                socket,
                in,
                out,
                404,
                "Not Found",
                "Diagram not found: " + diagramId,
                Collections.emptyMap());
            return;
          }
          writeJsonResponse(socket, in, out, 200, "OK", diagram.get(), Collections.emptyMap());
          return;
        }
        String[] parts = rawSegment.split("/", -1);
        if (parts.length == 2 && "export".equals(parts[1])) {
          if (!requireGet(socket, in, out, request.method, "/diagrams/{id}/export")) {
            return;
          }
          String diagramId = decodePercentComponent(parts[0]);
          if (!IdValidator.isValid(diagramId)) {
            throw new BadRequestException("Invalid diagram identifier");
          }
          Map<String, String> queryParams = parseQueryParams(request.rawQuery);
          String format = queryParams.get("format");
          Double scale = parseOptionalDoubleParam(queryParams, "scale");
          Optional<DiagramImageExportDto> exported =
              gateway.exportDiagramImage(diagramId, new ExportDiagramImageRequest(format, scale));
          if (exported.isEmpty()) {
            writeErrorResponse(
                socket,
                in,
                out,
                404,
                "Not Found",
                "Diagram not found: " + diagramId,
                Collections.emptyMap());
            return;
          }
          writeJsonResponse(socket, in, out, 200, "OK", exported.get(), Collections.emptyMap());
          return;
        }
        if (parts.length == 2 && "validate".equals(parts[1])) {
          if (!requireGet(socket, in, out, request.method, "/diagrams/{id}/validate")) {
            return;
          }
          String diagramId = decodePercentComponent(parts[0]);
          if (!IdValidator.isValid(diagramId)) {
            throw new BadRequestException("Invalid diagram identifier");
          }
          Map<String, String> queryParams = parseQueryParams(request.rawQuery);
          String rawMinSeverity = queryParams.get("minSeverity");
          ValidationSeverity minSeverity =
              ValidationSeverity.tryParse(rawMinSeverity)
                  .orElseThrow(
                      () ->
                          new BadRequestException(
                              "Invalid minSeverity '"
                                  + rawMinSeverity
                                  + "'; expected one of: info, warning, error"));
          Optional<DiagramGraph> diagram = gateway.getDiagram(diagramId, false, false);
          if (diagram.isEmpty()) {
            writeErrorResponse(
                socket,
                in,
                out,
                404,
                "Not Found",
                "Diagram not found: " + diagramId,
                Collections.emptyMap());
            return;
          }
          DiagramValidationResultDto validationResult =
              DiagramLinter.validate(diagram.get(), minSeverity);
          writeJsonResponse(socket, in, out, 200, "OK", validationResult, Collections.emptyMap());
          return;
        }
        if (writeHandler != null) {
          if (parts.length == 2 && "nodes".equals(parts[1])) {
            if (!requireMethod(socket, in, out, request.method, "POST", "/diagrams/{id}/nodes")) {
              return;
            }
            String diagramId = decodePercentComponent(parts[0]);
            String body = readRequestBody(in, request);
            WriteRequestHandler.WriteResponse res =
                writeHandler.handleAddDiagramNode(diagramId, body);
            writeJsonResponse(
                socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
            return;
          }
          if (parts.length == 2 && "layout".equals(parts[1])) {
            if (!requireMethod(socket, in, out, request.method, "POST", "/diagrams/{id}/layout")) {
              return;
            }
            String diagramId = decodePercentComponent(parts[0]);
            String body = readRequestBody(in, request);
            WriteRequestHandler.WriteResponse res =
                writeHandler.handleLayoutDiagram(diagramId, body);
            writeJsonResponse(
                socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
            return;
          }
          if (parts.length == 3 && "elements".equals(parts[1])) {
            String diagramId = decodePercentComponent(parts[0]);
            String shapeId = decodePercentComponent(parts[2]);
            if ("PATCH".equals(request.method)) {
              String body = readRequestBody(in, request);
              WriteRequestHandler.WriteResponse res =
                  writeHandler.handleUpdateDiagramElement(diagramId, shapeId, body);
              writeJsonResponse(
                  socket,
                  in,
                  out,
                  res.status,
                  res.reasonPhrase,
                  res.payload,
                  Collections.emptyMap());
              return;
            }
            if ("DELETE".equals(request.method)) {
              WriteRequestHandler.WriteResponse res =
                  writeHandler.handleRemoveDiagramElement(diagramId, shapeId);
              writeJsonResponse(
                  socket,
                  in,
                  out,
                  res.status,
                  res.reasonPhrase,
                  res.payload,
                  Collections.emptyMap());
              return;
            }
            writeErrorResponse(
                socket,
                in,
                out,
                405,
                "Method Not Allowed",
                "Only PATCH, DELETE are supported for /diagrams/{diagramId}/elements/{shapeId}",
                Collections.singletonMap("Allow", "PATCH, DELETE"));
            return;
          }
        }
      }

      if (writeHandler != null && "/elements".equals(request.rawPath)) {
        if (!requireMethod(socket, in, out, request.method, "POST", "/elements")) {
          return;
        }
        String body = readRequestBody(in, request);
        WriteRequestHandler.WriteResponse res = writeHandler.handleCreateElement(body);
        writeJsonResponse(
            socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
        return;
      }

      if (writeHandler != null && "/relationships".equals(request.rawPath)) {
        if (!requireMethod(socket, in, out, request.method, "POST", "/relationships")) {
          return;
        }
        String body = readRequestBody(in, request);
        WriteRequestHandler.WriteResponse res = writeHandler.handleCreateRelationship(body);
        writeJsonResponse(
            socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
        return;
      }

      if (writeHandler != null && "/combined-fragments".equals(request.rawPath)) {
        if (!requireMethod(socket, in, out, request.method, "POST", "/combined-fragments")) {
          return;
        }
        String body = readRequestBody(in, request);
        WriteRequestHandler.WriteResponse res = writeHandler.handleCreateCombinedFragment(body);
        writeJsonResponse(
            socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
        return;
      }

      if (writeHandler != null && "/traceability-links".equals(request.rawPath)) {
        if ("POST".equals(request.method)) {
          String body = readRequestBody(in, request);
          WriteRequestHandler.WriteResponse res = writeHandler.handleCreateTraceabilityLink(body);
          writeJsonResponse(
              socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
          return;
        }
        if ("DELETE".equals(request.method)) {
          Map<String, String> queryParams = parseQueryParams(request.rawQuery);
          String sourceId = queryParams.get("sourceId");
          String targetId = queryParams.get("targetId");
          String kind = queryParams.get("kind");
          String relationshipId = queryParams.get("relationshipId");
          WriteRequestHandler.WriteResponse res =
              writeHandler.handleDeleteTraceabilityLink(sourceId, targetId, kind, relationshipId);
          writeJsonResponse(
              socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
          return;
        }
        writeErrorResponse(
            socket,
            in,
            out,
            405,
            "Method Not Allowed",
            "Only POST, DELETE are supported for /traceability-links",
            Collections.singletonMap("Allow", "POST, DELETE"));
        return;
      }

      if ("/elements/search".equals(request.rawPath)) {
        if (!requireGet(socket, in, out, request.method, "/elements/search")) {
          return;
        }
        Map<String, String> queryParams = parseQueryParams(request.rawQuery);
        String query = queryParams.get("q");
        String modelType = queryParams.get("modelType");
        String stereotype = queryParams.get("stereotype");
        int limit = parseIntParam(queryParams, "limit", DEFAULT_SEARCH_LIMIT, 1, MAX_SEARCH_LIMIT);
        int offset = parseIntParam(queryParams, "offset", 0, 0, Integer.MAX_VALUE);

        ElementSearchResultDto searchResult =
            gateway.searchElements(query, modelType, stereotype, limit, offset);
        writeJsonResponse(socket, in, out, 200, "OK", searchResult, Collections.emptyMap());
        return;
      }

      if (request.rawPath.startsWith(ELEMENTS_PREFIX)) {
        String rawSegment = request.rawPath.substring(ELEMENTS_PREFIX.length());
        if (rawSegment.indexOf('/') < 0) {
          if ("GET".equals(request.method)) {
            String elementId = decodePercentComponent(rawSegment);
            if (!IdValidator.isValid(elementId)) {
              throw new BadRequestException("Invalid element identifier");
            }
            Map<String, String> queryParams = parseQueryParams(request.rawQuery);
            boolean includeChildren = parseBooleanParam(queryParams, "includeChildren", false);
            boolean includeRelationships =
                parseBooleanParam(queryParams, "includeRelationships", false);
            boolean includeDiagrams = parseBooleanParam(queryParams, "includeDiagrams", false);
            boolean includeTaggedValues =
                parseBooleanParam(queryParams, "includeTaggedValues", false);
            boolean includeScenarios = parseBooleanParam(queryParams, "includeScenarios", false);
            Optional<ElementDetailsDto> element =
                gateway.getElement(
                    elementId,
                    includeChildren,
                    includeRelationships,
                    includeDiagrams,
                    includeTaggedValues,
                    includeScenarios);
            if (element.isEmpty()) {
              writeErrorResponse(
                  socket,
                  in,
                  out,
                  404,
                  "Not Found",
                  "Element not found: " + elementId,
                  Collections.emptyMap());
              return;
            }
            writeJsonResponse(socket, in, out, 200, "OK", element.get(), Collections.emptyMap());
            return;
          }
          if (writeHandler != null && "PATCH".equals(request.method)) {
            String elementId = decodePercentComponent(rawSegment);
            String body = readRequestBody(in, request);
            WriteRequestHandler.WriteResponse res =
                writeHandler.handleUpdateElement(elementId, body);
            writeJsonResponse(
                socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
            return;
          }
          if (writeHandler != null && "DELETE".equals(request.method)) {
            String elementId = decodePercentComponent(rawSegment);
            Map<String, String> queryParams = parseQueryParams(request.rawQuery);
            boolean confirm = parseBooleanParam(queryParams, "confirm", false);
            WriteRequestHandler.WriteResponse res =
                writeHandler.handleDeleteElement(elementId, confirm);
            writeJsonResponse(
                socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
            return;
          }
          if (writeHandler != null) {
            writeErrorResponse(
                socket,
                in,
                out,
                405,
                "Method Not Allowed",
                "Only GET, PATCH, DELETE are supported for /elements/{id}",
                Collections.singletonMap("Allow", "GET, PATCH, DELETE"));
            return;
          }
          requireGet(socket, in, out, request.method, "/elements/{id}");
          return;
        }
        String[] parts = rawSegment.split("/", -1);
        if (parts.length == 2 && "traceability".equals(parts[1])) {
          if (!requireGet(socket, in, out, request.method, "/elements/{id}/traceability")) {
            return;
          }
          String elementId = decodePercentComponent(parts[0]);
          if (!IdValidator.isValid(elementId)) {
            throw new BadRequestException("Invalid element identifier");
          }
          Map<String, String> queryParams = parseQueryParams(request.rawQuery);
          String direction = queryParams.get("direction");
          int maxDepth =
              parseIntParam(
                  queryParams,
                  "maxDepth",
                  DEFAULT_TRACEABILITY_MAX_DEPTH,
                  1,
                  MAX_TRACEABILITY_MAX_DEPTH);
          List<String> linkKinds = parseCsvParam(queryParams, "linkKinds");
          int maxNodes =
              parseIntParam(
                  queryParams,
                  "maxNodes",
                  DEFAULT_TRACEABILITY_MAX_NODES,
                  1,
                  MAX_TRACEABILITY_MAX_NODES);
          Optional<TraceabilityGraphDto> graph =
              gateway.getTraceability(elementId, direction, maxDepth, linkKinds, maxNodes);
          if (graph.isEmpty()) {
            writeErrorResponse(
                socket,
                in,
                out,
                404,
                "Not Found",
                "Element not found: " + elementId,
                Collections.emptyMap());
            return;
          }
          writeJsonResponse(socket, in, out, 200, "OK", graph.get(), Collections.emptyMap());
          return;
        }
        if (writeHandler != null) {
          if (parts.length == 2 && "subdiagrams".equals(parts[1])) {
            if (!requireMethod(
                socket, in, out, request.method, "POST", "/elements/{id}/subdiagrams")) {
              return;
            }
            String elementId = decodePercentComponent(parts[0]);
            String body = readRequestBody(in, request);
            WriteRequestHandler.WriteResponse res =
                writeHandler.handleLinkSubdiagram(elementId, body);
            writeJsonResponse(
                socket, in, out, res.status, res.reasonPhrase, res.payload, Collections.emptyMap());
            return;
          }
        }
      }

      writeErrorResponse(
          socket, in, out, 404, "Not Found", "Endpoint not found", Collections.emptyMap());
    } catch (VpBatchExecutionException e) {
      writeJsonResponse(
          socket,
          in,
          out,
          e.getHttpStatus(),
          e.getReasonPhrase(),
          e.getErrorResponse(),
          Collections.emptyMap());
    } catch (BadRequestException | VpValidationException e) {
      writeErrorResponse(
          socket, in, out, 400, "Bad Request", e.getMessage(), Collections.emptyMap());
    } catch (VpNotFoundException e) {
      writeErrorResponse(socket, in, out, 404, "Not Found", e.getMessage(), Collections.emptyMap());
    } catch (VpConflictException e) {
      writeErrorResponse(socket, in, out, 409, "Conflict", e.getMessage(), Collections.emptyMap());
    } catch (VpPayloadTooLargeException e) {
      writeErrorResponse(
          socket, in, out, 413, "Payload Too Large", e.getMessage(), Collections.emptyMap());
    } catch (VpGatewayTimeoutException e) {
      writeErrorResponse(
          socket,
          in,
          out,
          503,
          "Service Unavailable",
          "Visual Paradigm EDT is unavailable",
          Collections.emptyMap());
    } catch (RuntimeException e) {
      String exceptionName = e.getClass().getSimpleName();
      if (exceptionName.isEmpty()) {
        exceptionName = e.getClass().getName();
      }
      System.err.println(
          "[VP MCP Bridge] Unexpected error handling "
              + request.method
              + " "
              + request.rawPath
              + ": "
              + e.getClass().getName()
              + (e.getMessage() != null ? ": " + e.getMessage() : ""));
      e.printStackTrace(System.err);
      writeErrorResponse(
          socket,
          in,
          out,
          500,
          "Internal Server Error",
          "Unexpected bridge error (" + exceptionName + ")",
          Collections.emptyMap());
    }
  }

  private boolean hasValidShutdownToken(Map<String, List<String>> headers) {
    if (shutdownToken == null) {
      return false;
    }
    List<String> provided = headers.get(SHUTDOWN_TOKEN_HEADER_LOWER);
    if (provided == null || provided.size() != 1) {
      return false;
    }
    return MessageDigest.isEqual(
        shutdownToken.getBytes(StandardCharsets.UTF_8),
        provided.get(0).getBytes(StandardCharsets.UTF_8));
  }

  private boolean requireGet(
      Socket socket, InputStream in, OutputStream out, String method, String endpointLabel)
      throws IOException {
    return requireMethod(socket, in, out, method, "GET", endpointLabel);
  }

  private boolean requireMethod(
      Socket socket,
      InputStream in,
      OutputStream out,
      String actualMethod,
      String expectedMethod,
      String endpointLabel)
      throws IOException {
    if (expectedMethod.equals(actualMethod)) {
      return true;
    }
    writeErrorResponse(
        socket,
        in,
        out,
        405,
        "Method Not Allowed",
        "Only " + expectedMethod + " is supported for " + endpointLabel,
        Collections.singletonMap("Allow", expectedMethod));
    return false;
  }

  private static String readRequestBody(InputStream in, ParsedHttpRequest request)
      throws IOException {
    if (request.headers.containsKey("transfer-encoding")) {
      throw new BadRequestException("Transfer-Encoding is not supported; provide Content-Length");
    }
    int length = (int) request.contentLength;
    if (length == 0) {
      return "";
    }
    byte[] buffer = new byte[length];
    int offset = 0;
    while (offset < length) {
      int read = in.read(buffer, offset, length - offset);
      if (read == -1) {
        throw new BadRequestException("Incomplete HTTP request body");
      }
      offset += read;
    }
    return new String(buffer, StandardCharsets.UTF_8);
  }

  private static Map<String, String> parseQueryParams(String rawQuery) {
    if (rawQuery.isEmpty()) {
      return Collections.emptyMap();
    }
    Map<String, String> params = new LinkedHashMap<>();
    int start = 0;
    while (start <= rawQuery.length()) {
      int amp = rawQuery.indexOf('&', start);
      String pair = amp >= 0 ? rawQuery.substring(start, amp) : rawQuery.substring(start);
      if (!pair.isEmpty()) {
        int eq = pair.indexOf('=');
        String key =
            eq >= 0 ? decodeQueryComponent(pair.substring(0, eq)) : decodeQueryComponent(pair);
        String value = eq >= 0 ? decodeQueryComponent(pair.substring(eq + 1)) : "";
        params.put(key, value);
      }
      if (amp < 0) {
        break;
      }
      start = amp + 1;
    }
    return params;
  }

  private static List<String> parseCsvParam(Map<String, String> queryParams, String paramName) {
    String rawValue = queryParams.get(paramName);
    if (rawValue == null || rawValue.isBlank()) {
      return List.of();
    }
    String[] parts = rawValue.split(",");
    List<String> values = new ArrayList<>(parts.length);
    for (String part : parts) {
      String trimmed = part.trim();
      if (!trimmed.isEmpty()) {
        values.add(trimmed);
      }
    }
    return List.copyOf(values);
  }

  private static boolean parseBooleanParam(
      Map<String, String> queryParams, String paramName, boolean defaultValue) {
    String rawValue = queryParams.get(paramName);
    if (rawValue == null) {
      return defaultValue;
    }
    if ("true".equalsIgnoreCase(rawValue)) {
      return true;
    }
    if ("false".equalsIgnoreCase(rawValue)) {
      return false;
    }
    throw new BadRequestException("Invalid boolean value for query parameter '" + paramName + "'");
  }

  private static int parseIntParam(
      Map<String, String> queryParams, String paramName, int defaultValue, int min, int max) {
    String rawValue = queryParams.get(paramName);
    if (rawValue == null || rawValue.isEmpty()) {
      return defaultValue;
    }
    int parsed;
    try {
      parsed = Integer.parseInt(rawValue);
    } catch (NumberFormatException e) {
      throw new BadRequestException(
          "Invalid integer value for query parameter '" + paramName + "'");
    }
    if (parsed < min || parsed > max) {
      throw new BadRequestException(
          "Query parameter '" + paramName + "' must be between " + min + " and " + max);
    }
    return parsed;
  }

  private static Double parseOptionalDoubleParam(
      Map<String, String> queryParams, String paramName) {
    String rawValue = queryParams.get(paramName);
    if (rawValue == null || rawValue.isEmpty()) {
      return null;
    }
    double parsed;
    try {
      parsed = Double.parseDouble(rawValue);
    } catch (NumberFormatException e) {
      throw new BadRequestException(
          "Invalid decimal value for query parameter '" + paramName + "'");
    }
    if (!Double.isFinite(parsed)) {
      throw new BadRequestException(
          "Invalid decimal value for query parameter '" + paramName + "'");
    }
    return parsed;
  }

  private static String decodeQueryComponent(String input) {
    return decodePercentComponent(input.replace('+', ' '));
  }

  private static String decodePercentComponent(String input) {
    if (input.indexOf('%') < 0) {
      return input;
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream(input.length());
    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (c == '%') {
        if (i + 2 >= input.length()) {
          throw new BadRequestException("Incomplete percent-encoding in URI");
        }
        int hi = Character.digit(input.charAt(i + 1), 16);
        int lo = Character.digit(input.charAt(i + 2), 16);
        if (hi < 0 || lo < 0) {
          throw new BadRequestException("Invalid percent-encoding in URI");
        }
        bytes.write((hi << 4) + lo);
        i += 2;
      } else {
        byte[] charBytes = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
        bytes.write(charBytes, 0, charBytes.length);
      }
    }
    return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
  }

  private static ParsedHttpRequest parseRequest(BufferedInputStream in) throws IOException {
    HeaderByteBudget budget = new HeaderByteBudget(MAX_HEADER_BYTES);
    String requestLine = readHeaderLine(in, budget, true);
    if (requestLine == null) {
      return null;
    }

    int firstSpace = requestLine.indexOf(' ');
    int secondSpace = firstSpace > 0 ? requestLine.indexOf(' ', firstSpace + 1) : -1;
    int extraSpace = secondSpace > 0 ? requestLine.indexOf(' ', secondSpace + 1) : -1;
    if (firstSpace <= 0
        || secondSpace <= firstSpace + 1
        || secondSpace >= requestLine.length() - 1
        || extraSpace != -1) {
      throw new BadRequestException("Malformed HTTP request line");
    }

    String method = requestLine.substring(0, firstSpace);
    String rawTarget = requestLine.substring(firstSpace + 1, secondSpace);
    String version = requestLine.substring(secondSpace + 1);

    if (!isValidHttpToken(method)) {
      throw new BadRequestException("Invalid HTTP method");
    }
    if (!"HTTP/1.1".equals(version) && !"HTTP/1.0".equals(version)) {
      throw new BadRequestException("Unsupported HTTP version");
    }
    if (!rawTarget.startsWith("/")) {
      throw new BadRequestException("Request target must start with '/'");
    }

    String rawPath;
    String rawQuery;
    try {
      URI uri = new URI(rawTarget);
      rawPath = uri.getRawPath();
      rawQuery = uri.getRawQuery() != null ? uri.getRawQuery() : "";
    } catch (URISyntaxException e) {
      throw new BadRequestException("Malformed request URI");
    }
    if (rawPath == null || rawPath.isEmpty()) {
      throw new BadRequestException("Missing request path");
    }

    Map<String, List<String>> headers = new LinkedHashMap<>();
    while (true) {
      String line = readHeaderLine(in, budget, false);
      if (line == null) {
        throw new BadRequestException("Incomplete HTTP headers");
      }
      if (line.isEmpty()) {
        break;
      }
      int colon = line.indexOf(':');
      if (colon <= 0) {
        throw new BadRequestException("Malformed HTTP header");
      }
      String rawName = line.substring(0, colon);
      if (!isValidHttpToken(rawName)) {
        throw new BadRequestException("Invalid HTTP header name");
      }
      String name = rawName.toLowerCase(Locale.ROOT);
      String value = line.substring(colon + 1).trim();
      headers.computeIfAbsent(name, k -> new ArrayList<>(1)).add(value);
    }

    long contentLength = parseContentLength(headers.get("content-length"));
    return new ParsedHttpRequest(method, rawPath, rawQuery, headers, contentLength);
  }

  private static long parseContentLength(List<String> values) {
    if (values == null || values.isEmpty()) {
      return 0L;
    }
    if (values.size() > 1) {
      throw new BadRequestException("Multiple Content-Length headers are not allowed");
    }
    String raw = values.get(0);
    if (raw.isEmpty()) {
      throw new BadRequestException("Empty Content-Length header");
    }
    try {
      long parsed = Long.parseLong(raw);
      if (parsed < 0) {
        throw new BadRequestException("Negative Content-Length header");
      }
      return parsed;
    } catch (NumberFormatException e) {
      throw new BadRequestException("Invalid Content-Length header");
    }
  }

  private static String readHeaderLine(
      InputStream in, HeaderByteBudget budget, boolean allowImmediateEof) throws IOException {
    ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream(128);
    boolean readAny = false;
    while (true) {
      int b = in.read();
      if (b == -1) {
        if (!readAny && allowImmediateEof) {
          return null;
        }
        throw new BadRequestException("Unexpected EOF while reading HTTP headers");
      }
      readAny = true;
      budget.consumeByte();
      if (b == '\n') {
        break;
      }
      lineBuffer.write(b);
    }

    byte[] raw = lineBuffer.toByteArray();
    int len = raw.length;
    if (len > 0 && raw[len - 1] == '\r') {
      len--;
    }
    return new String(raw, 0, len, StandardCharsets.ISO_8859_1);
  }

  private static boolean isValidHttpToken(String token) {
    if (token.isEmpty()) {
      return false;
    }
    for (int i = 0; i < token.length(); i++) {
      char c = token.charAt(i);
      boolean alphaNum = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
      boolean symbol = "!#$%&'*+-.^_`|~".indexOf(c) >= 0;
      if (!alphaNum && !symbol) {
        return false;
      }
    }
    return true;
  }

  private void writeErrorResponse(
      Socket socket,
      InputStream in,
      OutputStream out,
      int status,
      String reasonPhrase,
      String message,
      Map<String, String> extraHeaders)
      throws IOException {
    writeJsonResponse(
        socket,
        in,
        out,
        status,
        reasonPhrase,
        new ErrorResponse(status, reasonPhrase, message),
        extraHeaders);
  }

  private void writeJsonResponse(
      Socket socket,
      InputStream in,
      OutputStream out,
      int status,
      String reasonPhrase,
      Object payload,
      Map<String, String> extraHeaders)
      throws IOException {
    byte[] bodyBytes = gson.toJson(payload).getBytes(StandardCharsets.UTF_8);

    StringBuilder headerBuilder = new StringBuilder(256);
    headerBuilder
        .append("HTTP/1.1 ")
        .append(status)
        .append(' ')
        .append(reasonPhrase)
        .append("\r\n")
        .append("Content-Type: ")
        .append(JSON_CONTENT_TYPE)
        .append("\r\n")
        .append("Content-Length: ")
        .append(bodyBytes.length)
        .append("\r\n")
        .append("Cache-Control: no-store\r\n")
        .append("Connection: close\r\n");

    for (Map.Entry<String, String> entry : extraHeaders.entrySet()) {
      headerBuilder.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
    }
    headerBuilder.append("\r\n");

    byte[] headerBytes = headerBuilder.toString().getBytes(StandardCharsets.US_ASCII);
    out.write(headerBytes);
    out.write(bodyBytes);
    out.flush();

    gracefulShutdownAndDrain(socket, in);
  }

  private static void gracefulShutdownAndDrain(Socket socket, InputStream in) {
    try {
      socket.shutdownOutput();
    } catch (IOException ignored) {
      return;
    }

    try {
      socket.setSoTimeout(DRAIN_TIMEOUT_MS);
      byte[] discard = new byte[8_192];
      int totalDrained = 0;
      int read;
      while (totalDrained < MAX_DRAIN_BYTES && (read = in.read(discard)) != -1) {
        totalDrained += read;
      }
    } catch (IOException ignored) {
      // Drain timeout or peer closed connection after receiving response
    }
  }

  private static void closeQuietly(ServerSocket socket) {
    try {
      socket.close();
    } catch (IOException ignored) {
      // Ignore close error on shutdown
    }
  }

  private static void closeQuietly(Socket socket) {
    try {
      socket.close();
    } catch (IOException ignored) {
      // Ignore close error on shutdown
    }
  }

  private static final class HeaderByteBudget {

    private final int maxBytes;
    private int usedBytes;

    HeaderByteBudget(int maxBytes) {
      this.maxBytes = maxBytes;
    }

    void consumeByte() {
      usedBytes++;
      if (usedBytes > maxBytes) {
        throw new BadRequestException("HTTP headers exceed maximum allowed size");
      }
    }
  }

  private static final class ParsedHttpRequest {

    final String method;
    final String rawPath;
    final String rawQuery;
    final Map<String, List<String>> headers;
    final long contentLength;

    ParsedHttpRequest(
        String method,
        String rawPath,
        String rawQuery,
        Map<String, List<String>> headers,
        long contentLength) {
      this.method = method;
      this.rawPath = rawPath;
      this.rawQuery = rawQuery;
      this.headers = headers;
      this.contentLength = contentLength;
    }
  }

  private static final class BadRequestException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    BadRequestException(String message) {
      super(message);
    }
  }

  private static final class DaemonThreadFactory implements ThreadFactory {

    private final AtomicInteger counter = new AtomicInteger(1);

    @Override
    public Thread newThread(Runnable runnable) {
      Thread thread = new Thread(runnable, "vp-mcp-bridge-http-" + counter.getAndIncrement());
      thread.setDaemon(true);
      return thread;
    }
  }
}
