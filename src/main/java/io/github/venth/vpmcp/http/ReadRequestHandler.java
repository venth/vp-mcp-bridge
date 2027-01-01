package io.github.venth.vpmcp.http;

import io.github.venth.vpmcp.domain.BpmnXmlExportDto;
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
import io.github.venth.vpmcp.domain.snapshot.SnapshotWireDto;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpSnapshotGateway;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

final class ReadRequestHandler {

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
  private final VpSnapshotGateway snapshotGateway;

  ReadRequestHandler(VpGateway gateway) {
    this(gateway, null);
  }

  ReadRequestHandler(VpGateway gateway, VpSnapshotGateway snapshotGateway) {
    this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    this.snapshotGateway = snapshotGateway;
  }

  ReadResponse handleReadRoute(String method, String rawPath, String rawQuery) {
    if (snapshotGateway != null && "/snapshot".equals(rawPath)) {
      return "GET".equals(method)
          ? handleGetProjectSnapshot(rawQuery)
          : methodNotAllowed("/snapshot");
    }
    if ("/health".equals(rawPath)) {
      return "GET".equals(method) ? handleHealth() : methodNotAllowed("/health");
    }
    if ("/project".equals(rawPath)) {
      return "GET".equals(method) ? handleProjectInfo() : methodNotAllowed("/project");
    }
    if ("/packages".equals(rawPath)) {
      return "GET".equals(method) ? handleListPackages(rawQuery) : methodNotAllowed("/packages");
    }
    if ("/model-tree".equals(rawPath)) {
      return "GET".equals(method) ? handleGetModelTree(rawQuery) : methodNotAllowed("/model-tree");
    }
    if ("/orphans".equals(rawPath)) {
      return "GET".equals(method) ? handleFindOrphans(rawQuery) : methodNotAllowed("/orphans");
    }
    if ("/diagrams/active".equals(rawPath)) {
      return "GET".equals(method)
          ? handleGetActiveDiagram(rawQuery)
          : methodNotAllowed("/diagrams/active");
    }
    if ("/elements/search".equals(rawPath)) {
      return "GET".equals(method)
          ? handleSearchElements(rawQuery)
          : methodNotAllowed("/elements/search");
    }
    if (rawPath.startsWith("/diagrams/")) {
      String rawSegment = rawPath.substring("/diagrams/".length());
      String[] parts = rawSegment.split("/", -1);
      if (parts.length == 2 && "export".equals(parts[1])) {
        return "GET".equals(method)
            ? handleExportDiagram(parts[0], rawQuery)
            : methodNotAllowed("/diagrams/{id}/export");
      }
      if (parts.length == 2 && "bpmn-xml".equals(parts[1])) {
        return "GET".equals(method)
            ? handleExportBpmnXml(parts[0], rawQuery)
            : methodNotAllowed("/diagrams/{id}/bpmn-xml");
      }
      if (parts.length == 2 && "validate".equals(parts[1])) {
        return "GET".equals(method)
            ? handleValidateDiagram(parts[0], rawQuery)
            : methodNotAllowed("/diagrams/{id}/validate");
      }
      if (snapshotGateway != null && parts.length == 2 && "snapshot".equals(parts[1])) {
        return "GET".equals(method)
            ? handleGetDiagramSnapshot(parts[0], rawQuery)
            : methodNotAllowed("/diagrams/{id}/snapshot");
      }
    }
    if (rawPath.startsWith("/elements/")) {
      String rawSegment = rawPath.substring("/elements/".length());
      String[] parts = rawSegment.split("/", -1);
      if (parts.length == 2 && "traceability".equals(parts[1])) {
        return "GET".equals(method)
            ? handleGetTraceability(parts[0], rawQuery)
            : methodNotAllowed("/elements/{id}/traceability");
      }
    }
    return null;
  }

  private static ReadResponse methodNotAllowed(String endpointLabel) {
    return new ReadResponse(
        405,
        "Method Not Allowed",
        new ErrorResponse(405, "Method Not Allowed", "Only GET is supported for " + endpointLabel),
        Collections.singletonMap("Allow", "GET"));
  }

