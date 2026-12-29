package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotElementDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotMetadataDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotScopeDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotWireDto;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpGatewayTimeoutException;
import io.github.venth.vpmcp.ports.VpSnapshotGateway;
import io.github.venth.vpmcp.ports.VpSnapshotLimitExceededException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class SnapshotHttpTest {

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void snapshotEndpointsHonorDefaultsFlagsNotFoundInvalidIdAndMethodChecks() throws Exception {
    AtomicReference<String> lastCall = new AtomicReference<>();
    SnapshotWireDto projectWire =
        new SnapshotWireDto(
            SnapshotScopeDto.project(),
            new SnapshotMetadataDto("DemoProject", "18.1", "0.5.0"),
            List.of(SnapshotElementDto.builder("e1", "Class").name("Order").build()),
            List.of(),
            List.of(
                new SnapshotDiagramDto(
                    "d1", "ClassDiagram", "Core", null, null, List.of(), List.of())));
    SnapshotWireDto diagramWire =
        new SnapshotWireDto(
            SnapshotScopeDto.diagram("d1"),
            new SnapshotMetadataDto("DemoProject", "18.1", "0.5.0"),
            List.of(SnapshotElementDto.builder("e1", "Class").name("Order").build()),
            List.of(),
            List.of(
                new SnapshotDiagramDto(
                    "d1", "ClassDiagram", "Core", null, null, List.of(), List.of())));

    VpSnapshotGateway snapshotGateway =
        new VpSnapshotGateway() {
          @Override
          public SnapshotWireDto exportProjectSnapshot(
              boolean includeDocs, boolean includeTaggedValues) {
            lastCall.set("project:" + includeDocs + ":" + includeTaggedValues);
            return projectWire;
          }

          @Override
          public Optional<SnapshotWireDto> exportDiagramSnapshot(
              String diagramId, boolean includeDocs, boolean includeTaggedValues) {
            lastCall.set(diagramId + ":" + includeDocs + ":" + includeTaggedValues);
            return "d1".equals(diagramId) ? Optional.of(diagramWire) : Optional.empty();
          }
        };

    try (LoopbackHttpServer server =
        new LoopbackHttpServer(new StubReadGateway(), null, snapshotGateway, 0)) {
      server.start();
      int port = server.getPort();

      HttpResponse<String> projDefault =
          http.send(
              HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/snapshot"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(projDefault.statusCode()).isEqualTo(200);
      assertThat(lastCall.get()).isEqualTo("project:true:true");
      JsonObject projJson = JsonParser.parseString(projDefault.body()).getAsJsonObject();
      assertThat(projJson.get("wireVersion").getAsInt()).isEqualTo(1);
      assertThat(projJson.getAsJsonObject("scope").get("kind").getAsString()).isEqualTo("project");
      assertThat(projJson.getAsJsonObject("artifacts").size()).isZero();

      HttpResponse<String> projFalse =
          http.send(
              HttpRequest.newBuilder(
                      URI.create(
                          "http://127.0.0.1:"
                              + port
                              + "/snapshot?includeDocs=false&includeTaggedValues=false"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(projFalse.statusCode()).isEqualTo(200);
      assertThat(lastCall.get()).isEqualTo("project:false:false");

      HttpResponse<String> diagOk =
          http.send(
              HttpRequest.newBuilder(
                      URI.create(
                          "http://127.0.0.1:" + port + "/diagrams/d1/snapshot?includeDocs=false"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(diagOk.statusCode()).isEqualTo(200);
      assertThat(lastCall.get()).isEqualTo("d1:false:true");
      JsonObject diagJson = JsonParser.parseString(diagOk.body()).getAsJsonObject();
      assertThat(diagJson.getAsJsonObject("scope").get("rootDiagramId").getAsString())
          .isEqualTo("d1");

      HttpResponse<String> diagMissing =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/missing/snapshot"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(diagMissing.statusCode()).isEqualTo(404);

      HttpResponse<String> badId =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/%20/snapshot"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(badId.statusCode()).isEqualTo(400);

      HttpResponse<String> postProj =
          http.send(
              HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/snapshot"))
                  .POST(HttpRequest.BodyPublishers.noBody())
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(postProj.statusCode()).isEqualTo(405);
      assertThat(postProj.headers().firstValue("Allow")).contains("GET");

      HttpResponse<String> postDiag =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/d1/snapshot"))
                  .POST(HttpRequest.BodyPublishers.noBody())
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(postDiag.statusCode()).isEqualTo(405);
      assertThat(postDiag.headers().firstValue("Allow")).contains("GET");
    }
  }

  @Test
  void snapshotLimitExceededMapsTo422AndEdtTimeoutMapsTo503() throws Exception {
    VpSnapshotGateway limitGateway =
        new VpSnapshotGateway() {
          @Override
          public SnapshotWireDto exportProjectSnapshot(
              boolean includeDocs, boolean includeTaggedValues) {
            throw new VpSnapshotLimitExceededException(
                "Snapshot element count exceeds safety limit of 10000");
          }

          @Override
          public Optional<SnapshotWireDto> exportDiagramSnapshot(
              String diagramId, boolean includeDocs, boolean includeTaggedValues) {
            throw new VpGatewayTimeoutException("EDT busy");
          }
        };

    try (LoopbackHttpServer server =
        new LoopbackHttpServer(new StubReadGateway(), null, limitGateway, 0)) {
      server.start();
      int port = server.getPort();

      HttpResponse<String> limitRes =
          http.send(
              HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/snapshot"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(limitRes.statusCode()).isEqualTo(422);
      assertThat(limitRes.body()).contains("exceeds safety limit of 10000");

      HttpResponse<String> timeoutRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/d1/snapshot"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(timeoutRes.statusCode()).isEqualTo(503);
    }
  }

  private static final class StubReadGateway implements VpGateway {
    @Override
    public HealthStatus getHealth() {
      return new HealthStatus("ok", true, "Demo");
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
