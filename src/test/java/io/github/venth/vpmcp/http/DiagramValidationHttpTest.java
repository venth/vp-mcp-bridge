package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.ports.VpGateway;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DiagramValidationHttpTest {

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void validateEndpointReturnsCamelCaseResultSupportsMinSeverityAndRejectsInvalidInputs()
      throws Exception {
    DiagramGraph seqDiagram =
        new DiagramGraph(
            "diag-seq-1",
            "Checkout Sequence",
            "InteractionDiagram",
            "",
            List.of(
                new NodeDto(
                    "ll-1",
                    "m-ll-1",
                    "client",
                    "InteractionLifeLine",
                    "InteractionLifeLine",
                    "",
                    List.of(),
                    Optional.empty(),
                    Optional.empty()),
                new NodeDto(
                    "ll-2",
                    "m-ll-2",
                    "service",
                    "InteractionLifeLine",
                    "InteractionLifeLine",
                    "",
                    List.of(),
                    Optional.empty(),
                    Optional.empty()),
                new NodeDto(
                    "ll-idle",
                    "m-ll-3",
                    "idle",
                    "InteractionLifeLine",
                    "InteractionLifeLine",
                    "",
                    List.of(),
                    Optional.empty(),
                    Optional.empty())),
            List.of(
                // INFO: UML-SEQ-002 (blank message with no bound operation)
                new EdgeDto(
                    "msg-info",
                    "m-msg-1",
                    "",
                    "Message",
                    "Message",
                    "ll-1",
                    "ll-2",
                    Optional.empty(),
                    Optional.of(
                        new MessageDetailsDto(
                            Optional.of("call"),
                            Optional.of("1"),
                            Optional.empty(),
                            Optional.empty(),
                            Optional.empty()))),
                // ERROR: GEN-003 (dangling target)
                new EdgeDto(
                    "msg-err",
                    "m-msg-2",
                    "pay",
                    "Message",
                    "Message",
                    "ll-1",
                    "ghost-shape",
                    Optional.empty())));

    VpGateway gateway =
        new StubReadGateway() {
          @Override
          public Optional<DiagramGraph> getDiagram(
              String diagramId, boolean includeBounds, boolean includeDocs) {
            if ("diag-seq-1".equals(diagramId)) {
              return Optional.of(seqDiagram);
            }
            return Optional.empty();
          }
        };

    try (LoopbackHttpServer server = new LoopbackHttpServer(gateway, 0)) {
      server.start();
      int port = server.getPort();

      // 1. Default minSeverity (info) -> returns all 3 violations (1 error, 1 warning, 1 info)
      HttpResponse<String> allRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/diag-seq-1/validate"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(allRes.statusCode()).isEqualTo(200);
      JsonObject allJson = JsonParser.parseString(allRes.body()).getAsJsonObject();
      assertThat(allJson.get("diagramId").getAsString()).isEqualTo("diag-seq-1");
      assertThat(allJson.get("diagramName").getAsString()).isEqualTo("Checkout Sequence");
      assertThat(allJson.get("diagramType").getAsString()).isEqualTo("InteractionDiagram");
      assertThat(allJson.get("valid").getAsBoolean()).isFalse();

      JsonObject summary = allJson.getAsJsonObject("summary");
      assertThat(summary.get("totalCount").getAsInt()).isEqualTo(3);
      assertThat(summary.get("errorCount").getAsInt()).isEqualTo(1);
      assertThat(summary.get("warningCount").getAsInt()).isEqualTo(1);
      assertThat(summary.get("infoCount").getAsInt()).isEqualTo(1);
      assertThat(summary.get("filteredCount").getAsInt()).isEqualTo(3);
      assertThat(summary.get("rulesEvaluated").getAsInt()).isEqualTo(5);

      JsonArray violations = allJson.getAsJsonArray("violations");
      assertThat(violations).hasSize(3);
      assertThat(violations.get(0).getAsJsonObject().get("severity").getAsString())
          .isEqualTo("error");
      assertThat(violations.get(1).getAsJsonObject().get("severity").getAsString())
          .isEqualTo("warning");
      assertThat(violations.get(2).getAsJsonObject().get("severity").getAsString())
          .isEqualTo("info");

      // 2. minSeverity=error -> filters violations to 1 while keeping full summary counts
      HttpResponse<String> errOnlyRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create(
                          "http://127.0.0.1:"
                              + port
                              + "/diagrams/diag-seq-1/validate?minSeverity=error"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(errOnlyRes.statusCode()).isEqualTo(200);
      JsonObject errJson = JsonParser.parseString(errOnlyRes.body()).getAsJsonObject();
      assertThat(errJson.get("valid").getAsBoolean()).isFalse();
      assertThat(errJson.getAsJsonObject("summary").get("totalCount").getAsInt()).isEqualTo(3);
      assertThat(errJson.getAsJsonObject("summary").get("filteredCount").getAsInt()).isEqualTo(1);
      assertThat(errJson.getAsJsonArray("violations")).hasSize(1);

      // 3. Unknown minSeverity -> 400 Bad Request
      HttpResponse<String> badSevRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create(
                          "http://127.0.0.1:"
                              + port
                              + "/diagrams/diag-seq-1/validate?minSeverity=critical"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(badSevRes.statusCode()).isEqualTo(400);

      // 4. Unknown diagram -> 404 Not Found
      HttpResponse<String> notFoundRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/unknown-id/validate"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(notFoundRes.statusCode()).isEqualTo(404);

      // 5. Invalid diagram ID -> 400 Bad Request
      HttpResponse<String> badIdRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/%20/validate"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(badIdRes.statusCode()).isEqualTo(400);

      // 6. POST instead of GET -> 405 Method Not Allowed
      HttpResponse<String> postRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/diag-seq-1/validate"))
                  .POST(HttpRequest.BodyPublishers.noBody())
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(postRes.statusCode()).isEqualTo(405);
    }
  }

  private abstract static class StubReadGateway implements VpGateway {
    @Override
    public HealthStatus getHealth() {
      return new HealthStatus("ok", true, "Stub");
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
      return new ElementSearchResultDto(List.of(), 0, limit, offset, false);
    }
  }
}
