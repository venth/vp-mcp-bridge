package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BatchErrorResponse;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationResultDto;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class BatchMutateHttpTest {

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void postBatchReturnsSuccessDryRunAndStructuredErrorEnvelopes() throws Exception {
    AtomicReference<BatchMutateRequest> captured = new AtomicReference<>();

    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public BatchMutateResultDto batchMutate(BatchMutateRequest request) {
            captured.set(request);
            if (request.isDryRun()) {
              return new BatchMutateResultDto(
                  true, true, request.getOperations().size(), 0, Map.of(), List.of());
            }
            String firstOp = request.getOperations().get(0).getOp();
            if ("trigger_409".equals(firstOp)) {
              throw new VpBatchExecutionException(
                  409,
                  "Conflict",
                  new BatchErrorResponse(
                      409,
                      "Ambiguous shape",
                      "conflict",
                      "Ambiguous shape",
                      2,
                      "create_relationship",
                      false,
                      true,
                      null));
            }
            if ("trigger_500_warnings".equals(firstOp)) {
              throw new VpBatchExecutionException(
                  500,
                  "Internal Server Error",
                  new BatchErrorResponse(
                      500,
                      "Boom",
                      "execution_error",
                      "Boom",
                      1,
                      "create_element",
                      false,
                      false,
                      List.of("Step 0 (layout_diagram): could not revert")));
            }
            return new BatchMutateResultDto(
                false,
                true,
                1,
                1,
                Map.of("d1", "diag-1"),
                List.of(
                    new BatchOperationResultDto(
                        0,
                        "create_diagram",
                        "d1",
                        "diag-1",
                        Map.of("id", "diag-1", "name", "Orders", "type", "ClassDiagram"))));
          }
        };

    try (LoopbackHttpServer server =
        new LoopbackHttpServer(new StubReadGateway(), writeGateway, 0)) {
      server.start();
      String base = "http://127.0.0.1:" + server.getPort();

      // 1. Success 200 OK
      HttpResponse<String> okRes =
          post(
              base + "/batch",
              "{\"operations\":[{\"op\":\"create_diagram\",\"alias\":\"d1\",\"params\":{\"diagram_type\":\"ClassDiagram\",\"name\":\"Orders\"}}]}");
      assertThat(okRes.statusCode()).isEqualTo(200);
      assertThat(captured.get().isDryRun()).isFalse();
      assertThat(captured.get().getOperations()).hasSize(1);
      JsonObject okJson = JsonParser.parseString(okRes.body()).getAsJsonObject();
      assertThat(okJson.get("dry_run").getAsBoolean()).isFalse();
      assertThat(okJson.get("validated").getAsBoolean()).isTrue();
      assertThat(okJson.get("operation_count").getAsInt()).isEqualTo(1);
      assertThat(okJson.get("executed_count").getAsInt()).isEqualTo(1);
      assertThat(okJson.getAsJsonObject("aliases").get("d1").getAsString()).isEqualTo("diag-1");
      JsonObject step0 = okJson.getAsJsonArray("results").get(0).getAsJsonObject();
      assertThat(step0.get("step_index").getAsInt()).isEqualTo(0);
      assertThat(step0.get("alias").getAsString()).isEqualTo("d1");
      assertThat(step0.get("id").getAsString()).isEqualTo("diag-1");

      // 2. dry_run: true -> 200 OK
      HttpResponse<String> dryRes =
          post(
              base + "/batch",
              "{\"dry_run\":true,\"operations\":[{\"op\":\"create_diagram\",\"params\":{\"diagram_type\":\"ClassDiagram\",\"name\":\"Orders\"}}]}");
      assertThat(dryRes.statusCode()).isEqualTo(200);
      JsonObject dryJson = JsonParser.parseString(dryRes.body()).getAsJsonObject();
      assertThat(dryJson.get("dry_run").getAsBoolean()).isTrue();
      assertThat(dryJson.get("validated").getAsBoolean()).isTrue();
      assertThat(dryJson.get("executed_count").getAsInt()).isEqualTo(0);

      // 3. Malformed envelope -> 400 with structured batch error
      HttpResponse<String> badRes = post(base + "/batch", "{\"dry_run\":false}");
      assertThat(badRes.statusCode()).isEqualTo(400);
      JsonObject badJson = JsonParser.parseString(badRes.body()).getAsJsonObject();
      assertThat(badJson.get("code").getAsString()).isEqualTo("invalid_batch");
      assertThat(badJson.get("rolled_back").getAsBoolean()).isFalse();

      // 4. Phase 2 409 conflict without warnings (rollback_warnings omitted)
      HttpResponse<String> conflictRes =
          post(base + "/batch", "{\"operations\":[{\"op\":\"trigger_409\",\"params\":{}}]}");
      assertThat(conflictRes.statusCode()).isEqualTo(409);
      JsonObject conflictJson = JsonParser.parseString(conflictRes.body()).getAsJsonObject();
      assertThat(conflictJson.get("failed_step_index").getAsInt()).isEqualTo(2);
      assertThat(conflictJson.get("op").getAsString()).isEqualTo("create_relationship");
      assertThat(conflictJson.get("rolled_back").getAsBoolean()).isTrue();
      assertThat(conflictJson.has("rollback_warnings")).isFalse();

      // 5. Phase 2 500 with rollback_warnings present
      HttpResponse<String> warnRes =
          post(
              base + "/batch",
              "{\"operations\":[{\"op\":\"trigger_500_warnings\",\"params\":{}}]}");
      assertThat(warnRes.statusCode()).isEqualTo(500);
      JsonObject warnJson = JsonParser.parseString(warnRes.body()).getAsJsonObject();
      assertThat(warnJson.get("rolled_back").getAsBoolean()).isFalse();
      assertThat(warnJson.getAsJsonArray("rollback_warnings")).hasSize(1);

      // 6. GET /batch -> 405 Method Not Allowed
      HttpResponse<String> getRes =
          http.send(
              HttpRequest.newBuilder(URI.create(base + "/batch")).GET().build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(getRes.statusCode()).isEqualTo(405);
      assertThat(getRes.headers().firstValue("Allow")).contains("POST");
    }
  }

  @Test
  void postBatchReturns404WhenWriteGatewayDisabled() throws Exception {
    try (LoopbackHttpServer server = new LoopbackHttpServer(new StubReadGateway(), 0)) {
      server.start();
      String base = "http://127.0.0.1:" + server.getPort();
      HttpResponse<String> res =
          post(base + "/batch", "{\"operations\":[{\"op\":\"create_diagram\",\"params\":{}}]}");
      assertThat(res.statusCode()).isEqualTo(404);
    }
  }

  private HttpResponse<String> post(String url, String body) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(url))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build(),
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