  ReadResponse handleGetProjectSnapshot(String rawQuery) {
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    boolean includeDocs = parseBooleanParam(queryParams, "includeDocs", true);
    boolean includeTaggedValues = parseBooleanParam(queryParams, "includeTaggedValues", true);
    SnapshotWireDto snapshot =
        snapshotGateway.exportProjectSnapshot(includeDocs, includeTaggedValues);
    return ReadResponse.ok(snapshot);
  }

  ReadResponse handleGetDiagramSnapshot(String rawDiagramId, String rawQuery) {
    String diagramId = requireValidId(rawDiagramId, "Invalid diagram identifier");
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    boolean includeDocs = parseBooleanParam(queryParams, "includeDocs", true);
    boolean includeTaggedValues = parseBooleanParam(queryParams, "includeTaggedValues", true);
    Optional<SnapshotWireDto> snapshot =
        snapshotGateway.exportDiagramSnapshot(diagramId, includeDocs, includeTaggedValues);
    if (snapshot.isEmpty()) {
      throw new VpNotFoundException("Diagram not found: " + diagramId);
    }
    return ReadResponse.ok(snapshot.get());
  }

  ReadResponse handleHealth() {
    HealthStatus health = gateway.getHealth();
    return ReadResponse.ok(health);
  }

  ReadResponse handleProjectInfo() {
    ProjectInfoDto projectInfo = gateway.getProjectInfo();
    return ReadResponse.ok(projectInfo);
  }

  ReadResponse handleListPackages(String rawQuery) {
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    String rootElementId = queryParams.get("rootElementId");
    int maxDepth =
        parseIntParam(queryParams, "maxDepth", DEFAULT_PACKAGE_MAX_DEPTH, 1, MAX_PACKAGE_MAX_DEPTH);
    PackageListDto packages = gateway.listPackages(rootElementId, maxDepth);
    return ReadResponse.ok(packages);
  }

  ReadResponse handleGetModelTree(String rawQuery) {
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    String rootElementId = queryParams.get("rootElementId");
    int maxDepth =
        parseIntParam(queryParams, "maxDepth", DEFAULT_TREE_MAX_DEPTH, 1, MAX_TREE_MAX_DEPTH);
    List<String> types = parseCsvParam(queryParams, "types");
    boolean offDiagramOnly = parseBooleanParam(queryParams, "offDiagramOnly", false);
    int maxNodes =
        parseIntParam(queryParams, "maxNodes", DEFAULT_TREE_MAX_NODES, 1, MAX_TREE_MAX_NODES);
    ModelTreeDto tree =
        gateway.getModelTree(rootElementId, maxDepth, types, offDiagramOnly, maxNodes);
    return ReadResponse.ok(tree);
  }

  ReadResponse handleFindOrphans(String rawQuery) {
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    String rootElementId = queryParams.get("rootElementId");
    List<String> types = parseCsvParam(queryParams, "types");
    boolean includeDuplicates = parseBooleanParam(queryParams, "includeDuplicates", true);
    String duplicateScope = queryParams.get("duplicateScope");
    OrphanAuditResultDto audit =
        gateway.findOrphanElements(rootElementId, types, includeDuplicates, duplicateScope);
    return ReadResponse.ok(audit);
  }

  ReadResponse handleListDiagrams() {
    List<DiagramSummary> diagrams = gateway.listDiagrams();
    return ReadResponse.ok(diagrams);
  }

  ReadResponse handleGetActiveDiagram(String rawQuery) {
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    boolean includeBounds = parseBooleanParam(queryParams, "includeBounds", false);
    boolean includeDocs = parseBooleanParam(queryParams, "includeDocs", false);

    Optional<DiagramGraph> diagram = gateway.getActiveDiagram(includeBounds, includeDocs);
    if (diagram.isEmpty()) {
      throw new VpNotFoundException("No active diagram is open");
    }
    return ReadResponse.ok(diagram.get());
  }

