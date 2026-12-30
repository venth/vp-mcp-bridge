package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.CapabilitiesDto;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramImageExportDto;
import io.github.venth.vpmcp.domain.DiagramRefDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.ElementChildSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ElementSummaryDto;
import io.github.venth.vpmcp.domain.ExportDiagramImageRequest;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.ModelRelationshipDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.ParameterDto;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.UseCaseDetailsDto;
import io.github.venth.vpmcp.domain.UseCaseScenarioDto;
import io.github.venth.vpmcp.domain.UseCaseStepDto;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpGatewayTimeoutException;
import io.github.venth.vpmcp.ports.VpPayloadTooLargeException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.ConnectException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LoopbackHttpServerTest {

  private final HttpClient httpClient =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

  private LoopbackHttpServer server;

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.close();
    }
  }

  @Test
  void shouldResolveDefaultSystemPropertyAndEnvPorts() {
    assertThat(LoopbackHttpServer.resolvePort(null, null)).isEqualTo(19876);
    assertThat(LoopbackHttpServer.resolvePort("  ", "")).isEqualTo(19876);
    assertThat(LoopbackHttpServer.resolvePort(null, "21000")).isEqualTo(21000);
    assertThat(LoopbackHttpServer.resolvePort("22000", "21000")).isEqualTo(22000);
    assertThat(LoopbackHttpServer.resolvePort(null, "23000", "21000")).isEqualTo(23000);
    assertThat(LoopbackHttpServer.resolvePort("24000", "23000", "21000")).isEqualTo(24000);
  }

  @Test
  void shouldNotExposeShutdownEndpointWhenTokenIsNotConfigured() throws Exception {
    server = new LoopbackHttpServer(stubGateway(), 0);
    server.start();

    HttpRequest request =
        HttpRequest.newBuilder(uri("/shutdown")).POST(HttpRequest.BodyPublishers.noBody()).build();
    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(404);
  }

  @Test
  void shouldRequirePostAndValidTokenForHeadlessShutdownEndpoint() throws Exception {
    CountDownLatch shutdownLatch = new CountDownLatch(1);
    server = new LoopbackHttpServer(stubGateway(), 0, "secret-token-123", shutdownLatch::countDown);
    server.start();

    HttpResponse<String> getResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/shutdown")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(getResp.statusCode()).isEqualTo(405);
    assertThat(getResp.headers().firstValue("Allow")).hasValue("POST");
    assertThat(shutdownLatch.getCount()).isEqualTo(1);

    HttpResponse<String> missingTokenResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/shutdown"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(missingTokenResp.statusCode()).isEqualTo(403);
    assertThat(shutdownLatch.getCount()).isEqualTo(1);

    HttpResponse<String> wrongTokenResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/shutdown"))
                .header(LoopbackHttpServer.SHUTDOWN_TOKEN_HEADER, "wrong-token")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(wrongTokenResp.statusCode()).isEqualTo(403);
    assertThat(shutdownLatch.getCount()).isEqualTo(1);

    HttpResponse<String> validResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/shutdown"))
                .header(LoopbackHttpServer.SHUTDOWN_TOKEN_HEADER, "secret-token-123")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(validResp.statusCode()).isEqualTo(200);
    assertThat(validResp.body()).contains("stopping");
    assertThat(shutdownLatch.await(2, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void shouldRejectInvalidConfiguredPortValues() {
    assertThatThrownBy(() -> LoopbackHttpServer.resolvePort("abc", null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> LoopbackHttpServer.resolvePort("0", null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> LoopbackHttpServer.resolvePort(null, "70000"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new LoopbackHttpServer(stubGateway(), -1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldBindStrictlyToLoopbackAndServeHealthWithConnectionCloseOnDaemonThread()
      throws Exception {
    AtomicBoolean handledOnDaemonThread = new AtomicBoolean(false);
    AtomicReference<String> threadName = new AtomicReference<>("");
    VpGateway gateway =
        stubGateway(
            () -> {
              handledOnDaemonThread.set(Thread.currentThread().isDaemon());
              threadName.set(Thread.currentThread().getName());
              return new HealthStatus("ok", true, "SystemArchitecture");
            });

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    assertThat(server.getBoundAddress().getAddress().isLoopbackAddress()).isTrue();
    assertThat(server.getBoundAddress().getAddress().getHostAddress()).isEqualTo("127.0.0.1");
    assertThat(server.getPort()).isPositive();

    HttpRequest request = HttpRequest.newBuilder(uri("/health?verbose=false")).GET().build();
    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValue("application/json; charset=utf-8");
    assertThat(response.headers().firstValue("Connection")).hasValue("close");
    assertThat(handledOnDaemonThread.get()).isTrue();
    assertThat(threadName.get()).startsWith("vp-mcp-bridge-http-");

    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
    assertThat(json.get("status").getAsString()).isEqualTo("ok");
    assertThat(json.get("projectLoaded").getAsBoolean()).isTrue();
    assertThat(json.get("projectName").getAsString()).isEqualTo("SystemArchitecture");
    assertThat(json.get("pluginVersion").getAsString())
        .isEqualTo(io.github.venth.vpmcp.domain.PluginMetadata.getPluginVersion());
    assertThat(json.has("vpVersion")).isFalse();
  }

  @Test
  void shouldServeDiagramsListOnGetDiagrams() throws Exception {
    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public List<DiagramSummary> listDiagrams() {
            return List.of(
                new DiagramSummary("diag-1", "System Context", "C4Diagram"),
                new DiagramSummary("diag-2", "Order Domain", "ClassDiagram"));
          }
        };

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    HttpResponse<String> response =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams")).GET().build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
    JsonArray array = JsonParser.parseString(response.body()).getAsJsonArray();
    assertThat(array).hasSize(2);
    assertThat(array.get(0).getAsJsonObject().get("id").getAsString()).isEqualTo("diag-1");
    assertThat(array.get(0).getAsJsonObject().get("name").getAsString())
        .isEqualTo("System Context");
    assertThat(array.get(1).getAsJsonObject().get("type").getAsString()).isEqualTo("ClassDiagram");
  }

  @Test
  void shouldServeDiagramByIdWithDefaultFalseFlagsAndWithExplicitTrueFlags() throws Exception {
    AtomicReference<String> capturedId = new AtomicReference<>();
    AtomicBoolean capturedBounds = new AtomicBoolean(true);
    AtomicBoolean capturedDocs = new AtomicBoolean(true);

    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public Optional<DiagramGraph> getDiagram(
              String diagramId, boolean includeBounds, boolean includeDocs) {
            capturedId.set(diagramId);
            capturedBounds.set(includeBounds);
            capturedDocs.set(includeDocs);
            if (!"pkg:diag_1.v2".equals(diagramId)) {
              return Optional.empty();
            }
            NodeDto node =
                new NodeDto(
                    "shape-1",
                    "model-1",
                    "OrderService",
                    "Class",
                    "Class",
                    "",
                    List.of("service"),
                    includeDocs ? Optional.of("Service docs") : Optional.empty(),
                    includeBounds ? Optional.of(new BoundsDto(10, 20, 120, 60)) : Optional.empty());
            EdgeDto edge =
                new EdgeDto(
                    "conn-1",
                    "rel-1",
                    "calls",
                    "Dependency",
                    "Dependency",
                    "shape-1",
                    "shape-1",
                    includeDocs ? Optional.of("Edge docs") : Optional.empty());
            return Optional.of(
                new DiagramGraph(
                    diagramId,
                    "Orders",
                    "ClassDiagram",
                    includeDocs ? "Diagram docs" : "",
                    List.of(node),
                    List.of(edge)));
          }
        };

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    HttpResponse<String> compactResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/pkg%3Adiag_1.v2")).GET().build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(compactResp.statusCode()).isEqualTo(200);
    assertThat(capturedId.get()).isEqualTo("pkg:diag_1.v2");
    assertThat(capturedBounds.get()).isFalse();
    assertThat(capturedDocs.get()).isFalse();

    JsonObject compactJson = JsonParser.parseString(compactResp.body()).getAsJsonObject();
    JsonObject compactNode = compactJson.getAsJsonArray("nodes").get(0).getAsJsonObject();
    JsonObject compactEdge = compactJson.getAsJsonArray("edges").get(0).getAsJsonObject();
    assertThat(compactNode.has("bounds")).isFalse();
    assertThat(compactNode.has("documentation")).isFalse();
    assertThat(compactEdge.has("documentation")).isFalse();

    HttpResponse<String> fullResp =
        httpClient.send(
            HttpRequest.newBuilder(
                    uri("/diagrams/pkg:diag_1.v2?includeBounds=true&includeDocs=true"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(fullResp.statusCode()).isEqualTo(200);
    assertThat(capturedBounds.get()).isTrue();
    assertThat(capturedDocs.get()).isTrue();

    JsonObject fullJson = JsonParser.parseString(fullResp.body()).getAsJsonObject();
    JsonObject fullNode = fullJson.getAsJsonArray("nodes").get(0).getAsJsonObject();
    JsonObject fullEdge = fullJson.getAsJsonArray("edges").get(0).getAsJsonObject();
    assertThat(fullNode.getAsJsonObject("bounds").get("width").getAsInt()).isEqualTo(120);
    assertThat(fullNode.get("documentation").getAsString()).isEqualTo("Service docs");
    assertThat(fullEdge.get("documentation").getAsString()).isEqualTo("Edge docs");
  }

  @Test
  void shouldServeActiveDiagramWithQueryFlagsAndReturn404WhenNoneIsOpen() throws Exception {
    AtomicBoolean capturedBounds = new AtomicBoolean(true);
    AtomicBoolean capturedDocs = new AtomicBoolean(true);
    AtomicBoolean activeOpen = new AtomicBoolean(false);

    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public Optional<DiagramGraph> getActiveDiagram(
              boolean includeBounds, boolean includeDocs) {
            capturedBounds.set(includeBounds);
            capturedDocs.set(includeDocs);
            if (!activeOpen.get()) {
              return Optional.empty();
            }
            NodeDto node =
                new NodeDto(
                    "shape-1",
                    "model-1",
                    "OrderService",
                    "LifeLine",
                    "InteractionLifeLine",
                    "",
                    List.of(),
                    includeDocs ? Optional.of("Active node docs") : Optional.empty(),
                    includeBounds
                        ? Optional.of(new BoundsDto(10, 20, 100, 300))
                        : Optional.empty());
            return Optional.of(
                new DiagramGraph(
                    "diag-active",
                    "Checkout Sequence",
                    "InteractionDiagram",
                    includeDocs ? "Active diagram docs" : "",
                    List.of(node),
                    List.of()));
          }
        };

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    HttpResponse<String> notFoundResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/active")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(notFoundResp.statusCode()).isEqualTo(404);
    JsonObject notFoundJson = JsonParser.parseString(notFoundResp.body()).getAsJsonObject();
    assertThat(notFoundJson.get("status").getAsInt()).isEqualTo(404);
    assertThat(notFoundJson.get("message").getAsString()).isEqualTo("No active diagram is open");
    assertThat(capturedBounds.get()).isFalse();
    assertThat(capturedDocs.get()).isFalse();

    activeOpen.set(true);
    HttpResponse<String> fullResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/active?includeBounds=true&includeDocs=true"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(fullResp.statusCode()).isEqualTo(200);
    assertThat(capturedBounds.get()).isTrue();
    assertThat(capturedDocs.get()).isTrue();
    JsonObject fullJson = JsonParser.parseString(fullResp.body()).getAsJsonObject();
    assertThat(fullJson.get("id").getAsString()).isEqualTo("diag-active");
    assertThat(fullJson.get("documentation").getAsString()).isEqualTo("Active diagram docs");
    JsonObject nodeJson = fullJson.getAsJsonArray("nodes").get(0).getAsJsonObject();
    assertThat(nodeJson.getAsJsonObject("bounds").get("height").getAsInt()).isEqualTo(300);
  }

  @Test
  void shouldServeElementDetailsByIdWithOptionalIncludeFlags() throws Exception {
    AtomicBoolean capturedIncludeChildren = new AtomicBoolean(true);
    AtomicBoolean capturedIncludeRelationships = new AtomicBoolean(true);
    AtomicBoolean capturedIncludeDiagrams = new AtomicBoolean(true);
    AtomicBoolean capturedIncludeTaggedValues = new AtomicBoolean(true);
    AtomicBoolean capturedIncludeScenarios = new AtomicBoolean(true);
    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public Optional<ElementDetailsDto> getElement(
              String elementId,
              boolean includeChildren,
              boolean includeRelationships,
              boolean includeDiagrams,
              boolean includeTaggedValues,
              boolean includeScenarios) {
            capturedIncludeChildren.set(includeChildren);
            capturedIncludeRelationships.set(includeRelationships);
            capturedIncludeDiagrams.set(includeDiagrams);
            capturedIncludeTaggedValues.set(includeTaggedValues);
            capturedIncludeScenarios.set(includeScenarios);
            if ("el-42".equals(elementId)) {
              return Optional.of(
                  new ElementDetailsDto(
                      "el-42",
                      "Order",
                      "Class",
                      "pkg-1",
                      List.of("attr-1", "op-1"),
                      List.of("entity"),
                      "Sanitized plain documentation",
                      includeChildren
                          ? Optional.of(
                              List.of(
                                  new ElementChildSummary(
                                      "attr-1", "id", "Attribute", List.of("pk")),
                                  new ElementChildSummary("op-1", "save", "Operation", List.of())))
                          : Optional.empty(),
                      includeChildren,
                      Optional.empty(),
                      includeRelationships
                          ? Optional.of(
                              List.of(
                                  new ModelRelationshipDto(
                                      "rel-1",
                                      "Dependency",
                                      "uses",
                                      "OUTGOING",
                                      "el-99",
                                      "Repo",
                                      "Interface",
                                      List.of())))
                          : Optional.empty(),
                      includeRelationships,
                      includeDiagrams
                          ? Optional.of(List.of(new DiagramRefDto("d-1", "Orders", "ClassDiagram")))
                          : Optional.empty(),
                      includeDiagrams,
                      includeDiagrams
                          ? Optional.of(
                              List.of(new DiagramRefDto("sub-1", "Order Flow", "ActivityDiagram")))
                          : Optional.empty(),
                      false,
                      includeTaggedValues
                          ? Optional.of(List.of(new TaggedValueDto("owner", "billing", "string")))
                          : Optional.empty(),
                      includeTaggedValues,
                      Optional.of(
                          new OperationDetailsDto(
                              Optional.of("public"),
                              Optional.of("boolean"),
                              Optional.empty(),
                              List.of(new ParameterDto("id", "String")),
                              false,
                              false,
                              false,
                              true,
                              Optional.empty())),
                      Optional.of(
                          new AttributeDetailsDto(
                              Optional.of("private"),
                              Optional.of("Money"),
                              Optional.of("cls-money"),
                              Optional.of("1"),
                              Optional.empty(),
                              Optional.empty(),
                              false,
                              true,
                              false)),
                      Optional.of(
                          new MessageDetailsDto(
                              Optional.of("synch"),
                              Optional.of("1.1"),
                              Optional.empty(),
                              Optional.of("op-1"),
                              Optional.of("save"))),
                      includeScenarios
                          ? Optional.of(
                              new UseCaseDetailsDto(
                                  Optional.of("User authenticated"),
                                  Optional.of("Order saved"),
                                  List.of(
                                      new UseCaseScenarioDto(
                                          "sc-1",
                                          "Main Flow",
                                          List.of(
                                              new UseCaseStepDto(
                                                  "st-1",
                                                  "Submit order",
                                                  "NORMAL",
                                                  List.of(),
                                                  List.of())),
                                          List.of(),
                                          Optional.empty(),
                                          Optional.empty())),
                                  List.of(),
                                  List.of(),
                                  false))
                          : Optional.empty()));
            }
            return Optional.empty();
          }
        };

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    HttpResponse<String> response =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/el-42")).GET().build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(capturedIncludeChildren.get()).isFalse();
    assertThat(capturedIncludeRelationships.get()).isFalse();
    assertThat(capturedIncludeDiagrams.get()).isFalse();
    assertThat(capturedIncludeTaggedValues.get()).isFalse();
    assertThat(capturedIncludeScenarios.get()).isFalse();
    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
    assertThat(json.get("id").getAsString()).isEqualTo("el-42");
    assertThat(json.get("name").getAsString()).isEqualTo("Order");
    assertThat(json.get("modelType").getAsString()).isEqualTo("Class");
    assertThat(json.get("parentId").getAsString()).isEqualTo("pkg-1");
    assertThat(json.getAsJsonArray("childIds")).hasSize(2);
    assertThat(json.getAsJsonArray("stereotypes").get(0).getAsString()).isEqualTo("entity");
    assertThat(json.get("documentation").getAsString()).isEqualTo("Sanitized plain documentation");
    assertThat(json.has("children")).isFalse();
    assertThat(json.has("childrenTruncated")).isFalse();
    assertThat(json.has("relationships")).isFalse();
    assertThat(json.has("relationshipsTruncated")).isFalse();
    assertThat(json.has("diagrams")).isFalse();
    assertThat(json.has("diagramsTruncated")).isFalse();
    assertThat(json.has("subDiagrams")).isFalse();
    assertThat(json.has("subDiagramsTruncated")).isFalse();
    assertThat(json.has("taggedValues")).isFalse();
    assertThat(json.has("taggedValuesTruncated")).isFalse();
    assertThat(json.has("useCase")).isFalse();
    assertThat(json.getAsJsonObject("operation").get("returnType").getAsString())
        .isEqualTo("boolean");
    assertThat(json.getAsJsonObject("attribute").get("type").getAsString()).isEqualTo("Money");
    assertThat(json.getAsJsonObject("message").get("messageKind").getAsString()).isEqualTo("synch");

    HttpResponse<String> withAllResp =
        httpClient.send(
            HttpRequest.newBuilder(
                    uri(
                        "/elements/el-42?includeChildren=true&includeRelationships=true&includeDiagrams=true&includeTaggedValues=true&includeScenarios=true"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(withAllResp.statusCode()).isEqualTo(200);
    assertThat(capturedIncludeChildren.get()).isTrue();
    assertThat(capturedIncludeRelationships.get()).isTrue();
    assertThat(capturedIncludeDiagrams.get()).isTrue();
    assertThat(capturedIncludeTaggedValues.get()).isTrue();
    assertThat(capturedIncludeScenarios.get()).isTrue();
    JsonObject withAllJson = JsonParser.parseString(withAllResp.body()).getAsJsonObject();
    assertThat(withAllJson.getAsJsonArray("children")).hasSize(2);
    JsonObject firstChild = withAllJson.getAsJsonArray("children").get(0).getAsJsonObject();
    assertThat(firstChild.get("id").getAsString()).isEqualTo("attr-1");
    assertThat(firstChild.get("name").getAsString()).isEqualTo("id");
    assertThat(firstChild.get("modelType").getAsString()).isEqualTo("Attribute");
    assertThat(firstChild.getAsJsonArray("stereotypes").get(0).getAsString()).isEqualTo("pk");
    assertThat(withAllJson.get("childrenTruncated").getAsBoolean()).isTrue();
    assertThat(withAllJson.getAsJsonArray("relationships")).hasSize(1);
    assertThat(withAllJson.get("relationshipsTruncated").getAsBoolean()).isTrue();
    assertThat(withAllJson.getAsJsonArray("diagrams")).hasSize(1);
    assertThat(withAllJson.get("diagramsTruncated").getAsBoolean()).isTrue();
    assertThat(withAllJson.getAsJsonArray("subDiagrams")).hasSize(1);
    assertThat(withAllJson.has("subDiagramsTruncated")).isFalse();
    assertThat(withAllJson.getAsJsonArray("taggedValues")).hasSize(1);
    assertThat(
            withAllJson
                .getAsJsonArray("taggedValues")
                .get(0)
                .getAsJsonObject()
                .get("name")
                .getAsString())
        .isEqualTo("owner");
    assertThat(withAllJson.get("taggedValuesTruncated").getAsBoolean()).isTrue();
    assertThat(withAllJson.getAsJsonObject("useCase").get("preConditions").getAsString())
        .isEqualTo("User authenticated");
  }

  @Test
  void shouldRouteElementsSearchBeforeElementsByIdAndValidatePaginationParams() throws Exception {
    AtomicBoolean getElementCalled = new AtomicBoolean(false);
    AtomicReference<String> capturedQuery = new AtomicReference<>();
    AtomicReference<String> capturedModelType = new AtomicReference<>();
    AtomicReference<String> capturedStereotype = new AtomicReference<>();
    AtomicReference<Integer> capturedLimit = new AtomicReference<>();
    AtomicReference<Integer> capturedOffset = new AtomicReference<>();

    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public Optional<ElementDetailsDto> getElement(
              String elementId,
              boolean includeChildren,
              boolean includeRelationships,
              boolean includeDiagrams,
              boolean includeTaggedValues,
              boolean includeScenarios) {
            getElementCalled.set(true);
            return Optional.empty();
          }

          @Override
          public ElementSearchResultDto searchElements(
              String query, String modelType, String stereotype, int limit, int offset) {
            capturedQuery.set(query);
            capturedModelType.set(modelType);
            capturedStereotype.set(stereotype);
            capturedLimit.set(limit);
            capturedOffset.set(offset);
            return new ElementSearchResultDto(
                List.of(
                    new ElementSummaryDto(
                        "el-1",
                        "Order Service",
                        "Class",
                        "pkg-1",
                        List.of("service"),
                        Optional.of("cls-1"))),
                12,
                offset,
                limit,
                offset + 1 < 12);
          }
        };

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    HttpResponse<String> defaultResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/search")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(defaultResp.statusCode()).isEqualTo(200);
    assertThat(getElementCalled.get()).isFalse();
    assertThat(capturedQuery.get()).isNull();
    assertThat(capturedModelType.get()).isNull();
    assertThat(capturedStereotype.get()).isNull();
    assertThat(capturedLimit.get()).isEqualTo(50);
    assertThat(capturedOffset.get()).isEqualTo(0);

    HttpResponse<String> filteredResp =
        httpClient.send(
            HttpRequest.newBuilder(
                    uri(
                        "/elements/search?q=Order+Service&modelType=Class&stereotype=service&limit=25&offset=5"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(filteredResp.statusCode()).isEqualTo(200);
    assertThat(getElementCalled.get()).isFalse();
    assertThat(capturedQuery.get()).isEqualTo("Order Service");
    assertThat(capturedModelType.get()).isEqualTo("Class");
    assertThat(capturedStereotype.get()).isEqualTo("service");
    assertThat(capturedLimit.get()).isEqualTo(25);
    assertThat(capturedOffset.get()).isEqualTo(5);

    JsonObject json = JsonParser.parseString(filteredResp.body()).getAsJsonObject();
    assertThat(json.get("total").getAsInt()).isEqualTo(12);
    assertThat(json.get("offset").getAsInt()).isEqualTo(5);
    assertThat(json.get("limit").getAsInt()).isEqualTo(25);
    assertThat(json.get("hasMore").getAsBoolean()).isTrue();
    JsonArray items = json.getAsJsonArray("items");
    assertThat(items).hasSize(1);
    assertThat(items.get(0).getAsJsonObject().get("id").getAsString()).isEqualTo("el-1");
    assertThat(items.get(0).getAsJsonObject().get("classifierId").getAsString()).isEqualTo("cls-1");
  }

  @Test
  void shouldReturn400ForInvalidPathIdsOrInvalidBooleanQueryParamsWithoutCallingGateway()
      throws Exception {
    AtomicBoolean gatewayCalled = new AtomicBoolean(false);
    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public Optional<DiagramGraph> getDiagram(
              String diagramId, boolean includeBounds, boolean includeDocs) {
            gatewayCalled.set(true);
            return Optional.empty();
          }

          @Override
          public Optional<DiagramGraph> getActiveDiagram(
              boolean includeBounds, boolean includeDocs) {
            gatewayCalled.set(true);
            return Optional.empty();
          }

          @Override
          public Optional<ElementDetailsDto> getElement(
              String elementId,
              boolean includeChildren,
              boolean includeRelationships,
              boolean includeDiagrams,
              boolean includeTaggedValues,
              boolean includeScenarios) {
            gatewayCalled.set(true);
            return Optional.empty();
          }

          @Override
          public ElementSearchResultDto searchElements(
              String query, String modelType, String stereotype, int limit, int offset) {
            gatewayCalled.set(true);
            return new ElementSearchResultDto(List.of(), 0, offset, limit, false);
          }
        };

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    String overlongId = "a".repeat(129);
    List<String> invalidTargets =
        List.of(
            "/diagrams/",
            "/diagrams/active?includeBounds=maybe",
            "/diagrams/active?includeDocs=1",
            "/diagrams/bad$id",
            "/diagrams/..%2Fetc",
            "/diagrams/bad%20space",
            "/diagrams/" + overlongId,
            "/diagrams/valid-id?includeBounds=maybe",
            "/diagrams/valid-id?includeDocs=1",
            "/elements/",
            "/elements/bad$id",
            "/elements/..%2Fetc",
            "/elements/" + overlongId,
            "/elements/valid-id?includeChildren=maybe",
            "/elements/valid-id?includeRelationships=maybe",
            "/elements/valid-id?includeDiagrams=1",
            "/elements/valid-id?includeTaggedValues=yes",
            "/elements/valid-id?includeScenarios=0",
            "/elements/search?limit=0",
            "/elements/search?limit=201",
            "/elements/search?limit=-5",
            "/elements/search?limit=abc",
            "/elements/search?offset=-1",
            "/elements/search?offset=xyz");

    for (String target : invalidTargets) {
      HttpResponse<String> response =
          httpClient.send(
              HttpRequest.newBuilder(uri(target)).GET().build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode()).as("Expected 400 for %s", target).isEqualTo(400);
    }
    assertThat(gatewayCalled.get()).isFalse();
  }

  @Test
  void shouldReturn404WhenDiagramOrElementDoesNotExistOrForNestedSubpaths() throws Exception {
    server = new LoopbackHttpServer(stubGateway(), 0);
    server.start();

    List<String> missingTargets =
        List.of(
            "/diagrams/missing-diagram",
            "/elements/missing-element",
            "/diagrams/diag-1/extra",
            "/elements/el-1/extra",
            "/unknown",
            "/health/extra");

    for (String target : missingTargets) {
      HttpResponse<String> response =
          httpClient.send(
              HttpRequest.newBuilder(uri(target)).GET().build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode()).as("Expected 404 for %s", target).isEqualTo(404);
    }
  }

  @Test
  void shouldRejectRequestsWithOriginHeaderCaseInsensitivelyWith403WithoutCallingGateway()
      throws Exception {
    AtomicBoolean gatewayCalled = new AtomicBoolean(false);
    VpGateway gateway =
        stubGateway(
            () -> {
              gatewayCalled.set(true);
              return new HealthStatus("ok", false, "");
            });

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    for (String path :
        List.of("/health", "/diagrams", "/diagrams/active", "/diagrams/d-1", "/elements/e-1")) {
      HttpRequest request =
          HttpRequest.newBuilder(uri(path))
              .header("origin", "https://malicious.example")
              .GET()
              .build();
      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString());

      assertThat(response.statusCode()).as("Expected 403 for %s", path).isEqualTo(403);
      assertThat(response.headers().firstValue("Connection")).hasValue("close");
    }
    assertThat(gatewayCalled.get()).isFalse();
  }

  @Test
  void shouldReturn400ForMalformedHttpRequestLineOrInvalidContentLength() throws Exception {
    server = new LoopbackHttpServer(stubGateway(), 0);
    server.start();

    String malformedLineResponse = sendRawHttp("BROKEN_LINE\r\n\r\n");
    assertThat(malformedLineResponse).startsWith("HTTP/1.1 400 ");
    assertThat(malformedLineResponse).contains("Connection: close");
    assertThat(malformedLineResponse).contains("\"status\":400");

    String badContentLengthResponse =
        sendRawHttp("GET /health HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: invalid\r\n\r\n");
    assertThat(badContentLengthResponse).startsWith("HTTP/1.1 400 ");
    assertThat(badContentLengthResponse).contains("\"status\":400");
  }

  @Test
  void shouldReturn405ForUnsupportedMethodOnAllReadOnlyEndpoints() throws Exception {
    server = new LoopbackHttpServer(stubGateway(), 0);
    server.start();

    for (String path :
        List.of(
            "/health",
            "/diagrams",
            "/diagrams/active",
            "/diagrams/diag-1",
            "/elements/search",
            "/elements/el-1")) {
      HttpRequest postRequest =
          HttpRequest.newBuilder(uri(path)).POST(HttpRequest.BodyPublishers.ofString("{}")).build();
      HttpResponse<String> response =
          httpClient.send(postRequest, HttpResponse.BodyHandlers.ofString());

      assertThat(response.statusCode()).as("Expected 405 for POST %s", path).isEqualTo(405);
      assertThat(response.headers().firstValue("Allow")).hasValue("GET");
      assertThat(response.headers().firstValue("Connection")).hasValue("close");
    }
  }

  @Test
  void shouldReturn503WhenGatewayTimesOutWaitingForEdt() throws Exception {
    VpGateway blockedGateway =
        new StubVpGateway() {
          @Override
          public HealthStatus getHealth() {
            throw new VpGatewayTimeoutException("Swing EDT blocked by modal dialog");
          }

          @Override
          public List<DiagramSummary> listDiagrams() {
            throw new VpGatewayTimeoutException("Swing EDT blocked by modal dialog");
          }

          @Override
          public Optional<DiagramGraph> getDiagram(
              String diagramId, boolean includeBounds, boolean includeDocs) {
            throw new VpGatewayTimeoutException("Swing EDT blocked by modal dialog");
          }

          @Override
          public Optional<DiagramGraph> getActiveDiagram(
              boolean includeBounds, boolean includeDocs) {
            throw new VpGatewayTimeoutException("Swing EDT blocked by modal dialog");
          }

          @Override
          public Optional<ElementDetailsDto> getElement(
              String elementId,
              boolean includeChildren,
              boolean includeRelationships,
              boolean includeDiagrams,
              boolean includeTaggedValues,
              boolean includeScenarios) {
            throw new VpGatewayTimeoutException("Swing EDT blocked by modal dialog");
          }

          @Override
          public ElementSearchResultDto searchElements(
              String query, String modelType, String stereotype, int limit, int offset) {
            throw new VpGatewayTimeoutException("Swing EDT blocked by modal dialog");
          }
        };

    server = new LoopbackHttpServer(blockedGateway, 0);
    server.start();

    for (String path :
        List.of(
            "/health",
            "/diagrams",
            "/diagrams/active",
            "/diagrams/d-1",
            "/elements/search",
            "/elements/e-1")) {
      HttpResponse<String> response =
          httpClient.send(
              HttpRequest.newBuilder(uri(path)).GET().build(),
              HttpResponse.BodyHandlers.ofString());

      assertThat(response.statusCode()).as("Expected 503 for %s", path).isEqualTo(503);
      assertThat(response.headers().firstValue("Connection")).hasValue("close");
      JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
      assertThat(json.get("status").getAsInt()).isEqualTo(503);
      assertThat(json.get("error").getAsString()).isEqualTo("Service Unavailable");
    }
  }

  @Test
  void shouldReturn413WhenPayloadExceedsOneMegabyte() throws Exception {
    server = new LoopbackHttpServer(stubGateway(), 0);
    server.start();

    byte[] oversizedBody = new byte[1_048_577];
    HttpRequest request =
        HttpRequest.newBuilder(uri("/health"))
            .POST(HttpRequest.BodyPublishers.ofByteArray(oversizedBody))
            .build();
    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(413);
    assertThat(response.headers().firstValue("Connection")).hasValue("close");
  }

  @Test
  void shouldReturn500WhenGatewayThrowsUnexpectedRuntimeException() throws Exception {
    VpGateway brokenGateway =
        stubGateway(
            () -> {
              throw new IllegalStateException("Unexpected VP failure");
            });

    server = new LoopbackHttpServer(brokenGateway, 0);
    server.start();

    PrintStream originalErr = System.err;
    ByteArrayOutputStream capturedErr = new ByteArrayOutputStream();
    HttpResponse<String> response;
    try {
      System.setErr(new PrintStream(capturedErr, true, StandardCharsets.UTF_8));
      response =
          httpClient.send(
              HttpRequest.newBuilder(uri("/health")).GET().build(),
              HttpResponse.BodyHandlers.ofString());
    } finally {
      System.setErr(originalErr);
    }

    assertThat(response.statusCode()).isEqualTo(500);
    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
    assertThat(json.get("status").getAsInt()).isEqualTo(500);
    assertThat(json.get("message").getAsString())
        .isEqualTo("Unexpected bridge error (IllegalStateException)");
    String stderrText = capturedErr.toString(StandardCharsets.UTF_8);
    assertThat(stderrText).contains("IllegalStateException").contains("Unexpected VP failure");
  }

  @Test
  void shouldServeReadOnlyExportDiagramEndpointAndBlockWriteRoutesWhenWriteGatewayIsAbsent()
      throws Exception {
    AtomicReference<String> capturedDiagramId = new AtomicReference<>();
    AtomicReference<ExportDiagramImageRequest> capturedReq = new AtomicReference<>();

    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public Optional<DiagramImageExportDto> exportDiagramImage(
              String diagramId, ExportDiagramImageRequest request) {
            capturedDiagramId.set(diagramId);
            capturedReq.set(request);
            if ("diag-too-large".equals(diagramId)) {
              throw new VpPayloadTooLargeException("Exported image exceeds 10 MiB limit");
            }
            if (!"diag-1".equals(diagramId)) {
              return Optional.empty();
            }
            if (ExportDiagramImageRequest.FORMAT_SVG.equals(request.getFormat())) {
              return Optional.of(DiagramImageExportDto.svg(diagramId, 640, 480, "<svg/>"));
            }
            return Optional.of(DiagramImageExportDto.png(diagramId, 1280, 960, "iVBORw0="));
          }
        };

    // Read-only server (no writeGateway)
    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    HttpResponse<String> pngResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/export")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(pngResp.statusCode()).isEqualTo(200);
    assertThat(capturedDiagramId.get()).isEqualTo("diag-1");
    assertThat(capturedReq.get()).isEqualTo(new ExportDiagramImageRequest(null, null));
    JsonObject pngJson = JsonParser.parseString(pngResp.body()).getAsJsonObject();
    assertThat(pngJson.get("format").getAsString()).isEqualTo("png");
    assertThat(pngJson.get("dataBase64").getAsString()).isEqualTo("iVBORw0=");

    HttpResponse<String> svgResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/export?format=svg&scale=1.5"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(svgResp.statusCode()).isEqualTo(200);
    assertThat(capturedReq.get()).isEqualTo(new ExportDiagramImageRequest("svg", 1.5));
    JsonObject svgJson = JsonParser.parseString(svgResp.body()).getAsJsonObject();
    assertThat(svgJson.get("format").getAsString()).isEqualTo("svg");
    assertThat(svgJson.get("svg").getAsString()).isEqualTo("<svg/>");

    HttpResponse<String> notFoundResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/missing/export")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(notFoundResp.statusCode()).isEqualTo(404);

    HttpResponse<String> tooLargeResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-too-large/export")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(tooLargeResp.statusCode()).isEqualTo(413);
    JsonObject tooLargeJson = JsonParser.parseString(tooLargeResp.body()).getAsJsonObject();
    assertThat(tooLargeJson.get("error").getAsString()).isEqualTo("Payload Too Large");
    assertThat(tooLargeJson.get("message").getAsString()).contains("10 MiB");

    HttpResponse<String> badScaleResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/export?scale=abc")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(badScaleResp.statusCode()).isEqualTo(400);

    HttpResponse<String> postExportResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/export"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(postExportResp.statusCode()).isEqualTo(405);
    assertThat(postExportResp.headers().firstValue("Allow")).hasValue("GET");

    // In read-only mode, write endpoints are unavailable
    HttpResponse<String> postDiagrams =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams"))
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(postDiagrams.statusCode()).isEqualTo(405);
    assertThat(postDiagrams.headers().firstValue("Allow")).hasValue("GET");

    HttpResponse<String> postLayout =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/layout"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(postLayout.statusCode()).isEqualTo(404);

    HttpResponse<String> patchElem =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1"))
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"x\":1}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(patchElem.statusCode()).isEqualTo(404);

    HttpResponse<String> postSubdiag =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/el-1/subdiagrams"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"diagramId\":\"diag-1\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(postSubdiag.statusCode()).isEqualTo(404);
  }

  @Test
  void shouldRunOnlyDaemonBridgeThreadsAndCleanUpWithoutLeaksOnStop() throws Exception {
    server = new LoopbackHttpServer(stubGateway(), 0);
    server.start();
    URI healthUri = uri("/health");

    HttpResponse<String> ok =
        httpClient.send(
            HttpRequest.newBuilder(healthUri).GET().build(), HttpResponse.BodyHandlers.ofString());
    assertThat(ok.statusCode()).isEqualTo(200);

    Set<Thread> activeBridgeThreads = findBridgeThreads();
    assertThat(activeBridgeThreads).isNotEmpty();
    assertThat(activeBridgeThreads).allMatch(Thread::isDaemon);

    server.close();
    waitForBridgeThreadsToTerminate();

    assertThat(findBridgeThreads()).isEmpty();
    assertThatThrownBy(
            () ->
                httpClient.send(
                    HttpRequest.newBuilder(healthUri).GET().build(),
                    HttpResponse.BodyHandlers.ofString()))
        .isInstanceOf(ConnectException.class);
  }

  @Test
  void shouldMapVpUnsupportedFeatureTo422WithCodeWhileKeepingRawUnsupportedOperationAt500()
      throws Exception {
    VpWriteGateway writeGateway =
        (VpWriteGateway)
            java.lang.reflect.Proxy.newProxyInstance(
                VpWriteGateway.class.getClassLoader(),
                new Class<?>[] {VpWriteGateway.class},
                (proxy, method, args) -> {
                  if ("createDiagram".equals(method.getName())) {
                    CreateDiagramRequest request = (CreateDiagramRequest) args[0];
                    if ("BusinessProcessDiagram".equals(request.getDiagramType())) {
                      throw new VpUnsupportedFeatureException(
                          "BusinessProcessDiagram is not supported.");
                    }
                    throw new UnsupportedOperationException("Unimplemented stub bug");
                  }
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
                });

    server = new LoopbackHttpServer(stubGateway(), writeGateway, 0);
    server.start();

    HttpResponse<String> gatedRes =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams"))
                .header("Content-Type", "application/json")
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"diagramType\":\"BusinessProcessDiagram\",\"name\":\"Order\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(gatedRes.statusCode()).isEqualTo(422);
    JsonObject gatedJson = JsonParser.parseString(gatedRes.body()).getAsJsonObject();
    assertThat(gatedJson.get("status").getAsInt()).isEqualTo(422);
    assertThat(gatedJson.get("error").getAsString()).isEqualTo("Unprocessable Entity");
    assertThat(gatedJson.get("code").getAsString()).isEqualTo("unprocessable_entity");
    assertThat(gatedJson.get("message").getAsString())
        .isEqualTo("BusinessProcessDiagram is not supported.");

    HttpResponse<String> bugRes =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams"))
                .header("Content-Type", "application/json")
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"diagramType\":\"ClassDiagram\",\"name\":\"Bug\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(bugRes.statusCode()).isEqualTo(500);
    JsonObject bugJson = JsonParser.parseString(bugRes.body()).getAsJsonObject();
    assertThat(bugJson.get("status").getAsInt()).isEqualTo(500);
    assertThat(bugJson.has("code")).isFalse();
    assertThat(bugJson.get("message").getAsString()).contains("UnsupportedOperationException");
  }

  @Test
  void shouldSerializeSharedSnakeCaseCapabilitiesAcrossHealthAndProject() throws Exception {
    CapabilitiesDto caps =
        new CapabilitiesDto(
            "community",
            List.of("ClassDiagram", "ActivityDiagram"),
            List.of("png", "svg"),
            "product_info");
    VpGateway gateway =
        new StubVpGateway() {
          @Override
          public HealthStatus getHealth() {
            return new HealthStatus("ok", true, "Sandbox", "sandbox.vpp", "0.5.0", "18.1", caps);
          }

          @Override
          public ProjectInfoDto getProjectInfo() {
            return new ProjectInfoDto(
                "Sandbox",
                true,
                "sandbox.vpp",
                false,
                2,
                java.util.Map.of("ClassDiagram", 2),
                10,
                "Visual Paradigm Community Edition",
                caps);
          }
        };

    server = new LoopbackHttpServer(gateway, 0);
    server.start();

    HttpResponse<String> healthRes =
        httpClient.send(
            HttpRequest.newBuilder(uri("/health")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(healthRes.statusCode()).isEqualTo(200);
    JsonObject healthJson = JsonParser.parseString(healthRes.body()).getAsJsonObject();
    assertThat(healthJson.get("projectFileName").getAsString()).isEqualTo("sandbox.vpp");

    HttpResponse<String> projectRes =
        httpClient.send(
            HttpRequest.newBuilder(uri("/project")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(projectRes.statusCode()).isEqualTo(200);
    JsonObject projectJson = JsonParser.parseString(projectRes.body()).getAsJsonObject();

    assertThat(healthJson.getAsJsonObject("capabilities"))
        .isEqualTo(projectJson.getAsJsonObject("capabilities"));
    assertThat(healthJson.getAsJsonObject("capabilities").get("edition_tier").getAsString())
        .isEqualTo("community");
  }

  private String sendRawHttp(String rawRequest) throws Exception {
    try (Socket socket = new Socket("127.0.0.1", server.getPort())) {
      socket.setSoTimeout(2_000);
      OutputStream out = socket.getOutputStream();
      out.write(rawRequest.getBytes(StandardCharsets.US_ASCII));
      out.flush();
      InputStream in = socket.getInputStream();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static Set<Thread> findBridgeThreads() {
    return Thread.getAllStackTraces().keySet().stream()
        .filter(Thread::isAlive)
        .filter(t -> t.getName().startsWith("vp-mcp-bridge-"))
        .collect(Collectors.toSet());
  }

  private static void waitForBridgeThreadsToTerminate() throws InterruptedException {
    long deadline = System.currentTimeMillis() + 2_000;
    while (System.currentTimeMillis() < deadline && !findBridgeThreads().isEmpty()) {
      Thread.sleep(20);
    }
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + server.getPort() + path);
  }

  private static VpGateway stubGateway() {
    return new StubVpGateway();
  }

  private static VpGateway stubGateway(Supplier<HealthStatus> healthSupplier) {
    return new StubVpGateway() {
      @Override
      public HealthStatus getHealth() {
        return healthSupplier.get();
      }
    };
  }

  private static class StubVpGateway implements VpGateway {

    @Override
    public HealthStatus getHealth() {
      return new HealthStatus("ok", false, "");
    }

    @Override
    public List<DiagramSummary> listDiagrams() {
      return List.of();
    }

    @Override
    public Optional<DiagramGraph> getDiagram(
        String diagramId, boolean includeBounds, boolean includeDocs) {
      return Optional.empty();
    }

    @Override
    public Optional<DiagramGraph> getActiveDiagram(boolean includeBounds, boolean includeDocs) {
      return Optional.empty();
    }

    @Override
    public Optional<ElementDetailsDto> getElement(
        String elementId,
        boolean includeChildren,
        boolean includeRelationships,
        boolean includeDiagrams,
        boolean includeTaggedValues,
        boolean includeScenarios) {
      return Optional.empty();
    }

    @Override
    public ElementSearchResultDto searchElements(
        String query, String modelType, String stereotype, int limit, int offset) {
      return new ElementSearchResultDto(List.of(), 0, offset, limit, false);
    }
  }
}
