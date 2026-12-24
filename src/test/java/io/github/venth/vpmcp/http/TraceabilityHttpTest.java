package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ElementTraceabilityDto;
import io.github.venth.vpmcp.domain.ElementTraceabilityLinkDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.TraceabilityGraphDto;
import io.github.venth.vpmcp.domain.TraceabilityLinkDto;
import io.github.venth.vpmcp.domain.TraceabilityNodeDto;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class TraceabilityHttpTest {

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void traceabilityReadCreateDeleteAndElementSummaryEndpointsReturnSnakeCaseJson()
      throws Exception {
    AtomicReference<String> capturedDirection = new AtomicReference<>();
    AtomicReference<List<String>> capturedKinds = new AtomicReference<>();
    AtomicReference<CreateTraceabilityLinkRequest> capturedCreate = new AtomicReference<>();
    AtomicReference<DeleteTraceabilityLinkRequest> capturedDelete = new AtomicReference<>();

    VpGateway readGateway =
        new StubReadGateway() {
          @Override
          public Optional<TraceabilityGraphDto> getTraceability(
              String elementId,
              String direction,
              int maxDepth,
              List<String> linkKinds,
              int maxNodes) {
            if ("missing".equals(elementId)) {
              return Optional.empty();
            }
            capturedDirection.set(direction);
            capturedKinds.set(linkKinds);
            return Optional.of(
                new TraceabilityGraphDto(
                    elementId,
                    direction != null ? direction : "both",
                    maxDepth,
                    false,
                    List.of(
                        new TraceabilityNodeDto(elementId, "Place Order", "UseCase", "Domain", 0),
                        new TraceabilityNodeDto("task-1", "Validate", "BPTask", "Process", 1)),
                    List.of(
                        new TraceabilityLinkDto(
                            "transit", elementId, "task-1", null, null, null))));
          }

          @Override
          public Optional<ElementDetailsDto> getElement(
              String elementId,
              boolean includeChildren,
              boolean includeRelationships,
              boolean includeDiagrams,
              boolean includeTaggedValues,
              boolean includeScenarios) {
            Optional<ElementTraceabilityDto> trace =
                "linked-1".equals(elementId)
                    ? Optional.of(
                        new ElementTraceabilityDto(
                            List.of(),
                            List.of(
                                new ElementTraceabilityLinkDto(
                                    "trace", "cls-1", "OrderService", "Class", "dep-1"))))
                    : Optional.empty();
            return Optional.of(
                new ElementDetailsDto(
                    elementId,
                    "Elem",
                    "UseCase",
                    "",
                    List.of(),
                    List.of(),
                    "",
                    Optional.empty(),
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    false,
                    Optional.empty(),
                    false,
                    Optional.empty(),
                    false,
                    Optional.empty(),
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    trace));
          }
        };

    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public CreateTraceabilityLinkResultDto createTraceabilityLink(
              CreateTraceabilityLinkRequest request) {
            capturedCreate.set(request);
            boolean exists = "existing".equals(request.getName());
            return new CreateTraceabilityLinkResultDto(
                !exists,
                exists,
                request.getKind(),
                request.getSourceId(),
                request.getTargetId(),
                "trace".equals(request.getKind()) ? "dep-1" : null);
          }

          @Override
          public DeleteTraceabilityLinkResultDto deleteTraceabilityLink(
              DeleteTraceabilityLinkRequest request) {
            capturedDelete.set(request);
            return new DeleteTraceabilityLinkResultDto(
                true,
                request.getKind(),
                request.getSourceId(),
                request.getTargetId(),
                request.getRelationshipId());
          }
        };

    try (LoopbackHttpServer server = new LoopbackHttpServer(readGateway, writeGateway, 0)) {
      server.start();
      String base = "http://127.0.0.1:" + server.getPort();

      HttpResponse<String> graphRes =
          get(
              base
                  + "/elements/uc-1/traceability?direction=downstream&maxDepth=2&linkKinds=transit,trace&maxNodes=150");
      assertThat(graphRes.statusCode()).isEqualTo(200);
      assertThat(capturedDirection.get()).isEqualTo("downstream");
      assertThat(capturedKinds.get()).containsExactly("transit", "trace");
      JsonObject graphJson = JsonParser.parseString(graphRes.body()).getAsJsonObject();
      assertThat(graphJson.get("root_element_id").getAsString()).isEqualTo("uc-1");
      assertThat(graphJson.get("direction").getAsString()).isEqualTo("downstream");
      assertThat(graphJson.get("max_depth").getAsInt()).isEqualTo(2);
      assertThat(graphJson.get("truncated").getAsBoolean()).isFalse();
      assertThat(graphJson.getAsJsonArray("nodes")).hasSize(2);
      assertThat(graphJson.getAsJsonArray("links")).hasSize(1);
      JsonObject linkJson = graphJson.getAsJsonArray("links").get(0).getAsJsonObject();
      assertThat(linkJson.has("relationship_id")).isFalse();
      assertThat(linkJson.has("name")).isFalse();
      assertThat(linkJson.has("stereotype")).isFalse();

      // 404 when missing element, 400 when out-of-range maxDepth
      assertThat(get(base + "/elements/missing/traceability").statusCode()).isEqualTo(404);
      assertThat(get(base + "/elements/uc-1/traceability?maxDepth=6").statusCode()).isEqualTo(400);
      assertThat(get(base + "/elements/uc-1/traceability?maxNodes=1001").statusCode())
          .isEqualTo(400);

      // vp_get_element omits traceability when unlinked, populates when linked
      JsonObject unlinkedJson =
          JsonParser.parseString(get(base + "/elements/unlinked-1").body()).getAsJsonObject();
      assertThat(unlinkedJson.has("traceability")).isFalse();
      JsonObject linkedJson =
          JsonParser.parseString(get(base + "/elements/linked-1").body()).getAsJsonObject();
      assertThat(linkedJson.has("traceability")).isTrue();
      assertThat(
              linkedJson
                  .getAsJsonObject("traceability")
                  .getAsJsonArray("downstream")
                  .get(0)
                  .getAsJsonObject()
                  .get("relationship_id")
                  .getAsString())
          .isEqualTo("dep-1");

      // POST /traceability-links -> 201 created, 200 already_exists
      HttpResponse<String> createRes =
          post(
              base + "/traceability-links",
              "{\"source_id\":\"uc-1\",\"target_id\":\"cls-1\",\"kind\":\"trace\",\"name\":\"maps\"}");
      assertThat(createRes.statusCode()).isEqualTo(201);
      assertThat(capturedCreate.get().getSourceId()).isEqualTo("uc-1");
      JsonObject createJson = JsonParser.parseString(createRes.body()).getAsJsonObject();
      assertThat(createJson.get("created").getAsBoolean()).isTrue();
      assertThat(createJson.get("already_exists").getAsBoolean()).isFalse();
      assertThat(createJson.get("relationship_id").getAsString()).isEqualTo("dep-1");

      HttpResponse<String> idempotentRes =
          post(
              base + "/traceability-links",
              "{\"source_id\":\"uc-1\",\"target_id\":\"cls-1\",\"kind\":\"trace\",\"name\":\"existing\"}");
      assertThat(idempotentRes.statusCode()).isEqualTo(200);
      assertThat(
              JsonParser.parseString(idempotentRes.body())
                  .getAsJsonObject()
                  .get("already_exists")
                  .getAsBoolean())
          .isTrue();

      // DELETE /traceability-links
      HttpResponse<String> deleteRes =
          delete(
              base
                  + "/traceability-links?sourceId=uc-1&targetId=cls-1&kind=trace&relationshipId=dep-1");
      assertThat(deleteRes.statusCode()).isEqualTo(200);
      assertThat(capturedDelete.get().getRelationshipId()).isEqualTo("dep-1");
      JsonObject delJson = JsonParser.parseString(deleteRes.body()).getAsJsonObject();
      assertThat(delJson.get("deleted").getAsBoolean()).isTrue();
      assertThat(delJson.get("relationship_id").getAsString()).isEqualTo("dep-1");
    }
  }

  @Test
  void writeTraceabilityEndpointsReturn404WhenWriteGatewayDisabled() throws Exception {
    try (LoopbackHttpServer server = new LoopbackHttpServer(new StubReadGateway(), 0)) {
      server.start();
      String base = "http://127.0.0.1:" + server.getPort();
      assertThat(
              post(
                      base + "/traceability-links",
                      "{\"source_id\":\"a\",\"target_id\":\"b\",\"kind\":\"transit\"}")
                  .statusCode())
          .isEqualTo(404);
      assertThat(
              delete(base + "/traceability-links?sourceId=a&targetId=b&kind=transit").statusCode())
          .isEqualTo(404);
    }
  }

  private HttpResponse<String> get(String url) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(url)).GET().build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String url, String body) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(url))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> delete(String url) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(url)).DELETE().build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static class StubReadGateway implements VpGateway {
    @Override
    public HealthStatus getHealth() {
      return new HealthStatus("ok", true, "Test");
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

  private static class StubWriteGateway implements VpWriteGateway {
    @Override
    public ElementDetailsDto updateElement(String elementId, UpdateElementRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public ElementDetailsDto createElement(CreateElementRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public DiagramElementRemovalDto removeDiagramElement(
        String diagramId, String diagramElementId) {
      throw new UnsupportedOperationException();
    }

    @Override
    public ElementDeletionDto deleteElement(String elementId, boolean confirm) {
      throw new UnsupportedOperationException();
    }
  }
}