  ReadResponse handleGetDiagram(String rawDiagramId, String rawQuery) {
    String diagramId = requireValidId(rawDiagramId, "Invalid diagram identifier");
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    boolean includeBounds = parseBooleanParam(queryParams, "includeBounds", false);
    boolean includeDocs = parseBooleanParam(queryParams, "includeDocs", false);

    Optional<DiagramGraph> diagram = gateway.getDiagram(diagramId, includeBounds, includeDocs);
    if (diagram.isEmpty()) {
      throw new VpNotFoundException("Diagram not found: " + diagramId);
    }
    return ReadResponse.ok(diagram.get());
  }

  ReadResponse handleExportDiagram(String rawDiagramId, String rawQuery) {
    String diagramId = requireValidId(rawDiagramId, "Invalid diagram identifier");
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    String format = queryParams.get("format");
    Double scale = parseOptionalDoubleParam(queryParams, "scale");
    Optional<DiagramImageExportDto> exported =
        gateway.exportDiagramImage(diagramId, new ExportDiagramImageRequest(format, scale));
    if (exported.isEmpty()) {
      throw new VpNotFoundException("Diagram not found: " + diagramId);
    }
    return ReadResponse.ok(exported.get());
  }

  ReadResponse handleExportBpmnXml(String rawDiagramId, String rawQuery) {
    String diagramId = requireValidId(rawDiagramId, "Invalid diagram identifier");
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    boolean includeVpExtensions = parseBooleanParam(queryParams, "includeVpExtensions", false);
    Optional<BpmnXmlExportDto> exported = gateway.exportBpmnXml(diagramId, includeVpExtensions);
    if (exported.isEmpty()) {
      throw new VpNotFoundException(
          "Diagram not found: "
              + diagramId
              + ". List available diagrams via GET /diagrams or vp_list_diagrams.");
    }
    return ReadResponse.ok(exported.get());
  }

  ReadResponse handleValidateDiagram(String rawDiagramId, String rawQuery) {
    String diagramId = requireValidId(rawDiagramId, "Invalid diagram identifier");
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    String rawMinSeverity = queryParams.get("minSeverity");
    ValidationSeverity minSeverity =
        ValidationSeverity.tryParse(rawMinSeverity)
            .orElseThrow(
                () ->
                    new VpValidationException(
                        "Invalid minSeverity '"
                            + rawMinSeverity
                            + "'; expected one of: info, warning, error"));
    Optional<DiagramGraph> diagram = gateway.getDiagram(diagramId, false, false);
    if (diagram.isEmpty()) {
      throw new VpNotFoundException("Diagram not found: " + diagramId);
    }
    DiagramValidationResultDto validationResult =
        DiagramLinter.validate(diagram.get(), minSeverity);
    return ReadResponse.ok(validationResult);
  }

  ReadResponse handleSearchElements(String rawQuery) {
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    String query = queryParams.get("q");
    String modelType = queryParams.get("modelType");
    String stereotype = queryParams.get("stereotype");
    int limit = parseIntParam(queryParams, "limit", DEFAULT_SEARCH_LIMIT, 1, MAX_SEARCH_LIMIT);
    int offset = parseIntParam(queryParams, "offset", 0, 0, Integer.MAX_VALUE);

    ElementSearchResultDto searchResult =
        gateway.searchElements(query, modelType, stereotype, limit, offset);
    return ReadResponse.ok(searchResult);
  }

