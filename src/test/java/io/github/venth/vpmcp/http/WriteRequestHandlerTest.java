package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramDeletionDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpGatewayTimeoutException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WriteRequestHandlerTest {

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
  void shouldHandlePatchElementAndReturn200WithUpdatedDto() throws Exception {
    AtomicReference<String> capturedId = new AtomicReference<>();
    AtomicReference<UpdateElementRequest> capturedReq = new AtomicReference<>();

    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public ElementDetailsDto updateElement(String elementId, UpdateElementRequest request) {
            capturedId.set(elementId);
            capturedReq.set(request);
            return new ElementDetailsDto(
                elementId,
                "OrderService",
                "Class",
                "pkg-1",
                List.of(),
                List.of("service"),
                "Updated docs",
                Optional.empty(),
                false,
                Optional.empty(),
                Optional.empty(),
                false,
                Optional.empty(),
                false,
                Optional.empty(),
                false,
                Optional.of(List.of(new TaggedValueDto("tier", "gold", "String"))),
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
          }
        };

    startServer(writeGateway);

    String payload =
        "{\"name\":\"OrderService\",\"documentation\":\"Updated docs\","
            + "\"addStereotypes\":[\"service\"],\"removeStereotypes\":[\"old\"],"
            + "\"setTaggedValues\":{\"tier\":\"gold\"},\"removeTaggedValues\":[\"deprecated\"]}";

    HttpResponse<String> response =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/el-42"))
                .method("PATCH", HttpRequest.BodyPublishers.ofString(payload))
                .header("Content-Type", "application/json")
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(capturedId.get()).isEqualTo("el-42");
    assertThat(capturedReq.get().getName()).isEqualTo("OrderService");
    assertThat(capturedReq.get().getDocumentation()).isEqualTo("Updated docs");
    assertThat(capturedReq.get().getAddStereotypes()).containsExactly("service");
    assertThat(capturedReq.get().getRemoveStereotypes()).containsExactly("old");
    assertThat(capturedReq.get().getSetTaggedValues()).isEqualTo(Map.of("tier", "gold"));
    assertThat(capturedReq.get().getRemoveTaggedValues()).containsExactly("deprecated");

    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
    assertThat(json.get("id").getAsString()).isEqualTo("el-42");
    assertThat(json.get("name").getAsString()).isEqualTo("OrderService");
    assertThat(json.getAsJsonArray("taggedValues")).hasSize(1);
  }

  @Test
  void shouldHandlePostElementsAndReturn201() throws Exception {
    AtomicReference<CreateElementRequest> capturedReq = new AtomicReference<>();
    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public ElementDetailsDto createElement(CreateElementRequest request) {
            capturedReq.set(request);
            return new ElementDetailsDto(
                "el-new",
                request.getName(),
                request.getModelType(),
                request.getParentId(),
                List.of(),
                request.getStereotypes(),
                request.getDocumentation());
          }
        };

    startServer(writeGateway);

    String payload =
        "{\"modelType\":\"Class\",\"name\":\"Invoice\",\"parentId\":\"pkg-1\","
            + "\"documentation\":\"Billing entity\",\"stereotypes\":[\"entity\"]}";

    HttpResponse<String> response =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements"))
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(capturedReq.get().getModelType()).isEqualTo("Class");
    assertThat(capturedReq.get().getName()).isEqualTo("Invoice");
    assertThat(capturedReq.get().getParentId()).isEqualTo("pkg-1");
    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
    assertThat(json.get("id").getAsString()).isEqualTo("el-new");
  }

  @Test
  void shouldHandlePostDiagramNodeAndReturn201() throws Exception {
    AtomicReference<String> capturedDiagramId = new AtomicReference<>();
    AtomicReference<AddDiagramNodeRequest> capturedReq = new AtomicReference<>();
    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request) {
            capturedDiagramId.set(diagramId);
            capturedReq.set(request);
            return new NodeDto(
                "sh-9",
                request.getModelElementId(),
                "Invoice",
                "Class",
                "Class",
                "",
                List.of(),
                Optional.empty(),
                Optional.of(new BoundsDto(100, 120, 160, 80)));
          }
        };

    startServer(writeGateway);

    String payload =
        "{\"modelElementId\":\"el-123\",\"x\":100,\"y\":120,\"width\":160,\"height\":80}";
    HttpResponse<String> response =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/nodes"))
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(capturedDiagramId.get()).isEqualTo("diag-1");
    assertThat(capturedReq.get()).isEqualTo(new AddDiagramNodeRequest("el-123", 100, 120, 160, 80));
    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
    assertThat(json.get("id").getAsString()).isEqualTo("sh-9");
    assertThat(json.getAsJsonObject("bounds").get("width").getAsInt()).isEqualTo(160);
  }

  @Test
  void shouldHandlePostRelationshipsWithAndWithoutDiagramConnector() throws Exception {
    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
            String connId = request.getDiagramId() != null ? "conn-7" : null;
            return new CreatedRelationshipDto(
                "rel-1",
                request.getRelationshipType(),
                request.getName() != null ? request.getName() : "",
                request.getFromId(),
                request.getToId(),
                request.getStereotypes(),
                request.getDocumentation() != null ? request.getDocumentation() : "",
                request.getDiagramId(),
                connId);
          }
        };

    startServer(writeGateway);

    HttpResponse<String> modelOnly =
        httpClient.send(
            HttpRequest.newBuilder(uri("/relationships"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"relationshipType\":\"Dependency\",\"fromId\":\"el-1\",\"toId\":\"el-2\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(modelOnly.statusCode()).isEqualTo(201);
    JsonObject modelOnlyJson = JsonParser.parseString(modelOnly.body()).getAsJsonObject();
    assertThat(modelOnlyJson.get("id").getAsString()).isEqualTo("rel-1");
    assertThat(modelOnlyJson.has("diagramId")).isFalse();
    assertThat(modelOnlyJson.has("connectorId")).isFalse();

    HttpResponse<String> withConnector =
        httpClient.send(
            HttpRequest.newBuilder(uri("/relationships"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"relationshipType\":\"Dependency\",\"fromId\":\"el-1\",\"toId\":\"el-2\","
                            + "\"diagramId\":\"diag-1\",\"fromShapeId\":\"sh-1\",\"toShapeId\":\"sh-2\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(withConnector.statusCode()).isEqualTo(201);
    JsonObject withConnJson = JsonParser.parseString(withConnector.body()).getAsJsonObject();
    assertThat(withConnJson.get("diagramId").getAsString()).isEqualTo("diag-1");
    assertThat(withConnJson.get("connectorId").getAsString()).isEqualTo("conn-7");
  }

  @Test
  void shouldParseOptionalMessageYOnCreateRelationshipAndRejectNonInteger() throws Exception {
    java.util.concurrent.atomic.AtomicReference<CreateRelationshipRequest> captured =
        new java.util.concurrent.atomic.AtomicReference<>();
    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
            captured.set(request);
            return new CreatedRelationshipDto(
                "rel-msg-1",
                "Message",
                "call",
                request.getFromId(),
                request.getToId(),
                List.of(),
                "",
                request.getDiagramId(),
                "conn-msg-1");
          }
        };

    startServer(writeGateway);

    HttpResponse<String> okRes =
        httpClient.send(
            HttpRequest.newBuilder(uri("/relationships"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"relationshipType\":\"Message\",\"fromId\":\"ll-1\",\"toId\":\"ll-2\","
                            + "\"diagramId\":\"diag-seq\",\"messageY\":240}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(okRes.statusCode()).isEqualTo(201);
    assertThat(captured.get().getMessageY()).isEqualTo(240);

    HttpResponse<String> badRes =
        httpClient.send(
            HttpRequest.newBuilder(uri("/relationships"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"relationshipType\":\"Message\",\"fromId\":\"ll-1\",\"toId\":\"ll-2\","
                            + "\"diagramId\":\"diag-seq\",\"messageY\":\"not-an-int\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(badRes.statusCode()).isEqualTo(400);
    assertThat(badRes.body()).contains("messageY");
  }

  @Test
  void shouldHandleDeleteDiagramElementAndDeleteModelElement() throws Exception {
    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public DiagramElementRemovalDto removeDiagramElement(
              String diagramId, String diagramElementId) {
            return new DiagramElementRemovalDto(
                diagramId, diagramElementId, "Class", "el-1", true, true);
          }

          @Override
          public ElementDeletionDto deleteElement(String elementId, boolean confirm) {
            if (!confirm) {
              throw new VpValidationException(
                  "Deletion requires confirm=true. Impact: Order (Class) has 1 child element(s) and"
                      + " appears on 1 diagram(s) (1 view(s)).");
            }
            return new ElementDeletionDto(elementId, "Order", "Class", true, 1, 1, 1);
          }
        };

    startServer(writeGateway);

    HttpResponse<String> removeResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(removeResp.statusCode()).isEqualTo(200);
    JsonObject removeJson = JsonParser.parseString(removeResp.body()).getAsJsonObject();
    assertThat(removeJson.get("removed").getAsBoolean()).isTrue();
    assertThat(removeJson.get("modelPreserved").getAsBoolean()).isTrue();

    HttpResponse<String> unconfirmed =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/el-1")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(unconfirmed.statusCode()).isEqualTo(400);
    JsonObject unconfirmedJson = JsonParser.parseString(unconfirmed.body()).getAsJsonObject();
    assertThat(unconfirmedJson.get("message").getAsString())
        .contains("Deletion requires confirm=true");

    HttpResponse<String> confirmed =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/el-1?confirm=true")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(confirmed.statusCode()).isEqualTo(200);
    JsonObject delJson = JsonParser.parseString(confirmed.body()).getAsJsonObject();
    assertThat(delJson.get("deleted").getAsBoolean()).isTrue();
    assertThat(delJson.get("removedChildCount").getAsInt()).isEqualTo(1);
    assertThat(delJson.get("affectedDiagramCount").getAsInt()).isEqualTo(1);
    assertThat(delJson.get("removedDiagramViewCount").getAsInt()).isEqualTo(1);
    assertThat(delJson.has("removedDiagramCount")).isFalse();
  }

  @Test
  void shouldHandleDeleteDiagramConfirmGuardNotFoundMethodNotAllowedAndSuccess() throws Exception {
    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public DiagramDeletionDto deleteDiagram(String diagramId, boolean confirm) {
            if ("missing-diag".equals(diagramId)) {
              throw new VpNotFoundException("Diagram not found: " + diagramId);
            }
            if (!confirm) {
              throw new VpValidationException(
                  "Deletion requires confirm=true. Impact: diagram 'Orders' (ClassDiagram) has 3"
                      + " shape(s) and 2 connector(s).");
            }
            return new DiagramDeletionDto(diagramId, "Orders", "ClassDiagram", true, 3, 2);
          }
        };

    startServer(writeGateway);

    // Missing confirm -> 400
    HttpResponse<String> unconfirmed =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(unconfirmed.statusCode()).isEqualTo(400);
    assertThat(
            JsonParser.parseString(unconfirmed.body())
                .getAsJsonObject()
                .get("message")
                .getAsString())
        .contains("Deletion requires confirm=true");

    // Explicit confirm=false -> 400
    HttpResponse<String> confirmFalse =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1?confirm=false")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(confirmFalse.statusCode()).isEqualTo(400);

    // Unknown diagram -> 404
    HttpResponse<String> notFound =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/missing-diag?confirm=true")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(notFound.statusCode()).isEqualTo(404);

    // Invalid diagram ID -> 400
    HttpResponse<String> invalidId =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/bad$id?confirm=true")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(invalidId.statusCode()).isEqualTo(400);

    // Confirmed delete -> 200 with exact camelCase payload
    HttpResponse<String> confirmed =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1?confirm=true")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(confirmed.statusCode()).isEqualTo(200);
    JsonObject json = JsonParser.parseString(confirmed.body()).getAsJsonObject();
    assertThat(json.get("id").getAsString()).isEqualTo("diag-1");
    assertThat(json.get("name").getAsString()).isEqualTo("Orders");
    assertThat(json.get("diagramType").getAsString()).isEqualTo("ClassDiagram");
    assertThat(json.get("deleted").getAsBoolean()).isTrue();
    assertThat(json.get("removedShapeCount").getAsInt()).isEqualTo(3);
    assertThat(json.get("removedConnectorCount").getAsInt()).isEqualTo(2);

    // Unsupported method on /diagrams/{id} -> 405 with Allow: GET, DELETE
    HttpResponse<String> methodNotAllowed =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1"))
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(methodNotAllowed.statusCode()).isEqualTo(405);
    assertThat(methodNotAllowed.headers().firstValue("Allow")).hasValue("GET, DELETE");

    // Read-only server rejects DELETE /diagrams/{id} with 405 Allow: GET
    server.stop();
    server = new LoopbackHttpServer(stubReadGateway(), null, 0);
    server.start();
    HttpResponse<String> readOnlyDelete =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1?confirm=true")).DELETE().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(readOnlyDelete.statusCode()).isEqualTo(405);
    assertThat(readOnlyDelete.headers().firstValue("Allow")).hasValue("GET");
  }

  @Test
  void shouldMapExceptionsInvalidJsonBodySizeOriginAndMethodNotAllowed() throws Exception {
    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public ElementDetailsDto createElement(CreateElementRequest request) {
            if ("notfound".equals(request.getName())) {
              throw new VpNotFoundException("Parent not found");
            }
            if ("conflict".equals(request.getName())) {
              throw new VpConflictException("Incompatible parent");
            }
            if ("timeout".equals(request.getName())) {
              throw new VpGatewayTimeoutException("EDT blocked");
            }
            throw new VpValidationException("Invalid modelType");
          }
        };

    startServer(writeGateway);

    // Malformed JSON & non-object JSON & wrong field type -> 400
    for (String badBody : List.of("", "{bad", "[]", "{\"modelType\":123}")) {
      HttpResponse<String> badResp =
          httpClient.send(
              HttpRequest.newBuilder(uri("/elements"))
                  .POST(HttpRequest.BodyPublishers.ofString(badBody))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(badResp.statusCode()).as("Body: %s", badBody).isEqualTo(400);
    }

    // 404, 409, 503 mapping
    assertThat(
            httpClient
                .send(
                    HttpRequest.newBuilder(uri("/elements"))
                        .POST(
                            HttpRequest.BodyPublishers.ofString(
                                "{\"modelType\":\"Class\",\"name\":\"notfound\"}"))
                        .build(),
                    HttpResponse.BodyHandlers.ofString())
                .statusCode())
        .isEqualTo(404);
    assertThat(
            httpClient
                .send(
                    HttpRequest.newBuilder(uri("/elements"))
                        .POST(
                            HttpRequest.BodyPublishers.ofString(
                                "{\"modelType\":\"Class\",\"name\":\"conflict\"}"))
                        .build(),
                    HttpResponse.BodyHandlers.ofString())
                .statusCode())
        .isEqualTo(409);
    assertThat(
            httpClient
                .send(
                    HttpRequest.newBuilder(uri("/elements"))
                        .POST(
                            HttpRequest.BodyPublishers.ofString(
                                "{\"modelType\":\"Class\",\"name\":\"timeout\"}"))
                        .build(),
                    HttpResponse.BodyHandlers.ofString())
                .statusCode())
        .isEqualTo(503);

    // 403 Origin check
    HttpResponse<String> originResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements"))
                .header("Origin", "http://evil.example")
                .POST(HttpRequest.BodyPublishers.ofString("{\"modelType\":\"Class\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(originResp.statusCode()).isEqualTo(403);

    // 413 Oversized body
    byte[] oversized = new byte[LoopbackHttpServer.MAX_BODY_BYTES + 1];
    HttpResponse<String> largeResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(oversized))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(largeResp.statusCode()).isEqualTo(413);

    // 405 Method Not Allowed with Allow headers
    HttpResponse<String> getElements =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(getElements.statusCode()).isEqualTo(405);
    assertThat(getElements.headers().firstValue("Allow")).hasValue("POST");

    HttpResponse<String> getRelationships =
        httpClient.send(
            HttpRequest.newBuilder(uri("/relationships")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(getRelationships.statusCode()).isEqualTo(405);
    assertThat(getRelationships.headers().firstValue("Allow")).hasValue("POST");

    HttpResponse<String> postElementById =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/el-1"))
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(postElementById.statusCode()).isEqualTo(405);
    assertThat(postElementById.headers().firstValue("Allow")).hasValue("GET, PATCH, DELETE");
  }

  @Test
  void shouldHandleCreateDiagramLinkSubdiagramUpdateDiagramElementAndLayoutEndpoints()
      throws Exception {
    AtomicReference<CreateDiagramRequest> capturedCreateDiag = new AtomicReference<>();
    AtomicReference<LinkSubdiagramRequest> capturedLinkSub = new AtomicReference<>();
    AtomicReference<UpdateDiagramElementRequest> capturedUpdateElem = new AtomicReference<>();
    AtomicReference<LayoutDiagramRequest> capturedLayout = new AtomicReference<>();

    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public DiagramSummary createDiagram(CreateDiagramRequest request) {
            capturedCreateDiag.set(request);
            return new DiagramSummary("diag-new", request.getName(), "ClassDiagram");
          }

          @Override
          public SubdiagramLinkDto linkSubdiagram(String elementId, LinkSubdiagramRequest request) {
            capturedLinkSub.set(request);
            return new SubdiagramLinkDto(
                elementId, request.getDiagramId(), "Sub", "InteractionDiagram", false);
          }

          @Override
          public NodeDto updateDiagramElement(
              String diagramId, String diagramElementId, UpdateDiagramElementRequest request) {
            capturedUpdateElem.set(request);
            return new NodeDto(
                diagramElementId,
                "el-1",
                "Order",
                "Class",
                "Class",
                request.isDetachToRoot() ? "" : String.valueOf(request.getParentDiagramElementId()),
                List.of(),
                Optional.empty(),
                Optional.of(new BoundsDto(10, 20, 140, 60)));
          }

          @Override
          public DiagramLayoutResultDto layoutDiagram(
              String diagramId, LayoutDiagramRequest request) {
            capturedLayout.set(request);
            return new DiagramLayoutResultDto(
                diagramId, request.getLayoutType(), request.getOrientation(), 4);
          }
        };

    startServer(writeGateway);

    // 1. POST /diagrams -> 201 Created, PUT /diagrams -> 405 Allow: GET, POST
    HttpResponse<String> createDiagResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"diagramType\":\"ClassDiagram\",\"name\":\"Domain\",\"documentation\":\"Core\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(createDiagResp.statusCode()).isEqualTo(201);
    assertThat(capturedCreateDiag.get())
        .isEqualTo(new CreateDiagramRequest("ClassDiagram", "Domain", "Core"));

    HttpResponse<String> putDiagResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams"))
                .PUT(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(putDiagResp.statusCode()).isEqualTo(405);
    assertThat(putDiagResp.headers().firstValue("Allow")).hasValue("GET, POST");

    // 2. POST /elements/{id}/subdiagrams -> 200 OK
    HttpResponse<String> linkResp =
        httpClient.send(
            HttpRequest.newBuilder(uri("/elements/el-1/subdiagrams"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"diagramId\":\"diag-sub\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(linkResp.statusCode()).isEqualTo(200);
    assertThat(capturedLinkSub.get()).isEqualTo(new LinkSubdiagramRequest("diag-sub"));
    assertThat(
            JsonParser.parseString(linkResp.body())
                .getAsJsonObject()
                .get("alreadyLinked")
                .getAsBoolean())
        .isFalse();

    // 3. PATCH /diagrams/{diagramId}/elements/{shapeId} (attach, detach null, detach "",
    // bounds-only, invalid)
    HttpResponse<String> patchAttach =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1"))
                .method(
                    "PATCH",
                    HttpRequest.BodyPublishers.ofString(
                        "{\"x\":10,\"y\":20,\"parentDiagramElementId\":\"sh-pkg\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(patchAttach.statusCode()).isEqualTo(200);
    assertThat(capturedUpdateElem.get().isParentChangeRequested()).isTrue();
    assertThat(capturedUpdateElem.get().isDetachToRoot()).isFalse();
    assertThat(capturedUpdateElem.get().getParentDiagramElementId()).isEqualTo("sh-pkg");

    HttpResponse<String> patchDetachNull =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1"))
                .method(
                    "PATCH",
                    HttpRequest.BodyPublishers.ofString("{\"parentDiagramElementId\":null}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(patchDetachNull.statusCode()).isEqualTo(200);
    assertThat(capturedUpdateElem.get().isParentChangeRequested()).isTrue();
    assertThat(capturedUpdateElem.get().isDetachToRoot()).isTrue();

    HttpResponse<String> patchDetachEmpty =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1"))
                .method(
                    "PATCH",
                    HttpRequest.BodyPublishers.ofString("{\"parentDiagramElementId\":\"\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(patchDetachEmpty.statusCode()).isEqualTo(200);
    assertThat(capturedUpdateElem.get().isParentChangeRequested()).isTrue();
    assertThat(capturedUpdateElem.get().isDetachToRoot()).isTrue();

    HttpResponse<String> patchBoundsOnly =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1"))
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"width\":200}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(patchBoundsOnly.statusCode()).isEqualTo(200);
    assertThat(capturedUpdateElem.get().isParentChangeRequested()).isFalse();

    HttpResponse<String> patchBadParentType =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1"))
                .method(
                    "PATCH",
                    HttpRequest.BodyPublishers.ofString("{\"parentDiagramElementId\":123}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(patchBadParentType.statusCode()).isEqualTo(400);

    HttpResponse<String> postDiagramElem =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/elements/sh-1"))
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(postDiagramElem.statusCode()).isEqualTo(405);
    assertThat(postDiagramElem.headers().firstValue("Allow")).hasValue("PATCH, DELETE");

    // 4. POST /diagrams/{id}/layout (empty body defaults to auto, explicit body passes options)
    HttpResponse<String> layoutEmpty =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/layout"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(layoutEmpty.statusCode()).isEqualTo(200);
    assertThat(capturedLayout.get()).isEqualTo(new LayoutDiagramRequest(null, null));

    HttpResponse<String> layoutExplicit =
        httpClient.send(
            HttpRequest.newBuilder(uri("/diagrams/diag-1/layout"))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "{\"layoutType\":\"hierarchical\",\"orientation\":\"left_to_right\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(layoutExplicit.statusCode()).isEqualTo(200);
    assertThat(capturedLayout.get())
        .isEqualTo(new LayoutDiagramRequest("hierarchical", "left_to_right"));
    assertThat(
            JsonParser.parseString(layoutExplicit.body())
                .getAsJsonObject()
                .get("elementCount")
                .getAsInt())
        .isEqualTo(4);
  }

  private void startServer(VpWriteGateway writeGateway) throws Exception {
    server = new LoopbackHttpServer(stubReadGateway(), writeGateway, 0);
    server.start();
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + server.getPort() + path);
  }

  private static VpGateway stubReadGateway() {
    return new VpGateway() {
      @Override
      public HealthStatus getHealth() {
        return new HealthStatus("ok", true, "TestProject");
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
    };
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
