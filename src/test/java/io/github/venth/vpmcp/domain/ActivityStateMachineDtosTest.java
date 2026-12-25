package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ActivityStateMachineDtosTest {

  private final Gson gson = new Gson();

  @Test
  void diagramAliasesNormalizeStateMachineDiagram() {
    assertThat(CreateDiagramRequest.normalizeDiagramType("StateMachineDiagram"))
        .isEqualTo("StateDiagram");
    assertThat(CreateDiagramRequest.isSupportedDiagramType("StateMachineDiagram")).isTrue();
    assertThat(CreateDiagramRequest.isSupportedDiagramType("ActivityDiagram")).isTrue();
  }

  @Test
  void elementTypeNormalizationCoversActivityAndStateMachineAliases() {
    assertThat(CreateElementRequest.normalizeModelType("Action")).isEqualTo("ActivityAction");
    assertThat(CreateElementRequest.normalizeModelType("ActivityAction"))
        .isEqualTo("ActivityAction");
    assertThat(CreateElementRequest.normalizeModelType("InitialNode")).isEqualTo("InitialNode");
    assertThat(CreateElementRequest.normalizeModelType("ActivityFinalNode"))
        .isEqualTo("ActivityFinalNode");
    assertThat(CreateElementRequest.normalizeModelType("FlowFinalNode")).isEqualTo("FlowFinalNode");
    assertThat(CreateElementRequest.normalizeModelType("DecisionNode")).isEqualTo("DecisionNode");
    assertThat(CreateElementRequest.normalizeModelType("MergeNode")).isEqualTo("MergeNode");
    assertThat(CreateElementRequest.normalizeModelType("ForkNode")).isEqualTo("ForkNode");
    assertThat(CreateElementRequest.normalizeModelType("JoinNode")).isEqualTo("JoinNode");
    assertThat(CreateElementRequest.normalizeModelType("ActivityPartition"))
        .isEqualTo("ActivityPartition");
    assertThat(CreateElementRequest.normalizeModelType("ObjectNode")).isEqualTo("ObjectNode");

    assertThat(CreateElementRequest.normalizeModelType("State")).isEqualTo("State2");
    assertThat(CreateElementRequest.normalizeModelType("State2")).isEqualTo("State2");
    assertThat(CreateElementRequest.normalizeModelType("Region")).isEqualTo("Region");
    assertThat(CreateElementRequest.normalizeModelType("InitialPseudoState"))
        .isEqualTo("InitialPseudoState");
    assertThat(CreateElementRequest.normalizeModelType("FinalState")).isEqualTo("FinalState2");
    assertThat(CreateElementRequest.normalizeModelType("ChoicePseudoState")).isEqualTo("Choice");
    assertThat(CreateElementRequest.normalizeModelType("JunctionPseudoState"))
        .isEqualTo("Junction");
    assertThat(CreateElementRequest.normalizeModelType("ShallowHistoryPseudoState"))
        .isEqualTo("ShallowHistory");
    assertThat(CreateElementRequest.normalizeModelType("DeepHistoryPseudoState"))
        .isEqualTo("DeepHistory");
    assertThat(CreateElementRequest.normalizeModelType("TerminatePseudoState"))
        .isEqualTo("Terminate");
    assertThat(CreateElementRequest.normalizeModelType("ForkPseudoState")).isEqualTo("Fork");
    assertThat(CreateElementRequest.normalizeModelType("JoinPseudoState")).isEqualTo("Join");
  }

  @Test
  void relationshipTypeNormalizationCoversTransitionAlias() {
    assertThat(CreateRelationshipRequest.normalizeRelationshipType("Transition"))
        .isEqualTo("Transition2");
    assertThat(CreateRelationshipRequest.normalizeRelationshipType("Transition2"))
        .isEqualTo("Transition2");
    assertThat(CreateRelationshipRequest.normalizeRelationshipType("ControlFlow"))
        .isEqualTo("ControlFlow");
    assertThat(CreateRelationshipRequest.normalizeRelationshipType("ObjectFlow"))
        .isEqualTo("ObjectFlow");
  }

  @Test
  void stateMachineElementSpecValidatesTransitionKindsAndFieldPresence() {
    assertThat(StateMachineElementSpec.isSupportedTransitionKind("external")).isTrue();
    assertThat(StateMachineElementSpec.isSupportedTransitionKind("internal")).isTrue();
    assertThat(StateMachineElementSpec.isSupportedTransitionKind("local")).isTrue();
    assertThat(StateMachineElementSpec.isSupportedTransitionKind("unknown")).isFalse();

    StateMachineElementSpec stateSpec = new StateMachineElementSpec("init()", "run()", "cleanup()");
    assertThat(stateSpec.hasStateFields()).isTrue();
    assertThat(stateSpec.hasTransitionFields()).isFalse();
    assertThat(stateSpec.hasAnyField()).isTrue();

    StateMachineElementSpec transitionSpec =
        new StateMachineElementSpec(null, null, null, "submit", "isValid", "save()", "local");
    assertThat(transitionSpec.hasStateFields()).isFalse();
    assertThat(transitionSpec.hasTransitionFields()).isTrue();
    assertThat(transitionSpec.hasAnyField()).isTrue();
  }

  @Test
  void zeroNoiseSerializationOmitsEmptyActivityAndStateMachineFields() {
    ElementDetailsDto classElement =
        new ElementDetailsDto("c-1", "Order", "Class", "", List.of(), List.of(), "");
    JsonObject classJson = gson.toJsonTree(classElement).getAsJsonObject();
    assertThat(classJson.has("activity")).isFalse();
    assertThat(classJson.has("stateMachine")).isFalse();

    ActivityDetailsDto emptyActivity = new ActivityDetailsDto("", "", List.of(), "");
    assertThat(emptyActivity.isEmpty()).isTrue();

    ElementDetailsDto actionWithEmptyActivity =
        new ElementDetailsDto(
            "a-1",
            "Process",
            "ActivityAction",
            "",
            List.of(),
            List.of(),
            "",
            Optional.empty(),
            false,
            Optional.empty(),
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(emptyActivity),
            Optional.empty());
    JsonObject actionJson = gson.toJsonTree(actionWithEmptyActivity).getAsJsonObject();
    assertThat(actionJson.has("activity")).isFalse();

    EdgeDto emptySummaryEdge =
        new EdgeDto(
            "e-1",
            "m-1",
            "",
            "Transition2",
            "Transition2",
            "s-1",
            "s-2",
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(new ActivityEdgeSummaryDto("")),
            Optional.of(new StateMachineEdgeSummaryDto("", "", "", "")));
    JsonObject edgeJson = gson.toJsonTree(emptySummaryEdge).getAsJsonObject();
    assertThat(edgeJson.has("activity")).isFalse();
    assertThat(edgeJson.has("stateMachine")).isFalse();
  }

  @Test
  void updateElementRequestDetectsActivityAndStateMachineMutations() {
    UpdateElementRequest emptyReq =
        new UpdateElementRequest(null, null, null, null, null, null, null, null, null, null);
    assertThat(emptyReq.hasAnyMutation()).isFalse();

    UpdateElementRequest activityReq =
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
            new ActivityElementSpec("x > 0", null),
            null);
    assertThat(activityReq.hasAnyMutation()).isTrue();

    UpdateElementRequest smReq =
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
            new StateMachineElementSpec("", null, null));
    assertThat(smReq.hasAnyMutation()).isTrue();
  }
}
