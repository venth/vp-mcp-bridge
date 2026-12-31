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
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.property.ITransitFromProperty;
import com.vp.plugin.model.property.ITransitToProperty;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayBatchMutateTest {

  @Test
  void phase1RejectsEmptyAndOversizedAndDisallowedOperationsWithZeroMutations() {
    FakeProjectEnv env = new FakeProjectEnv();
    VpWriteApiGateway gateway = env.buildGateway();

    // Empty batch
    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, List.of())))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(400);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("invalid_batch");
              assertThat(be.getErrorResponse().isRolledBack()).isFalse();
            });

    // > 100 operations
    List<BatchOperationRequest> tooMany = new ArrayList<>();
    for (int i = 0; i < 101; i++) {
      tooMany.add(
          new BatchOperationRequest(
              "create_element", null, Map.of("model_type", "Class", "name", "C" + i)));
    }
    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, tooMany)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(400);
              assertThat(be.getErrorResponse().getCode()).isEqualTo("invalid_batch");
            });

    // Disallowed destructive & save operations
    for (String disallowed :
        List.of(
            "delete_element",
            "delete_diagram",
            "remove_from_diagram",
            "delete_traceability_link",
            "save_project")) {
      List<BatchOperationRequest> ops =
          List.of(
              new BatchOperationRequest(
                  "create_element", "c1", Map.of("model_type", "Class", "name", "Order")),
              new BatchOperationRequest(disallowed, null, Map.of()));
      assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, ops)))
          .isInstanceOf(VpBatchExecutionException.class)
          .satisfies(
              ex -> {
                VpBatchExecutionException be = (VpBatchExecutionException) ex;
                assertThat(be.getHttpStatus()).isEqualTo(400);
                assertThat(be.getErrorResponse().getCode()).isEqualTo("disallowed_operation");
                assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(1);
                assertThat(be.getErrorResponse().getOp()).isEqualTo(disallowed);
                assertThat(be.getErrorResponse().isRolledBack()).isFalse();
              });
    }

    // Verify zero transactions or mutations occurred
    assertThat(env.transactionCount.get()).isZero();
    assertThat(env.elementsById).isEmpty();
    assertThat(env.diagramsById).isEmpty();
  }

  @Test
  void phase1RejectsInvalidAliasesRefsKindMismatchesMissingIdsAndInvalidParams() {
    FakeProjectEnv env = new FakeProjectEnv();
    FakeElement existingCls = env.addExistingElement("cls-1", "ExistingClass", "Class");
    FakeDiagram existingDiag = env.addExistingDiagram("diag-1", "ExistingDiag", "ClassDiagram");
    VpWriteApiGateway gateway = env.buildGateway();

    // Invalid alias syntax
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_element", "1invalid", Map.of("model_type", "Class", "name", "A"))),
        0,
        "invalid_alias");

    // Duplicate alias
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_element", "dup", Map.of("model_type", "Class", "name", "A")),
            new BatchOperationRequest(
                "create_element", "dup", Map.of("model_type", "Class", "name", "B"))),
        1,
        "invalid_alias");

    // Alias on disallowed ops: update_element, layout_diagram, link_subdiagram, transit link
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "update_element", "u1", Map.of("element_id", existingCls.id, "name", "Renamed"))),
        0,
        "invalid_alias");
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "layout_diagram", "l1", Map.of("diagram_id", existingDiag.id))),
        0,
        "invalid_alias");
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "link_subdiagram",
                "s1",
                Map.of("element_id", existingCls.id, "diagram_id", existingDiag.id))),
        0,
        "invalid_alias");
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_element", "c2", Map.of("model_type", "Class", "name", "Other")),
            new BatchOperationRequest(
                "create_traceability_link",
                "t1",
                Map.of("source_id", existingCls.id, "target_id", "$ref:c2", "kind", "transit"))),
        1,
        "invalid_alias");

    // Forward reference
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "add_node_to_diagram",
                null,
                Map.of("diagram_id", existingDiag.id, "model_element_id", "$ref:later")),
            new BatchOperationRequest(
                "create_element", "later", Map.of("model_type", "Class", "name", "Later"))),
        0,
        "invalid_ref");

    // Self-reference
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_element",
                "self_pkg",
                Map.of("model_type", "Package", "name", "P", "parent_id", "$ref:self_pkg"))),
        0,
        "invalid_ref");

    // Missing alias
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "add_node_to_diagram",
                null,
                Map.of("diagram_id", existingDiag.id, "model_element_id", "$ref:ghost"))),
        0,
        "invalid_ref");

    // Ref kind mismatch: diagram alias passed as model_element_id
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "d1",
                Map.of("diagram_type", "ClassDiagram", "name", "MyClassDiag")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                null,
                Map.of("diagram_id", "$ref:d1", "model_element_id", "$ref:d1"))),
        1,
        "ref_kind_mismatch");

    // Missing literal ID
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_element", "c1", Map.of("model_type", "Class", "name", "A")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                null,
                Map.of("diagram_id", "nonexistent-diag", "model_element_id", "$ref:c1"))),
        1,
        "not_found");

    // Transit link with name forbidden + self-link forbidden
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_element", "c1", Map.of("model_type", "Class", "name", "A")),
            new BatchOperationRequest(
                "create_traceability_link",
                null,
                Map.of(
                    "source_id", existingCls.id,
                    "target_id", "$ref:c1",
                    "kind", "transit",
                    "name", "illegal"))),
        1,
        "validation_error");
    assertBatch400(
        gateway,
        List.of(
            new BatchOperationRequest(
                "create_element", "c1", Map.of("model_type", "Class", "name", "A")),
            new BatchOperationRequest(
                "create_traceability_link",
                null,
                Map.of("source_id", "$ref:c1", "target_id", "$ref:c1", "kind", "trace"))),
        1,
        "validation_error");

    // Zero mutations across all failed Phase 1 validations
    assertThat(env.transactionCount.get()).isZero();
    assertThat(env.elementsById).containsOnlyKeys("cls-1");
    assertThat(env.diagramsById).containsOnlyKeys("diag-1");
  }

  @Test
  void dryRunValidatesMultiStepPlanWithZeroMutations() {
    FakeProjectEnv env = new FakeProjectEnv();
    VpWriteApiGateway gateway = env.buildGateway();

    List<BatchOperationRequest> ops =
        List.of(
            new BatchOperationRequest(
                "create_diagram", "d1", Map.of("diagram_type", "ClassDiagram", "name", "Domain")),
            new BatchOperationRequest(
                "create_element", "pkg", Map.of("model_type", "Package", "name", "Orders")),
            new BatchOperationRequest(
                "create_element",
                "c1",
                Map.of("model_type", "Class", "name", "Order", "parent_id", "$ref:pkg")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s1",
                Map.of("diagram_id", "$ref:d1", "model_element_id", "$ref:c1")),
            new BatchOperationRequest(
                "layout_diagram", null, Map.of("diagram_id", "$ref:d1", "layout_type", "auto")));

    BatchMutateResultDto res = gateway.batchMutate(new BatchMutateRequest(true, ops));

    assertThat(res.isDryRun()).isTrue();
    assertThat(res.isValidated()).isTrue();
    assertThat(res.getOperationCount()).isEqualTo(5);
    assertThat(res.getExecutedCount()).isZero();
    assertThat(res.getAliases()).isEmpty();
    assertThat(res.getResults()).isEmpty();
    assertThat(env.transactionCount.get()).isZero();
    assertThat(env.projectModified.get()).isFalse();
    assertThat(env.diagramsById).isEmpty();
    assertThat(env.elementsById).isEmpty();
  }

  @Test
  void phase2ExecutesAllOperationsAndSubstitutesNestedAndArrayRefs() {
    FakeProjectEnv env = new FakeProjectEnv();
    VpWriteApiGateway gateway = env.buildGateway();

    List<BatchOperationRequest> ops =
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "seq",
                Map.of("diagram_type", "SequenceDiagram", "name", "CheckoutFlow")),
            new BatchOperationRequest(
                "create_element", "pkg", Map.of("model_type", "Package", "name", "Billing")),
            new BatchOperationRequest(
                "create_element",
                "order",
                Map.of("model_type", "Class", "name", "Order", "parent_id", "$ref:pkg")),
            new BatchOperationRequest(
                "create_element",
                "money",
                Map.of("model_type", "Class", "name", "Money", "parent_id", "$ref:pkg")),
            new BatchOperationRequest(
                "create_element",
                "attr_total",
                Map.of(
                    "model_type",
                    "Attribute",
                    "name",
                    "total",
                    "parent_id",
                    "$ref:order",
                    "attribute",
                    Map.of("visibility", "private", "type_id", "$ref:money"))),
            new BatchOperationRequest(
                "create_element",
                "op_pay",
                Map.of(
                    "model_type",
                    "Operation",
                    "name",
                    "pay",
                    "parent_id",
                    "$ref:order",
                    "operation",
                    Map.of(
                        "visibility",
                        "public",
                        "return_type_id",
                        "$ref:money",
                        "parameters",
                        List.of(Map.of("name", "amount", "type_id", "$ref:money"))))),
            new BatchOperationRequest(
                "create_element",
                "ll1",
                Map.of(
                    "model_type",
                    "InteractionLifeLine",
                    "name",
                    "orderSvc",
                    "base_classifier_id",
                    "$ref:order")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s_ll1",
                Map.of("diagram_id", "$ref:seq", "model_element_id", "$ref:ll1", "x", 50, "y", 40)),
            new BatchOperationRequest(
                "create_combined_fragment",
                "cf1",
                Map.of(
                    "diagram_id",
                    "$ref:seq",
                    "name",
                    "Guard",
                    "operator",
                    "alt",
                    "operands",
                    List.of(Map.of("name", "valid", "guard", "[ok]")),
                    "covered_lifeline_ids",
                    List.of("$ref:ll1"))),
            new BatchOperationRequest(
                "link_subdiagram",
                null,
                Map.of("element_id", "$ref:order", "diagram_id", "$ref:seq")),
            new BatchOperationRequest(
                "create_traceability_link",
                "tr1",
                Map.of(
                    "source_id",
                    "$ref:order",
                    "target_id",
                    "$ref:money",
                    "kind",
                    "trace",
                    "name",
                    "uses_currency")),
            new BatchOperationRequest(
                "create_diagram",
                "cls_diag",
                Map.of("diagram_type", "ClassDiagram", "name", "DomainClasses")),
            new BatchOperationRequest(
                "layout_diagram",
                null,
                Map.of("diagram_id", "$ref:cls_diag", "layout_type", "auto")));

    BatchMutateResultDto res = gateway.batchMutate(new BatchMutateRequest(false, ops));

    assertThat(res.isDryRun()).isFalse();
    assertThat(res.isValidated()).isTrue();
    assertThat(res.getOperationCount()).isEqualTo(13);
    assertThat(res.getExecutedCount()).isEqualTo(13);
    assertThat(res.getAliases())
        .containsKeys(
            "seq",
            "cls_diag",
            "pkg",
            "order",
            "money",
            "attr_total",
            "op_pay",
            "ll1",
            "s_ll1",
            "cf1",
            "tr1");
    assertThat(res.getResults()).hasSize(13);
    // CombinedFragment result exposes diagram_element_id
    Map<String, Object> cfResult = res.getResults().get(8).getResult();
    assertThat(cfResult).containsKey("diagram_element_id");
    assertThat(cfResult).containsKey("element_id");
    assertThat(res.getResults().get(8).getId()).isEqualTo(res.getAliases().get("cf1"));
    // Verify nested type_id substitution on attribute & operation
    FakeElement attrElem = env.elementsById.get(res.getAliases().get("attr_total"));
    FakeElement moneyElem = env.elementsById.get(res.getAliases().get("money"));
    assertThat(attrElem.attrTypeModel).isSameAs(moneyElem.proxy);
    // Verify covered_lifeline_ids substitution on combined fragment
    FakeElement cfElem = env.elementsById.get(res.getAliases().get("cf1"));
    FakeElement llElem = env.elementsById.get(res.getAliases().get("ll1"));
    assertThat(cfElem.coveredLifelines).containsExactly(llElem.proxy);
  }

  @Test
  void phase2FailureRollsBackInReverseOrderAndPreservesPreExistingLinksAndElements() {
    FakeProjectEnv env = new FakeProjectEnv();
    FakeElement preExistingA = env.addExistingElement("pre-a", "PreA", "Class");
    FakeElement preExistingB = env.addExistingElement("pre-b", "PreB", "Class");
    // Pre-existing transit link pre-a -> pre-b MUST survive rollback!
    preExistingA.transitTo.add(preExistingB.proxy);
    preExistingB.transitFrom.add(preExistingA.proxy);

    FakeDiagram preDiag = env.addExistingDiagram("pre-diag", "PreDiag", "ClassDiagram");
    // Pre-existing subdiagram link on pre-a -> pre-diag MUST survive rollback!
    preExistingA.subDiagrams.add(preDiag.proxy);
    // Pre-existing shape on preDiag to test update_diagram_element rollback
    FakeShape preShape = preDiag.addShape("pre-shape", preExistingA.proxy, 10, 20, 100, 50);

    VpWriteApiGateway gateway = env.buildGateway();

    // Steps 0..8 succeed; step 9 fails with 409 Conflict because preExistingA has TWO shapes on d1
    // (one created at step 6, one at step 7) and create_relationship omits from_shape_id!
    List<BatchOperationRequest> ops =
        List.of(
            new BatchOperationRequest(
                "create_diagram", "d1", Map.of("diagram_type", "ClassDiagram", "name", "TempDiag")),
            new BatchOperationRequest(
                "create_element", "c1", Map.of("model_type", "Class", "name", "TempClass")),
            new BatchOperationRequest(
                "update_element",
                null,
                Map.of(
                    "element_id",
                    preExistingA.id,
                    "name",
                    "RenamedPreA",
                    "documentation",
                    "New doc",
                    "add_stereotypes",
                    List.of("temp_stereo"),
                    "set_tagged_values",
                    Map.of("owner", "batch"))),
            new BatchOperationRequest(
                "update_diagram_element",
                null,
                Map.of(
                    "diagram_id",
                    preDiag.id,
                    "diagram_element_id",
                    preShape.id,
                    "x",
                    300,
                    "y",
                    400)),
            new BatchOperationRequest(
                "link_subdiagram",
                null,
                Map.of("element_id", preExistingA.id, "diagram_id", "$ref:d1")),
            new BatchOperationRequest(
                "create_traceability_link",
                null,
                Map.of(
                    "source_id", preExistingA.id, "target_id", preExistingB.id, "kind", "transit")),
            new BatchOperationRequest(
                "create_traceability_link",
                "new_tr",
                Map.of("source_id", preExistingA.id, "target_id", "$ref:c1", "kind", "trace")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s1",
                Map.of("diagram_id", "$ref:d1", "model_element_id", preExistingA.id)),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s2",
                Map.of("diagram_id", "$ref:d1", "model_element_id", preExistingA.id)),
            new BatchOperationRequest(
                "create_relationship",
                null,
                Map.of(
                    "relationship_type",
                    "Association",
                    "from_id",
                    preExistingA.id,
                    "to_id",
                    "$ref:c1",
                    "diagram_id",
                    "$ref:d1")));

    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, ops)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(9);
              assertThat(be.getErrorResponse().getOp()).isEqualTo("create_relationship");
              assertThat(be.getErrorResponse().isRolledBack()).isTrue();
              assertThat(be.getErrorResponse().getRollbackWarnings()).isNull();
            });

    // Created diagram and created element were deleted
    assertThat(env.diagramsById).containsOnlyKeys("pre-diag");
    assertThat(env.elementsById).containsOnlyKeys("pre-a", "pre-b");

    // Pre-existing element A was NOT deleted and had its name/doc/stereotypes/tags restored
    assertThat(preExistingA.deleted.get()).isFalse();
    assertThat(preExistingA.name).isEqualTo("PreA");
    assertThat(preExistingA.documentation).isEmpty();
    assertThat(preExistingA.stereotypes).isEmpty();
    assertThat(preExistingA.taggedValues).isEmpty();

    // Pre-existing shape bounds restored
    assertThat(preShape.x).isEqualTo(10);
    assertThat(preShape.y).isEqualTo(20);

    // Pre-existing transit link pre-a -> pre-b was NOT deleted!
    assertThat(preExistingA.transitTo).containsExactly(preExistingB.proxy);
    assertThat(preExistingB.transitFrom).containsExactly(preExistingA.proxy);

    // Newly linked subdiagram d1 was unlinked, while pre-existing pre-diag link remains!
    assertThat(preExistingA.subDiagrams).containsExactly(preDiag.proxy);

    // Newly created trace link pre-a -> c1 was deleted!
    assertThat(preExistingA.fromSimpleRels).isEmpty();
  }

  @Test
  void phase2FailureAfterLayoutDiagramReportsRollbackWarnings() {
    FakeProjectEnv env = new FakeProjectEnv();
    FakeElement existingA = env.addExistingElement("a", "A", "Class");
    FakeElement existingB = env.addExistingElement("b", "B", "Class");
    VpWriteApiGateway gateway = env.buildGateway();

    List<BatchOperationRequest> ops =
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "d1",
                Map.of("diagram_type", "ClassDiagram", "name", "LayoutWarn")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s1",
                Map.of("diagram_id", "$ref:d1", "model_element_id", existingA.id)),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "s2",
                Map.of("diagram_id", "$ref:d1", "model_element_id", existingA.id)),
            new BatchOperationRequest(
                "layout_diagram", null, Map.of("diagram_id", "$ref:d1", "layout_type", "auto")),
            new BatchOperationRequest(
                "create_relationship",
                null,
                Map.of(
                    "relationship_type",
                    "Association",
                    "from_id",
                    existingA.id,
                    "to_id",
                    existingB.id,
                    "diagram_id",
                    "$ref:d1")));

    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, ops)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(409);
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(4);
              assertThat(be.getErrorResponse().isRolledBack()).isFalse();
              assertThat(be.getErrorResponse().getRollbackWarnings())
                  .hasSize(1)
                  .first()
                  .asString()
                  .contains("layout_diagram");
            });

    // Diagram and views were still cleaned up despite layout warning
    assertThat(env.diagramsById).isEmpty();
    assertThat(existingA.deleted.get()).isFalse();
  }

  private static void assertBatch400(
      VpWriteApiGateway gateway,
      List<BatchOperationRequest> ops,
      int expectedStep,
      String expectedCode) {
    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, ops)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getHttpStatus()).isEqualTo(400);
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(expectedStep);
              assertThat(be.getErrorResponse().getCode()).isEqualTo(expectedCode);
              assertThat(be.getErrorResponse().isRolledBack()).isFalse();
            });
  }

  // ---- Lightweight Proxy-Backed Fake VP Project Environment ----

  private static final class FakeProjectEnv {
    final Map<String, FakeElement> elementsById = new LinkedHashMap<>();
    final Map<String, FakeDiagram> diagramsById = new LinkedHashMap<>();
    final AtomicInteger idSeq = new AtomicInteger(1);
    final AtomicInteger transactionCount = new AtomicInteger(0);
    final AtomicBoolean projectModified = new AtomicBoolean(false);

    FakeElement addExistingElement(String id, String name, String modelType) {
      FakeElement elem = new FakeElement(this, id, name, modelType);
      elementsById.put(id, elem);
      return elem;
    }

    FakeDiagram addExistingDiagram(String id, String name, String type) {
      FakeDiagram diag = new FakeDiagram(this, id, name, type);
      diagramsById.put(id, diag);
      return diag;
    }

    VpWriteApiGateway buildGateway() {
      IProject project =
          (IProject)
              Proxy.newProxyInstance(
                  IProject.class.getClassLoader(),
                  new Class<?>[] {IProject.class},
                  (proxy, method, args) -> {
                    switch (method.getName()) {
                      case "getName":
                        return "BatchTestProject";
                      case "isModified":
                        return projectModified.get();
                      case "getModelElementById":
                        FakeElement found = elementsById.get(args[0]);
                        return found != null && !found.deleted.get() ? found.proxy : null;
                      case "allLevelModelElementIterator":
                        List<IModelElement> list = new ArrayList<>();
                        for (FakeElement e : elementsById.values()) {
                          if (!e.deleted.get()) {
                            list.add(e.proxy);
                          }
                        }
                        return list.iterator();
                      case "getDiagramById":
                        FakeDiagram d = diagramsById.get(args[0]);
                        return d != null && !d.deleted.get() ? d.proxy : null;
                      case "toDiagramArray":
                        List<IDiagramUIModel> diags = new ArrayList<>();
                        for (FakeDiagram fd : diagramsById.values()) {
                          if (!fd.deleted.get()) {
                            diags.add(fd.proxy);
                          }
                        }
                        return diags.toArray(new IDiagramUIModel[0]);
                      case "startProjectTransaction":
                        transactionCount.incrementAndGet();
                        projectModified.set(true);
                        return (IProjectTransaction)
                            Proxy.newProxyInstance(
                                IProjectTransaction.class.getClassLoader(),
                                new Class<?>[] {IProjectTransaction.class},
                                (txProxy, txMethod, txArgs) -> null);
                      default:
                        return defaultReturn(method.getReturnType());
                    }
                  });

      ProjectManager pm =
          (ProjectManager)
              Proxy.newProxyInstance(
                  ProjectManager.class.getClassLoader(),
                  new Class<?>[] {ProjectManager.class},
                  (proxy, method, args) -> "getProject".equals(method.getName()) ? project : null);

      DiagramManager dm =
          (DiagramManager)
              Proxy.newProxyInstance(
                  DiagramManager.class.getClassLoader(),
                  new Class<?>[] {DiagramManager.class},
                  (proxy, method, args) -> {
                    switch (method.getName()) {
                      case "createDiagram":
                        String diagType = (String) args[0];
                        String dId = "diag-" + idSeq.getAndIncrement();
                        FakeDiagram fd = new FakeDiagram(this, dId, "", diagType);
                        diagramsById.put(dId, fd);
                        return fd.proxy;
                      case "createDiagramElement":
                        FakeDiagram targetDiag = findFakeDiagram((IDiagramUIModel) args[0]);
                        IModelElement model = (IModelElement) args[1];
                        String sId = "shape-" + idSeq.getAndIncrement();
                        return targetDiag.addShape(sId, model, 0, 0, 140, 60).proxy;
                      case "createConnector":
                        FakeDiagram connDiag = findFakeDiagram((IDiagramUIModel) args[0]);
                        IModelElement rel = (IModelElement) args[1];
                        IDiagramElement fromShape = (IDiagramElement) args[2];
                        IDiagramElement toShape = (IDiagramElement) args[3];
                        String cId = "conn-" + idSeq.getAndIncrement();
                        return connDiag.addConnector(cId, rel, fromShape, toShape).proxy;
                      case "autoLayout":
                      case "layout":
                      case "openAndLayoutDiagram":
                        return null;
                      default:
                        return defaultReturn(method.getReturnType());
                    }
                  });

      VpWriteApiGateway.ModelElementFactory factory =
          (VpWriteApiGateway.ModelElementFactory)
              Proxy.newProxyInstance(
                  VpWriteApiGateway.ModelElementFactory.class.getClassLoader(),
                  new Class<?>[] {VpWriteApiGateway.ModelElementFactory.class},
                  (proxy, method, args) -> {
                    switch (method.getName()) {
                      case "createPackage":
                        return createElem("Package");
                      case "createClass":
                        return createElem("Class");
                      case "createAttribute":
                        return createElem("Attribute");
                      case "createOperation":
                        return createElem("Operation");
                      case "createParameter":
                        return createElem("Parameter");
                      case "createInteractionLifeLine":
                        return createElem("InteractionLifeLine");
                      case "createCombinedFragment":
                        return createElem("CombinedFragment");
                      case "createInteractionOperand":
                        return createElem("InteractionOperand");
                      case "createInteractionConstraint":
                        return createInteractionConstraint();
                      case "createAssociation":
                        return createElem("Association");
                      case "createDependency":
                        return createElem("Dependency");
                      case "createTaggedValueContainer":
                        return createTaggedValueContainer(new LinkedHashMap<>());
                      default:
                        throw new UnsupportedOperationException("Factory: " + method.getName());
                    }
                  });

      return new VpWriteApiGateway(
          new EdtExecutor(), () -> pm, () -> dm, () -> factory, new TextSanitizer());
    }

    private FakeDiagram findFakeDiagram(IDiagramUIModel proxy) {
      for (FakeDiagram d : diagramsById.values()) {
        if (d.proxy == proxy) {
          return d;
        }
      }
      throw new IllegalStateException("Diagram proxy not registered");
    }

    private IModelElement createElem(String modelType) {
      String id = modelType.toLowerCase() + "-" + idSeq.getAndIncrement();
      FakeElement elem = new FakeElement(this, id, "", modelType);
      elementsById.put(id, elem);
      return elem.proxy;
    }

    private IInteractionConstraint createInteractionConstraint() {
      String[] constraint = {""};
      return (IInteractionConstraint)
          Proxy.newProxyInstance(
              IInteractionConstraint.class.getClassLoader(),
              new Class<?>[] {IInteractionConstraint.class},
              (proxy, method, args) -> {
                if ("setConstraint".equals(method.getName())) {
                  constraint[0] = (String) args[0];
                  return null;
                }
                if ("getConstraint".equals(method.getName())) {
                  return constraint[0];
                }
                return defaultReturn(method.getReturnType());
              });
    }
  }

  private static ITaggedValueContainer createTaggedValueContainer(Map<String, String> backing) {
    return (ITaggedValueContainer)
        Proxy.newProxyInstance(
            ITaggedValueContainer.class.getClassLoader(),
            new Class<?>[] {ITaggedValueContainer.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getTaggedValueByName":
                  String key = (String) args[0];
                  return backing.containsKey(key) ? createTaggedValue(backing, key) : null;
                case "createTaggedValue":
                  return createTaggedValue(backing, null);
                case "removeTaggedValue":
                  ITaggedValue tv = (ITaggedValue) args[0];
                  if (tv != null) {
                    backing.remove(tv.getName());
                  }
                  return null;
                case "toTaggedValueArray":
                  List<ITaggedValue> arr = new ArrayList<>();
                  for (String k : backing.keySet()) {
                    arr.add(createTaggedValue(backing, k));
                  }
                  return arr.toArray(new ITaggedValue[0]);
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static ITaggedValue createTaggedValue(Map<String, String> backing, String initialKey) {
    String[] keyHolder = {initialKey};
    return (ITaggedValue)
        Proxy.newProxyInstance(
            ITaggedValue.class.getClassLoader(),
            new Class<?>[] {ITaggedValue.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getName":
                  return keyHolder[0];
                case "setName":
                  keyHolder[0] = (String) args[0];
                  backing.putIfAbsent(keyHolder[0], "");
                  return null;
                case "setValue":
                  if (keyHolder[0] != null) {
                    backing.put(keyHolder[0], args[0] != null ? args[0].toString() : "");
                  }
                  return null;
                case "getValueAsText":
                case "getValueAsString":
                case "getValue":
                  return keyHolder[0] != null ? backing.get(keyHolder[0]) : null;
                case "getType":
                  return ITaggedValue.TYPE_STRING;
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static final class FakeElement {
    final FakeProjectEnv env;
    final String id;
    String name;
    final String modelType;
    String documentation = "";
    String htmlDocumentation = "";
    final List<String> stereotypes = new ArrayList<>();
    final Map<String, String> taggedValues = new LinkedHashMap<>();
    ITaggedValueContainer taggedValueContainer;
    final List<IModelElement> children = new ArrayList<>();
    IModelElement parent;
    final List<IDiagramUIModel> subDiagrams = new ArrayList<>();
    final List<IModelElement> transitTo = new ArrayList<>();
    final List<IModelElement> transitFrom = new ArrayList<>();
    final List<ISimpleRelationship> fromSimpleRels = new ArrayList<>();
    final List<ISimpleRelationship> toSimpleRels = new ArrayList<>();
    IModelElement relFrom;
    IModelElement relTo;
    IModelElement attrTypeModel;
    String attrTypeStr = "";
    String visibility = "public";
    IModelElement opReturnTypeModel;
    String opReturnTypeStr = "";
    final List<IParameter> opParams = new ArrayList<>();
    IModelElement baseClassifierModel;
    String baseClassifierStr = "";
    String interactionOperator = "";
    final List<IInteractionOperand> operands = new ArrayList<>();
    final List<IModelElement> coveredLifelines = new ArrayList<>();
    IInteractionConstraint operandGuard;
    final AtomicBoolean deleted = new AtomicBoolean(false);
    final IModelElement proxy;

    FakeElement(FakeProjectEnv env, String id, String name, String modelType) {
      this.env = env;
      this.id = id;
      this.name = name;
      this.modelType = modelType;
      this.proxy = createProxy();
    }

    private IModelElement createProxy() {
      Class<?>[] ifaces = interfacesFor(modelType);
      ITransitToProperty toProp =
          new ITransitToProperty("transitTo", null) {
            @Override
            public void addValue(IModelElement value) {
              if (!transitTo.contains(value)) {
                transitTo.add(value);
              }
            }

            @Override
            public void addValue(IDiagramElement value) {}

            @Override
            public void removeValue(IModelElement value) {
              transitTo.remove(value);
            }

            @Override
            public void removeValue(IDiagramElement value) {}

            @Override
            public IModelElement[] getValueAsModelArray() {
              return transitTo.toArray(new IModelElement[0]);
            }

            @Override
            public Iterator<?> getValueAsIterator() {
              return transitTo.iterator();
            }

            @Override
            public com.vp.plugin.model.property.IModelElementAndShape[]
                getValueAsModelElementAndShapeArray() {
              return new com.vp.plugin.model.property.IModelElementAndShape[0];
            }

            @Override
            public Iterator<?> getValueAsModelElementAndShapeIterator() {
              return List.of().iterator();
            }

            @Override
            public Object getValue() {
              return getValueAsModelArray();
            }

            @Override
            public boolean isAllowModify() {
              return true;
            }
          };
      ITransitFromProperty fromProp =
          new ITransitFromProperty("transitFrom", null) {
            @Override
            public void addValue(IModelElement value) {
              if (!transitFrom.contains(value)) {
                transitFrom.add(value);
              }
            }

            @Override
            public void addValue(IDiagramElement value) {}

            @Override
            public void addValue(IDiagramUIModel value) {}

            @Override
            public void removeValue(IModelElement value) {
              transitFrom.remove(value);
            }

            @Override
            public void removeValue(IDiagramElement value) {}

            @Override
            public void removeValue(IDiagramUIModel value) {}

            @Override
            public void clearValues() {
              transitFrom.clear();
            }

            @Override
            public IModelElement[] getValueAsModelArray() {
              return transitFrom.toArray(new IModelElement[0]);
            }

            @Override
            public Iterator<?> getValueAsIterator() {
              return transitFrom.iterator();
            }

            @Override
            public com.vp.plugin.model.property.IModelElementAndShape[]
                getValueAsModelElementAndShapeArray() {
              return new com.vp.plugin.model.property.IModelElementAndShape[0];
            }

            @Override
            public Iterator<?> getValueAsModelElementAndShapeIterator() {
              return List.of().iterator();
            }

            @Override
            public Object getValue() {
              return getValueAsModelArray();
            }

            @Override
            public boolean isAllowModify() {
              return true;
            }
          };

      return (IModelElement)
          Proxy.newProxyInstance(
              IModelElement.class.getClassLoader(),
              ifaces,
              (p, m, args) -> {
                switch (m.getName()) {
                  case "equals":
                    return p == args[0];
                  case "hashCode":
                    return System.identityHashCode(p);
                  case "getId":
                    return id;
                  case "getName":
                    return name;
                  case "setName":
                    name = (String) args[0];
                    return null;
                  case "getModelType":
                    return modelType;
                  case "getDocumentation":
                    return documentation;
                  case "setDocumentation":
                    documentation = args[0] != null ? (String) args[0] : "";
                    return null;
                  case "getHTMLDocumentation":
                    return htmlDocumentation;
                  case "setHTMLDocumentation":
                    htmlDocumentation = args[0] != null ? (String) args[0] : "";
                    return null;
                  case "hasStereotype":
                    return stereotypes.contains(args[0]);
                  case "addStereotype":
                    String st =
                        args[0] instanceof IStereotype
                            ? ((IStereotype) args[0]).getName()
                            : (String) args[0];
                    if (!stereotypes.contains(st)) {
                      stereotypes.add(st);
                    }
                    return null;
                  case "removeStereotype":
                    stereotypes.remove(args[0]);
                    return null;
                  case "toStereotypeArray":
                    return stereotypes.toArray(new String[0]);
                  case "getTaggedValues":
                    return taggedValueContainer;
                  case "setTaggedValues":
                    taggedValueContainer = createTaggedValueContainer(taggedValues);
                    return null;
                  case "getParent":
                    return parent;
                  case "addChild":
                  case "addAttribute":
                  case "addOperation":
                    IModelElement child = (IModelElement) args[0];
                    if (!children.contains(child)) {
                      children.add(child);
                    }
                    FakeElement childFake = env.elementsById.get(child.getId());
                    if (childFake != null) {
                      childFake.parent = (IModelElement) p;
                    }
                    return null;
                  case "toChildArray":
                    return children.toArray(new IModelElement[0]);
                  case "addSubDiagram":
                    IDiagramUIModel sd = (IDiagramUIModel) args[0];
                    if (!subDiagrams.contains(sd)) {
                      subDiagrams.add(sd);
                    }
                    return null;
                  case "removeSubDiagram":
                    subDiagrams.remove(args[0]);
                    return null;
                  case "toSubDiagramArray":
                    return subDiagrams.toArray(new IDiagramUIModel[0]);
                  case "getModelPropertyByName":
                    if (TraceabilityService.PROP_TRANSIT_TO.equals(args[0])) {
                      return toProp;
                    }
                    if (TraceabilityService.PROP_TRANSIT_FROM.equals(args[0])) {
                      return fromProp;
                    }
                    return null;
                  case "toFromRelationshipArray":
                    return fromSimpleRels.toArray(new ISimpleRelationship[0]);
                  case "toToRelationshipArray":
                    return toSimpleRels.toArray(new ISimpleRelationship[0]);
                  case "setFrom":
                    relFrom = (IModelElement) args[0];
                    if (p instanceof ISimpleRelationship && relFrom != null) {
                      FakeElement f = env.elementsById.get(relFrom.getId());
                      if (f != null && !f.fromSimpleRels.contains(p)) {
                        f.fromSimpleRels.add((ISimpleRelationship) p);
                      }
                    }
                    return null;
                  case "setTo":
                    relTo = (IModelElement) args[0];
                    if (p instanceof ISimpleRelationship && relTo != null) {
                      FakeElement f = env.elementsById.get(relTo.getId());
                      if (f != null && !f.toSimpleRels.contains(p)) {
                        f.toSimpleRels.add((ISimpleRelationship) p);
                      }
                    }
                    return null;
                  case "getFrom":
                    return relFrom;
                  case "getTo":
                    return relTo;
                  case "getFromEnd":
                    return makeRelEnd(true);
                  case "getToEnd":
                    return makeRelEnd(false);
                  case "setVisibility":
                    visibility = (String) args[0];
                    return null;
                  case "getVisibility":
                    return visibility;
                  case "setType":
                    if (args[0] instanceof IModelElement) {
                      attrTypeModel = (IModelElement) args[0];
                    } else {
                      attrTypeStr = args[0] != null ? (String) args[0] : "";
                    }
                    return null;
                  case "getTypeAsModel":
                  case "getTypeAsElement":
                    return attrTypeModel;
                  case "getTypeAsString":
                    return attrTypeModel != null ? attrTypeModel.getName() : attrTypeStr;
                  case "setReturnType":
                    if (args[0] instanceof IModelElement) {
                      opReturnTypeModel = (IModelElement) args[0];
                    } else {
                      opReturnTypeStr = args[0] != null ? (String) args[0] : "";
                    }
                    return null;
                  case "getReturnTypeAsModel":
                  case "getReturnTypeAsElement":
                    return opReturnTypeModel;
                  case "getReturnTypeAsString":
                    return opReturnTypeModel != null
                        ? opReturnTypeModel.getName()
                        : opReturnTypeStr;
                  case "addParameter":
                    opParams.add((IParameter) args[0]);
                    return null;
                  case "removeParameter":
                    opParams.remove(args[0]);
                    return null;
                  case "toParameterArray":
                    return opParams.toArray(new IParameter[0]);
                  case "setBaseClassifier":
                    if (args[0] instanceof IModelElement) {
                      baseClassifierModel = (IModelElement) args[0];
                    } else {
                      baseClassifierStr = args[0] != null ? (String) args[0] : "";
                    }
                    return null;
                  case "getBaseClassifierAsModel":
                    return baseClassifierModel;
                  case "getBaseClassifierAsString":
                    return baseClassifierStr;
                  case "setInteractionOperator":
                    interactionOperator = (String) args[0];
                    return null;
                  case "getInteractionOperator":
                    return interactionOperator;
                  case "addOperand":
                    operands.add((IInteractionOperand) args[0]);
                    return null;
                  case "toOperandArray":
                  case "toInteractionOperandArray":
                    return operands.toArray(new IInteractionOperand[0]);
                  case "addCoveredLifeLine":
                    coveredLifelines.add((IModelElement) args[0]);
                    return null;
                  case "toCoveredLifeLineArray":
                    return coveredLifelines.toArray(new IModelElement[0]);
                  case "setGuard":
                    operandGuard = (IInteractionConstraint) args[0];
                    return null;
                  case "getGuard":
                    return operandGuard;
                  case "delete":
                    deleted.set(true);
                    env.elementsById.remove(id);
                    if (relFrom != null) {
                      FakeElement f = env.elementsById.get(relFrom.getId());
                      if (f != null) {
                        f.fromSimpleRels.remove(p);
                      }
                    }
                    if (relTo != null) {
                      FakeElement f = env.elementsById.get(relTo.getId());
                      if (f != null) {
                        f.toSimpleRels.remove(p);
                      }
                    }
                    return null;
                  default:
                    return defaultReturn(m.getReturnType());
                }
              });
    }

    private IRelationshipEnd makeRelEnd(boolean from) {
      return (IRelationshipEnd)
          Proxy.newProxyInstance(
              IRelationshipEnd.class.getClassLoader(),
              new Class<?>[] {IRelationshipEnd.class},
              (p, m, args) -> {
                if ("getModelElement".equals(m.getName())) {
                  return from ? relFrom : relTo;
                }
                if ("setModelElement".equals(m.getName())) {
                  if (from) {
                    relFrom = (IModelElement) args[0];
                  } else {
                    relTo = (IModelElement) args[0];
                  }
                  return null;
                }
                return defaultReturn(m.getReturnType());
              });
    }

    private static Class<?>[] interfacesFor(String modelType) {
      switch (modelType) {
        case "Package":
          return new Class<?>[] {IPackage.class, IHasChildrenBaseModelElement.class};
        case "Class":
          return new Class<?>[] {IClass.class, IHasChildrenBaseModelElement.class};
        case "Attribute":
          return new Class<?>[] {IAttribute.class};
        case "Operation":
          return new Class<?>[] {IOperation.class};
        case "Parameter":
          return new Class<?>[] {IParameter.class};
        case "InteractionLifeLine":
          return new Class<?>[] {IInteractionLifeLine.class, IHasChildrenBaseModelElement.class};
        case "CombinedFragment":
          return new Class<?>[] {ICombinedFragment.class};
        case "InteractionOperand":
          return new Class<?>[] {IInteractionOperand.class};
        case "Association":
          return new Class<?>[] {IAssociation.class, IRelationship.class};
        case "Dependency":
          return new Class<?>[] {IDependency.class, ISimpleRelationship.class};
        default:
          return new Class<?>[] {IModelElement.class, IHasChildrenBaseModelElement.class};
      }
    }
  }

  private static final class FakeDiagram {
    final FakeProjectEnv env;
    final String id;
    String name;
    final String type;
    String documentation = "";
    final List<FakeShape> shapes = new ArrayList<>();
    final List<FakeConnector> connectors = new ArrayList<>();
    final AtomicBoolean deleted = new AtomicBoolean(false);
    final IDiagramUIModel proxy;

    FakeDiagram(FakeProjectEnv env, String id, String name, String type) {
      this.env = env;
      this.id = id;
      this.name = name;
      this.type = type;
      Class<?>[] ifaces =
          "InteractionDiagram".equals(type)
              ? new Class<?>[] {IInteractionDiagramUIModel.class}
              : new Class<?>[] {IDiagramUIModel.class};
      IFrame rootFrame =
          (IFrame)
              Proxy.newProxyInstance(
                  IFrame.class.getClassLoader(),
                  new Class<?>[] {IFrame.class},
                  (p, m, a) -> defaultReturn(m.getReturnType()));
      this.proxy =
          (IDiagramUIModel)
              Proxy.newProxyInstance(
                  IDiagramUIModel.class.getClassLoader(),
                  ifaces,
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      case "getId":
                        return id;
                      case "getName":
                        return name;
                      case "setName":
                        this.name = (String) args[0];
                        return null;
                      case "getType":
                        return type;
                      case "setDocumentation":
                        documentation = args[0] != null ? (String) args[0] : "";
                        return null;
                      case "getDocumentation":
                        return documentation;
                      case "getRootFrame":
                        return rootFrame;
                      case "toShapeUIModelArray":
                        List<IShapeUIModel> activeShapes = new ArrayList<>();
                        for (FakeShape s : shapes) {
                          if (!s.deleted.get()) {
                            activeShapes.add(s.proxy);
                          }
                        }
                        return activeShapes.toArray(new IShapeUIModel[0]);
                      case "toConnectorUIModelArray":
                        List<IConnectorUIModel> activeConns = new ArrayList<>();
                        for (FakeConnector c : connectors) {
                          if (!c.deleted.get()) {
                            activeConns.add(c.proxy);
                          }
                        }
                        return activeConns.toArray(new IConnectorUIModel[0]);
                      case "toDiagramElementArray":
                        List<IDiagramElement> all = new ArrayList<>();
                        for (FakeShape s : shapes) {
                          if (!s.deleted.get()) {
                            all.add(s.proxy);
                          }
                        }
                        for (FakeConnector c : connectors) {
                          if (!c.deleted.get()) {
                            all.add(c.proxy);
                          }
                        }
                        return all.toArray(new IDiagramElement[0]);
                      case "getDiagramElementById":
                        String targetId = (String) args[0];
                        for (FakeShape s : shapes) {
                          if (!s.deleted.get() && targetId.equals(s.id)) {
                            return s.proxy;
                          }
                        }
                        for (FakeConnector c : connectors) {
                          if (!c.deleted.get() && targetId.equals(c.id)) {
                            return c.proxy;
                          }
                        }
                        return null;
                      case "delete":
                        deleted.set(true);
                        env.diagramsById.remove(id);
                        return null;
                      default:
                        return defaultReturn(m.getReturnType());
                    }
                  });
    }

    FakeShape addShape(String sId, IModelElement model, int x, int y, int w, int h) {
      FakeShape shape = new FakeShape(this, sId, model, x, y, w, h);
      shapes.add(shape);
      return shape;
    }

    FakeConnector addConnector(
        String cId, IModelElement rel, IDiagramElement fromShape, IDiagramElement toShape) {
      FakeConnector conn = new FakeConnector(this, cId, rel, fromShape, toShape);
      connectors.add(conn);
      return conn;
    }
  }

  private static final class FakeShape {
    final FakeDiagram diagram;
    final String id;
    final IModelElement model;
    int x;
    int y;
    int width;
    int height;
    IDiagramElement parent;
    final List<IShapeUIModel> children = new ArrayList<>();
    final AtomicBoolean deleted = new AtomicBoolean(false);
    final IShapeUIModel proxy;

    FakeShape(FakeDiagram diagram, String id, IModelElement model, int x, int y, int w, int h) {
      this.diagram = diagram;
      this.id = id;
      this.model = model;
      this.x = x;
      this.y = y;
      this.width = w;
      this.height = h;
      this.proxy =
          (IShapeUIModel)
              Proxy.newProxyInstance(
                  IShapeUIModel.class.getClassLoader(),
                  new Class<?>[] {IShapeUIModel.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      case "getId":
                        return id;
                      case "getModelElement":
                        return model;
                      case "getShapeType":
                        return model != null ? model.getModelType() : "Shape";
                      case "getX":
                        return x;
                      case "getY":
                        return y;
                      case "getWidth":
                        return width;
                      case "getHeight":
                        return height;
                      case "setBounds":
                        this.x = (Integer) args[0];
                        this.y = (Integer) args[1];
                        this.width = (Integer) args[2];
                        this.height = (Integer) args[3];
                        return null;
                      case "getParent":
                        return parent;
                      case "addChild":
                        IShapeUIModel ch = (IShapeUIModel) args[0];
                        if (!children.contains(ch)) {
                          children.add(ch);
                        }
                        for (FakeShape fs : diagram.shapes) {
                          if (fs.proxy == ch) {
                            fs.parent = (IDiagramElement) p;
                          }
                        }
                        return m.getReturnType() == boolean.class ? Boolean.TRUE : null;
                      case "removeChild":
                        IShapeUIModel rem = (IShapeUIModel) args[0];
                        children.remove(rem);
                        for (FakeShape fs : diagram.shapes) {
                          if (fs.proxy == rem) {
                            fs.parent = null;
                          }
                        }
                        return m.getReturnType() == boolean.class ? Boolean.TRUE : null;
                      case "toChildArray":
                        return children.toArray(new IShapeUIModel[0]);
                      case "deleteViewOnly":
                        deleted.set(true);
                        return null;
                      default:
                        return defaultReturn(m.getReturnType());
                    }
                  });
    }
  }

  private static final class FakeConnector {
    final FakeDiagram diagram;
    final String id;
    final IModelElement model;
    final IDiagramElement fromShape;
    final IDiagramElement toShape;
    final AtomicBoolean deleted = new AtomicBoolean(false);
    final IConnectorUIModel proxy;

    FakeConnector(
        FakeDiagram diagram,
        String id,
        IModelElement model,
        IDiagramElement fromShape,
        IDiagramElement toShape) {
      this.diagram = diagram;
      this.id = id;
      this.model = model;
      this.fromShape = fromShape;
      this.toShape = toShape;
      this.proxy =
          (IConnectorUIModel)
              Proxy.newProxyInstance(
                  IConnectorUIModel.class.getClassLoader(),
                  new Class<?>[] {IConnectorUIModel.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      case "getId":
                        return id;
                      case "getModelElement":
                        return model;
                      case "getFromShape":
                        return fromShape;
                      case "getToShape":
                        return toShape;
                      case "deleteViewOnly":
                        deleted.set(true);
                        return null;
                      default:
                        return defaultReturn(m.getReturnType());
                    }
                  });
    }
  }

  private static Object defaultReturn(Class<?> returnType) {
    if (returnType == boolean.class) {
      return false;
    }
    if (returnType == int.class) {
      return 0;
    }
    if (returnType == long.class) {
      return 0L;
    }
    if (returnType == double.class) {
      return 0.0;
    }
    if (returnType == float.class) {
      return 0.0f;
    }
    if (returnType == Iterator.class) {
      return List.of().iterator();
    }
    return null;
  }
}
