package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramDeletionDto;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VpWriteSafeDeletionTest {

  @Test
  void shouldRejectGeneralizationSelfLoopWithActionable409() {
    FakeProject project = new FakeProject();
    FakeElement clsA = project.addElement("cls-a", "Alpha", "Class", IClass.class);
    FakeFactory factory = new FakeFactory(project);
    VpWriteApiGateway gateway = newGateway(project, factory);

    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Generalization",
                        clsA.id,
                        clsA.id,
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null)))
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("Alpha (cls-a) -> Alpha (cls-a)")
        .hasMessageContaining("StackOverflowError")
        .hasMessageContaining("vp_get_element")
        .hasMessageContaining("Association")
        .hasMessageContaining("Dependency");

    assertThat(factory.createCalls.get()).isZero();
    assertThat(project.txStarted.get()).isZero();
  }

  @Test
  void shouldRejectGeneralizationTwoCycleAndThreeCycleAndAllowDiamond() {
    FakeProject project = new FakeProject();
    FakeElement clsA = project.addElement("cls-a", "Alpha", "Class", IClass.class);
    FakeElement clsB = project.addElement("cls-b", "Beta", "Class", IClass.class);
    FakeElement clsC = project.addElement("cls-c", "Gamma", "Class", IClass.class);
    FakeElement clsD = project.addElement("cls-d", "Delta", "Class", IClass.class);
    FakeFactory factory = new FakeFactory(project);
    VpWriteApiGateway gateway = newGateway(project, factory);

    // Valid A -> B
    CreatedRelationshipDto ab =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Generalization", clsA.id, clsB.id, null, null, List.of(), null, null, null));
    assertThat(ab.getId()).isNotBlank();

    // 2-cycle B -> A rejected with exact cycle path & remediation
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Generalization",
                        clsB.id,
                        clsA.id,
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null)))
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("Beta (cls-b) -> Alpha (cls-a) -> Beta (cls-b)")
        .hasMessageContaining("StackOverflowError")
        .hasMessageContaining("vp_get_element")
        .hasMessageContaining("Association");

    // Valid B -> C
    gateway.createRelationship(
        new CreateRelationshipRequest(
            "Generalization", clsB.id, clsC.id, null, null, List.of(), null, null, null));

    // 3-cycle C -> A rejected with exact cycle path
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Generalization",
                        clsC.id,
                        clsA.id,
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null)))
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("Gamma (cls-c) -> Alpha (cls-a) -> Beta (cls-b) -> Gamma (cls-c)")
        .hasMessageContaining("StackOverflowError")
        .hasMessageContaining("vp_get_element");

    // Valid diamond A -> D and D -> C (acyclic) succeeds
    CreatedRelationshipDto ad =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Generalization", clsA.id, clsD.id, null, null, List.of(), null, null, null));
    CreatedRelationshipDto dc =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Generalization", clsD.id, clsC.id, null, null, List.of(), null, null, null));
    assertThat(ad.getId()).isNotBlank();
    assertThat(dc.getId()).isNotBlank();
  }

  @Test
  void shouldRejectCyclicGeneralizationInBatchMutateWith409AndRollback() {
    FakeProject project = new FakeProject();
    FakeFactory factory = new FakeFactory(project);
    VpWriteApiGateway gateway = newGateway(project, factory);

    BatchMutateRequest req =
        new BatchMutateRequest(
            false,
            List.of(
                new BatchOperationRequest(
                    "create_element", "a", Map.of("model_type", "Class", "name", "BatchA")),
                new BatchOperationRequest(
                    "create_element", "b", Map.of("model_type", "Class", "name", "BatchB")),
                new BatchOperationRequest(
                    "create_relationship",
                    "g1",
                    Map.of(
                        "relationship_type",
                        "Generalization",
                        "from_id",
                        "$ref:a",
                        "to_id",
                        "$ref:b")),
                new BatchOperationRequest(
                    "create_relationship",
                    "g2",
                    Map.of(
                        "relationship_type",
                        "Generalization",
                        "from_id",
                        "$ref:b",
                        "to_id",
                        "$ref:a"))));

    assertThatThrownBy(() -> gateway.batchMutate(req))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException batchEx = (VpBatchExecutionException) ex;
              assertThat(batchEx.getHttpStatus()).isEqualTo(409);
              assertThat(batchEx.getErrorResponse().getCode()).isEqualTo("conflict");
              assertThat(batchEx.getErrorResponse().getFailedStepIndex()).isEqualTo(3);
              assertThat(batchEx.getErrorResponse().getOp()).isEqualTo("create_relationship");
              assertThat(batchEx.getErrorResponse().isRolledBack()).isFalse();
              assertThat(batchEx.getErrorResponse().getMessage())
                  .contains("BatchB")
                  .contains("BatchA")
                  .contains("StackOverflowError")
                  .contains("vp_get_element");
            });

    // Rejected in Phase 1 before any mutations occur
    assertThat(project.txStarted.get()).isZero();
    assertThat(factory.createCalls.get()).isZero();
    assertThat(project.elements).isEmpty();
  }

  @Test
  void shouldRejectCyclicGeneralizationDuringBatchDryRunForAllCycleShapes() {
    FakeProject project = new FakeProject();
    FakeElement clsA = project.addElement("cls-a", "Alpha", "Class", IClass.class);
    FakeElement clsB = project.addElement("cls-b", "Beta", "Class", IClass.class);
    // Pre-existing Alpha --|> Beta stored in VP 18.1 inverted order (from=Beta, to=Alpha)
    FakeElement existingGen =
        project.addElement("rel-ab", "", "Generalization", IGeneralization.class);
    existingGen.connectSimple(clsB, clsA);
    FakeFactory factory = new FakeFactory(project);
    VpWriteApiGateway gateway = newGateway(project, factory);

    // 1-cycle self-loop on existing element (dry_run: true)
    assertThatThrownBy(
            () ->
                gateway.batchMutate(
                    new BatchMutateRequest(
                        true,
                        List.of(
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    clsA.id,
                                    "to_id",
                                    clsA.id))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("conflict");
              assertThat(be.getErrorResponse().isDryRun()).isTrue();
              assertThat(be.getErrorResponse().isRolledBack()).isFalse();
              assertThat(be.getErrorResponse().getFailedStepIndex()).isZero();
              assertThat(be.getErrorResponse().getMessage())
                  .contains("Alpha (cls-a) -> Alpha (cls-a)")
                  .contains("StackOverflowError")
                  .contains("vp_get_element");
            });

    // 1-cycle self-loop on newly declared $ref alias (dry_run: true)
    assertThatThrownBy(
            () ->
                gateway.batchMutate(
                    new BatchMutateRequest(
                        true,
                        List.of(
                            new BatchOperationRequest(
                                "create_element",
                                "self",
                                Map.of("model_type", "Class", "name", "SelfCls")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    "$ref:self",
                                    "to_id",
                                    "$ref:self"))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("conflict");
              assertThat(be.getErrorResponse().isDryRun()).isTrue();
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(1);
              assertThat(be.getErrorResponse().getMessage())
                  .contains("SelfCls ($ref:self) -> SelfCls ($ref:self)");
            });

    // Closing an existing chain A -> B via B -> A (dry_run: true)
    assertThatThrownBy(
            () ->
                gateway.batchMutate(
                    new BatchMutateRequest(
                        true,
                        List.of(
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    clsB.id,
                                    "to_id",
                                    clsA.id))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("conflict");
              assertThat(be.getErrorResponse().isDryRun()).isTrue();
              assertThat(be.getErrorResponse().getMessage())
                  .contains("Beta (cls-b) -> Alpha (cls-a) -> Beta (cls-b)")
                  .contains("StackOverflowError")
                  .contains("vp_get_element");
            });

    // Mixed existing + pending chain closure: existing A -> B, batch adds B -> $ref:g and $ref:g ->
    // A
    assertThatThrownBy(
            () ->
                gateway.batchMutate(
                    new BatchMutateRequest(
                        true,
                        List.of(
                            new BatchOperationRequest(
                                "create_element",
                                "g",
                                Map.of("model_type", "Class", "name", "Gamma")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    clsB.id,
                                    "to_id",
                                    "$ref:g")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    "$ref:g",
                                    "to_id",
                                    clsA.id))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("conflict");
              assertThat(be.getErrorResponse().isDryRun()).isTrue();
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(2);
              assertThat(be.getErrorResponse().getMessage())
                  .contains("Gamma ($ref:g) -> Alpha (cls-a) -> Beta (cls-b) -> Gamma ($ref:g)");
            });

    // Intra-batch $ref 2-cycle (dry_run: true)
    assertThatThrownBy(
            () ->
                gateway.batchMutate(
                    new BatchMutateRequest(
                        true,
                        List.of(
                            new BatchOperationRequest(
                                "create_element",
                                "a",
                                Map.of("model_type", "Class", "name", "BatchA")),
                            new BatchOperationRequest(
                                "create_element",
                                "b",
                                Map.of("model_type", "Class", "name", "BatchB")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    "$ref:a",
                                    "to_id",
                                    "$ref:b")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    "$ref:b",
                                    "to_id",
                                    "$ref:a"))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("conflict");
              assertThat(be.getErrorResponse().isDryRun()).isTrue();
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(3);
              assertThat(be.getErrorResponse().getMessage())
                  .contains("BatchB ($ref:b) -> BatchA ($ref:a) -> BatchB ($ref:b)");
            });

    // Intra-batch $ref 3-cycle (dry_run: true)
    assertThatThrownBy(
            () ->
                gateway.batchMutate(
                    new BatchMutateRequest(
                        true,
                        List.of(
                            new BatchOperationRequest(
                                "create_element",
                                "a",
                                Map.of("model_type", "Class", "name", "BatchA")),
                            new BatchOperationRequest(
                                "create_element",
                                "b",
                                Map.of("model_type", "Class", "name", "BatchB")),
                            new BatchOperationRequest(
                                "create_element",
                                "c",
                                Map.of("model_type", "Class", "name", "BatchC")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    "$ref:a",
                                    "to_id",
                                    "$ref:b")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    "$ref:b",
                                    "to_id",
                                    "$ref:c")),
                            new BatchOperationRequest(
                                "create_relationship",
                                null,
                                Map.of(
                                    "relationship_type",
                                    "Generalization",
                                    "from_id",
                                    "$ref:c",
                                    "to_id",
                                    "$ref:a"))))))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("conflict");
              assertThat(be.getErrorResponse().isDryRun()).isTrue();
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(5);
              assertThat(be.getErrorResponse().getMessage())
                  .contains(
                      "BatchC ($ref:c) -> BatchA ($ref:a) -> BatchB ($ref:b) -> BatchC ($ref:c)");
            });

    // Valid acyclic diamond succeeds in dry_run: true
    BatchMutateResultDto diamondRes =
        gateway.batchMutate(
            new BatchMutateRequest(
                true,
                List.of(
                    new BatchOperationRequest(
                        "create_element", "d1", Map.of("model_type", "Class", "name", "D1")),
                    new BatchOperationRequest(
                        "create_element", "d2", Map.of("model_type", "Class", "name", "D2")),
                    new BatchOperationRequest(
                        "create_element", "d3", Map.of("model_type", "Class", "name", "D3")),
                    new BatchOperationRequest(
                        "create_element", "d4", Map.of("model_type", "Class", "name", "D4")),
                    new BatchOperationRequest(
                        "create_relationship",
                        null,
                        Map.of(
                            "relationship_type",
                            "Generalization",
                            "from_id",
                            "$ref:d1",
                            "to_id",
                            "$ref:d2")),
                    new BatchOperationRequest(
                        "create_relationship",
                        null,
                        Map.of(
                            "relationship_type",
                            "Generalization",
                            "from_id",
                            "$ref:d1",
                            "to_id",
                            "$ref:d3")),
                    new BatchOperationRequest(
                        "create_relationship",
                        null,
                        Map.of(
                            "relationship_type",
                            "Generalization",
                            "from_id",
                            "$ref:d2",
                            "to_id",
                            "$ref:d4")),
                    new BatchOperationRequest(
                        "create_relationship",
                        null,
                        Map.of(
                            "relationship_type",
                            "Generalization",
                            "from_id",
                            "$ref:d3",
                            "to_id",
                            "$ref:d4")))));
    assertThat(diamondRes.isDryRun()).isTrue();
    assertThat(diamondRes.isValidated()).isTrue();
    assertThat(project.txStarted.get()).isZero();
    assertThat(factory.createCalls.get()).isZero();
  }

  @Test
  void shouldTerminateCleanlyWhenPreExistingGeneralizationGraphContainsCycle() {
    FakeProject project = new FakeProject();
    FakeElement clsA = project.addElement("cls-a", "Outside", "Class", IClass.class);
    FakeElement clsB = project.addElement("cls-b", "CycleB", "Class", IClass.class);
    FakeElement clsC = project.addElement("cls-c", "CycleC", "Class", IClass.class);
    FakeElement clsD = project.addElement("cls-d", "Downstream", "Class", IClass.class);
    // Pre-existing B --|> C, C --|> B, C --|> D stored in VP 18.1 inverted order (from=supertype,
    // to=subtype)
    FakeElement bc = project.addElement("rel-bc", "", "Generalization", IGeneralization.class);
    bc.connectSimple(clsC, clsB);
    FakeElement cb = project.addElement("rel-cb", "", "Generalization", IGeneralization.class);
    cb.connectSimple(clsB, clsC);
    FakeElement cd = project.addElement("rel-cd", "", "Generalization", IGeneralization.class);
    cd.connectSimple(clsD, clsC);

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));

    // A -> B traverses the existing B <-> C cycle without looping infinitely and succeeds
    CreatedRelationshipDto ab =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Generalization", clsA.id, clsB.id, null, null, List.of(), null, null, null));
    assertThat(ab.getId()).isNotBlank();

    // D -> B reaches D through B -> C -> D while traversing B <-> C and rejects cleanly with 409
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Generalization",
                        clsD.id,
                        clsB.id,
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null)))
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining(
            "Downstream (cls-d) -> CycleB (cls-b) -> CycleC (cls-c) -> Downstream (cls-d)");
  }

  @Test
  void shouldPreDeleteIncidentSimpleAndEndRelationshipsBeforeTargetDeletion() {
    FakeProject project = new FakeProject();
    FakeElement pkg = project.addElement("pkg-1", "OrdersPkg", "Package", IPackage.class);
    FakeElement childCls = project.addElement("cls-1", "Order", "Class", IClass.class);
    FakeElement externalCls = project.addElement("cls-2", "Customer", "Class", IClass.class);
    pkg.addChild(childCls);

    FakeElement dep = project.addElement("rel-dep", "uses", "Dependency", IDependency.class);
    dep.connectSimple(pkg, externalCls);

    FakeElement gen = project.addElement("rel-gen", "", "Generalization", IGeneralization.class);
    gen.connectSimple(externalCls, childCls);

    FakeElement assoc = project.addElement("rel-assoc", "owner", "Association", IAssociation.class);
    assoc.connectEnd(childCls, externalCls);

    FakeDiagram d1 = project.addDiagram("diag-1", "Core", "ClassDiagram");
    FakeShape v1 = new FakeShape("sh-1", "Package", pkg, d1);
    pkg.diagramViews.add(v1);

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));
    ElementDeletionDto deleted = gateway.deleteElement(pkg.id, true);

    assertThat(deleted.isDeleted()).isTrue();
    assertThat(deleted.getAffectedDiagramCount()).isEqualTo(1);
    assertThat(deleted.getRemovedDiagramViewCount()).isEqualTo(1);
    assertThat(deleted.getRemovedChildCount()).isEqualTo(1);

    // All incident relationships must be deleted strictly before the target package
    assertThat(dep.deleted).isTrue();
    assertThat(gen.deleted).isTrue();
    assertThat(assoc.deleted).isTrue();
    assertThat(pkg.deleted).isTrue();
    assertThat(project.deleteOrder).containsExactly("rel-dep", "rel-gen", "rel-assoc", "pkg-1");
  }

  @Test
  void shouldHandleStackOverflowErrorDefensivelyWhenPreDeletingCyclicGeneralization() {
    FakeProject project = new FakeProject();
    FakeElement clsA = project.addElement("cls-a", "LegacyCycleA", "Class", IClass.class);
    FakeElement clsB = project.addElement("cls-b", "LegacyCycleB", "Class", IClass.class);
    FakeElement badGen =
        project.addElement("rel-bad-gen", "", "Generalization", IGeneralization.class);
    badGen.throwStackOverflowOnDelete = true;
    badGen.connectSimple(clsA, clsB);
    FakeElement dep = project.addElement("rel-dep", "uses", "Dependency", IDependency.class);
    dep.connectSimple(clsA, clsB);

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));
    ElementDeletionDto deleted = gateway.deleteElement(clsA.id, true);

    assertThat(deleted.isDeleted()).isTrue();
    assertThat(dep.deleted).isTrue();
    assertThat(clsA.deleted).isTrue();
  }

  @Test
  void shouldThrow409ConflictWhenTargetDeleteThrowsStackOverflowError() {
    FakeProject project = new FakeProject();
    FakeElement broken = project.addElement("cls-broken", "BrokenCycle", "Class", IClass.class);
    broken.throwStackOverflowOnDelete = true;

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));

    assertThatThrownBy(() -> gateway.deleteElement(broken.id, true))
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("BrokenCycle (cls-broken)")
        .hasMessageContaining("StackOverflowError")
        .hasMessageContaining("Generalization")
        .hasMessageContaining("Visual Paradigm Desktop GUI");
    assertThat(broken.deleted).isFalse();
    assertThat(project.elements).containsKey("cls-broken");
  }

  @Test
  void shouldDetachAndDeleteAttachedBpMessageWhenDeletingBpMessageFlowDirectly() {
    FakeProject project = new FakeProject();
    FakeElement flow =
        project.addElement("flow-1", "OrderFlow", "BPMessageFlow", IBPMessageFlow.class);
    FakeElement msg = project.addElement("msg-1", "OrderPayload", "BPMessage", IBPMessage.class);
    flow.attachedMessage = (IBPMessage) msg.proxy;

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));
    ElementDeletionDto deleted = gateway.deleteElement(flow.id, true);

    assertThat(deleted.isDeleted()).isTrue();
    assertThat(flow.attachedMessage).isNull();
    assertThat(msg.deleted).isTrue();
    assertThat(flow.deleted).isTrue();
    assertThat(project.deleteOrder).containsExactly("msg-1", "flow-1");
  }

  @Test
  void shouldDeleteDiagramWithConfirmGuardCountsAndSubDiagramDetachment() {
    FakeProject project = new FakeProject();
    FakeDiagram diag = project.addDiagram("diag-1", "Checkout Flow", "InteractionDiagram");
    FakeElement ownerTop = project.addElement("uc-1", "Checkout", "UseCase", IClass.class);
    FakeElement ownerNested = project.addElement("cls-nested", "Nested", "Class", IClass.class);
    ownerTop.addChild(ownerNested);
    ownerTop.subDiagrams.add(diag.proxy);
    ownerNested.subDiagrams.add(diag.proxy);

    FakeShape parentShape = new FakeShape("sh-1", "InteractionLifeLine", ownerTop, diag);
    FakeShape childShape = new FakeShape("sh-2", "Activation", null, diag);
    parentShape.children.add(childShape);
    diag.shapes.add(parentShape);
    FakeConnector conn = new FakeConnector("cn-1", "Message", diag);
    diag.connectors.add(conn);

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));

    // Missing confirm -> 400 with shape & connector impact summary, zero mutations
    assertThatThrownBy(() -> gateway.deleteDiagram(diag.id, false))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("Deletion requires confirm=true")
        .hasMessageContaining("Checkout Flow")
        .hasMessageContaining("2 shape(s)")
        .hasMessageContaining("1 connector(s)");
    assertThat(diag.deleted).isFalse();
    assertThat(ownerTop.subDiagrams).containsExactly(diag.proxy);
    assertThat(ownerNested.subDiagrams).containsExactly(diag.proxy);
    assertThat(project.txStarted.get()).isZero();

    // Unknown diagram -> 404
    assertThatThrownBy(() -> gateway.deleteDiagram("missing-diag", true))
        .isInstanceOf(VpNotFoundException.class)
        .hasMessageContaining("missing-diag");

    // Confirmed delete -> detaches sub-diagrams before diagram.delete() and returns counts
    DiagramDeletionDto result = gateway.deleteDiagram(diag.id, true);
    assertThat(result.getId()).isEqualTo("diag-1");
    assertThat(result.getName()).isEqualTo("Checkout Flow");
    assertThat(result.getDiagramType()).isEqualTo("InteractionDiagram");
    assertThat(result.isDeleted()).isTrue();
    assertThat(result.getRemovedShapeCount()).isEqualTo(2);
    assertThat(result.getRemovedConnectorCount()).isEqualTo(1);

    assertThat(diag.deleted).isTrue();
    assertThat(ownerTop.subDiagrams).isEmpty();
    assertThat(ownerNested.subDiagrams).isEmpty();
    assertThat(project.events)
        .containsExactly(
            "removeSubDiagram:uc-1:diag-1",
            "removeSubDiagram:cls-nested:diag-1",
            "deleteDiagram:diag-1");
    assertThat(project.txStarted.get()).isEqualTo(1);
    assertThat(project.txEnded.get()).isEqualTo(1);
  }

  @Test
  void shouldAttachUnparentedLifelineToInteractionDiagramRootFrameOnAddNode() {
    FakeProject project = new FakeProject();
    FakeElement rootFrame = project.addElement("frame-1", "SeqFrame", "Frame", IFrame.class);
    FakeElement lifeline =
        project.addElement("ll-1", "caller", "InteractionLifeLine", IInteractionLifeLine.class);

    IInteractionDiagramUIModel seqDiag =
        (IInteractionDiagramUIModel)
            Proxy.newProxyInstance(
                IInteractionDiagramUIModel.class.getClassLoader(),
                new Class<?>[] {IInteractionDiagramUIModel.class},
                (p, m, args) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "seq-1";
                    case "getName":
                      return "Seq";
                    case "getType":
                      return "InteractionDiagram";
                    case "getRootFrame":
                      return rootFrame.proxy;
                    case "toShapeUIModelArray":
                      return new IShapeUIModel[0];
                    default:
                      return null;
                  }
                });

    FakeShape createdShape = new FakeShape("sh-ll-1", "InteractionLifeLine", lifeline, null);
    IProject projectWithSeq =
        (IProject)
            Proxy.newProxyInstance(
                IProject.class.getClassLoader(),
                new Class<?>[] {IProject.class},
                (p, m, args) -> {
                  if ("getDiagramById".equals(m.getName()) && "seq-1".equals(args[0])) {
                    return seqDiag;
                  }
                  return m.invoke(project.proxy, args);
                });
    ProjectManager seqPm =
        (ProjectManager)
            Proxy.newProxyInstance(
                ProjectManager.class.getClassLoader(),
                new Class<?>[] {ProjectManager.class},
                (p, m, args) -> "getProject".equals(m.getName()) ? projectWithSeq : null);
    DiagramManager dm =
        (DiagramManager)
            Proxy.newProxyInstance(
                DiagramManager.class.getClassLoader(),
                new Class<?>[] {DiagramManager.class},
                (p, m, args) ->
                    "createDiagramElement".equals(m.getName()) ? createdShape.proxy : null);

    FakeFactory factory = new FakeFactory(project);
    VpWriteApiGateway gateway =
        new VpWriteApiGateway(
            new EdtExecutor(), () -> seqPm, () -> dm, () -> factory.proxy, new TextSanitizer());

    gateway.addDiagramNode(
        "seq-1", new AddDiagramNodeRequest("ll-1", 40, 40, 120, 300, null, null, null));

    assertThat(rootFrame.children).containsExactly(lifeline);
    assertThat(lifeline.parent).isSameAs(rootFrame);
  }

  @Test
  void shouldAttachUnparentedActorAndPreserveAlreadyParentedLifelineOnAddNode() {
    FakeProject project = new FakeProject();
    FakeDiagram seqDiag = project.addDiagram("seq-1", "Seq", "InteractionDiagram");
    FakeElement existingPkg = project.addElement("pkg-1", "Pkg", "Package", IPackage.class);
    FakeElement parentedLl =
        project.addElement(
            "ll-parented", "owned", "InteractionLifeLine", IInteractionLifeLine.class);
    existingPkg.addChild(parentedLl);
    FakeElement unparentedActor =
        project.addElement("act-1", "Customer", "InteractionActor", IInteractionActor.class);

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));

    gateway.addDiagramNode(
        seqDiag.id,
        new AddDiagramNodeRequest(unparentedActor.id, 40, 40, 80, 300, null, null, null));
    gateway.addDiagramNode(
        seqDiag.id, new AddDiagramNodeRequest(parentedLl.id, 200, 40, 120, 300, null, null, null));

    assertThat(seqDiag.rootFrame.children).containsExactly(unparentedActor);
    assertThat(unparentedActor.parent).isSameAs(seqDiag.rootFrame);
    assertThat(parentedLl.parent).isSameAs(existingPkg);
    assertThat(existingPkg.children).containsExactly(parentedLl);
  }

  @Test
  void shouldDetachLifelineAndActorFromExistingInteractionDiagramOnBatchRollback() {
    FakeProject project = new FakeProject();
    FakeDiagram seqDiag = project.addDiagram("seq-existing", "ExistingSeq", "InteractionDiagram");
    FakeElement preLl =
        project.addElement(
            "ll-pre", "PreLifeline", "InteractionLifeLine", IInteractionLifeLine.class);
    FakeElement preActor =
        project.addElement("act-pre", "PreActor", "InteractionActor", IInteractionActor.class);

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));

    // Place preLl and preActor onto existing InteractionDiagram, then force Phase 2 409 Ambiguous
    // by placing a temporary lifeline twice and wiring a Message without from_shape_id.
    List<BatchOperationRequest> ops =
        List.of(
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_ll",
                Map.of("diagram_id", seqDiag.id, "model_element_id", preLl.id)),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_act",
                Map.of("diagram_id", seqDiag.id, "model_element_id", preActor.id)),
            new BatchOperationRequest(
                "create_element",
                "dup_ll",
                Map.of("model_type", "InteractionLifeLine", "name", "Dup")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_dup1",
                Map.of("diagram_id", seqDiag.id, "model_element_id", "$ref:dup_ll")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_dup2",
                Map.of("diagram_id", seqDiag.id, "model_element_id", "$ref:dup_ll")),
            new BatchOperationRequest(
                "create_relationship",
                null,
                Map.of(
                    "relationship_type",
                    "Message",
                    "from_id",
                    "$ref:dup_ll",
                    "to_id",
                    preLl.id,
                    "diagram_id",
                    seqDiag.id)));

    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, ops)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(5);
              assertThat(be.getErrorResponse().isRolledBack()).isTrue();
            });

    assertThat(preLl.deleted).isFalse();
    assertThat(preActor.deleted).isFalse();
    assertThat(preLl.parent).isNull();
    assertThat(preActor.parent).isNull();
    assertThat(seqDiag.rootFrame.children).isEmpty();
    assertThat(seqDiag.shapes).isEmpty();
  }

  @Test
  void shouldNotCascadeDeletePreExistingLifelineOrActorWhenRollingBackNewInteractionDiagram() {
    FakeProject project = new FakeProject();
    FakeElement preLl =
        project.addElement(
            "ll-pre", "PreLifeline", "InteractionLifeLine", IInteractionLifeLine.class);
    FakeElement preActor =
        project.addElement("act-pre", "PreActor", "InteractionActor", IInteractionActor.class);

    VpWriteApiGateway gateway = newGateway(project, new FakeFactory(project));

    // Step 0 creates a new InteractionDiagram; Steps 1-2 place pre-existing unparented lifeline &
    // actor (attaching them to rootFrame); Step 6 fails in Phase 2, triggering reverse rollback.
    // Step 0's diagram.delete() cascade-deletes rootFrame children, so Steps 1-2 MUST detach first!
    List<BatchOperationRequest> ops =
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "seq",
                Map.of("diagram_type", "SequenceDiagram", "name", "RolledBackSeq")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_ll",
                Map.of("diagram_id", "$ref:seq", "model_element_id", preLl.id)),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_act",
                Map.of("diagram_id", "$ref:seq", "model_element_id", preActor.id)),
            new BatchOperationRequest(
                "create_element",
                "dup_ll",
                Map.of("model_type", "InteractionLifeLine", "name", "Dup")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_dup1",
                Map.of("diagram_id", "$ref:seq", "model_element_id", "$ref:dup_ll")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_dup2",
                Map.of("diagram_id", "$ref:seq", "model_element_id", "$ref:dup_ll")),
            new BatchOperationRequest(
                "create_relationship",
                null,
                Map.of(
                    "relationship_type",
                    "Message",
                    "from_id",
                    "$ref:dup_ll",
                    "to_id",
                    preLl.id,
                    "diagram_id",
                    "$ref:seq")));

    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, ops)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(6);
              assertThat(be.getErrorResponse().isRolledBack()).isTrue();
            });

    assertThat(project.diagrams).isEmpty();
    assertThat(preLl.deleted).isFalse();
    assertThat(preActor.deleted).isFalse();
    assertThat(preLl.parent).isNull();
    assertThat(preActor.parent).isNull();
    assertThat(project.elements).containsOnlyKeys("ll-pre", "act-pre");
  }

  private static VpWriteApiGateway newGateway(FakeProject project, FakeFactory factory) {
    AtomicInteger shapeSeq = new AtomicInteger(1);
    AtomicInteger diagSeq = new AtomicInteger(1);
    ProjectManager pm =
        (ProjectManager)
            Proxy.newProxyInstance(
                ProjectManager.class.getClassLoader(),
                new Class<?>[] {ProjectManager.class},
                (p, m, args) -> "getProject".equals(m.getName()) ? project.proxy : null);
    DiagramManager dm =
        (DiagramManager)
            Proxy.newProxyInstance(
                DiagramManager.class.getClassLoader(),
                new Class<?>[] {DiagramManager.class},
                (p, m, args) -> {
                  switch (m.getName()) {
                    case "createDiagram":
                      String dType = (String) args[0];
                      String dId = "new-diag-" + diagSeq.getAndIncrement();
                      return project.addDiagram(dId, "", dType).proxy;
                    case "createDiagramElement":
                      IDiagramUIModel diagProxy = (IDiagramUIModel) args[0];
                      IModelElement modelProxy = (IModelElement) args[1];
                      FakeDiagram fd = project.diagrams.get(diagProxy.getId());
                      FakeElement fe = project.elements.get(modelProxy.getId());
                      FakeShape shape =
                          new FakeShape(
                              "new-sh-" + shapeSeq.getAndIncrement(),
                              modelProxy.getModelType(),
                              fe,
                              fd);
                      if (fd != null) {
                        fd.shapes.add(shape);
                      }
                      if (fe != null) {
                        fe.diagramViews.add(shape);
                      }
                      return shape.proxy;
                    default:
                      return null;
                  }
                });
    return new VpWriteApiGateway(
        new EdtExecutor(), () -> pm, () -> dm, () -> factory.proxy, new TextSanitizer());
  }

  private static final class FakeProject {
    final Map<String, FakeElement> elements = new LinkedHashMap<>();
    final Map<String, FakeDiagram> diagrams = new LinkedHashMap<>();
    final List<String> deleteOrder = new ArrayList<>();
    final List<String> events = new ArrayList<>();
    final AtomicInteger txStarted = new AtomicInteger();
    final AtomicInteger txEnded = new AtomicInteger();
    final IProject proxy;

    FakeProject() {
      IProjectTransaction tx =
          (IProjectTransaction)
              Proxy.newProxyInstance(
                  IProjectTransaction.class.getClassLoader(),
                  new Class<?>[] {IProjectTransaction.class},
                  (p, m, args) -> {
                    if ("endTransaction".equals(m.getName())) {
                      txEnded.incrementAndGet();
                    }
                    return null;
                  });
      this.proxy =
          (IProject)
              Proxy.newProxyInstance(
                  IProject.class.getClassLoader(),
                  new Class<?>[] {IProject.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getModelElementById":
                        FakeElement found = elements.get(args[0]);
                        return found != null ? found.proxy : null;
                      case "allLevelModelElementIterator":
                        List<IModelElement> snapshot = new ArrayList<>();
                        for (FakeElement el : elements.values()) {
                          snapshot.add(el.proxy);
                        }
                        return snapshot.iterator();
                      case "getDiagramById":
                        FakeDiagram diag = diagrams.get(args[0]);
                        return diag != null ? diag.proxy : null;
                      case "startProjectTransaction":
                        txStarted.incrementAndGet();
                        return tx;
                      default:
                        return null;
                    }
                  });
    }

    FakeElement addElement(String id, String name, String modelType, Class<?> iface) {
      FakeElement el = new FakeElement(this, id, name, modelType, iface);
      elements.put(id, el);
      return el;
    }

    FakeDiagram addDiagram(String id, String name, String type) {
      FakeDiagram diag = new FakeDiagram(this, id, name, type);
      diagrams.put(id, diag);
      return diag;
    }
  }

  private static final class FakeDiagram {
    final FakeProject project;
    final String id;
    String name;
    final String type;
    String documentation = "";
    final FakeElement rootFrame;
    final List<FakeShape> shapes = new ArrayList<>();
    final List<FakeConnector> connectors = new ArrayList<>();
    boolean deleted;
    final IDiagramUIModel proxy;

    FakeDiagram(FakeProject project, String id, String name, String type) {
      this.project = project;
      this.id = id;
      this.name = name;
      this.type = type;
      this.rootFrame =
          "InteractionDiagram".equals(type)
              ? new FakeElement(project, "frame-" + id, "RootFrame", "Frame", IFrame.class)
              : null;
      Class<?>[] ifaces =
          "InteractionDiagram".equals(type)
              ? new Class<?>[] {IInteractionDiagramUIModel.class}
              : new Class<?>[] {IDiagramUIModel.class};
      this.proxy =
          (IDiagramUIModel)
              Proxy.newProxyInstance(
                  IDiagramUIModel.class.getClassLoader(),
                  ifaces,
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getName":
                        return this.name;
                      case "setName":
                        this.name = (String) args[0];
                        return null;
                      case "getDocumentation":
                        return this.documentation;
                      case "setDocumentation":
                        this.documentation = args[0] != null ? (String) args[0] : "";
                        return null;
                      case "getType":
                        return this.type;
                      case "getRootFrame":
                        return this.rootFrame != null ? this.rootFrame.proxy : null;
                      case "toShapeUIModelArray":
                        return shapes.stream().map(s -> s.proxy).toArray(IShapeUIModel[]::new);
                      case "toConnectorUIModelArray":
                        return connectors.stream()
                            .map(c -> c.proxy)
                            .toArray(IConnectorUIModel[]::new);
                      case "toDiagramElementArray":
                        List<IDiagramElement> all = new ArrayList<>();
                        for (FakeShape s : shapes) {
                          all.add(s.proxy);
                        }
                        for (FakeConnector c : connectors) {
                          all.add(c.proxy);
                        }
                        return all.toArray(new IDiagramElement[0]);
                      case "getDiagramElementById":
                        String targetId = (String) args[0];
                        for (FakeShape s : shapes) {
                          if (targetId.equals(s.id)) {
                            return s.proxy;
                          }
                        }
                        for (FakeConnector c : connectors) {
                          if (targetId.equals(c.id)) {
                            return c.proxy;
                          }
                        }
                        return null;
                      case "delete":
                        this.deleted = true;
                        project.diagrams.remove(this.id);
                        if (this.rootFrame != null) {
                          for (FakeElement child : new ArrayList<>(this.rootFrame.children)) {
                            child.proxy.delete();
                          }
                          this.rootFrame.children.clear();
                        }
                        project.events.add("deleteDiagram:" + this.id);
                        return null;
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        return null;
                    }
                  });
    }
  }

  private static final class FakeShape {
    final String id;
    final String shapeType;
    final FakeElement model;
    final FakeDiagram diagram;
    int x;
    int y;
    int width = 140;
    int height = 60;
    final List<FakeShape> children = new ArrayList<>();
    final IShapeUIModel proxy;

    FakeShape(String id, String shapeType, FakeElement model, FakeDiagram diagram) {
      this.id = id;
      this.shapeType = shapeType;
      this.model = model;
      this.diagram = diagram;
      this.proxy =
          (IShapeUIModel)
              Proxy.newProxyInstance(
                  IShapeUIModel.class.getClassLoader(),
                  new Class<?>[] {IShapeUIModel.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getShapeType":
                        return this.shapeType;
                      case "getModelElement":
                        return this.model != null ? this.model.proxy : null;
                      case "getDiagramUIModel":
                        return this.diagram != null ? this.diagram.proxy : null;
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
                        if (this.diagram != null) {
                          this.diagram.shapes.remove(this);
                        }
                        if (this.model != null) {
                          this.model.diagramViews.remove(this);
                        }
                        return null;
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        if (m.getReturnType() == int.class) {
                          return 0;
                        }
                        if (m.getReturnType() == boolean.class) {
                          return false;
                        }
                        return null;
                    }
                  });
    }
  }

  private static final class FakeConnector {
    final String id;
    final String shapeType;
    final FakeDiagram diagram;
    final IConnectorUIModel proxy;

    FakeConnector(String id, String shapeType, FakeDiagram diagram) {
      this.id = id;
      this.shapeType = shapeType;
      this.diagram = diagram;
      this.proxy =
          (IConnectorUIModel)
              Proxy.newProxyInstance(
                  IConnectorUIModel.class.getClassLoader(),
                  new Class<?>[] {IConnectorUIModel.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getShapeType":
                        return this.shapeType;
                      case "getDiagramUIModel":
                        return this.diagram != null ? this.diagram.proxy : null;
                      default:
                        return null;
                    }
                  });
    }
  }

  private static final class FakeElement {
    private static final Map<IModelElement, FakeElement> REGISTRY =
        new java.util.IdentityHashMap<>();

    final FakeProject project;
    final String id;
    String name;
    final String modelType;
    String documentation = "";
    String htmlDocumentation = "";
    FakeElement parent;
    final List<FakeElement> children = new ArrayList<>();
    final List<FakeShape> diagramViews = new ArrayList<>();
    final List<IDiagramUIModel> subDiagrams = new ArrayList<>();
    final List<ISimpleRelationship> fromRelationships = new ArrayList<>();
    final List<ISimpleRelationship> toRelationships = new ArrayList<>();
    final List<IRelationshipEnd> fromEnds = new ArrayList<>();
    final List<IRelationshipEnd> toEnds = new ArrayList<>();
    IModelElement from;
    IModelElement to;
    IBPMessage attachedMessage;
    boolean deleted;
    boolean throwStackOverflowOnDelete;
    final IModelElement proxy;

    FakeElement(FakeProject project, String id, String name, String modelType, Class<?> iface) {
      this.project = project;
      this.id = id;
      this.name = name;
      this.modelType = modelType;
      this.proxy =
          (IModelElement)
              Proxy.newProxyInstance(
                  iface.getClassLoader(),
                  new Class<?>[] {iface},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getName":
                        return this.name;
                      case "setName":
                        this.name = (String) args[0];
                        return null;
                      case "getModelType":
                        return this.modelType;
                      case "getDocumentation":
                        return this.documentation;
                      case "setDocumentation":
                        this.documentation = (String) args[0];
                        return null;
                      case "getHTMLDocumentation":
                        return this.htmlDocumentation;
                      case "setHTMLDocumentation":
                        this.htmlDocumentation = (String) args[0];
                        return null;
                      case "toStereotypeModelArray":
                        return new IStereotype[0];
                      case "getParent":
                        return this.parent != null ? this.parent.proxy : null;
                      case "addInteractionLifeLine":
                      case "addInteractionActor":
                        FakeElement addedChild = REGISTRY.get((IModelElement) args[0]);
                        if (addedChild != null) {
                          addChild(addedChild);
                        }
                        return null;
                      case "removeInteractionLifeLine":
                      case "removeInteractionActor":
                        FakeElement removedChild = REGISTRY.get((IModelElement) args[0]);
                        if (removedChild != null) {
                          this.children.remove(removedChild);
                          if (removedChild.parent == this) {
                            removedChild.parent = null;
                          }
                        }
                        return null;
                      case "getMessage":
                        return this.attachedMessage;
                      case "setMessage":
                        this.attachedMessage = (IBPMessage) args[0];
                        return null;
                      case "toChildArray":
                        return this.children.stream()
                            .map(c -> c.proxy)
                            .toArray(IModelElement[]::new);
                      case "getDiagramElements":
                        return this.diagramViews.stream()
                            .map(v -> v.proxy)
                            .toArray(IDiagramElement[]::new);
                      case "toSubDiagramArray":
                        return this.subDiagrams.toArray(new IDiagramUIModel[0]);
                      case "removeSubDiagram":
                        IDiagramUIModel removed = (IDiagramUIModel) args[0];
                        this.subDiagrams.remove(removed);
                        project.events.add("removeSubDiagram:" + this.id + ":" + removed.getId());
                        return null;
                      case "toFromRelationshipArray":
                        return this.fromRelationships.toArray(new ISimpleRelationship[0]);
                      case "toToRelationshipArray":
                        return this.toRelationships.toArray(new ISimpleRelationship[0]);
                      case "toFromRelationshipEndArray":
                        return this.fromEnds.toArray(new IRelationshipEnd[0]);
                      case "toToRelationshipEndArray":
                        return this.toEnds.toArray(new IRelationshipEnd[0]);
                      case "setFrom":
                        this.from = (IModelElement) args[0];
                        if (p instanceof ISimpleRelationship) {
                          FakeElement fromEl = REGISTRY.get(this.from);
                          if (fromEl != null
                              && !fromEl.fromRelationships.contains((ISimpleRelationship) p)) {
                            fromEl.fromRelationships.add((ISimpleRelationship) p);
                          }
                        }
                        return null;
                      case "getFrom":
                        return this.from;
                      case "setTo":
                        this.to = (IModelElement) args[0];
                        if (p instanceof ISimpleRelationship) {
                          FakeElement toEl = REGISTRY.get(this.to);
                          if (toEl != null
                              && !toEl.toRelationships.contains((ISimpleRelationship) p)) {
                            toEl.toRelationships.add((ISimpleRelationship) p);
                          }
                        }
                        return null;
                      case "getTo":
                        return this.to;
                      case "delete":
                        if (this.throwStackOverflowOnDelete) {
                          throw new StackOverflowError(
                              "simulated VP 18.1 cyclic generalization SOE");
                        }
                        this.deleted = true;
                        project.elements.remove(this.id);
                        project.deleteOrder.add(this.id);
                        if (p instanceof ISimpleRelationship) {
                          FakeElement fromEl = REGISTRY.get(this.from);
                          if (fromEl != null) {
                            fromEl.fromRelationships.remove(p);
                          }
                          FakeElement toEl = REGISTRY.get(this.to);
                          if (toEl != null) {
                            toEl.toRelationships.remove(p);
                          }
                        }
                        return null;
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        if (m.getReturnType() == boolean.class) {
                          return false;
                        }
                        if (m.getReturnType() == int.class) {
                          return 0;
                        }
                        return null;
                    }
                  });
      REGISTRY.put(this.proxy, this);
    }

    void addChild(FakeElement child) {
      child.parent = this;
      this.children.add(child);
    }

    void connectSimple(FakeElement fromEl, FakeElement toEl) {
      this.from = fromEl.proxy;
      this.to = toEl.proxy;
      fromEl.fromRelationships.add((ISimpleRelationship) this.proxy);
      toEl.toRelationships.add((ISimpleRelationship) this.proxy);
    }

    void connectEnd(FakeElement fromEl, FakeElement toEl) {
      this.from = fromEl.proxy;
      this.to = toEl.proxy;
      IEndRelationship endRel = (IEndRelationship) this.proxy;
      IRelationshipEnd fromEnd = relationshipEndProxy(fromEl.proxy, endRel);
      IRelationshipEnd toEnd = relationshipEndProxy(toEl.proxy, endRel);
      fromEl.fromEnds.add(fromEnd);
      toEl.toEnds.add(toEnd);
    }

    private static IRelationshipEnd relationshipEndProxy(
        IModelElement endpoint, IEndRelationship rel) {
      return (IRelationshipEnd)
          Proxy.newProxyInstance(
              IRelationshipEnd.class.getClassLoader(),
              new Class<?>[] {IRelationshipEnd.class},
              (p, m, args) -> {
                if ("getModelElement".equals(m.getName())) {
                  return endpoint;
                }
                if ("getEndRelationship".equals(m.getName())) {
                  return rel;
                }
                return null;
              });
    }
  }

  private static final class FakeFactory {
    final AtomicInteger seq = new AtomicInteger(1);
    final AtomicInteger createCalls = new AtomicInteger(0);
    final List<FakeElement> createdElements = new ArrayList<>();
    final VpWriteApiGateway.ModelElementFactory proxy;

    FakeFactory(FakeProject project) {
      this.proxy =
          (VpWriteApiGateway.ModelElementFactory)
              Proxy.newProxyInstance(
                  VpWriteApiGateway.ModelElementFactory.class.getClassLoader(),
                  new Class<?>[] {VpWriteApiGateway.ModelElementFactory.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "createClass":
                        return make(project, "Class", IClass.class);
                      case "createPackage":
                        return make(project, "Package", IPackage.class);
                      case "createGeneralization":
                        return make(project, "Generalization", IGeneralization.class);
                      case "createDependency":
                        return make(project, "Dependency", IDependency.class);
                      case "createAssociation":
                        return make(project, "Association", IAssociation.class);
                      case "createInteractionLifeLine":
                        return make(project, "InteractionLifeLine", IInteractionLifeLine.class);
                      case "createInteractionActor":
                        return make(project, "InteractionActor", IInteractionActor.class);
                      case "createMessage":
                        return make(project, "Message", IMessage.class);
                      default:
                        throw new UnsupportedOperationException("Unexpected factory call: " + m);
                    }
                  });
    }

    private <T extends IModelElement> T make(
        FakeProject project, String modelType, Class<T> iface) {
      createCalls.incrementAndGet();
      FakeElement el = project.addElement("new-" + seq.getAndIncrement(), "", modelType, iface);
      createdElements.add(el);
      return iface.cast(el.proxy);
    }
  }
}
