package io.github.venth.vpmcp.domain.linter;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.venth.vpmcp.domain.ActivityEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnEdgeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineEdgeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class DiagramLinterTest {

  private static NodeDto node(
      String id, String modelId, String name, String modelType, String parentId) {
    return new NodeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        parentId,
        List.of(),
        Optional.empty(),
        Optional.empty());
  }

  private static NodeDto nodeWithStereotypes(
      String id,
      String modelId,
      String name,
      String modelType,
      String parentId,
      List<String> stereotypes) {
    return new NodeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        parentId,
        stereotypes,
        Optional.empty(),
        Optional.empty());
  }

  private static NodeDto bpmnNode(
      String id,
      String modelId,
      String name,
      String modelType,
      String parentId,
      BpmnNodeSummaryDto bpmn) {
    return new NodeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        parentId,
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        List.of(),
        Optional.of(bpmn));
  }

  private static NodeDto activityNode(
      String id, String modelId, String name, String modelType, String kind) {
    return new NodeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        "",
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        List.of(),
        Optional.empty(),
        Optional.of(new ActivityNodeSummaryDto(kind)),
        Optional.empty());
  }

  private static NodeDto smNode(
      String id,
      String modelId,
      String name,
      String modelType,
      String parentId,
      StateMachineNodeSummaryDto sm) {
    return new NodeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        parentId,
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.ofNullable(sm));
  }

  private static NodeDto compNode(
      String id,
      String modelId,
      String name,
      String modelType,
      String parentId,
      ComponentNodeSummaryDto comp) {
    return new NodeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        parentId,
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.ofNullable(comp),
        Optional.empty());
  }

  private static NodeDto depNode(
      String id,
      String modelId,
      String name,
      String modelType,
      String parentId,
      DeploymentNodeSummaryDto dep) {
    return new NodeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        parentId,
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.ofNullable(dep));
  }

  private static NodeDto reqNode(
      String id, String modelId, String name, String parentId, RequirementNodeSummaryDto req) {
    return new NodeDto(
        id,
        modelId,
        name,
        "Requirement",
        "Requirement",
        parentId,
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.ofNullable(req),
        Optional.empty());
  }

  private static EdgeDto edge(
      String id, String modelId, String name, String modelType, String sourceId, String targetId) {
    return new EdgeDto(
        id, modelId, name, modelType, modelType, sourceId, targetId, Optional.empty());
  }

  private static EdgeDto bpmnEdge(
      String id,
      String modelId,
      String name,
      String modelType,
      String sourceId,
      String targetId,
      BpmnEdgeSummaryDto bpmn) {
    return new EdgeDto(
        id,
        modelId,
        name,
        modelType,
        modelType,
        sourceId,
        targetId,
        Optional.empty(),
        Optional.empty(),
        Optional.of(bpmn));
  }

  private static EdgeDto activityEdge(
      String id, String modelId, String modelType, String sourceId, String targetId, String guard) {
    return new EdgeDto(
        id,
        modelId,
        "",
        modelType,
        modelType,
        sourceId,
        targetId,
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        guard == null ? Optional.empty() : Optional.of(new ActivityEdgeSummaryDto(guard)),
        Optional.empty());
  }

  private static EdgeDto smEdge(
      String id, String modelId, String sourceId, String targetId, String guard) {
    return new EdgeDto(
        id,
        modelId,
        "",
        "Transition2",
        "Transition2",
        sourceId,
        targetId,
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        guard == null
            ? Optional.empty()
            : Optional.of(new StateMachineEdgeSummaryDto(null, guard, null, null)));
  }

  private static EdgeDto messageEdge(
      String id,
      String modelId,
      String name,
      String sourceId,
      String targetId,
      String operationId,
      String operationName) {
    return new EdgeDto(
        id,
        modelId,
        name,
        "Message",
        "Message",
        sourceId,
        targetId,
        Optional.empty(),
        Optional.of(
            new MessageDetailsDto(
                Optional.of("call"),
                Optional.of("1"),
                Optional.empty(),
                Optional.ofNullable(operationId),
                Optional.ofNullable(operationName))));
  }

  private static EdgeDto depEdge(
      String id,
      String modelId,
      String modelType,
      String sourceId,
      String targetId,
      boolean isManifestation) {
    return new EdgeDto(
        id,
        modelId,
        "",
        modelType,
        modelType,
        sourceId,
        targetId,
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        isManifestation ? Optional.of(new DeploymentEdgeSummaryDto(true)) : Optional.empty());
  }

  private static void assertAllViolationsHaveGuidance(DiagramValidationResultDto result) {
    for (DiagramViolationDto v : result.getViolations()) {
      assertThat(v.getMessage()).isNotBlank();
      assertThat(v.getRationale()).isNotBlank();
      assertThat(v.getSuggestion()).isNotBlank();
      assertThat(v.getCategory()).isNotBlank();
    }
  }

  @Nested
  class GeneralRulesTest {

    @Test
    void gen001FlagsUnnamedNamedElementAndExcludesControlAndAuxiliaryNodes() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-gen1",
              "General 1",
              "ClassDiagram",
              "",
              List.of(
                  node("s-cls-blank", "m-cls-blank", "   ", "Class", ""),
                  node("s-cls-ok", "m-cls-ok", "Order", "Class", ""),
                  node("s-note", "m-note", "", "NOTE", ""),
                  node("s-html-note", "m-hnote", "", "HTMLNote", ""),
                  node("s-overview", "m-overview", "", "DiagramOverview", ""),
                  node("s-frame", "m-frame", "", "Frame", ""),
                  node("s-cf", "m-cf", "", "CombinedFragment", ""),
                  node("s-op", "m-op", "", "InteractionOperand", ""),
                  node("s-act-init", "m-init", "", "InitialNode", ""),
                  node("s-act-dec", "m-dec", "", "DecisionNode", ""),
                  node("s-sm-init", "m-sminit", "", "InitialPseudoState", ""),
                  node("s-sm-final", "m-smfinal", "", "FinalState2", ""),
                  node("s-sm-choice", "m-smchoice", "", "Choice", ""),
                  bpmnNode(
                      "s-bp-start",
                      "m-bp-start",
                      "",
                      "BPStartEvent",
                      "",
                      BpmnNodeSummaryDto.event("start", "none", null, false, null)),
                  bpmnNode(
                      "s-bp-gw",
                      "m-bp-gw",
                      "",
                      "BPGateway",
                      "",
                      BpmnNodeSummaryDto.gateway("exclusive"))),
              List.of(edge("e-1", "me-1", "", "Association", "s-cls-blank", "s-cls-ok")));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      List<DiagramViolationDto> gen001 =
          res.getViolations().stream()
              .filter(v -> "GEN-001".equals(v.getRuleId()))
              .collect(Collectors.toList());
      assertThat(gen001).hasSize(1);
      assertThat(gen001.get(0).getSeverity()).isEqualTo("warning");
      assertThat(gen001.get(0).getDiagramElementId()).contains("s-cls-blank");
      assertThat(gen001.get(0).getModelElementId()).contains("m-cls-blank");
      assertThat(gen001.get(0).getMessage())
          .isEqualTo("Unnamed Class has a blank name.")
          .doesNotContain("s-cls-blank");
    }

    @Test
    void gen002FlagsCaseInsensitiveDuplicateNamesOfSameModelTypeExcludingSameModelId() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-gen2",
              "General 2",
              "ClassDiagram",
              "",
              List.of(
                  node("s-1", "m-1", "OrderService", "Class", ""),
                  node("s-1-dupview", "m-1", "OrderService", "Class", ""),
                  node("s-2", "m-2", "  orderservice ", "Class", ""),
                  node("s-3", "m-3", "OrderService", "Package", ""),
                  node("s-note-1", "mn-1", "TODO", "NOTE", ""),
                  node("s-note-2", "mn-2", "TODO", "NOTE", "")),
              List.of());

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      List<DiagramViolationDto> gen002 =
          res.getViolations().stream()
              .filter(v -> "GEN-002".equals(v.getRuleId()))
              .collect(Collectors.toList());
      assertThat(gen002).hasSize(1);
      assertThat(gen002.get(0).getSeverity()).isEqualTo("warning");
      assertThat(gen002.get(0).getDiagramElementId()).contains("s-2");
      assertThat(gen002.get(0).getModelElementId()).contains("m-2");
      assertThat(gen002.get(0).getMessage())
          .contains("Duplicate Class name 'orderservice'")
          .doesNotContain("s-1");
    }

    @Test
    void gen003FlagsDanglingEdgesAndExcludesNoteAnchors() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-gen3",
              "General 3",
              "ClassDiagram",
              "",
              List.of(
                  node("s-1", "m-1", "Order", "Class", ""),
                  node("s-note", "m-note", "", "NOTE", "")),
              List.of(
                  edge("e-missing-to", "me-1", "", "Association", "s-1", ""),
                  edge("e-ghost-node", "me-2", "", "Dependency", "s-1", "s-nonexistent"),
                  edge("e-anchor", "", "", "Anchor", "s-note", ""),
                  edge("e-notelink", "", "", "NoteLink", "s-note", "")));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.isValid()).isFalse();
      List<DiagramViolationDto> gen003 =
          res.getViolations().stream()
              .filter(v -> "GEN-003".equals(v.getRuleId()))
              .collect(Collectors.toList());
      assertThat(gen003)
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactlyInAnyOrder("e-missing-to", "e-ghost-node");
      assertThat(gen003)
          .allSatisfy(
              v ->
                  assertThat(v.getMessage())
                      .doesNotContain("e-missing-to")
                      .doesNotContain("e-ghost-node")
                      .doesNotContain("s-nonexistent"));
    }
  }

  @Nested
  class BpmnRulesTest {

    @Test
    void validBpmnProcessAcrossLanesAndSubProcessWithBlackBoxPoolProducesZeroViolations() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-bpmn-ok",
              "Order Fulfillment",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode(
                      "pool-ext",
                      "mp-ext",
                      "Customer",
                      "BPPool",
                      "",
                      BpmnNodeSummaryDto.pool(true)),
                  bpmnNode(
                      "pool-main",
                      "mp-main",
                      "Fulfillment",
                      "BPPool",
                      "",
                      BpmnNodeSummaryDto.pool(false)),
                  bpmnNode(
                      "lane-1", "ml-1", "Sales", "BPLane", "pool-main", BpmnNodeSummaryDto.lane()),
                  bpmnNode(
                      "lane-2", "ml-2", "Ops", "BPLane", "pool-main", BpmnNodeSummaryDto.lane()),
                  bpmnNode(
                      "ev-start",
                      "me-start",
                      "Received",
                      "BPStartEvent",
                      "lane-1",
                      BpmnNodeSummaryDto.event("start", "message", null, false, null)),
                  bpmnNode(
                      "task-1",
                      "mt-1",
                      "Validate",
                      "BPTask",
                      "lane-1",
                      BpmnNodeSummaryDto.task("service", "none", false)),
                  bpmnNode(
                      "ev-bound",
                      "me-bound",
                      "Timeout",
                      "BPIntermediateEvent",
                      "task-1",
                      BpmnNodeSummaryDto.event("intermediate", "timer", true, false, "mt-1")),
                  bpmnNode(
                      "gw-xor",
                      "mg-xor",
                      "Valid?",
                      "BPGateway",
                      "lane-1",
                      BpmnNodeSummaryDto.gateway("exclusive")),
                  bpmnNode(
                      "sp-1",
                      "msp-1",
                      "Pack",
                      "BPSubProcess",
                      "lane-2",
                      BpmnNodeSummaryDto.subProcess(
                          "embedded", "none", false, false, false, false)),
                  bpmnNode(
                      "ev-end-ok",
                      "me-end-ok",
                      "Done",
                      "BPEndEvent",
                      "lane-2",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null)),
                  bpmnNode(
                      "ev-end-err",
                      "me-end-err",
                      "Aborted",
                      "BPEndEvent",
                      "lane-1",
                      BpmnNodeSummaryDto.event("end", "terminate", null, true, null))),
              List.of(
                  bpmnEdge(
                      "mf-1",
                      "mmf-1",
                      "Order",
                      "BPMessageFlow",
                      "pool-ext",
                      "ev-start",
                      BpmnEdgeSummaryDto.messageFlow("Order")),
                  bpmnEdge(
                      "sf-1",
                      "msf-1",
                      "",
                      "BPSequenceFlow",
                      "ev-start",
                      "task-1",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-2",
                      "msf-2",
                      "",
                      "BPSequenceFlow",
                      "task-1",
                      "gw-xor",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-3",
                      "msf-3",
                      "yes",
                      "BPSequenceFlow",
                      "gw-xor",
                      "sp-1",
                      BpmnEdgeSummaryDto.sequenceFlow("expression", "valid == true", false)),
                  bpmnEdge(
                      "sf-4",
                      "msf-4",
                      "no",
                      "BPSequenceFlow",
                      "gw-xor",
                      "ev-end-err",
                      BpmnEdgeSummaryDto.sequenceFlow("default", null, true)),
                  bpmnEdge(
                      "sf-5",
                      "msf-5",
                      "",
                      "BPSequenceFlow",
                      "sp-1",
                      "ev-end-ok",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-6",
                      "msf-6",
                      "",
                      "BPSequenceFlow",
                      "ev-bound",
                      "ev-end-err",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false))));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertThat(res.isValid()).isTrue();
      assertThat(res.getViolations()).isEmpty();
      assertThat(res.getSummary().getRulesEvaluated()).isEqualTo(11);
    }

    @Test
    void bpmn001AndBpmn002FlagIncomingToStartAndOutgoingFromEnd() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-bpmn-12",
              "Bad Events",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode(
                      "s-start",
                      "m-start",
                      "Start",
                      "BPStartEvent",
                      "",
                      BpmnNodeSummaryDto.event("start", "none", null, false, null)),
                  bpmnNode(
                      "s-task",
                      "m-task",
                      "Work",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "s-end",
                      "m-end",
                      "End",
                      "BPEndEvent",
                      "",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null))),
              List.of(
                  bpmnEdge(
                      "sf-bad-start",
                      "msf-1",
                      "",
                      "BPSequenceFlow",
                      "s-task",
                      "s-start",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-bad-end",
                      "msf-2",
                      "",
                      "BPSequenceFlow",
                      "s-end",
                      "s-task",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false))));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.isValid()).isFalse();
      assertThat(res.getViolations())
          .extracting(DiagramViolationDto::getRuleId)
          .contains("BPMN-001", "BPMN-002");
    }

    @Test
    void bpmn003FlagsNonEmptyProcessMissingStartOrEndAndIgnoresEmptyDiagram() {
      DiagramGraph empty =
          new DiagramGraph("d-empty", "Empty", "BusinessProcessDiagram", "", List.of(), List.of());
      assertThat(DiagramLinter.validate(empty).getViolations()).isEmpty();

      DiagramGraph noStartEnd =
          new DiagramGraph(
              "d-no-se",
              "Only Tasks",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode(
                      "t-1",
                      "mt-1",
                      "Step A",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "t-2",
                      "mt-2",
                      "Step B",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", false))),
              List.of(
                  bpmnEdge(
                      "sf-1",
                      "msf-1",
                      "",
                      "BPSequenceFlow",
                      "t-1",
                      "t-2",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false))));

      DiagramValidationResultDto res = DiagramLinter.validate(noStartEnd);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "BPMN-003".equals(v.getRuleId()))
          .hasSize(1)
          .first()
          .satisfies(v -> assertThat(v.getSeverity()).isEqualTo("warning"));
    }

    @Test
    void bpmn004AndBpmn005DetectCrossPoolSequenceFlowAndSamePoolMessageFlow() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-bpmn-45",
              "Pools",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode("p1", "mp1", "Pool A", "BPPool", "", BpmnNodeSummaryDto.pool(false)),
                  bpmnNode("l1", "ml1", "Lane A1", "BPLane", "p1", BpmnNodeSummaryDto.lane()),
                  bpmnNode(
                      "sp1",
                      "msp1",
                      "Sub A",
                      "BPSubProcess",
                      "l1",
                      BpmnNodeSummaryDto.subProcess(
                          "embedded", "none", false, false, false, false)),
                  bpmnNode(
                      "s1",
                      "ms1",
                      "Start A",
                      "BPStartEvent",
                      "l1",
                      BpmnNodeSummaryDto.event("start", "none", null, false, null)),
                  bpmnNode(
                      "t1",
                      "mt1",
                      "Task A",
                      "BPTask",
                      "sp1",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "e1",
                      "me1",
                      "End A",
                      "BPEndEvent",
                      "l1",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null)),
                  bpmnNode("p2", "mp2", "Pool B", "BPPool", "", BpmnNodeSummaryDto.pool(false)),
                  bpmnNode(
                      "s2",
                      "ms2",
                      "Start B",
                      "BPStartEvent",
                      "p2",
                      BpmnNodeSummaryDto.event("start", "none", null, false, null)),
                  bpmnNode(
                      "t2",
                      "mt2",
                      "Task B",
                      "BPTask",
                      "p2",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "e2",
                      "me2",
                      "End B",
                      "BPEndEvent",
                      "p2",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null))),
              List.of(
                  bpmnEdge(
                      "sf-a1",
                      "msfa1",
                      "",
                      "BPSequenceFlow",
                      "s1",
                      "t1",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-a2",
                      "msfa2",
                      "",
                      "BPSequenceFlow",
                      "t1",
                      "e1",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-b1",
                      "msfb1",
                      "",
                      "BPSequenceFlow",
                      "s2",
                      "t2",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-b2",
                      "msfb2",
                      "",
                      "BPSequenceFlow",
                      "t2",
                      "e2",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  // Cross-pool SequenceFlow: t1 (Pool A -> Lane A1 -> Sub A) -> t2 (Pool B)
                  bpmnEdge(
                      "sf-cross",
                      "msf-cross",
                      "",
                      "BPSequenceFlow",
                      "t1",
                      "t2",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  // Same-pool MessageFlow: s1 (Pool A -> Lane A1) -> t1 (Pool A -> Lane A1 -> Sub
                  // A)
                  bpmnEdge(
                      "mf-same",
                      "mmf-same",
                      "",
                      "BPMessageFlow",
                      "s1",
                      "t1",
                      BpmnEdgeSummaryDto.messageFlow(null))));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.isValid()).isFalse();
      assertThat(res.getViolations())
          .filteredOn(v -> "BPMN-004".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("sf-cross");
      assertThat(res.getViolations())
          .filteredOn(v -> "BPMN-005".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("mf-same");
    }

    @Test
    void bpmn005FlagsMessageFlowBetweenTwoUnpooledNodesWhileAllowingPoolToUnpooled() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-bpmn-5-unpooled",
              "Unpooled Message Flows",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode(
                      "p-ext", "mp-ext", "External", "BPPool", "", BpmnNodeSummaryDto.pool(true)),
                  bpmnNode(
                      "s-top",
                      "ms-top",
                      "Start",
                      "BPStartEvent",
                      "",
                      BpmnNodeSummaryDto.event("start", "message", null, false, null)),
                  bpmnNode(
                      "t-top1",
                      "mt-top1",
                      "Task 1",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "t-top2",
                      "mt-top2",
                      "Task 2",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "e-top",
                      "me-top",
                      "End",
                      "BPEndEvent",
                      "",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null))),
              List.of(
                  bpmnEdge(
                      "sf-1",
                      "msf1",
                      "",
                      "BPSequenceFlow",
                      "s-top",
                      "t-top1",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-2",
                      "msf2",
                      "",
                      "BPSequenceFlow",
                      "t-top1",
                      "t-top2",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-3",
                      "msf3",
                      "",
                      "BPSequenceFlow",
                      "t-top2",
                      "e-top",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  // Allowed: Pool -> unpooled node
                  bpmnEdge(
                      "mf-valid",
                      "mmf-valid",
                      "Incoming",
                      "BPMessageFlow",
                      "p-ext",
                      "s-top",
                      BpmnEdgeSummaryDto.messageFlow("Order")),
                  // Invalid: unpooled -> unpooled (same implicit process)
                  bpmnEdge(
                      "mf-unpooled",
                      "mmf-unpooled",
                      "InternalMsg",
                      "BPMessageFlow",
                      "t-top1",
                      "t-top2",
                      BpmnEdgeSummaryDto.messageFlow("Bad"))));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.isValid()).isFalse();
      assertThat(res.getViolations())
          .filteredOn(v -> "BPMN-005".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("mf-unpooled");
    }

    @Test
    void bpmn007ExemptsUnlinkedTasksInsideExpandedAdHocSubProcess() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-bpmn-adhoc",
              "Ad-Hoc SubProcess",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode(
                      "s",
                      "ms",
                      "Start",
                      "BPStartEvent",
                      "",
                      BpmnNodeSummaryDto.event("start", "none", null, false, null)),
                  bpmnNode(
                      "sp-adhoc",
                      "msp-adhoc",
                      "Handle Case",
                      "BPSubProcess",
                      "",
                      BpmnNodeSummaryDto.subProcess("embedded", "none", true, false, false, false)),
                  bpmnNode(
                      "t-adhoc-1",
                      "mt-a1",
                      "Review Docs",
                      "BPTask",
                      "sp-adhoc",
                      BpmnNodeSummaryDto.task("user", "none", false)),
                  bpmnNode(
                      "t-adhoc-2",
                      "mt-a2",
                      "Call Customer",
                      "BPTask",
                      "sp-adhoc",
                      BpmnNodeSummaryDto.task("manual", "none", false)),
                  bpmnNode(
                      "sp-regular",
                      "msp-reg",
                      "Regular Sub",
                      "BPSubProcess",
                      "",
                      BpmnNodeSummaryDto.subProcess(
                          "embedded", "none", false, false, false, false)),
                  bpmnNode(
                      "t-reg-orphan",
                      "mt-r1",
                      "Regular Orphan",
                      "BPTask",
                      "sp-regular",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "e",
                      "me",
                      "End",
                      "BPEndEvent",
                      "",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null))),
              List.of(
                  bpmnEdge(
                      "sf-1",
                      "msf1",
                      "",
                      "BPSequenceFlow",
                      "s",
                      "sp-adhoc",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-2",
                      "msf2",
                      "",
                      "BPSequenceFlow",
                      "sp-adhoc",
                      "sp-regular",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-3",
                      "msf3",
                      "",
                      "BPSequenceFlow",
                      "sp-regular",
                      "e",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false))));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "BPMN-007".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("t-reg-orphan");
    }

    @Test
    void bpmn006WarnsOnMissingConditionAndErrorsOnMultipleDefaultsWhileIgnoringParallelGateway() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-bpmn-6",
              "Gateways",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode(
                      "s",
                      "ms",
                      "Start",
                      "BPStartEvent",
                      "",
                      BpmnNodeSummaryDto.event("start", "none", null, false, null)),
                  bpmnNode(
                      "gw-missing-cond",
                      "mg1",
                      "XorMissing",
                      "BPGateway",
                      "",
                      BpmnNodeSummaryDto.gateway("exclusive")),
                  bpmnNode(
                      "gw-two-defaults",
                      "mg2",
                      "OrTwoDefaults",
                      "BPGateway",
                      "",
                      BpmnNodeSummaryDto.gateway("inclusive")),
                  bpmnNode(
                      "gw-parallel",
                      "mg3",
                      "AndSplit",
                      "BPGateway",
                      "",
                      BpmnNodeSummaryDto.gateway("parallel")),
                  bpmnNode(
                      "e1",
                      "me1",
                      "End1",
                      "BPEndEvent",
                      "",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null)),
                  bpmnNode(
                      "e2",
                      "me2",
                      "End2",
                      "BPEndEvent",
                      "",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null))),
              List.of(
                  bpmnEdge(
                      "sf-0",
                      "msf0",
                      "",
                      "BPSequenceFlow",
                      "s",
                      "gw-missing-cond",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-1",
                      "msf1",
                      "",
                      "BPSequenceFlow",
                      "gw-missing-cond",
                      "gw-two-defaults",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-2",
                      "msf2",
                      "",
                      "BPSequenceFlow",
                      "gw-missing-cond",
                      "gw-parallel",
                      BpmnEdgeSummaryDto.sequenceFlow("default", null, true)),
                  bpmnEdge(
                      "sf-3",
                      "msf3",
                      "",
                      "BPSequenceFlow",
                      "gw-two-defaults",
                      "e1",
                      BpmnEdgeSummaryDto.sequenceFlow("default", null, true)),
                  bpmnEdge(
                      "sf-4",
                      "msf4",
                      "",
                      "BPSequenceFlow",
                      "gw-two-defaults",
                      "e2",
                      BpmnEdgeSummaryDto.sequenceFlow("default", null, true)),
                  bpmnEdge(
                      "sf-5",
                      "msf5",
                      "",
                      "BPSequenceFlow",
                      "gw-parallel",
                      "e1",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-6",
                      "msf6",
                      "",
                      "BPSequenceFlow",
                      "gw-parallel",
                      "e2",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false))));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      List<DiagramViolationDto> bpmn006 =
          res.getViolations().stream()
              .filter(v -> "BPMN-006".equals(v.getRuleId()))
              .collect(Collectors.toList());
      assertThat(bpmn006)
          .anySatisfy(
              v -> {
                assertThat(v.getDiagramElementId()).contains("gw-two-defaults");
                assertThat(v.getSeverity()).isEqualTo("error");
              })
          .anySatisfy(
              v -> {
                assertThat(v.getDiagramElementId()).contains("gw-missing-cond");
                assertThat(v.getSeverity()).isEqualTo("warning");
              })
          .noneMatch(v -> v.getDiagramElementId().orElse("").equals("gw-parallel"));
    }

    @Test
    void bpmn007AndBpmn008FlagDisconnectedFlowNodeAndInvalidBoundaryEvents() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-bpmn-78",
              "Disconnected and Boundary",
              "BusinessProcessDiagram",
              "",
              List.of(
                  bpmnNode(
                      "s",
                      "ms",
                      "Start",
                      "BPStartEvent",
                      "",
                      BpmnNodeSummaryDto.event("start", "none", null, false, null)),
                  bpmnNode(
                      "t-connected",
                      "mt1",
                      "Connected Task",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "t-orphan",
                      "mt2",
                      "Orphan Task",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", false)),
                  bpmnNode(
                      "t-comp",
                      "mt-comp",
                      "Compensate",
                      "BPTask",
                      "",
                      BpmnNodeSummaryDto.task("none", "none", true)),
                  bpmnNode(
                      "b-incoming",
                      "mb1",
                      "BoundaryWithIncoming",
                      "BPIntermediateEvent",
                      "t-connected",
                      BpmnNodeSummaryDto.event("intermediate", "timer", true, false, "mt1")),
                  bpmnNode(
                      "b-unattached",
                      "mb2",
                      "UnattachedErrorCatch",
                      "BoundaryEvent",
                      "",
                      BpmnNodeSummaryDto.event("intermediate", "error", true, false, null)),
                  bpmnNode(
                      "e",
                      "me",
                      "End",
                      "BPEndEvent",
                      "",
                      BpmnNodeSummaryDto.event("end", "none", null, null, null))),
              List.of(
                  bpmnEdge(
                      "sf-1",
                      "msf1",
                      "",
                      "BPSequenceFlow",
                      "s",
                      "t-connected",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-2",
                      "msf2",
                      "",
                      "BPSequenceFlow",
                      "t-connected",
                      "e",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false)),
                  bpmnEdge(
                      "sf-bad-b",
                      "msf3",
                      "",
                      "BPSequenceFlow",
                      "t-connected",
                      "b-incoming",
                      BpmnEdgeSummaryDto.sequenceFlow("none", null, false))));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "BPMN-007".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("t-orphan");
      assertThat(res.getViolations())
          .filteredOn(v -> "BPMN-008".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactlyInAnyOrder("b-incoming", "b-unattached");
    }
  }

  @Nested
  class ActivityRulesTest {

    @Test
    void activityRulesCoverAct001ToAct004AndPassOnValidDiagram() {
      DiagramGraph valid =
          new DiagramGraph(
              "d-act-ok",
              "Valid Activity",
              "ActivityDiagram",
              "",
              List.of(
                  activityNode("init", "mi", "", "InitialNode", "initial"),
                  activityNode("dec", "md", "", "DecisionNode", "decision"),
                  activityNode("fork", "mf", "", "ForkNode", "fork"),
                  activityNode("a1", "ma1", "Charge", "ActivityAction", "action"),
                  activityNode("a2", "ma2", "Notify", "ActivityAction", "action"),
                  activityNode("join", "mj", "", "JoinNode", "join"),
                  activityNode("fin", "mfin", "", "ActivityFinalNode", "activity_final")),
              List.of(
                  activityEdge("cf1", "m1", "ControlFlow", "init", "dec", null),
                  activityEdge("cf2", "m2", "ControlFlow", "dec", "fork", "valid"),
                  activityEdge("cf3", "m3", "ControlFlow", "dec", "fin", "else"),
                  activityEdge("cf4", "m4", "ControlFlow", "fork", "a1", null),
                  activityEdge("cf5", "m5", "ControlFlow", "fork", "a2", null),
                  activityEdge("cf6", "m6", "ControlFlow", "a1", "join", null),
                  activityEdge("cf7", "m7", "ControlFlow", "a2", "join", null),
                  activityEdge("cf8", "m8", "ControlFlow", "join", "fin", null)));

      assertThat(DiagramLinter.validate(valid).getViolations()).isEmpty();

      DiagramGraph flawed =
          new DiagramGraph(
              "d-act-bad",
              "Flawed Activity",
              "ActivityDiagram",
              "",
              List.of(
                  activityNode("init", "mi", "", "InitialNode", "initial"),
                  activityNode("dec", "md", "", "DecisionNode", "decision"),
                  activityNode("fork", "mf", "", "ForkNode", "fork"),
                  activityNode("join", "mj", "", "JoinNode", "join"),
                  activityNode("iso", "miso", "IsolatedAction", "ActivityAction", "action"),
                  activityNode("fin", "mfin", "", "ActivityFinalNode", "activity_final")),
              List.of(
                  // Incoming to InitialNode -> UML-ACT-001
                  activityEdge("cf-bad-init", "m1", "ControlFlow", "dec", "init", "ok"),
                  // Diverging DecisionNode missing guard -> UML-ACT-002
                  activityEdge("cf-unguarded", "m2", "ControlFlow", "dec", "fork", null),
                  // ForkNode with <2 outgoing, JoinNode with <2 incoming -> UML-ACT-003
                  activityEdge("cf-fork1", "m3", "ControlFlow", "fork", "join", null),
                  activityEdge("cf-join-out", "m4", "ControlFlow", "join", "fin", null),
                  // Outgoing from ActivityFinalNode -> UML-ACT-001
                  activityEdge("cf-bad-fin", "m5", "ControlFlow", "fin", "dec", null)));

      DiagramValidationResultDto res = DiagramLinter.validate(flawed);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .extracting(DiagramViolationDto::getRuleId)
          .contains("UML-ACT-001", "UML-ACT-002", "UML-ACT-003", "UML-ACT-004");
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-ACT-004".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("iso");
    }
  }

  @Nested
  class StateMachineRulesTest {

    @Test
    void stateMachineRulesRespectCompositeStateContainmentAndDetectSm001ToSm003() {
      DiagramGraph validComposite =
          new DiagramGraph(
              "d-sm-ok",
              "Valid Composite SM",
              "StateDiagram",
              "",
              List.of(
                  smNode(
                      "init-top",
                      "m-init-top",
                      "",
                      "InitialPseudoState",
                      "",
                      StateMachineNodeSummaryDto.pseudoState("initial")),
                  smNode(
                      "st-comp",
                      "m-comp",
                      "Active",
                      "State2",
                      "",
                      StateMachineNodeSummaryDto.state(null, null, null, true)),
                  node("reg-1", "m-reg-1", "", "Region", "st-comp"),
                  smNode(
                      "init-sub",
                      "m-init-sub",
                      "",
                      "InitialPseudoState",
                      "reg-1",
                      StateMachineNodeSummaryDto.pseudoState("initial")),
                  smNode(
                      "st-sub",
                      "m-sub",
                      "Running",
                      "State2",
                      "reg-1",
                      StateMachineNodeSummaryDto.state(null, null, null, false)),
                  smNode(
                      "choice-1",
                      "m-ch",
                      "",
                      "Choice",
                      "",
                      StateMachineNodeSummaryDto.pseudoState("choice")),
                  smNode(
                      "fin-1",
                      "m-fin",
                      "",
                      "FinalState2",
                      "",
                      StateMachineNodeSummaryDto.pseudoState("final"))),
              List.of(
                  smEdge("t1", "mt1", "init-top", "st-comp", null),
                  smEdge("t2", "mt2", "init-sub", "st-sub", null),
                  smEdge("t3", "mt3", "st-comp", "choice-1", null),
                  smEdge("t4", "mt4", "choice-1", "fin-1", "done"),
                  smEdge("t5", "mt5", "choice-1", "st-comp", "else")));

      assertThat(DiagramLinter.validate(validComposite).getViolations()).isEmpty();

      DiagramGraph flawed =
          new DiagramGraph(
              "d-sm-bad",
              "Flawed SM",
              "StateDiagram",
              "",
              List.of(
                  smNode(
                      "init-bad",
                      "m-init-bad",
                      "",
                      "InitialPseudoState",
                      "",
                      StateMachineNodeSummaryDto.pseudoState("initial")),
                  smNode(
                      "st-reach",
                      "m-reach",
                      "Idle",
                      "State2",
                      "",
                      StateMachineNodeSummaryDto.state(null, null, null, false)),
                  smNode(
                      "st-unreach",
                      "m-unreach",
                      "OrphanState",
                      "State2",
                      "",
                      StateMachineNodeSummaryDto.state(null, null, null, false)),
                  smNode(
                      "ch-bad",
                      "m-ch-bad",
                      "",
                      "Choice",
                      "",
                      StateMachineNodeSummaryDto.pseudoState("choice")),
                  smNode(
                      "fin-bad",
                      "m-fin-bad",
                      "",
                      "FinalState2",
                      "",
                      StateMachineNodeSummaryDto.pseudoState("final"))),
              List.of(
                  // InitialPseudoState has 2 outgoing transitions -> UML-SM-001
                  smEdge("t1", "mt1", "init-bad", "st-reach", null),
                  smEdge("t2", "mt2", "init-bad", "ch-bad", null),
                  // Choice has 2 unguarded outgoing transitions -> UML-SM-002
                  smEdge("t3", "mt3", "ch-bad", "st-reach", null),
                  smEdge("t4", "mt4", "ch-bad", "fin-bad", null),
                  // FinalState has outgoing transition -> UML-SM-001
                  smEdge("t5", "mt5", "fin-bad", "st-reach", null)));

      DiagramValidationResultDto res = DiagramLinter.validate(flawed);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .extracting(DiagramViolationDto::getRuleId)
          .contains("UML-SM-001", "UML-SM-002", "UML-SM-003");
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-SM-003".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("st-unreach");
    }
  }

  @Nested
  class ClassDiagramRulesTest {

    @Test
    void cls001DetectsCyclesAndAllowsDiamondDag() {
      DiagramGraph diamond =
          new DiagramGraph(
              "d-cls-dag",
              "Diamond",
              "ClassDiagram",
              "",
              List.of(
                  node("a", "ma", "Base", "Class", ""),
                  node("b", "mb", "Left", "Class", ""),
                  node("c", "mc", "Right", "Class", ""),
                  node("d", "md", "Bottom", "Class", "")),
              List.of(
                  edge("g1", "mg1", "", "Generalization", "b", "a"),
                  edge("g2", "mg2", "", "Generalization", "c", "a"),
                  edge("g3", "mg3", "", "Generalization", "d", "b"),
                  edge("g4", "mg4", "", "Generalization", "d", "c")));
      assertThat(DiagramLinter.validate(diamond).getViolations()).isEmpty();

      DiagramGraph cyclic =
          new DiagramGraph(
              "d-cls-cycle",
              "Cycle",
              "ClassDiagram",
              "",
              List.of(node("a", "ma", "Alpha", "Class", ""), node("b", "mb", "Beta", "Class", "")),
              List.of(
                  edge("g1", "mg1", "", "Generalization", "a", "b"),
                  edge("g2", "mg2", "", "Generalization", "b", "a")));
      DiagramValidationResultDto res = DiagramLinter.validate(cyclic);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.isValid()).isFalse();
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-CLS-001".equals(v.getRuleId()))
          .hasSize(1);
    }

    @Test
    void cls002RecognizesClassWithInterfaceStereotypeAndFlagsInterfaceMisuse() {
      DiagramGraph validVpInterface =
          new DiagramGraph(
              "d-cls-iface-ok",
              "VP Interface",
              "ClassDiagram",
              "",
              List.of(
                  nodeWithStereotypes(
                      "iface-1", "mi-1", "PaymentGateway", "Class", "", List.of("Interface")),
                  nodeWithStereotypes(
                      "iface-2", "mi-2", "Auditable", "Class", "", List.of("interface")),
                  node("impl-1", "mc-1", "StripeGateway", "Class", "")),
              List.of(
                  edge("r1", "mr1", "", "Realization", "impl-1", "iface-1"),
                  edge("g1", "mg1", "", "Generalization", "iface-1", "iface-2")));
      assertThat(DiagramLinter.validate(validVpInterface).getViolations()).isEmpty();

      DiagramGraph misuse =
          new DiagramGraph(
              "d-cls-iface-bad",
              "Misuse",
              "ClassDiagram",
              "",
              List.of(
                  nodeWithStereotypes("iface", "mi", "OrderApi", "Class", "", List.of("Interface")),
                  node("concrete", "mc", "ConcreteOrder", "Class", ""),
                  node("impl", "mimpl", "OrderImpl", "Class", "")),
              List.of(
                  // Realization targeting concrete Class -> UML-CLS-002
                  edge("r-bad", "mr", "", "Realization", "impl", "concrete"),
                  // Interface generalizing concrete Class -> UML-CLS-002
                  edge("g-bad", "mg", "", "Generalization", "iface", "concrete")));
      DiagramValidationResultDto res = DiagramLinter.validate(misuse);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-CLS-002".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactlyInAnyOrder("r-bad", "g-bad");
    }
  }

  @Nested
  class SequenceAndUseCaseRulesTest {

    @Test
    void sequenceRulesHandleActivationAttachmentAndOperationBoundMessages() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-seq",
              "Checkout",
              "InteractionDiagram",
              "",
              List.of(
                  node("ll-1", "mll-1", "client", "InteractionLifeLine", ""),
                  node("act-1", "mact-1", "", "Activation", "ll-1"),
                  node("ll-2", "mll-2", ": OrderService", "InteractionLifeLine", ""),
                  node("act-2", "mact-2", "", "Activation", "ll-2"),
                  node("ll-idle", "mll-3", "unused", "InteractionLifeLine", "")),
              List.of(
                  // Bound to operation, blank name -> valid (NOT flagged by UML-SEQ-002)
                  messageEdge("msg-1", "mm-1", "", "act-1", "act-2", "op-1", "placeOrder"),
                  // Blank name AND no operation -> flagged by UML-SEQ-002 (info)
                  messageEdge("msg-2", "mm-2", "   ", "act-2", "act-1", null, null)));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-SEQ-001".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("ll-idle");
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-SEQ-002".equals(v.getRuleId()))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.getSeverity()).isEqualTo("info");
                assertThat(v.getDiagramElementId()).contains("msg-2");
                assertThat(v.getModelElementId()).contains("mm-2");
                assertThat(v.getMessage())
                    .isEqualTo(
                        "Unnamed Message (: OrderService -> client) has a blank name and no bound"
                            + " operation.")
                    .doesNotContain("msg-2");
              });

      // Fallback wording when endpoints are unnamed/missing.
      DiagramGraph unnamedEndpointsSeq =
          new DiagramGraph(
              "d-seq-unnamed",
              "Unnamed Endpoints",
              "InteractionDiagram",
              "",
              List.of(
                  node("ll-a", "mll-a", "", "InteractionLifeLine", ""),
                  node("ll-b", "mll-b", "", "InteractionLifeLine", "")),
              List.of(messageEdge("msg-raw-99", "mm-raw-99", "", "ll-a", "ll-b", null, null)));
      DiagramValidationResultDto unnamedRes = DiagramLinter.validate(unnamedEndpointsSeq);
      assertThat(unnamedRes.getViolations())
          .filteredOn(v -> "UML-SEQ-002".equals(v.getRuleId()))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.getDiagramElementId()).contains("msg-raw-99");
                assertThat(v.getMessage())
                    .isEqualTo("Unnamed Message has a blank name and no bound operation.")
                    .doesNotContain("msg-raw-99");
              });
    }

    @Test
    void seq002SkipsUnlabeledReplyCreateAndDestroyMessages() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-seq-kinds",
              "Lifecycle Messages",
              "InteractionDiagram",
              "",
              List.of(
                  node("ll-1", "mll-1", "client", "InteractionLifeLine", ""),
                  node("ll-2", "mll-2", "worker", "InteractionLifeLine", "")),
              List.of(
                  new EdgeDto(
                      "msg-create",
                      "mm-create",
                      "",
                      "Message",
                      "Message",
                      "ll-1",
                      "ll-2",
                      Optional.empty(),
                      Optional.of(
                          new MessageDetailsDto(
                              Optional.of("create"),
                              Optional.of("1"),
                              Optional.empty(),
                              Optional.empty(),
                              Optional.empty()))),
                  new EdgeDto(
                      "msg-reply",
                      "mm-reply",
                      "",
                      "Message",
                      "Message",
                      "ll-2",
                      "ll-1",
                      Optional.empty(),
                      Optional.of(
                          new MessageDetailsDto(
                              Optional.of("reply"),
                              Optional.of("2"),
                              Optional.empty(),
                              Optional.empty(),
                              Optional.empty()))),
                  new EdgeDto(
                      "msg-destroy",
                      "mm-destroy",
                      "",
                      "Message",
                      "Message",
                      "ll-1",
                      "ll-2",
                      Optional.empty(),
                      Optional.of(
                          new MessageDetailsDto(
                              Optional.of("destroy"),
                              Optional.of("3"),
                              Optional.empty(),
                              Optional.empty(),
                              Optional.empty()))),
                  messageEdge("msg-call-blank", "mm-call", "", "ll-1", "ll-2", null, null)));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-SEQ-002".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("msg-call-blank");
    }

    @Test
    void useCaseRulesFlagIsolatedElementsAndIncludeExtendOnActor() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-uc",
              "Use Cases",
              "UseCaseDiagram",
              "",
              List.of(
                  node("act-1", "ma-1", "Customer", "Actor", ""),
                  node("uc-1", "muc-1", "Checkout", "UseCase", ""),
                  node("uc-2", "muc-2", "Pay", "UseCase", ""),
                  node("uc-iso", "muc-3", "OrphanUC", "UseCase", "")),
              List.of(
                  edge("e-ok", "me-1", "", "Include", "uc-1", "uc-2"),
                  edge("e-bad", "me-2", "", "Include", "act-1", "uc-1")));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-UC-001".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("uc-iso");
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-UC-002".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("e-bad");
    }
  }

  @Nested
  class ComponentDeploymentAndRequirementRulesTest {

    @Test
    void comp001FlagsUnownedPortAndAcceptsParentOrOwnerComponent() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-comp",
              "Components",
              "ComponentDiagram",
              "",
              List.of(
                  compNode("c1", "mc1", "OrderComp", "Component", "", null),
                  compNode(
                      "p-nested",
                      "mp1",
                      "http",
                      "Port",
                      "c1",
                      new ComponentNodeSummaryDto("mc1", true, false, false, null, null, null)),
                  compNode("p-orphan", "mp2", "floatingPort", "Port", "", null),
                  compNode(
                      "p-off-diagram-pkg",
                      "mp3",
                      "pkgOwnedPort",
                      "Port",
                      "pkg-off-diagram",
                      new ComponentNodeSummaryDto(null, true, false, false, null, null, null))),
              List.of());

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-COMP-001".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactlyInAnyOrder("p-orphan", "p-off-diagram-pkg");
    }

    @Test
    void
        dep001AcceptsNodeToArtifactDeploymentNestingAndManifestationWhileFlaggingUnlinkedArtifact() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-dep",
              "Deployment",
              "DeploymentDiagram",
              "",
              List.of(
                  depNode("n1", "mn1", "AppServer", "Node", "", null),
                  depNode("c1", "mc1", "OrderService", "Component", "", null),
                  depNode("art-deployed", "ma1", "order.jar", "Artifact", "", null),
                  depNode(
                      "art-nested",
                      "ma2",
                      "nested.jar",
                      "Artifact",
                      "n1",
                      new DeploymentNodeSummaryDto("mn1", "nested.jar", null, null, null)),
                  depNode("art-manifest", "ma3", "api.jar", "Artifact", "", null),
                  depNode("art-orphan", "ma4", "orphan.jar", "Artifact", "", null)),
              List.of(
                  // VP 18.1 verified direction: from = Node, to = Artifact
                  depEdge("e-dep", "med1", "Deployment", "n1", "art-deployed", false),
                  // Dependency<<manifest>>
                  depEdge("e-man", "mem1", "Dependency", "art-manifest", "c1", true)));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-DEP-001".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("art-orphan");
    }

    @Test
    void req001AndReq002ValidateMissingFieldsAndLeafTraceabilityInfo() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-req",
              "Requirements",
              "RequirementDiagram",
              "",
              List.of(
                  reqNode(
                      "r-parent",
                      "mr-parent",
                      "Security",
                      "",
                      new RequirementNodeSummaryDto(
                          null, "REQ-001", "System must be secure", null, null, null)),
                  reqNode(
                      "r-leaf-verified",
                      "mr-leaf-v",
                      "TLS",
                      "r-parent",
                      new RequirementNodeSummaryDto(
                          "mr-parent", "REQ-001.1", "Use TLS 1.3", null, null, null)),
                  reqNode(
                      "r-leaf-untraced",
                      "mr-leaf-u",
                      "Audit",
                      "r-parent",
                      new RequirementNodeSummaryDto(
                          "mr-parent", "REQ-001.2", "Audit all logins", null, null, null)),
                  reqNode(
                      "r-leaf-refined",
                      "mr-leaf-r",
                      "CheckoutFlow",
                      "r-parent",
                      new RequirementNodeSummaryDto(
                          "mr-parent", "REQ-001.3", "Refine via UseCase", null, null, null)),
                  reqNode(
                      "r-incomplete",
                      "mr-inc",
                      "IncompleteReq",
                      "",
                      new RequirementNodeSummaryDto(null, null, "", null, null, null)),
                  node("tc-1", "mtc-1", "VerifyTLS", "TestCase", ""),
                  node("uc-1", "muc-1", "Checkout", "UseCase", "")),
              List.of(
                  edge("e-ver", "mev-1", "", "Verify", "tc-1", "r-leaf-verified"),
                  edge("e-ref", "mer-1", "", "RQRefine", "uc-1", "r-leaf-refined")));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-REQ-001".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactly("r-incomplete");
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-REQ-002".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactlyInAnyOrder("r-leaf-untraced", "r-incomplete");
    }

    @Test
    void req002TreatsRequirementDeriveTargetAsNonLeafAndContainmentSourceAsNonLeaf() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-req-derive",
              "Derived Requirements",
              "RequirementDiagram",
              "",
              List.of(
                  reqNode(
                      "r-source",
                      "mr-source",
                      "Braking Safety",
                      "",
                      new RequirementNodeSummaryDto(
                          null, "REQ-100", "Vehicle must stop safely", null, null, null)),
                  reqNode(
                      "r-derived-traced",
                      "mr-derived-traced",
                      "Stopping Distance",
                      "",
                      new RequirementNodeSummaryDto(
                          null, "REQ-101", "Stop within 36m", null, null, null)),
                  reqNode(
                      "r-derived-untraced",
                      "mr-derived-untraced",
                      "ABS Slip Ratio",
                      "",
                      new RequirementNodeSummaryDto(
                          null, "REQ-102", "Slip ratio below 20 percent", null, null, null)),
                  reqNode(
                      "r-container",
                      "mr-container",
                      "Safety Package Req",
                      "",
                      new RequirementNodeSummaryDto(
                          null, "REQ-200", "Container requirement", null, null, null)),
                  reqNode(
                      "r-contained-untraced",
                      "mr-contained-untraced",
                      "Contained Leaf Req",
                      "",
                      new RequirementNodeSummaryDto(
                          null, "REQ-201", "Contained leaf requirement", null, null, null)),
                  node("tc-1", "mtc-1", "VerifyStopping", "TestCase", "")),
              List.of(
                  // SysML 1.6 RequirementDerive / DeriveReqt direction: derived -> source
                  edge(
                      "e-der-1", "mder-1", "", "RequirementDerive", "r-derived-traced", "r-source"),
                  edge("e-der-2", "mder-2", "", "DeriveReqt", "r-derived-untraced", "r-source"),
                  // Containment direction: container/parent -> contained child
                  edge(
                      "e-cnt-1",
                      "mcnt-1",
                      "",
                      "Containment",
                      "r-container",
                      "r-contained-untraced"),
                  edge("e-ver-1", "mver-1", "", "Verify", "tc-1", "r-derived-traced")));

      DiagramValidationResultDto res = DiagramLinter.validate(diagram);
      assertAllViolationsHaveGuidance(res);
      assertThat(res.getViolations())
          .filteredOn(v -> "UML-REQ-002".equals(v.getRuleId()))
          .extracting(v -> v.getDiagramElementId().orElse(""))
          .containsExactlyInAnyOrder("r-derived-untraced", "r-contained-untraced");
    }
  }

  @Nested
  class FilteringAndOrderingInvariantsTest {

    @Test
    void minSeverityFiltersViolationsWhilePreservingSummaryCountsAndValidFlag() {
      DiagramGraph diagram =
          new DiagramGraph(
              "d-mix",
              "Mixed Severities",
              "InteractionDiagram",
              "",
              List.of(
                  node("ll-1", "m1", "a", "InteractionLifeLine", ""),
                  node("ll-2", "m2", "b", "InteractionLifeLine", ""),
                  node("ll-idle", "m3", "idle", "InteractionLifeLine", "")),
              List.of(
                  // INFO: UML-SEQ-002
                  messageEdge("msg-info", "mm1", "", "ll-1", "ll-2", null, null),
                  // ERROR: GEN-003
                  edge("msg-err", "mm2", "call", "Message", "ll-1", "missing-node")));

      DiagramValidationResultDto all = DiagramLinter.validate(diagram, ValidationSeverity.INFO);
      assertThat(all.isValid()).isFalse();
      assertThat(all.getSummary().getErrorCount()).isEqualTo(1);
      assertThat(all.getSummary().getWarningCount()).isEqualTo(1);
      assertThat(all.getSummary().getInfoCount()).isEqualTo(1);
      assertThat(all.getSummary().getTotalCount()).isEqualTo(3);
      assertThat(all.getViolations()).hasSize(3);

      DiagramValidationResultDto errorsOnly =
          DiagramLinter.validate(diagram, ValidationSeverity.ERROR);
      assertThat(errorsOnly.isValid()).isFalse();
      assertThat(errorsOnly.getSummary().getErrorCount()).isEqualTo(1);
      assertThat(errorsOnly.getSummary().getWarningCount()).isEqualTo(1);
      assertThat(errorsOnly.getSummary().getInfoCount()).isEqualTo(1);
      assertThat(errorsOnly.getSummary().getTotalCount()).isEqualTo(3);
      assertThat(errorsOnly.getSummary().getFilteredCount()).isEqualTo(1);
      assertThat(errorsOnly.getViolations()).hasSize(1);
      assertThat(errorsOnly.getViolations().get(0).getSeverity()).isEqualTo("error");

      // Diagram with only warnings + info must remain valid == true!
      DiagramGraph warnOnly =
          new DiagramGraph(
              "d-warn",
              "Warnings Only",
              "ClassDiagram",
              "",
              List.of(node("c-blank", "mc-1", "", "Class", "")),
              List.of());
      DiagramValidationResultDto warnRes =
          DiagramLinter.validate(warnOnly, ValidationSeverity.ERROR);
      assertThat(warnRes.isValid()).isTrue();
      assertThat(warnRes.getSummary().getWarningCount()).isEqualTo(1);
      assertThat(warnRes.getViolations()).isEmpty();
    }

    @Test
    void violationsAreSortedDeterministicallyBySeverityRuleNameAndIdsNullLast() {
      DiagramViolationDto vInfo =
          new DiagramViolationDto(
              "UML-SEQ-002",
              ValidationSeverity.INFO,
              "sequence",
              "msg",
              "rat",
              "sug",
              "d1",
              "m1",
              "Alpha",
              "Message");
      DiagramViolationDto vWarnNullName =
          new DiagramViolationDto(
              "GEN-001",
              ValidationSeverity.WARNING,
              "general",
              "msg",
              "rat",
              "sug",
              "d0",
              "m0",
              null,
              "Class");
      DiagramViolationDto vWarnNamedB =
          new DiagramViolationDto(
              "GEN-001",
              ValidationSeverity.WARNING,
              "general",
              "msg",
              "rat",
              "sug",
              "d2",
              "m2",
              "Beta",
              "Class");
      DiagramViolationDto vWarnNamedA2 =
          new DiagramViolationDto(
              "GEN-001",
              ValidationSeverity.WARNING,
              "general",
              "msg",
              "rat",
              "sug",
              "d2",
              "m2",
              "Alpha",
              "Class");
      DiagramViolationDto vWarnNamedA1 =
          new DiagramViolationDto(
              "GEN-001",
              ValidationSeverity.WARNING,
              "general",
              "msg",
              "rat",
              "sug",
              "d1",
              "m1",
              "Alpha",
              "Class");
      DiagramViolationDto vErr =
          new DiagramViolationDto(
              "GEN-003",
              ValidationSeverity.ERROR,
              "general",
              "msg",
              "rat",
              "sug",
              "d9",
              "m9",
              "Zeta",
              "Association");

      List<DiagramViolationDto> sorted =
          List.of(vInfo, vWarnNullName, vWarnNamedB, vWarnNamedA2, vWarnNamedA1, vErr).stream()
              .sorted(DiagramViolationDto.DETERMINISTIC_COMPARATOR)
              .collect(Collectors.toList());

      assertThat(sorted)
          .containsExactly(vErr, vWarnNamedA1, vWarnNamedA2, vWarnNamedB, vWarnNullName, vInfo);
    }
  }
}
