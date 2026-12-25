package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IActivityAction;
import com.vp.plugin.model.IActivityFinalNode;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IChoice;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IDecisionNode;
import com.vp.plugin.model.IDeepHistory;
import com.vp.plugin.model.IFinalState2;
import com.vp.plugin.model.IFlowFinalNode;
import com.vp.plugin.model.IFork;
import com.vp.plugin.model.IForkNode;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IInitialNode;
import com.vp.plugin.model.IInitialPseudoState;
import com.vp.plugin.model.IJoin;
import com.vp.plugin.model.IJoinNode;
import com.vp.plugin.model.IJunction;
import com.vp.plugin.model.IMergeNode;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IObjectNode;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRegion;
import com.vp.plugin.model.IShallowHistory;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITerminate;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayActivityStateMachineTest {

  @Test
  void createActivityAndStateMachineDiagramsUsesCanonicalConstants() {
    FakeVpEnv env = new FakeVpEnv();
    VpWriteApiGateway gateway = env.gateway();

    DiagramSummary actDiag =
        gateway.createDiagram(new CreateDiagramRequest("ActivityDiagram", "Order Flow", null));
    assertThat(actDiag.getType()).isEqualTo(IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM);

    DiagramSummary smDiag =
        gateway.createDiagram(
            new CreateDiagramRequest("StateMachineDiagram", "Order Lifecycle", null));
    assertThat(smDiag.getType()).isEqualTo(IDiagramTypeConstants.DIAGRAM_TYPE_STATE_DIAGRAM);
  }

  @Test
  void objectFlowGuardLifecycleDeletesReplacedAndClearedGuardsWithoutOrphans() {
    FakeVpEnv env = new FakeVpEnv();
    VpWriteApiGateway gateway = env.gateway();

    ElementDetailsDto act =
        gateway.createElement(new CreateElementRequest("Action", "Emit", null, null, null));
    ElementDetailsDto obj =
        gateway.createElement(new CreateElementRequest("ObjectNode", "Order", null, null, null));

    CreatedRelationshipDto flow =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "ObjectFlow",
                act.getId(),
                obj.getId(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "valid",
                null,
                null,
                null));

    // ActivityObjectFlow round-trip (UML 2 Activity Diagram object flow)
    assertThat(flow.getActivity()).isPresent();
    assertThat(flow.getActivity().get().getGuard()).contains("valid");

    ElementDetailsDto updated =
        gateway.updateElement(
            flow.getId(),
            new UpdateElementRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new ActivityElementSpec("ready && valid", null),
                null));
    assertThat(updated.getActivity().get().getGuard()).contains("ready && valid");

    ElementDetailsDto cleared =
        gateway.updateElement(
            flow.getId(),
            new UpdateElementRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new ActivityElementSpec("", null),
                null));
    assertThat(cleared.getActivity()).isEmpty();

    // Legacy IObjectFlow with IGuard sub-element: replace and clear delete old IGuard without
    // orphans
    IObjectFlow legacyFlow = env.createObjectFlowStub();
    VpWriteApiGateway.ModelElementFactory factory = env.buildFactory();
    VpWriteApiGateway.applyActivityFlowGuard(legacyFlow, "g1", factory);
    String firstGuardId = env.lastCreatedGuardId;
    assertThat(legacyFlow.getGuard().getExpression()).isEqualTo("g1");

    VpWriteApiGateway.applyActivityFlowGuard(legacyFlow, "g2", factory);
    String secondGuardId = env.lastCreatedGuardId;
    assertThat(legacyFlow.getGuard().getExpression()).isEqualTo("g2");
    assertThat(env.deletedIds).contains(firstGuardId);

    VpWriteApiGateway.applyActivityFlowGuard(legacyFlow, "", factory);
    assertThat(legacyFlow.getGuard()).isNull();
    assertThat(env.deletedIds).contains(firstGuardId, secondGuardId);
  }

  @Test
  void partitionPlacementAndReparentSyncsActivityPartitionContainedElements() {
    FakeVpEnv env = new FakeVpEnv();
    VpWriteApiGateway gateway = env.gateway();

    DiagramSummary diag =
        gateway.createDiagram(new CreateDiagramRequest("ActivityDiagram", "Flow", null));
    ElementDetailsDto part1 =
        gateway.createElement(
            new CreateElementRequest("ActivityPartition", "Customer", null, null, null));
    ElementDetailsDto part2 =
        gateway.createElement(
            new CreateElementRequest("ActivityPartition", "System", null, null, null));
    ElementDetailsDto action =
        gateway.createElement(new CreateElementRequest("Action", "Submit", null, null, null));

    NodeDto part1Shape =
        gateway.addDiagramNode(
            diag.getId(),
            new AddDiagramNodeRequest(part1.getId(), 0, 0, 200, 400, null, null, null));
    NodeDto part2Shape =
        gateway.addDiagramNode(
            diag.getId(),
            new AddDiagramNodeRequest(part2.getId(), 220, 0, 200, 400, null, null, null));

    NodeDto actionShape =
        gateway.addDiagramNode(
            diag.getId(),
            new AddDiagramNodeRequest(
                action.getId(), 20, 40, 120, 50, part1Shape.getId(), null, null));

    assertThat(actionShape.getParentId()).isEqualTo(part1Shape.getId());
    assertThat(actionShape.getActivity()).isPresent();
    assertThat(actionShape.getActivity().get().getNodeKind()).contains("action");
    assertThat(env.partitionContained.get(part1.getId())).containsExactly(action.getId());

    // Reparent to part2 -> removed from part1, added to part2
    NodeDto moved =
        gateway.updateDiagramElement(
            diag.getId(),
            actionShape.getId(),
            new UpdateDiagramElementRequest(240, 40, null, null, true, part2Shape.getId()));
    assertThat(moved.getParentId()).isEqualTo(part2Shape.getId());
    assertThat(env.partitionContained.get(part1.getId())).isEmpty();
    assertThat(env.partitionContained.get(part2.getId())).containsExactly(action.getId());

    // Detach to root -> removed from part2
    NodeDto detached =
        gateway.updateDiagramElement(
            diag.getId(),
            actionShape.getId(),
            new UpdateDiagramElementRequest(null, null, null, null, true, ""));
    assertThat(detached.getParentId()).isEmpty();
    assertThat(env.partitionContained.get(part2.getId())).isEmpty();
  }

  @Test
  void stateAndTransitionSubElementLifecycleDeletesReplacedAndClearedSubElements() {
    FakeVpEnv env = new FakeVpEnv();
    VpWriteApiGateway gateway = env.gateway();

    ElementDetailsDto s1 =
        gateway.createElement(
            new CreateElementRequest(
                "State",
                "Active",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new StateMachineElementSpec("init()", "work()", "cleanup()")));
    assertThat(s1.getStateMachine()).isPresent();
    assertThat(s1.getStateMachine().get().getEntry()).contains("init()");
    assertThat(s1.getStateMachine().get().getDoActivity()).contains("work()");
    assertThat(s1.getStateMachine().get().getExit()).contains("cleanup()");
    List<String> initialActivityIds = new ArrayList<>(env.createdActivityIds);
    assertThat(initialActivityIds).hasSize(3);

    // Clear entry and replace exit
    ElementDetailsDto s1Updated =
        gateway.updateElement(
            s1.getId(),
            new UpdateElementRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new StateMachineElementSpec("", null, "shutdown()")));
    assertThat(s1Updated.getStateMachine().get().getEntry()).isEmpty();
    assertThat(s1Updated.getStateMachine().get().getDoActivity()).contains("work()");
    assertThat(s1Updated.getStateMachine().get().getExit()).contains("shutdown()");
    assertThat(env.deletedIds).contains(initialActivityIds.get(0), initialActivityIds.get(2));
    assertThat(env.deletedIds).doesNotContain(initialActivityIds.get(1));

    ElementDetailsDto s2 =
        gateway.createElement(new CreateElementRequest("FinalState", "Done", null, null, null));
    assertThat(s2.getStateMachine().get().getPseudoStateKind()).contains("final");

    CreatedRelationshipDto tr =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Transition",
                s1.getId(),
                s2.getId(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new StateMachineElementSpec(
                    null, null, null, "finish", "ok == true", "log()", "local")));
    assertThat(tr.getStateMachine()).isPresent();
    assertThat(tr.getStateMachine().get().getTrigger()).contains("finish");
    assertThat(tr.getStateMachine().get().getGuard()).contains("ok == true");
    assertThat(tr.getStateMachine().get().getEffect()).contains("log()");
    assertThat(tr.getStateMachine().get().getKind()).contains("local");

    String origTriggerId = env.lastCreatedTriggerId;
    String origConstraintId = env.lastCreatedConstraintId;
    String origSpecId = env.lastCreatedSpecId;
    String origEffectId = env.createdActivityIds.get(env.createdActivityIds.size() - 1);

    // Clear trigger, guard, effect and switch kind to internal -> all 4 sub-elements deleted
    ElementDetailsDto trCleared =
        gateway.updateElement(
            tr.getId(),
            new UpdateElementRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new StateMachineElementSpec(null, null, null, "", "", "", "internal")));
    assertThat(trCleared.getStateMachine().get().getTrigger()).isEmpty();
    assertThat(trCleared.getStateMachine().get().getGuard()).isEmpty();
    assertThat(trCleared.getStateMachine().get().getEffect()).isEmpty();
    assertThat(trCleared.getStateMachine().get().getKind()).contains("internal");
    assertThat(env.deletedIds).contains(origTriggerId, origConstraintId, origSpecId, origEffectId);
  }

  @Test
  void batchMutateSupportsDryRunChainingAndOrphanFreeRollbackForStateMachine() {
    FakeVpEnv env = new FakeVpEnv();
    VpWriteApiGateway gateway = env.gateway();

    List<BatchOperationRequest> validOps =
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "diag",
                Map.of("diagram_type", "StateMachineDiagram", "name", "BatchSM")),
            new BatchOperationRequest(
                "create_element",
                "s1",
                Map.of(
                    "model_type",
                    "State",
                    "name",
                    "Idle",
                    "state_machine",
                    Map.of("entry", "onIdle()"))),
            new BatchOperationRequest(
                "create_element", "s2", Map.of("model_type", "FinalState", "name", "End")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "sh1",
                Map.of("diagram_id", "$ref:diag", "model_element_id", "$ref:s1")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "sh2",
                Map.of("diagram_id", "$ref:diag", "model_element_id", "$ref:s2")),
            new BatchOperationRequest(
                "create_relationship",
                "tr1",
                Map.of(
                    "relationship_type",
                    "Transition",
                    "from_id",
                    "$ref:s1",
                    "to_id",
                    "$ref:s2",
                    "diagram_id",
                    "$ref:diag",
                    "state_machine",
                    Map.of("trigger", "stop", "guard", "canStop", "effect", "halt()"))));

    // Dry run creates nothing
    BatchMutateResultDto dry = gateway.batchMutate(new BatchMutateRequest(true, validOps));
    assertThat(dry.isDryRun()).isTrue();
    assertThat(dry.isValidated()).isTrue();
    assertThat(env.diagrams).isEmpty();
    assertThat(env.elements).isEmpty();

    // Real run succeeds
    BatchMutateResultDto res = gateway.batchMutate(new BatchMutateRequest(false, validOps));
    assertThat(res.getExecutedCount()).isEqualTo(6);
    assertThat(res.getAliases()).containsKeys("diag", "s1", "s2", "sh1", "sh2", "tr1");

    // Forced mid-batch runtime failure rolls back created diagram, state, transition, and all
    // sub-elements cleanly!
    FakeVpEnv failEnv = new FakeVpEnv();
    failEnv.failOnDiagramElementIndex = 2; // fail on 2nd add_node_to_diagram
    VpWriteApiGateway failGateway = failEnv.gateway();

    List<BatchOperationRequest> rollbackOps =
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "diag",
                Map.of("diagram_type", "StateMachineDiagram", "name", "RollbackSM")),
            new BatchOperationRequest(
                "create_element",
                "s1",
                Map.of(
                    "model_type",
                    "State",
                    "name",
                    "S1",
                    "state_machine",
                    Map.of("entry", "enterS1()"))),
            new BatchOperationRequest(
                "create_element", "s2", Map.of("model_type", "FinalState", "name", "End")),
            new BatchOperationRequest(
                "create_relationship",
                "tr1",
                Map.of(
                    "relationship_type",
                    "Transition",
                    "from_id",
                    "$ref:s1",
                    "to_id",
                    "$ref:s2",
                    "state_machine",
                    Map.of("trigger", "go", "guard", "ok", "effect", "doIt()"))),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "sh1",
                Map.of("diagram_id", "$ref:diag", "model_element_id", "$ref:s1")),
            new BatchOperationRequest(
                "add_node_to_diagram",
                "sh2",
                Map.of("diagram_id", "$ref:diag", "model_element_id", "$ref:s2")));

    assertThatThrownBy(() -> failGateway.batchMutate(new BatchMutateRequest(false, rollbackOps)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException bex = (VpBatchExecutionException) ex;
              assertThat(bex.getErrorResponse().isRolledBack()).isTrue();
              assertThat(bex.getErrorResponse().getRollbackWarnings()).isNullOrEmpty();
            });

    // All sub-elements (entry IActivity, trigger ITrigger, guard IConstraintElement + spec, effect
    // IActivity) were explicitly deleted during rollback!
    assertThat(failEnv.deletedIds).containsAll(failEnv.createdActivityIds);
    assertThat(failEnv.deletedIds).contains(failEnv.lastCreatedTriggerId);
    assertThat(failEnv.deletedIds).contains(failEnv.lastCreatedConstraintId);
    assertThat(failEnv.deletedIds).contains(failEnv.lastCreatedSpecId);
    assertThat(failEnv.diagrams).isEmpty();
  }

  @Test
  void validationRejectsInvalidSpecsAndConflictingGuards() {
    FakeVpEnv env = new FakeVpEnv();
    VpWriteApiGateway gateway = env.gateway();

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Action",
                        "Bad",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new StateMachineElementSpec("x", null, null))))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("State");

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "State",
                        "BadState",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new StateMachineElementSpec(null, null, null, "trig", null, null, null))))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("entry, doActivity, and exit");

    ElementDetailsDto s1 =
        gateway.createElement(new CreateElementRequest("State", "S1", null, null, null));
    ElementDetailsDto s2 =
        gateway.createElement(new CreateElementRequest("State", "S2", null, null, null));

    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Transition",
                        s1.getId(),
                        s2.getId(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "g1",
                        null,
                        null,
                        new StateMachineElementSpec(null, null, null, null, "g2", null, null))))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("conflicts");

    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Transition",
                        s1.getId(),
                        s2.getId(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new StateMachineElementSpec(null, null, null, null, null, null, "bogus"))))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("stateMachine.kind");
  }

  // ---- Minimal in-memory VP stub environment ----

  private static final class FakeVpEnv {
    final AtomicInteger seq = new AtomicInteger(1);
    final Map<String, IDiagramUIModel> diagrams = new LinkedHashMap<>();
    final Map<String, IModelElement> elements = new LinkedHashMap<>();
    final Map<String, List<String>> partitionContained = new HashMap<>();
    final List<String> deletedIds = new ArrayList<>();
    final List<String> createdActivityIds = new ArrayList<>();
    String lastCreatedGuardId;
    String lastCreatedTriggerId;
    String lastCreatedConstraintId;
    String lastCreatedSpecId;
    int diagramElementCreations = 0;
    int failOnDiagramElementIndex = -1;

    VpWriteApiGateway gateway() {
      IProject project = buildProject();
      ProjectManager pm =
          proxy(
              ProjectManager.class, (m, a) -> "getProject".equals(m) ? project : defaultReturn(m));
      DiagramManager dm = buildDiagramManager();
      VpWriteApiGateway.ModelElementFactory factory = buildFactory();
      return new VpWriteApiGateway(
          new EdtExecutor(), () -> pm, () -> dm, () -> factory, new TextSanitizer());
    }

    private IProject buildProject() {
      IProjectTransaction tx = proxy(IProjectTransaction.class, (m, a) -> null);
      return proxy(
          IProject.class,
          (m, a) -> {
            switch (m) {
              case "startProjectTransaction":
                return tx;
              case "getDiagramById":
                return diagrams.get(a[0]);
              case "getModelElementById":
                return elements.get(a[0]);
              case "allLevelModelElementIterator":
                return new ArrayList<>(elements.values()).iterator();
              default:
                return defaultReturn(m);
            }
          });
    }

    private DiagramManager buildDiagramManager() {
      return proxy(
          DiagramManager.class,
          (m, a) -> {
            switch (m) {
              case "createDiagram":
                return createDiagramStub((String) a[0]);
              case "createDiagramElement":
                diagramElementCreations++;
                if (failOnDiagramElementIndex > 0
                    && diagramElementCreations == failOnDiagramElementIndex) {
                  throw new IllegalStateException("Injected shape failure");
                }
                return createShapeStub((IDiagramUIModel) a[0], (IModelElement) a[1]);
              case "createConnector":
                return createConnectorStub(
                    (IDiagramUIModel) a[0],
                    (IModelElement) a[1],
                    (IShapeUIModel) a[2],
                    (IShapeUIModel) a[3]);
              default:
                return defaultReturn(m);
            }
          });
    }

    private IDiagramUIModel createDiagramStub(String type) {
      String id = "diag-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      state.put("name", "");
      state.put("doc", "");
      List<IShapeUIModel> shapes = new ArrayList<>();
      List<IConnectorUIModel> connectors = new ArrayList<>();
      Map<String, IDiagramElement> byId = new LinkedHashMap<>();
      state.put("shapes", shapes);
      state.put("connectors", connectors);
      state.put("byId", byId);

      IDiagramUIModel diag =
          proxy(
              IDiagramUIModel.class,
              (m, a) -> {
                switch (m) {
                  case "getId":
                    return id;
                  case "getType":
                    return type;
                  case "getName":
                    return state.get("name");
                  case "setName":
                    state.put("name", a[0]);
                    return null;
                  case "setDocumentation":
                    state.put("doc", a[0]);
                    return null;
                  case "setHtmlDocumentation":
                    return null;
                  case "toShapeUIModelArray":
                    return shapes.toArray(new IShapeUIModel[0]);
                  case "toConnectorUIModelArray":
                    return connectors.toArray(new IConnectorUIModel[0]);
                  case "getDiagramElementById":
                    return byId.get(a[0]);
                  case "delete":
                    diagrams.remove(id);
                    deletedIds.add(id);
                    return null;
                  default:
                    return defaultReturn(m);
                }
              });
      diagrams.put(id, diag);
      diagramInternals.put(id, state);
      return diag;
    }

    final Map<String, Map<String, Object>> diagramInternals = new HashMap<>();

    @SuppressWarnings("unchecked")
    private IShapeUIModel createShapeStub(IDiagramUIModel diag, IModelElement model) {
      String id = "shape-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      state.put("x", 0);
      state.put("y", 0);
      state.put("w", 100);
      state.put("h", 50);
      List<IShapeUIModel> children = new ArrayList<>();
      final IShapeUIModel[] selfHolder = new IShapeUIModel[1];

      IShapeUIModel shape =
          proxy(
              IShapeUIModel.class,
              (m, a) -> {
                switch (m) {
                  case "getId":
                    return id;
                  case "getShapeType":
                    return model.getModelType();
                  case "getModelElement":
                    return model;
                  case "getDiagramUIModel":
                    return diag;
                  case "getX":
                    return state.get("x");
                  case "getY":
                    return state.get("y");
                  case "getWidth":
                    return state.get("w");
                  case "getHeight":
                    return state.get("h");
                  case "setBounds":
                    state.put("x", a[0]);
                    state.put("y", a[1]);
                    state.put("w", a[2]);
                    state.put("h", a[3]);
                    return null;
                  case "getParent":
                    return shapeParents.get(id);
                  case "addChild":
                    IShapeUIModel child = (IShapeUIModel) a[0];
                    if (!children.contains(child)) {
                      children.add(child);
                    }
                    shapeParents.put(child.getId(), selfHolder[0]);
                    return true;
                  case "removeChild":
                    IShapeUIModel rem = (IShapeUIModel) a[0];
                    children.remove(rem);
                    shapeParents.remove(rem.getId());
                    return true;
                  case "toChildArray":
                    return children.toArray(new IShapeUIModel[0]);
                  case "toFromConnectorArray":
                  case "toToConnectorArray":
                    return new IConnectorUIModel[0];
                  case "deleteViewOnly":
                    Map<String, Object> dState = diagramInternals.get(diag.getId());
                    ((List<IShapeUIModel>) dState.get("shapes")).remove(selfHolder[0]);
                    ((Map<String, IDiagramElement>) dState.get("byId")).remove(id);
                    return null;
                  default:
                    return defaultReturn(m);
                }
              });
      selfHolder[0] = shape;
      Map<String, Object> dState = diagramInternals.get(diag.getId());
      ((List<IShapeUIModel>) dState.get("shapes")).add(shape);
      ((Map<String, IDiagramElement>) dState.get("byId")).put(id, shape);
      return shape;
    }

    final Map<String, IShapeUIModel> shapeParents = new HashMap<>();

    @SuppressWarnings("unchecked")
    private IConnectorUIModel createConnectorStub(
        IDiagramUIModel diag, IModelElement model, IShapeUIModel from, IShapeUIModel to) {
      String id = "conn-" + seq.getAndIncrement();
      final IConnectorUIModel[] selfHolder = new IConnectorUIModel[1];
      IConnectorUIModel conn =
          proxy(
              IConnectorUIModel.class,
              (m, a) -> {
                switch (m) {
                  case "getId":
                    return id;
                  case "getShapeType":
                    return model.getModelType();
                  case "getModelElement":
                    return model;
                  case "getFromShape":
                    return from;
                  case "getToShape":
                    return to;
                  case "toChildArray":
                    return new IShapeUIModel[0];
                  case "toFromConnectorArray":
                  case "toToConnectorArray":
                    return new IConnectorUIModel[0];
                  case "deleteViewOnly":
                    Map<String, Object> dState = diagramInternals.get(diag.getId());
                    ((List<IConnectorUIModel>) dState.get("connectors")).remove(selfHolder[0]);
                    ((Map<String, IDiagramElement>) dState.get("byId")).remove(id);
                    return null;
                  default:
                    return defaultReturn(m);
                }
              });
      selfHolder[0] = conn;
      Map<String, Object> dState = diagramInternals.get(diag.getId());
      ((List<IConnectorUIModel>) dState.get("connectors")).add(conn);
      ((Map<String, IDiagramElement>) dState.get("byId")).put(id, conn);
      return conn;
    }

    private VpWriteApiGateway.ModelElementFactory buildFactory() {
      return proxy(
          VpWriteApiGateway.ModelElementFactory.class,
          (m, a) -> {
            switch (m) {
              case "createActivityAction":
                return createModelStub(IActivityAction.class, "ActivityAction");
              case "createInitialNode":
                return createModelStub(IInitialNode.class, "InitialNode");
              case "createActivityFinalNode":
                return createModelStub(IActivityFinalNode.class, "ActivityFinalNode");
              case "createFlowFinalNode":
                return createModelStub(IFlowFinalNode.class, "FlowFinalNode");
              case "createDecisionNode":
                return createModelStub(IDecisionNode.class, "DecisionNode");
              case "createMergeNode":
                return createModelStub(IMergeNode.class, "MergeNode");
              case "createForkNode":
                return createModelStub(IForkNode.class, "ForkNode");
              case "createJoinNode":
                return createModelStub(IJoinNode.class, "JoinNode");
              case "createActivityPartition":
                return createPartitionStub();
              case "createObjectNode":
                return createModelStub(IObjectNode.class, "ObjectNode");
              case "createControlFlow":
                return createControlFlowStub();
              case "createActivityObjectFlow":
                return createActivityObjectFlowStub();
              case "createObjectFlow":
                return createObjectFlowStub();
              case "createGuard":
                return createGuardStub();
              case "createState2":
                return createStateStub();
              case "createRegion":
                return createModelStub(IRegion.class, "Region");
              case "createInitialPseudoState":
                return createModelStub(IInitialPseudoState.class, "InitialPseudoState");
              case "createFinalState2":
                return createModelStub(IFinalState2.class, "FinalState2");
              case "createChoice":
                return createModelStub(IChoice.class, "Choice");
              case "createJunction":
                return createModelStub(IJunction.class, "Junction");
              case "createShallowHistory":
                return createModelStub(IShallowHistory.class, "ShallowHistory");
              case "createDeepHistory":
                return createModelStub(IDeepHistory.class, "DeepHistory");
              case "createTerminate":
                return createModelStub(ITerminate.class, "Terminate");
              case "createFork":
                return createModelStub(IFork.class, "Fork");
              case "createJoin":
                return createModelStub(IJoin.class, "Join");
              case "createTransition2":
                return createTransitionStub();
              case "createTrigger":
                return createTriggerStub();
              case "createConstraintElement":
                return createConstraintStub();
              case "createCompositeValueSpecification":
                return createSpecStub();
              case "createActivity":
                return createActivityStub();
              default:
                throw new UnsupportedOperationException("Unexpected factory method: " + m);
            }
          });
    }

    private <T extends IModelElement> T createModelStub(Class<T> iface, String modelType) {
      String id = modelType + "-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      state.put("name", "");
      state.put("doc", "");
      T elem = proxy(iface, (m, a) -> handleBaseModel(id, modelType, state, m, a));
      elements.put(id, elem);
      return elem;
    }

    private IActivityPartition createPartitionStub() {
      String id = "Partition-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      state.put("name", "");
      List<IModelElement> contained = new ArrayList<>();
      List<String> containedIds = new ArrayList<>();
      partitionContained.put(id, containedIds);
      IActivityPartition elem =
          proxy(
              IActivityPartition.class,
              (m, a) -> {
                switch (m) {
                  case "addContainedElement":
                    IModelElement added = (IModelElement) a[0];
                    if (!contained.contains(added)) {
                      contained.add(added);
                      containedIds.add(added.getId());
                    }
                    return null;
                  case "removeContainedElement":
                    IModelElement removed = (IModelElement) a[0];
                    contained.remove(removed);
                    containedIds.remove(removed.getId());
                    return null;
                  case "toContainedElementArray":
                    return contained.toArray(new IModelElement[0]);
                  case "getRepresents":
                    return state.get("represents");
                  case "setRepresents":
                    state.put("represents", a[0]);
                    return null;
                  default:
                    return handleBaseModel(id, "ActivityPartition", state, m, a);
                }
              });
      elements.put(id, elem);
      return elem;
    }

    private IControlFlow createControlFlowStub() {
      String id = "CF-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      IControlFlow elem =
          proxy(
              IControlFlow.class,
              (m, a) -> {
                switch (m) {
                  case "getFrom":
                    return state.get("from");
                  case "setFrom":
                    state.put("from", a[0]);
                    return null;
                  case "getTo":
                    return state.get("to");
                  case "setTo":
                    state.put("to", a[0]);
                    return null;
                  case "getGuard":
                    return state.get("guard");
                  case "setGuard":
                    state.put("guard", a[0]);
                    return null;
                  default:
                    return handleBaseModel(id, "ControlFlow", state, m, a);
                }
              });
      elements.put(id, elem);
      return elem;
    }

    private IActivityObjectFlow createActivityObjectFlowStub() {
      String id = "AOF-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      IActivityObjectFlow elem =
          proxy(
              IActivityObjectFlow.class,
              (m, a) -> {
                switch (m) {
                  case "getFrom":
                    return state.get("from");
                  case "setFrom":
                    state.put("from", a[0]);
                    return null;
                  case "getTo":
                    return state.get("to");
                  case "setTo":
                    state.put("to", a[0]);
                    return null;
                  case "getGuard":
                    return state.get("guard");
                  case "setGuard":
                    state.put("guard", a[0]);
                    return null;
                  default:
                    return handleBaseModel(id, "ActivityObjectFlow", state, m, a);
                }
              });
      elements.put(id, elem);
      return elem;
    }

    private IObjectFlow createObjectFlowStub() {
      String id = "OF-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      IObjectFlow elem =
          proxy(
              IObjectFlow.class,
              (m, a) -> {
                switch (m) {
                  case "getFrom":
                    return state.get("from");
                  case "setFrom":
                    state.put("from", a[0]);
                    return null;
                  case "getTo":
                    return state.get("to");
                  case "setTo":
                    state.put("to", a[0]);
                    return null;
                  case "getGuard":
                    return state.get("guard");
                  case "setGuard":
                    state.put("guard", a[0]);
                    return null;
                  default:
                    return handleBaseModel(id, "ObjectFlow", state, m, a);
                }
              });
      elements.put(id, elem);
      return elem;
    }

    private IGuard createGuardStub() {
      String id = "Guard-" + seq.getAndIncrement();
      lastCreatedGuardId = id;
      Map<String, Object> state = new HashMap<>();
      IGuard elem =
          proxy(
              IGuard.class,
              (m, a) -> {
                if ("getExpression".equals(m)) {
                  return state.get("expr");
                }
                if ("setExpression".equals(m)) {
                  state.put("expr", a[0]);
                  return null;
                }
                return handleBaseModel(id, "Guard", state, m, a);
              });
      elements.put(id, elem);
      return elem;
    }

    private IState2 createStateStub() {
      String id = "State-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      List<IRegion> regions = new ArrayList<>();
      IState2 elem =
          proxy(
              IState2.class,
              (m, a) -> {
                switch (m) {
                  case "getEntry":
                    return state.get("entry");
                  case "setEntry":
                    state.put("entry", a[0]);
                    return null;
                  case "getDoActivity":
                    return state.get("do");
                  case "setDoActivity":
                    state.put("do", a[0]);
                    return null;
                  case "getExit":
                    return state.get("exit");
                  case "setExit":
                    state.put("exit", a[0]);
                    return null;
                  case "toRegionArray":
                    return regions.toArray(new IRegion[0]);
                  case "addRegion":
                    regions.add((IRegion) a[0]);
                    return null;
                  default:
                    return handleBaseModel(id, "State2", state, m, a);
                }
              });
      elements.put(id, elem);
      return elem;
    }

    private ITransition2 createTransitionStub() {
      String id = "Tr-" + seq.getAndIncrement();
      Map<String, Object> state = new HashMap<>();
      state.put("kind", ITransition2.KIND_EXTERNAL);
      List<ITrigger> triggers2 = new ArrayList<>();
      ITransition2 elem =
          proxy(
              ITransition2.class,
              (m, a) -> {
                switch (m) {
                  case "getFrom":
                    return state.get("from");
                  case "setFrom":
                    state.put("from", a[0]);
                    return null;
                  case "getTo":
                    return state.get("to");
                  case "setTo":
                    state.put("to", a[0]);
                    return null;
                  case "getKind":
                    return state.get("kind");
                  case "setKind":
                    state.put("kind", a[0]);
                    return null;
                  case "getGuard":
                    return state.get("guard");
                  case "setGuard":
                    state.put("guard", a[0]);
                    return null;
                  case "getEffect":
                    return state.get("effect");
                  case "setEffect":
                    state.put("effect", a[0]);
                    return null;
                  case "addTriggers2":
                    triggers2.add((ITrigger) a[0]);
                    return null;
                  case "removeTriggers2":
                    triggers2.remove(a[0]);
                    return null;
                  case "toTriggers2Array":
                    return triggers2.toArray(new ITrigger[0]);
                  case "toTriggerArray":
                    return new IModelElement[0];
                  default:
                    return handleBaseModel(id, "Transition2", state, m, a);
                }
              });
      elements.put(id, elem);
      return elem;
    }

    private ITrigger createTriggerStub() {
      String id = "Trig-" + seq.getAndIncrement();
      lastCreatedTriggerId = id;
      Map<String, Object> state = new HashMap<>();
      ITrigger elem = proxy(ITrigger.class, (m, a) -> handleBaseModel(id, "Trigger", state, m, a));
      elements.put(id, elem);
      return elem;
    }

    private IConstraintElement createConstraintStub() {
      String id = "Const-" + seq.getAndIncrement();
      lastCreatedConstraintId = id;
      Map<String, Object> state = new HashMap<>();
      IConstraintElement elem =
          proxy(
              IConstraintElement.class,
              (m, a) -> {
                if ("getSpecification".equals(m)) {
                  return state.get("spec");
                }
                if ("setSpecification".equals(m)) {
                  state.put("spec", a[0]);
                  return null;
                }
                return handleBaseModel(id, "ConstraintElement", state, m, a);
              });
      elements.put(id, elem);
      return elem;
    }

    private ICompositeValueSpecification createSpecStub() {
      String id = "Spec-" + seq.getAndIncrement();
      lastCreatedSpecId = id;
      Map<String, Object> state = new HashMap<>();
      ICompositeValueSpecification elem =
          proxy(
              ICompositeValueSpecification.class,
              (m, a) -> {
                if ("setValue".equals(m)) {
                  state.put("val", a[0]);
                  return null;
                }
                if ("getValueAsString".equals(m) || "getValueAsText".equals(m)) {
                  return state.get("val");
                }
                return handleBaseModel(id, "CompositeValueSpecification", state, m, a);
              });
      elements.put(id, elem);
      return elem;
    }

    private IActivity createActivityStub() {
      String id = "Act-" + seq.getAndIncrement();
      createdActivityIds.add(id);
      Map<String, Object> state = new HashMap<>();
      IActivity elem =
          proxy(
              IActivity.class,
              (m, a) -> {
                if ("getBody".equals(m)) {
                  return state.get("body");
                }
                if ("setBody".equals(m)) {
                  state.put("body", a[0]);
                  return null;
                }
                return handleBaseModel(id, "Activity", state, m, a);
              });
      elements.put(id, elem);
      return elem;
    }

    private Object handleBaseModel(
        String id, String modelType, Map<String, Object> state, String m, Object[] a) {
      switch (m) {
        case "getId":
          return id;
        case "getModelType":
          return modelType;
        case "getName":
          return state.getOrDefault("name", "");
        case "setName":
          state.put("name", a[0]);
          return null;
        case "getDocumentation":
          return state.getOrDefault("doc", "");
        case "setDocumentation":
          state.put("doc", a[0]);
          return null;
        case "setHTMLDocumentation":
          return null;
        case "toChildArray":
          return new IModelElement[0];
        case "toStereotypeArray":
          return new String[0];
        case "getDiagramElements":
          return new IDiagramElement[0];
        case "delete":
          elements.remove(id);
          deletedIds.add(id);
          return null;
        default:
          return defaultReturn(m);
      }
    }

    private static Object defaultReturn(String methodName) {
      if (methodName.startsWith("is") || methodName.startsWith("has")) {
        return false;
      }
      if (methodName.equals("getX")
          || methodName.equals("getY")
          || methodName.equals("getWidth")
          || methodName.equals("getHeight")) {
        return 0;
      }
      return null;
    }

    @FunctionalInterface
    interface Invoker {
      Object invoke(String method, Object[] args) throws Throwable;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> iface, Invoker invoker) {
      return (T)
          Proxy.newProxyInstance(
              iface.getClassLoader(),
              new Class<?>[] {iface},
              (proxy, method, args) -> {
                if ("equals".equals(method.getName())) {
                  return proxy == args[0];
                }
                if ("hashCode".equals(method.getName())) {
                  return System.identityHashCode(proxy);
                }
                if ("toString".equals(method.getName())) {
                  return iface.getSimpleName() + "@" + System.identityHashCode(proxy);
                }
                return invoker.invoke(method.getName(), args);
              });
    }
  }
}
