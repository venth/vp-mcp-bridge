package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandDto;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RichUmlHttpTest {

  private final HttpClient httpClient = HttpClient.newHttpClient();
  private LoopbackHttpServer server;

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.stop();
    }
  }

  @Test
  void parsesRichElementCreateUpdateRelationshipAndCombinedFragmentPayloads() throws Exception {
    AtomicReference<CreateElementRequest> capturedCreate = new AtomicReference<>();
    AtomicReference<UpdateElementRequest> capturedUpdate = new AtomicReference<>();
    AtomicReference<CreateRelationshipRequest> capturedRel = new AtomicReference<>();
    AtomicReference<CreateCombinedFragmentRequest> capturedCf = new AtomicReference<>();

    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public ElementDetailsDto createElement(CreateElementRequest request) {
            capturedCreate.set(request);
            return new ElementDetailsDto(
                "el_1", request.getName(), request.getModelType(), "", List.of(), List.of(), "");
          }

          @Override
          public ElementDetailsDto updateElement(String elementId, UpdateElementRequest request) {
            capturedUpdate.set(request);
            return new ElementDetailsDto(
                elementId, "op", "Operation", "", List.of(), List.of(), "");
          }

          @Override
          public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
            capturedRel.set(request);
            return new CreatedRelationshipDto(
                "rel_1",
                request.getRelationshipType(),
                "charge",
                request.getFromId(),
                request.getToId(),
                List.of(),
                "",
                request.getDiagramId(),
                null,
                Optional.of(
                    new MessageDetailsDto(
                        Optional.of("synch"),
                        Optional.empty(),
                        Optional.ofNullable(request.getGuard()),
                        Optional.ofNullable(request.getOperationId()),
                        Optional.of("charge"))));
          }

          @Override
          public CreatedCombinedFragmentDto createCombinedFragment(
              CreateCombinedFragmentRequest request) {
            capturedCf.set(request);
            return new CreatedCombinedFragmentDto(
                request.getDiagramId(),
                "cf_1",
                "sh_cf_1",
                request.getName() != null ? request.getName() : "",
                request.getOperator(),
                List.of(new CombinedFragmentOperandDto("op_1", "Approved", Optional.of("ok"))),
                request.getCoveredLifelineIds());
          }
        };

    server = new LoopbackHttpServer(new StubReadGateway(), writeGateway, 0);
    server.start();

    // 1. POST /elements with attribute
    HttpResponse<String> createResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"modelType\":\"Attribute\",\"name\":\"total\",\"parentId\":\"cls_1\","
                            + "\"attribute\":{\"visibility\":\"private\",\"typeId\":\"cls_money\","
                            + "\"multiplicity\":\"1\",\"initialValue\":\"0\",\"isStatic\":true}}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(createResp.statusCode()).isEqualTo(201);
    assertThat(capturedCreate.get().getAttribute().getTypeId()).isEqualTo("cls_money");
    assertThat(capturedCreate.get().getAttribute().getIsStatic()).isTrue();

    // 2. PATCH /elements/{id} with empty parameters[] and baseClassifierId=""
    HttpResponse<String> updateResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/op_1"))
                .method(
                    "PATCH",
                    HttpRequest.BodyPublishers.ofString(
                        "{\"operation\":{\"visibility\":\"public\",\"parameters\":[]},"
                            + "\"baseClassifierId\":\"\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(updateResp.statusCode()).isEqualTo(200);
    assertThat(capturedUpdate.get().getOperation().hasParameters()).isTrue();
    assertThat(capturedUpdate.get().getOperation().getParameters()).isEmpty();
    assertThat(capturedUpdate.get().getBaseClassifierId()).isEmpty();

    // 3. POST /relationships with Message fields
    HttpResponse<String> relResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/relationships"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"relationshipType\":\"Message\",\"fromId\":\"ll_1\",\"toId\":\"ll_2\","
                            + "\"messageKind\":\"synch\",\"operationId\":\"op_1\",\"guard\":\"x > 0\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(relResp.statusCode()).isEqualTo(201);
    assertThat(capturedRel.get().getMessageKind()).isEqualTo("synch");
    assertThat(capturedRel.get().getOperationId()).isEqualTo("op_1");
    assertThat(capturedRel.get().getGuard()).isEqualTo("x > 0");
    JsonObject relJson = JsonParser.parseString(relResp.body()).getAsJsonObject();
    assertThat(relJson.getAsJsonObject("message").get("operationId").getAsString())
        .isEqualTo("op_1");

    // 4. POST /combined-fragments
    HttpResponse<String> cfResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/combined-fragments"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"diagramId\":\"diag_1\",\"name\":\"Check\",\"operator\":\"alt\","
                            + "\"operands\":[{\"name\":\"Approved\",\"guard\":\"ok\"}],"
                            + "\"coveredLifelineIds\":[\"ll_1\"],\"x\":10,\"y\":20,\"width\":300,\"height\":150}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(cfResp.statusCode()).isEqualTo(201);
    assertThat(capturedCf.get().getOperator()).isEqualTo("alt");
    assertThat(capturedCf.get().getOperands()).hasSize(1);
    assertThat(capturedCf.get().getCoveredLifelineIds()).containsExactly("ll_1");

    // 5. GET /combined-fragments -> 405
    HttpResponse<String> methodNotAllowed =
        httpClient.send(
            HttpRequest.newBuilder(uri("/combined-fragments")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(methodNotAllowed.statusCode()).isEqualTo(405);
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + server.getPort() + path);
  }

  private static final class StubReadGateway implements VpGateway {
    @Override
    public HealthStatus getHealth() {
      return new HealthStatus("ok", true, "test");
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
      return new ElementSearchResultDto(List.of(), 0, 0, 50, false);
    }
  }

  private abstract static class StubWriteGateway implements VpWriteGateway {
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
