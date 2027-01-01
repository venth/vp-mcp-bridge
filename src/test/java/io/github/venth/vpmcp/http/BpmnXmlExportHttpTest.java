package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.BpmnXmlExportDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpGateway;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class BpmnXmlExportHttpTest {

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void bpmnXmlEndpointHandles200DefaultAndTruePlus400404405And422() throws Exception {
    AtomicBoolean lastIncludeExt = new AtomicBoolean(true);
    String sampleXml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><definitions id=\"d1\"/>";

    VpGateway gateway =
        new StubReadGateway() {
          @Override
          public Optional<BpmnXmlExportDto> exportBpmnXml(
              String diagramId, boolean includeVpExtensions) {
            lastIncludeExt.set(includeVpExtensions);
            if ("diag-bpmn".equals(diagramId)) {
              return Optional.of(BpmnXmlExportDto.of(diagramId, includeVpExtensions, sampleXml));
            }
            if ("diag-class".equals(diagramId)) {
              throw new VpUnsupportedFeatureException(
                  "Diagram 'diag-class' has diagramType 'ClassDiagram'; BPMN XML export applies"
                      + " only to BusinessProcessDiagram");
            }
            return Optional.empty();
          }
        };

    try (LoopbackHttpServer server = new LoopbackHttpServer(gateway, 0)) {
      server.start();
      int port = server.getPort();

      // 1. Default includeVpExtensions=false -> 200 OK
      HttpResponse<String> defaultRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/diag-bpmn/bpmn-xml"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(defaultRes.statusCode()).isEqualTo(200);
      assertThat(lastIncludeExt.get()).isFalse();
      JsonObject defaultJson = JsonParser.parseString(defaultRes.body()).getAsJsonObject();
      assertThat(defaultJson.get("diagramId").getAsString()).isEqualTo("diag-bpmn");
      assertThat(defaultJson.get("format").getAsString()).isEqualTo("bpmn_xml");
      assertThat(defaultJson.get("mimeType").getAsString()).isEqualTo("application/xml");
      assertThat(defaultJson.get("includeVpExtensions").getAsBoolean()).isFalse();
      assertThat(defaultJson.get("xml").getAsString()).isEqualTo(sampleXml);

      // 2. Explicit includeVpExtensions=true -> 200 OK
      HttpResponse<String> extRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create(
                          "http://127.0.0.1:"
                              + port
                              + "/diagrams/diag-bpmn/bpmn-xml?includeVpExtensions=true"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(extRes.statusCode()).isEqualTo(200);
      assertThat(lastIncludeExt.get()).isTrue();
      assertThat(
              JsonParser.parseString(extRes.body())
                  .getAsJsonObject()
                  .get("includeVpExtensions")
                  .getAsBoolean())
          .isTrue();

      // 3. Invalid includeVpExtensions value -> 400 Bad Request mentioning true/false
      HttpResponse<String> badParamRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create(
                          "http://127.0.0.1:"
                              + port
                              + "/diagrams/diag-bpmn/bpmn-xml?includeVpExtensions=yes"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(badParamRes.statusCode()).isEqualTo(400);
      assertThat(badParamRes.body()).contains("true").contains("false");

      // 4. Invalid diagram ID -> 400 Bad Request
      HttpResponse<String> badIdRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/%20/bpmn-xml"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(badIdRes.statusCode()).isEqualTo(400);

      // 5. Missing diagram -> 404 Not Found with listing hint
      HttpResponse<String> notFoundRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/missing-id/bpmn-xml"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(notFoundRes.statusCode()).isEqualTo(404);
      assertThat(notFoundRes.body()).contains("vp_list_diagrams");

      // 6. Non-BPMN diagram -> 422 Unprocessable Entity
      HttpResponse<String> unsupportedRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/diag-class/bpmn-xml"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(unsupportedRes.statusCode()).isEqualTo(422);
      assertThat(unsupportedRes.body()).contains("ClassDiagram").contains("BusinessProcessDiagram");

      // 7. POST -> 405 Method Not Allowed
      HttpResponse<String> postRes =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/diag-bpmn/bpmn-xml"))
                  .POST(HttpRequest.BodyPublishers.noBody())
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(postRes.statusCode()).isEqualTo(405);
    }
  }

  @Test
  void bpmnXmlJsonSerializationDisablesHtmlEscapingToPreventWireBloat() throws Exception {
    String tagChunk =
        "<task id=\"t\" name=\"A &amp; B\"><incoming>f1</incoming><outgoing>f2</outgoing></task>";
    StringBuilder xmlBuilder =
        new StringBuilder(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?><definitions xmlns=\"http://www.omg.org/spec/BPMN/20100524/MODEL\">");
    // Build a ~9.5 MiB raw XML payload to confirm it stays well below the 16 MiB Go client cap.
    while (xmlBuilder.length() < 9_500_000) {
      xmlBuilder.append(tagChunk);
    }
    xmlBuilder.append("</definitions>");
    String largeXml = xmlBuilder.toString();

    VpGateway gateway =
        new StubReadGateway() {
          @Override
          public Optional<BpmnXmlExportDto> exportBpmnXml(
              String diagramId, boolean includeVpExtensions) {
            return Optional.of(BpmnXmlExportDto.of(diagramId, includeVpExtensions, largeXml));
          }
        };

    try (LoopbackHttpServer server = new LoopbackHttpServer(gateway, 0)) {
      server.start();
      int port = server.getPort();

      HttpResponse<byte[]> res =
          http.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/diagrams/diag-large/bpmn-xml"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofByteArray());
      assertThat(res.statusCode()).isEqualTo(200);

      byte[] wireBytes = res.body();
      String wireBody = new String(wireBytes, StandardCharsets.UTF_8);
      assertThat(wireBody)
          .doesNotContain("\\u003c")
          .doesNotContain("\\u003e")
          .doesNotContain("\\u003d")
          .doesNotContain("\\u0026");
      assertThat(wireBytes.length).isLessThan(12 * 1024 * 1024);

      JsonObject parsed = JsonParser.parseString(wireBody).getAsJsonObject();
      assertThat(parsed.get("xml").getAsString()).isEqualTo(largeXml);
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