  ReadResponse handleGetElement(String rawElementId, String rawQuery) {
    String elementId = requireValidId(rawElementId, "Invalid element identifier");
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    boolean includeChildren = parseBooleanParam(queryParams, "includeChildren", false);
    boolean includeRelationships = parseBooleanParam(queryParams, "includeRelationships", false);
    boolean includeDiagrams = parseBooleanParam(queryParams, "includeDiagrams", false);
    boolean includeTaggedValues = parseBooleanParam(queryParams, "includeTaggedValues", false);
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
      throw new VpNotFoundException("Element not found: " + elementId);
    }
    return ReadResponse.ok(element.get());
  }

  ReadResponse handleGetTraceability(String rawElementId, String rawQuery) {
    String elementId = requireValidId(rawElementId, "Invalid element identifier");
    Map<String, String> queryParams = parseQueryParams(rawQuery);
    String direction = queryParams.get("direction");
    int maxDepth =
        parseIntParam(
            queryParams, "maxDepth", DEFAULT_TRACEABILITY_MAX_DEPTH, 1, MAX_TRACEABILITY_MAX_DEPTH);
    List<String> linkKinds = parseCsvParam(queryParams, "linkKinds");
    int maxNodes =
        parseIntParam(
            queryParams, "maxNodes", DEFAULT_TRACEABILITY_MAX_NODES, 1, MAX_TRACEABILITY_MAX_NODES);
    Optional<TraceabilityGraphDto> graph =
        gateway.getTraceability(elementId, direction, maxDepth, linkKinds, maxNodes);
    if (graph.isEmpty()) {
      throw new VpNotFoundException("Element not found: " + elementId);
    }
    return ReadResponse.ok(graph.get());
  }

  private static String requireValidId(String rawSegment, String invalidMessage) {
    String decoded = decodePercentComponent(rawSegment);
    if (!IdValidator.isValid(decoded)) {
      throw new VpValidationException(invalidMessage);
    }
    return decoded;
  }

  static Map<String, String> parseQueryParams(String rawQuery) {
    if (rawQuery == null || rawQuery.isEmpty()) {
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

  static List<String> parseCsvParam(Map<String, String> queryParams, String paramName) {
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

  static boolean parseBooleanParam(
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
    throw new VpValidationException(
        "Invalid boolean value for query parameter '"
            + paramName
            + "'; expected 'true' or 'false'");
  }

  static int parseIntParam(
      Map<String, String> queryParams, String paramName, int defaultValue, int min, int max) {
    String rawValue = queryParams.get(paramName);
    if (rawValue == null || rawValue.isEmpty()) {
      return defaultValue;
    }
    int parsed;
    try {
      parsed = Integer.parseInt(rawValue);
    } catch (NumberFormatException e) {
      throw new VpValidationException(
          "Invalid integer value for query parameter '" + paramName + "'");
    }
    if (parsed < min || parsed > max) {
      throw new VpValidationException(
          "Query parameter '" + paramName + "' must be between " + min + " and " + max);
    }
    return parsed;
  }

  static Double parseOptionalDoubleParam(Map<String, String> queryParams, String paramName) {
    String rawValue = queryParams.get(paramName);
    if (rawValue == null || rawValue.isEmpty()) {
      return null;
    }
    double parsed;
    try {
      parsed = Double.parseDouble(rawValue);
    } catch (NumberFormatException e) {
      throw new VpValidationException(
          "Invalid decimal value for query parameter '" + paramName + "'");
    }
    if (!Double.isFinite(parsed)) {
      throw new VpValidationException(
          "Invalid decimal value for query parameter '" + paramName + "'");
    }
    return parsed;
  }

  private static String decodeQueryComponent(String input) {
    return decodePercentComponent(input.replace('+', ' '));
  }

  static String decodePercentComponent(String input) {
    if (input.indexOf('%') < 0) {
      return input;
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream(input.length());
    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (c == '%') {
        if (i + 2 >= input.length()) {
          throw new VpValidationException("Incomplete percent-encoding in URI");
        }
        int hi = Character.digit(input.charAt(i + 1), 16);
        int lo = Character.digit(input.charAt(i + 2), 16);
        if (hi < 0 || lo < 0) {
          throw new VpValidationException("Invalid percent-encoding in URI");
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

  static final class ReadResponse {

    final int status;
    final String reasonPhrase;
    final Object payload;
    final Map<String, String> extraHeaders;

    ReadResponse(int status, String reasonPhrase, Object payload) {
      this(status, reasonPhrase, payload, Collections.emptyMap());
    }

    ReadResponse(
        int status, String reasonPhrase, Object payload, Map<String, String> extraHeaders) {
      this.status = status;
      this.reasonPhrase = reasonPhrase;
      this.payload = payload;
      this.extraHeaders = extraHeaders;
    }

    static ReadResponse ok(Object payload) {
      return new ReadResponse(200, "OK", payload);
    }
  }
}
