package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.connector.IMessageUIModel;
import com.vp.plugin.diagram.shape.IInteractionActorUIModel;
import com.vp.plugin.diagram.shape.IInteractionLifeLineUIModel;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.awt.Point;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VpWriteSequenceGeometryTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void addDiagramNodeDefaultsLifelineAndActorHeightAndSpacingWhileRespectingExplicitBounds() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "Checkout");
    FakeElement actor = env.addElement("act_1", "Customer", "InteractionActor");
    FakeElement svc = env.addElement("ll_1", "OrderService", "InteractionLifeLine");
    FakeElement db = env.addElement("ll_2", "Database", "InteractionLifeLine");

    NodeDto actorNode =
        env.gateway.addDiagramNode(
            "diag_seq", new AddDiagramNodeRequest(actor.id, null, null, null, null));
    assertThat(actorNode.getBounds()).isPresent();
    assertThat(actorNode.getBounds().get().getX()).isEqualTo(40);
    assertThat(actorNode.getBounds().get().getY()).isEqualTo(40);
    assertThat(actorNode.getBounds().get().getWidth()).isEqualTo(100);
    assertThat(actorNode.getBounds().get().getHeight()).isEqualTo(300);

    // Next lifeline auto-places with 100 px horizontal gap: 40 + 100 + 100 = 240.
    NodeDto svcNode =
        env.gateway.addDiagramNode(
            "diag_seq", new AddDiagramNodeRequest(svc.id, null, null, null, null));
    assertThat(svcNode.getBounds()).isPresent();
    assertThat(svcNode.getBounds().get().getX()).isEqualTo(240);
    assertThat(svcNode.getBounds().get().getY()).isEqualTo(40);
    assertThat(svcNode.getBounds().get().getHeight()).isEqualTo(300);

    // Explicit bounds are respected verbatim.
    NodeDto dbNode =
        env.gateway.addDiagramNode("diag_seq", new AddDiagramNodeRequest(db.id, 520, 60, 160, 180));
    assertThat(dbNode.getBounds()).isPresent();
    assertThat(dbNode.getBounds().get().getX()).isEqualTo(520);
    assertThat(dbNode.getBounds().get().getY()).isEqualTo(60);
    assertThat(dbNode.getBounds().get().getWidth()).isEqualTo(160);
    assertThat(dbNode.getBounds().get().getHeight()).isEqualTo(180);

    assertThat(seq.shapes).hasSize(3);
  }

  @Test
  void addDiagramNodeOnInteractionDiagramPreservesPartialExplicitBoundsSubsets() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "PartialBounds");
    FakeElement ll1 = env.addElement("ll_1", "OnlyX", "InteractionLifeLine");
    FakeElement ll2 = env.addElement("ll_2", "OnlyHeight", "InteractionLifeLine");

    // Only x specified -> y defaults to 40, height still defaults to 300.
    NodeDto onlyX =
        env.gateway.addDiagramNode(
            "diag_seq", new AddDiagramNodeRequest(ll1.id, 180, null, null, null));
    assertThat(onlyX.getBounds()).isPresent();
    assertThat(onlyX.getBounds().get().getX()).isEqualTo(180);
    assertThat(onlyX.getBounds().get().getY()).isEqualTo(40);
    assertThat(onlyX.getBounds().get().getWidth()).isEqualTo(100);
    assertThat(onlyX.getBounds().get().getHeight()).isEqualTo(300);

    // Only height specified -> x still uses 100 px spacing (180 + 100 + 100 = 380).
    NodeDto onlyHeight =
        env.gateway.addDiagramNode(
            "diag_seq", new AddDiagramNodeRequest(ll2.id, null, null, null, 180));
    assertThat(onlyHeight.getBounds()).isPresent();
    assertThat(onlyHeight.getBounds().get().getX()).isEqualTo(380);
    assertThat(onlyHeight.getBounds().get().getY()).isEqualTo(40);
    assertThat(onlyHeight.getBounds().get().getWidth()).isEqualTo(100);
    assertThat(onlyHeight.getBounds().get().getHeight()).isEqualTo(180);
  }

  @Test
  void autoStacksRegularAndSelfMessagesWithFourPointLoopAndExtendsAllLifelines() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "Flow");
    FakeElement client = env.addElement("ll_client", "Client", "InteractionLifeLine");
    FakeElement api = env.addElement("ll_api", "Api", "InteractionLifeLine");
    FakeElement audit = env.addElement("ll_audit", "Audit", "InteractionLifeLine");

    FakeShape clientShape = seq.addShape("sh_client", client, 40, 40, 100, 200);
    FakeShape apiShape = seq.addShape("sh_api", api, 240, 40, 120, 200);
    FakeShape auditShape = seq.addShape("sh_audit", audit, 460, 40, 100, 200);

    // Msg 1 (regular): first message starts at max(40 + 80, 120) = 120.
    // clientCenterX = 40 + 50 = 90, apiCenterX = 240 + 60 = 300.
    CreatedRelationshipDto msg1 =
        env.gateway.createRelationship(
            new CreateRelationshipRequest(
                "Message", client.id, api.id, "request", null, List.of(), seq.id, null, null));
    assertThat(msg1.getConnectorId()).isNotBlank();
    assertThat(env.capturedConnectorPoints).hasSize(1);
    assertThat(env.capturedConnectorPoints.get(0))
        .containsExactly(new Point(90, 120), new Point(300, 120));

    // Msg 2 (self-message on Api): starts at 120 + 50 = 170; 4-point loop down to 200.
    CreatedRelationshipDto msg2 =
        env.gateway.createRelationship(
            new CreateRelationshipRequest(
                "Message", api.id, api.id, "validate", null, List.of(), seq.id, null, null));
    assertThat(msg2.getConnectorId()).isNotBlank();
    assertThat(env.capturedConnectorPoints).hasSize(2);
    assertThat(env.capturedConnectorPoints.get(1))
        .containsExactly(
            new Point(300, 170), new Point(355, 170), new Point(355, 200), new Point(300, 200));
    // Lifelines had bottom 40 + 200 = 240; bottomMessageY=200 -> requiredBottom=260 -> height=220.
    assertThat(clientShape.height).isEqualTo(220);
    assertThat(apiShape.height).isEqualTo(220);
    assertThat(auditShape.height).isEqualTo(220);
    assertThat(clientShape.x).isEqualTo(40);
    assertThat(clientShape.y).isEqualTo(40);
    assertThat(clientShape.width).isEqualTo(100);

    // Msg 3 (regular after self-message): steps +50 below loop bottom (200 + 50 = 250).
    CreatedRelationshipDto msg3 =
        env.gateway.createRelationship(
            new CreateRelationshipRequest(
                "Message", api.id, client.id, "response", null, List.of(), seq.id, null, null));
    assertThat(msg3.getConnectorId()).isNotBlank();
    assertThat(env.capturedConnectorPoints).hasSize(3);
    assertThat(env.capturedConnectorPoints.get(2))
        .containsExactly(new Point(300, 250), new Point(90, 250));
    // requiredBottom = 250 + 60 = 310 -> height = 310 - 40 = 270 for all lifelines.
    assertThat(clientShape.height).isEqualTo(270);
    assertThat(apiShape.height).isEqualTo(270);
    assertThat(auditShape.height).isEqualTo(270);

    // Msg 4 (explicit messageY = 420): uses exact Y and extends all lifelines to 420 + 60 - 40 =
    // 440.
    CreatedRelationshipDto msg4 =
        env.gateway.createRelationship(
            new CreateRelationshipRequest(
                "Message",
                client.id,
                audit.id,
                "logEvent",
                null,
                List.of(),
                seq.id,
                null,
                null,
                "asynch",
                null,
                null,
                null,
                null,
                null,
                420));
    assertThat(msg4.getConnectorId()).isNotBlank();
    assertThat(env.capturedConnectorPoints).hasSize(4);
    assertThat(env.capturedConnectorPoints.get(3))
        .containsExactly(new Point(90, 420), new Point(510, 420));
    assertThat(clientShape.height).isEqualTo(440);
    assertThat(apiShape.height).isEqualTo(440);
    assertThat(auditShape.height).isEqualTo(440);
  }

  @Test
  void failedCreateConnectorRestoresPreExtendedLifelineBounds() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "FailConn");
    FakeElement a = env.addElement("ll_a", "A", "InteractionLifeLine");
    FakeElement b = env.addElement("ll_b", "B", "InteractionLifeLine");
    FakeShape shapeA = seq.addShape("sh_a", a, 40, 40, 100, 200);
    FakeShape shapeB = seq.addShape("sh_b", b, 240, 40, 100, 200);

    // 1. createConnector returns null -> restores bounds and deletes orphaned Message + actionType.
    env.failNextConnector = true;
    assertThatThrownBy(
            () ->
                env.gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Message", a.id, b.id, "boom", null, List.of(), seq.id, null, null, "synch",
                        null, "[ok]", null, null, null, 500)))
        .isInstanceOf(VpConflictException.class);

    assertThat(shapeA.height).isEqualTo(200);
    assertThat(shapeB.height).isEqualTo(200);
    assertThat(env.countElementsOfType("Message")).isZero();
    assertThat(env.deletedActionTypes).isEqualTo(1);

    // 2. createConnector throws RuntimeException -> restores bounds and deletes orphaned Message.
    env.throwOnNextConnector = new IllegalStateException("VP connector failure");
    assertThatThrownBy(
            () ->
                env.gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Message", a.id, b.id, "boomEx", null, List.of(), seq.id, null, null,
                        "asynch", null, null, null, null, null, 520)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("VP connector failure");

    assertThat(shapeA.height).isEqualTo(200);
    assertThat(shapeB.height).isEqualTo(200);
    assertThat(env.countElementsOfType("Message")).isZero();
    assertThat(env.deletedActionTypes).isEqualTo(2);
  }

  @Test
  void validatesMessageYInSingleEndpointAndBatchPhase1IncludingDryRun() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "Seq");
    FakeDiagram clsDiag = env.addClassDiagram("diag_cls", "Classes");
    FakeElement a = env.addElement("ll_a", "A", "InteractionLifeLine");
    FakeElement b = env.addElement("ll_b", "B", "InteractionLifeLine");
    FakeElement c1 = env.addElement("cls_1", "C1", "Class");
    FakeElement c2 = env.addElement("cls_2", "C2", "Class");
    seq.addShape("sh_a", a, 40, 40, 100, 300);
    seq.addShape("sh_b", b, 240, 40, 100, 300);
    clsDiag.addShape("sh_c1", c1, 40, 40, 100, 60);
    clsDiag.addShape("sh_c2", c2, 240, 40, 100, 60);

    // 1. Non-Message relationship with messageY
    assertThatThrownBy(
            () ->
                env.gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Association",
                        c1.id,
                        c2.id,
                        "assoc",
                        null,
                        List.of(),
                        clsDiag.id,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        180)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("Message")
        .hasMessageContaining("Suggested action");

    // 2. Negative messageY
    assertThatThrownBy(
            () ->
                env.gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Message", a.id, b.id, "neg", null, List.of(), seq.id, null, null, null,
                        null, null, null, null, null, -5)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining(">= 0")
        .hasMessageContaining("Suggested action");

    // 3. Missing diagramId with messageY
    assertThatThrownBy(
            () ->
                env.gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Message", a.id, b.id, "noDiag", null, List.of(), null, null, null, null,
                        null, null, null, null, null, 150)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("InteractionDiagram")
        .hasMessageContaining("Suggested action");

    // 4. Non-InteractionDiagram target with messageY
    assertThatThrownBy(
            () ->
                env.gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Message",
                        c1.id,
                        c2.id,
                        "wrongDiag",
                        null,
                        List.of(),
                        clsDiag.id,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        150)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("InteractionDiagram")
        .hasMessageContaining("Suggested action");

    // 5. Batch Phase 1 validation (dry_run=true and dry_run=false)
    for (boolean dryRun : new boolean[] {true, false}) {
      // Negative message_y
      assertThatThrownBy(
              () ->
                  env.gateway.batchMutate(
                      new BatchMutateRequest(
                          dryRun,
                          List.of(
                              new BatchOperationRequest(
                                  "create_relationship",
                                  null,
                                  Map.of(
                                      "relationship_type", "Message",
                                      "from_id", a.id,
                                      "to_id", b.id,
                                      "diagram_id", seq.id,
                                      "message_y", -1))))))
          .isInstanceOf(VpBatchExecutionException.class)
          .satisfies(
              ex -> {
                VpBatchExecutionException bex = (VpBatchExecutionException) ex;
                assertThat(bex.getHttpStatus()).isEqualTo(400);
                assertThat(bex.getErrorResponse().getMessage()).contains(">= 0");
                assertThat(bex.getErrorResponse().isDryRun()).isEqualTo(dryRun);
              });

      // Non-Message relationship_type with message_y
      assertThatThrownBy(
              () ->
                  env.gateway.batchMutate(
                      new BatchMutateRequest(
                          dryRun,
                          List.of(
                              new BatchOperationRequest(
                                  "create_relationship",
                                  null,
                                  Map.of(
                                      "relationship_type", "Association",
                                      "from_id", c1.id,
                                      "to_id", c2.id,
                                      "diagram_id", clsDiag.id,
                                      "message_y", 160))))))
          .isInstanceOf(VpBatchExecutionException.class)
          .satisfies(
              ex -> {
                VpBatchExecutionException bex = (VpBatchExecutionException) ex;
                assertThat(bex.getHttpStatus()).isEqualTo(400);
                assertThat(bex.getErrorResponse().getMessage()).contains("Message");
              });

      // $ref ClassDiagram alias with message_y
      assertThatThrownBy(
              () ->
                  env.gateway.batchMutate(
                      new BatchMutateRequest(
                          dryRun,
                          List.of(
                              new BatchOperationRequest(
                                  "create_diagram",
                                  "d_cls",
                                  Map.of("diagram_type", "ClassDiagram", "name", "NotSeq")),
                              new BatchOperationRequest(
                                  "create_relationship",
                                  null,
                                  Map.of(
                                      "relationship_type",
                                      "Message",
                                      "from_id",
                                      a.id,
                                      "to_id",
                                      b.id,
                                      "diagram_id",
                                      "$ref:d_cls",
                                      "message_y",
                                      200))))))
          .isInstanceOf(VpBatchExecutionException.class)
          .satisfies(
              ex -> {
                VpBatchExecutionException bex = (VpBatchExecutionException) ex;
                assertThat(bex.getHttpStatus()).isEqualTo(400);
                assertThat(bex.getErrorResponse().getMessage()).contains("InteractionDiagram");
              });
    }
  }

  @Test
  void batchCreateRelationshipAppliesMessageYAndRollbackRestoresPreExistingLifelineHeight() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "BatchSeq");
    FakeElement a = env.addElement("ll_a", "A", "InteractionLifeLine");
    FakeElement b = env.addElement("ll_b", "B", "InteractionLifeLine");
    FakeShape shapeA = seq.addShape("sh_a", a, 40, 40, 100, 220);
    FakeShape shapeB = seq.addShape("sh_b", b, 240, 40, 100, 220);

    // 1. Successful batch with explicit message_y extends lifelines cleanly.
    BatchMutateResultDto okRes =
        env.gateway.batchMutate(
            new BatchMutateRequest(
                false,
                List.of(
                    new BatchOperationRequest(
                        "create_relationship",
                        "m1",
                        Map.of(
                            "relationship_type",
                            "Message",
                            "from_id",
                            a.id,
                            "to_id",
                            b.id,
                            "name",
                            "step1",
                            "diagram_id",
                            seq.id,
                            "message_y",
                            300)))));
    assertThat(okRes.isValidated()).isTrue();
    assertThat(env.capturedConnectorPoints.get(0))
        .containsExactly(new Point(90, 300), new Point(290, 300));
    // requiredBottom = 300 + 60 = 360 -> height = 360 - 40 = 320.
    assertThat(shapeA.height).isEqualTo(320);
    assertThat(shapeB.height).isEqualTo(320);

    // 2. Second batch extends lifelines further (message_y=600 -> height=620), then fails on step
    // 1.
    // Rollback must remove the new message, leave zero orphaned Message elements, and restore both
    // lifelines back to height=320.
    env.connectorCallsSinceReset = 0;
    env.failOnNthConnectorCall = 2; // fail the 2nd connector created in this batch (step 1)
    assertThatThrownBy(
            () ->
                env.gateway.batchMutate(
                    new BatchMutateRequest(
                        false,
                        List.of(
                            new BatchOperationRequest(
                                "create_relationship",
                                "m2",
                                Map.of(
                                    "relationship_type",
                                    "Message",
                                    "from_id",
                                    a.id,
                                    "to_id",
                                    b.id,
                                    "name",
                                    "willRollback",
                                    "diagram_id",
                                    seq.id,
                                    "message_y",
                                    600)),
                            new BatchOperationRequest(
                                "create_relationship",
                                "m3",
                                Map.of(
                                    "relationship_type",
                                    "Message",
                                    "from_id",
                                    b.id,
                                    "to_id",
                                    a.id,
                                    "name",
                                    "triggersFail",
                                    "diagram_id",
                                    seq.id,
                                    "message_y",
                                    660))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException bex = (VpBatchExecutionException) ex;
              assertThat(bex.getHttpStatus()).isEqualTo(409);
              assertThat(bex.getErrorResponse().getFailedStepIndex()).isEqualTo(1);
              assertThat(bex.getErrorResponse().isRolledBack()).isTrue();
            });

    // Step 0 (m2) actually ran and captured its connector points before step 1 failed.
    assertThat(env.capturedConnectorPoints).hasSize(2);
    assertThat(env.capturedConnectorPoints.get(1))
        .containsExactly(new Point(90, 600), new Point(290, 600));
    assertThat(shapeA.height).isEqualTo(320);
    assertThat(shapeB.height).isEqualTo(320);
    // Only the first committed message connector and model element remain.
    assertThat(seq.connectors).hasSize(1);
    assertThat(env.countElementsOfType("Message")).isEqualTo(1);
  }

  @Test
  void batchRollbackRestoresNestedLifelinesInsideContainerShape() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "NestedSeq");
    FakeElement frameEl = env.addElement("frame_box", "MainFrame", "Frame");
    FakeElement a = env.addElement("ll_a", "A", "InteractionLifeLine");
    FakeElement b = env.addElement("ll_b", "B", "InteractionLifeLine");
    FakeShape container = seq.addShape("sh_frame", frameEl, 10, 10, 600, 500);
    FakeShape shapeA = container.addChildShape("sh_a", a, 40, 40, 100, 220);
    FakeShape shapeB = container.addChildShape("sh_b", b, 240, 40, 100, 220);

    env.connectorCallsSinceReset = 0;
    env.failOnNthConnectorCall = 2;
    assertThatThrownBy(
            () ->
                env.gateway.batchMutate(
                    new BatchMutateRequest(
                        false,
                        List.of(
                            new BatchOperationRequest(
                                "create_relationship",
                                "m1",
                                Map.of(
                                    "relationship_type",
                                    "Message",
                                    "from_id",
                                    a.id,
                                    "to_id",
                                    b.id,
                                    "name",
                                    "nestedStep",
                                    "diagram_id",
                                    seq.id,
                                    "message_y",
                                    480)),
                            new BatchOperationRequest(
                                "create_relationship",
                                "m2",
                                Map.of(
                                    "relationship_type",
                                    "Message",
                                    "from_id",
                                    b.id,
                                    "to_id",
                                    a.id,
                                    "name",
                                    "failStep",
                                    "diagram_id",
                                    seq.id,
                                    "message_y",
                                    540))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException bex = (VpBatchExecutionException) ex;
              assertThat(bex.getHttpStatus()).isEqualTo(409);
              assertThat(bex.getErrorResponse().getFailedStepIndex()).isEqualTo(1);
              assertThat(bex.getErrorResponse().isRolledBack()).isTrue();
            });

    assertThat(env.capturedConnectorPoints).hasSize(1);
    assertThat(shapeA.height).isEqualTo(220);
    assertThat(shapeB.height).isEqualTo(220);
    assertThat(seq.connectors).isEmpty();
    assertThat(env.countElementsOfType("Message")).isZero();
  }

  @Test
  void batchRollbackOfRefLifelineCreatedAndExtendedInSameBatchSucceedsWithoutNpe() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "RefLifelineSeq");
    FakeElement a = env.addElement("ll_a", "A", "InteractionLifeLine");
    FakeShape shapeA = seq.addShape("sh_a", a, 40, 40, 100, 220);

    env.connectorCallsSinceReset = 0;
    env.failOnNthConnectorCall = 2;
    assertThatThrownBy(
            () ->
                env.gateway.batchMutate(
                    new BatchMutateRequest(
                        false,
                        List.of(
                            new BatchOperationRequest(
                                "create_element",
                                "ll_new",
                                Map.of("model_type", "InteractionLifeLine", "name", "NewService")),
                            new BatchOperationRequest(
                                "add_node_to_diagram",
                                "sh_new",
                                Map.of("diagram_id", seq.id, "model_element_id", "$ref:ll_new")),
                            new BatchOperationRequest(
                                "create_relationship",
                                "m_ok",
                                Map.of(
                                    "relationship_type",
                                    "Message",
                                    "from_id",
                                    a.id,
                                    "to_id",
                                    "$ref:ll_new",
                                    "name",
                                    "callNew",
                                    "diagram_id",
                                    seq.id,
                                    "message_y",
                                    500)),
                            new BatchOperationRequest(
                                "create_relationship",
                                "m_fail",
                                Map.of(
                                    "relationship_type",
                                    "Message",
                                    "from_id",
                                    "$ref:ll_new",
                                    "to_id",
                                    a.id,
                                    "name",
                                    "failReply",
                                    "diagram_id",
                                    seq.id,
                                    "message_y",
                                    560))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException bex = (VpBatchExecutionException) ex;
              assertThat(bex.getHttpStatus()).isEqualTo(409);
              assertThat(bex.getErrorResponse().getFailedStepIndex()).isEqualTo(3);
              assertThat(bex.getErrorResponse().isRolledBack()).isTrue();
            });

    assertThat(shapeA.height).isEqualTo(220);
    assertThat(seq.shapes).hasSize(1);
    assertThat(seq.connectors).isEmpty();
    assertThat(env.countElementsOfType("InteractionLifeLine")).isEqualTo(1);
    assertThat(env.countElementsOfType("Message")).isZero();
  }

  @Test
  void layoutDiagramRejectsInteractionDiagramWith422UnsupportedOperationExceptionAndBatchPhase1() {
    FakeEnv env = new FakeEnv();
    FakeDiagram seq = env.addInteractionDiagram("diag_seq", "NoAutoLayout");

    assertThatThrownBy(
            () -> env.gateway.layoutDiagram(seq.id, new LayoutDiagramRequest("auto", null)))
        .isInstanceOf(UnsupportedOperationException.class)
        .isInstanceOf(VpUnsupportedFeatureException.class)
        .hasMessageContaining("InteractionDiagram")
        .hasMessageContaining("sequence-safe")
        .hasMessageContaining("Suggested action")
        .hasMessageContaining("message_y")
        .hasMessageContaining("vp_update_diagram_element");

    assertThat(env.layoutCalls).isZero();

    // Also rejected in batch Phase 1 (both dry_run=true and dry_run=false) with HTTP 422.
    for (boolean dryRun : new boolean[] {true, false}) {
      assertThatThrownBy(
              () ->
                  env.gateway.batchMutate(
                      new BatchMutateRequest(
                          dryRun,
                          List.of(
                              new BatchOperationRequest(
                                  "layout_diagram",
                                  null,
                                  Map.of("diagram_id", seq.id, "layout_type", "auto"))))))
          .isInstanceOf(VpBatchExecutionException.class)
          .satisfies(
              ex -> {
                VpBatchExecutionException bex = (VpBatchExecutionException) ex;
                assertThat(bex.getHttpStatus()).isEqualTo(422);
                assertThat(bex.getErrorResponse().getCode()).isEqualTo("unprocessable_entity");
                assertThat(bex.getErrorResponse().getMessage())
                    .contains("InteractionDiagram")
                    .contains("Suggested action");
              });
    }
  }

  // ---------------------------------------------------------------------------
  // Minimal dynamic-proxy VP test harness
  // ---------------------------------------------------------------------------

  private static final class FakeEnv {
    final Map<String, FakeElement> elements = new LinkedHashMap<>();
    final Map<String, FakeDiagram> diagrams = new LinkedHashMap<>();
    final List<Point[]> capturedConnectorPoints = new ArrayList<>();
    final AtomicInteger idSeq = new AtomicInteger(1);
    int layoutCalls;
    boolean failNextConnector;
    RuntimeException throwOnNextConnector;
    int failOnNthConnectorCall;
    int connectorCallsSinceReset;
    int deletedActionTypes;
    final VpWriteApiGateway gateway;

    FakeEnv() {
      IProjectTransaction tx = proxy(IProjectTransaction.class, (m, a) -> null);
      IProject project =
          proxy(
              IProject.class,
              (m, args) -> {
                switch (m) {
                  case "getModelElementById":
                    FakeElement el = elements.get(args[0]);
                    return el != null ? el.proxy : null;
                  case "allLevelModelElementIterator":
                    List<IModelElement> list = new ArrayList<>();
                    for (FakeElement e : elements.values()) {
                      list.add(e.proxy);
                    }
                    return list.iterator();
                  case "getDiagramById":
                    FakeDiagram d = diagrams.get(args[0]);
                    return d != null ? d.proxy : null;
                  case "startProjectTransaction":
                    return tx;
                  default:
                    return defaultReturn(m);
                }
              });
      ProjectManager pm =
          proxy(ProjectManager.class, (m, a) -> "getProject".equals(m) ? project : null);

      DiagramManager dm =
          proxy(
              DiagramManager.class,
              (m, args) -> {
                switch (m) {
                  case "createDiagramElement":
                    {
                      IDiagramUIModel dProxy = (IDiagramUIModel) args[0];
                      IModelElement mProxy = (IModelElement) args[1];
                      FakeDiagram d = findDiagram(dProxy);
                      FakeElement e = findElement(mProxy);
                      String shId = "sh_" + idSeq.getAndIncrement();
                      // Simulate VP's default short shape bounds (100x60)
                      FakeShape sh = d.addShape(shId, e, 0, 0, 100, 60);
                      return sh.proxy;
                    }
                  case "createConnector":
                    {
                      connectorCallsSinceReset++;
                      if (throwOnNextConnector != null) {
                        RuntimeException ex = throwOnNextConnector;
                        throwOnNextConnector = null;
                        throw ex;
                      }
                      if (failNextConnector) {
                        failNextConnector = false;
                        return null;
                      }
                      if (failOnNthConnectorCall > 0
                          && connectorCallsSinceReset == failOnNthConnectorCall) {
                        failOnNthConnectorCall = 0;
                        return null;
                      }
                      IDiagramUIModel dProxy = (IDiagramUIModel) args[0];
                      IModelElement relProxy = (IModelElement) args[1];
                      IDiagramElement fromSh = (IDiagramElement) args[2];
                      IDiagramElement toSh = (IDiagramElement) args[3];
                      Point[] pts = (Point[]) args[4];
                      capturedConnectorPoints.add(pts != null ? pts.clone() : null);
                      FakeDiagram d = findDiagram(dProxy);
                      String connId = "conn_" + idSeq.getAndIncrement();
                      FakeConnector conn =
                          d.addConnector(
                              connId, relProxy, (IShapeUIModel) fromSh, (IShapeUIModel) toSh, pts);
                      return conn.proxy;
                    }
                  case "autoLayout":
                  case "layout":
                  case "openAndLayoutDiagram":
                    layoutCalls++;
                    return null;
                  default:
                    return defaultReturn(m);
                }
              });

      VpWriteApiGateway.ModelElementFactory factory =
          proxy(
              VpWriteApiGateway.ModelElementFactory.class,
              (m, args) -> {
                if ("createInteractionLifeLine".equals(m)) {
                  FakeElement ll =
                      addElement("ll_" + idSeq.getAndIncrement(), "", "InteractionLifeLine");
                  return ll.proxy;
                }
                if ("createMessage".equals(m)) {
                  FakeElement msg = addElement("msg_" + idSeq.getAndIncrement(), "", "Message");
                  return msg.proxy;
                }
                if ("createActionTypeCall".equals(m)) {
                  return proxy(
                      com.vp.plugin.model.IActionTypeCall.class,
                      (n, a) -> {
                        if ("delete".equals(n)) {
                          deletedActionTypes++;
                          return null;
                        }
                        return defaultReturn(n);
                      });
                }
                if ("createActionTypeSend".equals(m)) {
                  return proxy(
                      com.vp.plugin.model.IActionTypeSend.class,
                      (n, a) -> {
                        if ("delete".equals(n)) {
                          deletedActionTypes++;
                          return null;
                        }
                        return defaultReturn(n);
                      });
                }
                throw new UnsupportedOperationException("Unexpected factory call: " + m);
              });

      this.gateway =
          new VpWriteApiGateway(
              new EdtExecutor(), () -> pm, () -> dm, () -> factory, new TextSanitizer());
    }

    FakeDiagram addInteractionDiagram(String id, String name) {
      FakeDiagram d =
          new FakeDiagram(id, name, IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM, true);
      diagrams.put(id, d);
      return d;
    }

    FakeDiagram addClassDiagram(String id, String name) {
      FakeDiagram d =
          new FakeDiagram(id, name, IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM, false);
      diagrams.put(id, d);
      return d;
    }

    FakeElement addElement(String id, String name, String modelType) {
      FakeElement e = new FakeElement(id, name, modelType, this);
      elements.put(id, e);
      return e;
    }

    long countElementsOfType(String modelType) {
      return elements.values().stream().filter(e -> modelType.equals(e.modelType)).count();
    }

    private FakeDiagram findDiagram(IDiagramUIModel p) {
      for (FakeDiagram d : diagrams.values()) {
        if (d.proxy == p) return d;
      }
      throw new IllegalStateException("Diagram not found");
    }

    private FakeElement findElement(IModelElement p) {
      for (FakeElement e : elements.values()) {
        if (e.proxy == p) return e;
      }
      throw new IllegalStateException("Element not found");
    }
  }

  private static final class FakeElement {
    final String id;
    String name;
    final String modelType;
    IModelElement parent;
    IModelElement from;
    IModelElement to;
    final IModelElement proxy;

    FakeElement(String id, String name, String modelType, FakeEnv env) {
      this.id = id;
      this.name = name;
      this.modelType = modelType;
      Class<? extends IModelElement> iface;
      switch (modelType) {
        case "InteractionLifeLine":
          iface = IInteractionLifeLine.class;
          break;
        case "InteractionActor":
          iface = IInteractionActor.class;
          break;
        case "Message":
          iface = IMessage.class;
          break;
        default:
          iface = IClass.class;
          break;
      }
      AtomicReference<Object> actionType = new AtomicReference<>();
      this.proxy =
          proxy(
              iface,
              (m, args) -> {
                switch (m) {
                  case "getId":
                    return this.id;
                  case "getName":
                    return this.name;
                  case "setName":
                    this.name = (String) args[0];
                    return null;
                  case "getModelType":
                    return this.modelType;
                  case "getParent":
                    return this.parent;
                  case "setFrom":
                    this.from = (IModelElement) args[0];
                    return null;
                  case "getFrom":
                    return this.from;
                  case "setTo":
                    this.to = (IModelElement) args[0];
                    return null;
                  case "getTo":
                    return this.to;
                  case "setActionType":
                    actionType.set(args[0]);
                    return null;
                  case "getActionType":
                    return actionType.get();
                  case "delete":
                    env.elements.remove(this.id);
                    return null;
                  case "toStereotypeArray":
                    return new String[0];
                  case "toChildArray":
                    return new IModelElement[0];
                  default:
                    return defaultReturn(m);
                }
              });
    }
  }

  private static final class FakeDiagram {
    final String id;
    final String name;
    final String type;
    final List<FakeShape> shapes = new ArrayList<>();
    final List<FakeConnector> connectors = new ArrayList<>();
    final IFrame rootFrame;
    final IDiagramUIModel proxy;

    FakeDiagram(String id, String name, String type, boolean interaction) {
      this.id = id;
      this.name = name;
      this.type = type;
      this.rootFrame =
          proxy(
              IFrame.class,
              (m, args) -> {
                if ("getId".equals(m)) return "frame_" + id;
                return defaultReturn(m);
              });
      Class<? extends IDiagramUIModel> iface =
          interaction ? IInteractionDiagramUIModel.class : IDiagramUIModel.class;
      this.proxy =
          proxy(
              iface,
              (m, args) -> {
                switch (m) {
                  case "getId":
                    return this.id;
                  case "getName":
                    return this.name;
                  case "getType":
                    return this.type;
                  case "getRootFrame":
                    return this.rootFrame;
                  case "toShapeUIModelArray":
                    return shapes.stream().map(s -> s.proxy).toArray(IShapeUIModel[]::new);
                  case "toConnectorUIModelArray":
                    return connectors.stream().map(c -> c.proxy).toArray(IConnectorUIModel[]::new);
                  case "toDiagramElementArray":
                    {
                      List<IDiagramElement> all = new ArrayList<>();
                      shapes.forEach(s -> all.add(s.proxy));
                      connectors.forEach(c -> all.add(c.proxy));
                      return all.toArray(new IDiagramElement[0]);
                    }
                  case "getDiagramElementById":
                    {
                      String target = (String) args[0];
                      for (FakeShape s : shapes) {
                        if (s.id.equals(target)) return s.proxy;
                      }
                      for (FakeConnector c : connectors) {
                        if (c.id.equals(target)) return c.proxy;
                      }
                      return null;
                    }
                  default:
                    return defaultReturn(m);
                }
              });
    }

    FakeShape addShape(String shId, FakeElement el, int x, int y, int w, int h) {
      FakeShape sh = new FakeShape(shId, el, x, y, w, h, this);
      shapes.add(sh);
      return sh;
    }

    FakeConnector addConnector(
        String connId, IModelElement rel, IShapeUIModel fromSh, IShapeUIModel toSh, Point[] pts) {
      FakeConnector c = new FakeConnector(connId, rel, fromSh, toSh, pts, this);
      connectors.add(c);
      return c;
    }
  }

  private static final class FakeShape {
    final String id;
    final FakeElement element;
    final FakeDiagram diagram;
    final List<FakeShape> children = new ArrayList<>();
    int x;
    int y;
    int width;
    int height;
    final IShapeUIModel proxy;

    FakeShape(String id, FakeElement element, int x, int y, int w, int h, FakeDiagram diagram) {
      this.id = id;
      this.element = element;
      this.diagram = diagram;
      this.x = x;
      this.y = y;
      this.width = w;
      this.height = h;
      Class<? extends IShapeUIModel> iface;
      if ("InteractionLifeLine".equals(element.modelType)) {
        iface = IInteractionLifeLineUIModel.class;
      } else if ("InteractionActor".equals(element.modelType)) {
        iface = IInteractionActorUIModel.class;
      } else {
        iface = IShapeUIModel.class;
      }
      this.proxy =
          proxy(
              iface,
              (m, args) -> {
                switch (m) {
                  case "getId":
                    return this.id;
                  case "getModelElement":
                    return this.element.proxy;
                  case "getShapeType":
                    return this.element.modelType;
                  case "getX":
                    return this.x;
                  case "getY":
                    return this.y;
                  case "getWidth":
                    return this.width;
                  case "getHeight":
                    return this.height;
                  case "setBounds":
                    this.x = (Integer) args[0];
                    this.y = (Integer) args[1];
                    this.width = (Integer) args[2];
                    this.height = (Integer) args[3];
                    return null;
                  case "toChildArray":
                    return children.stream().map(c -> c.proxy).toArray(IShapeUIModel[]::new);
                  case "toFromConnectorArray":
                  case "toToConnectorArray":
                    return new IConnectorUIModel[0];
                  case "deleteViewOnly":
                    diagram.shapes.remove(this);
                    return null;
                  default:
                    return defaultReturn(m);
                }
              });
    }

    FakeShape addChildShape(String childId, FakeElement el, int x, int y, int w, int h) {
      FakeShape child = new FakeShape(childId, el, x, y, w, h, diagram);
      children.add(child);
      return child;
    }
  }

  private static final class FakeConnector {
    final String id;
    final IModelElement modelElement;
    final IShapeUIModel fromShape;
    final IShapeUIModel toShape;
    final Point[] points;
    final IMessageUIModel proxy;

    FakeConnector(
        String id,
        IModelElement modelElement,
        IShapeUIModel fromShape,
        IShapeUIModel toShape,
        Point[] points,
        FakeDiagram diagram) {
      this.id = id;
      this.modelElement = modelElement;
      this.fromShape = fromShape;
      this.toShape = toShape;
      this.points = points != null ? points.clone() : null;
      this.proxy =
          proxy(
              IMessageUIModel.class,
              (m, args) -> {
                switch (m) {
                  case "getId":
                    return this.id;
                  case "getModelElement":
                    return this.modelElement;
                  case "getShapeType":
                    return "Message";
                  case "getFromShape":
                    return this.fromShape;
                  case "getToShape":
                    return this.toShape;
                  case "getPoints":
                    return this.points != null ? this.points.clone() : null;
                  case "toChildArray":
                    return new IShapeUIModel[0];
                  case "toFromConnectorArray":
                  case "toToConnectorArray":
                    return new IConnectorUIModel[0];
                  case "deleteViewOnly":
                    diagram.connectors.remove(this);
                    return null;
                  default:
                    return defaultReturn(m);
                }
              });
    }
  }

  @FunctionalInterface
  private interface Handler {
    Object invoke(String method, Object[] args);
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> iface, Handler handler) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, method, args) -> {
              String name = method.getName();
              if ("equals".equals(name)) {
                return p == args[0];
              }
              if ("hashCode".equals(name)) {
                return System.identityHashCode(p);
              }
              if ("toString".equals(name)) {
                return iface.getSimpleName() + "@" + System.identityHashCode(p);
              }
              return handler.invoke(name, args);
            });
  }

  private static Object defaultReturn(String method) {
    if (method.startsWith("is") || method.startsWith("has")) {
      return false;
    }
    if ("getX".equals(method)
        || "getY".equals(method)
        || "getWidth".equals(method)
        || "getHeight".equals(method)
        || "getType".equals(method)) {
      return 0;
    }
    return null;
  }
}
