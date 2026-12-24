package io.github.venth.vpmcp.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class BpmnWriteDtosTest {

  @Test
  void bpmnElementSpecValidatesEnumsAndFieldHelpers() {
    for (String taskType :
        List.of(
            "none", "service", "user", "script", "manual", "send", "receive", "business_rule")) {
      assertTrue(BpmnElementSpec.isSupportedTaskType(taskType));
    }
    assertFalse(BpmnElementSpec.isSupportedTaskType("unknown"));
    assertFalse(BpmnElementSpec.isSupportedTaskType(null));

    for (String spType : List.of("none", "embedded", "independent", "reference")) {
      assertTrue(BpmnElementSpec.isSupportedSubProcessType(spType));
    }
    assertFalse(BpmnElementSpec.isSupportedSubProcessType("ad_hoc"));
    assertFalse(BpmnElementSpec.isSupportedSubProcessType(null));

    for (String loopType : List.of("none", "standard", "mi_parallel", "mi_sequential")) {
      assertTrue(BpmnElementSpec.isSupportedLoopType(loopType));
    }
    assertFalse(BpmnElementSpec.isSupportedLoopType("parallel"));
    assertFalse(BpmnElementSpec.isSupportedLoopType(null));

    BpmnElementSpec empty = new BpmnElementSpec(null, null, null, null, null, null, null);
    assertFalse(empty.hasAnyField());
    assertFalse(empty.hasTaskOnlyFields());
    assertFalse(empty.hasSubProcessOnlyFields());

    BpmnElementSpec taskSpec =
        new BpmnElementSpec("service", null, "mi_parallel", null, null, null, Boolean.TRUE);
    assertTrue(taskSpec.hasAnyField());
    assertTrue(taskSpec.hasTaskOnlyFields());
    assertFalse(taskSpec.hasSubProcessOnlyFields());

    BpmnElementSpec spSpec =
        new BpmnElementSpec(
            null, "embedded", "standard", Boolean.TRUE, Boolean.FALSE, Boolean.TRUE, Boolean.FALSE);
    assertTrue(spSpec.hasAnyField());
    assertFalse(spSpec.hasTaskOnlyFields());
    assertTrue(spSpec.hasSubProcessOnlyFields());
  }

  @Test
  void createElementRequestNormalizesBpmnAliases() {
    assertEquals("BPPool", CreateElementRequest.normalizeModelType("Pool"));
    assertEquals("BPPool", CreateElementRequest.normalizeModelType("BPPool"));
    assertEquals("BPLane", CreateElementRequest.normalizeModelType("Lane"));
    assertEquals("BPLane", CreateElementRequest.normalizeModelType("BPLane"));
    assertEquals("BPTask", CreateElementRequest.normalizeModelType("Task"));
    assertEquals("BPTask", CreateElementRequest.normalizeModelType("BPTask"));
    assertEquals("BPSubProcess", CreateElementRequest.normalizeModelType("SubProcess"));
    assertEquals("BPSubProcess", CreateElementRequest.normalizeModelType("BPSubProcess"));
    assertEquals("BPStartEvent", CreateElementRequest.normalizeModelType("StartEvent"));
    assertEquals("BPStartEvent", CreateElementRequest.normalizeModelType("BPStartEvent"));
    assertEquals(
        "BPIntermediateEvent", CreateElementRequest.normalizeModelType("IntermediateEvent"));
    assertEquals(
        "BPIntermediateEvent", CreateElementRequest.normalizeModelType("BPIntermediateEvent"));
    assertEquals("BPEndEvent", CreateElementRequest.normalizeModelType("EndEvent"));
    assertEquals("BPEndEvent", CreateElementRequest.normalizeModelType("BPEndEvent"));
    assertEquals("BPGateway", CreateElementRequest.normalizeModelType("Gateway"));
    assertEquals("BPGateway", CreateElementRequest.normalizeModelType("BPGateway"));
    assertEquals("NOTE", CreateElementRequest.normalizeModelType("Note"));
    assertEquals("Class", CreateElementRequest.normalizeModelType("Class"));
    assertNull(CreateElementRequest.normalizeModelType(null));
  }

  @Test
  void updateElementRequestDetectsBpmnMutation() {
    BpmnElementSpec empty = new BpmnElementSpec(null, null, null, null, null, null, null);
    UpdateElementRequest noMutation =
        new UpdateElementRequest(
            null, null, List.of(), List.of(), Map.of(), List.of(), null, null, null, empty);
    assertFalse(noMutation.hasAnyMutation());

    BpmnElementSpec clearTaskType = new BpmnElementSpec("none", null, null, null, null, null, null);
    UpdateElementRequest withBpmn =
        new UpdateElementRequest(
            null, null, List.of(), List.of(), Map.of(), List.of(), null, null, null, clearTaskType);
    assertTrue(withBpmn.hasAnyMutation());
    assertEquals(clearTaskType, withBpmn.getBpmn());
  }

  @Test
  void addAndUpdateDiagramNodeRequestsPreserveViewStatesAndContainer() {
    AddDiagramNodeRequest addReq =
        new AddDiagramNodeRequest("elem-1", 10, 20, 200, 120, "shape-lane", Boolean.TRUE, null);
    assertEquals("shape-lane", addReq.getParentDiagramElementId());
    assertEquals(Boolean.TRUE, addReq.getCollapsed());
    assertNull(addReq.getBlackBox());

    UpdateDiagramElementRequest collapsedOnly =
        new UpdateDiagramElementRequest(null, null, null, null, false, null, Boolean.TRUE, null);
    assertTrue(collapsedOnly.hasAnyMutation());
    assertEquals(Boolean.TRUE, collapsedOnly.getCollapsed());
    assertNull(collapsedOnly.getBlackBox());

    UpdateDiagramElementRequest blackBoxOnly =
        new UpdateDiagramElementRequest(null, null, null, null, false, null, null, Boolean.FALSE);
    assertTrue(blackBoxOnly.hasAnyMutation());
    assertNull(blackBoxOnly.getCollapsed());
    assertEquals(Boolean.FALSE, blackBoxOnly.getBlackBox());
  }

  @Test
  void bpmnElementSpecValidatesEventsAndGatewaysEnumsAndHelpers() {
    for (String trigger :
        List.of(
            "none",
            "message",
            "timer",
            "error",
            "escalation",
            "compensation",
            "conditional",
            "signal",
            "multiple",
            "parallel_multiple")) {
      assertTrue(BpmnElementSpec.isSupportedStartEventTrigger(trigger));
      assertTrue(BpmnElementSpec.isSupportedIntermediateEventTrigger(trigger));
    }
    assertFalse(BpmnElementSpec.isSupportedStartEventTrigger("terminate"));
    assertFalse(BpmnElementSpec.isSupportedStartEventTrigger("cancel"));
    assertFalse(BpmnElementSpec.isSupportedStartEventTrigger("link"));

    assertTrue(BpmnElementSpec.isSupportedIntermediateEventTrigger("cancel"));
    assertTrue(BpmnElementSpec.isSupportedIntermediateEventTrigger("link"));
    assertFalse(BpmnElementSpec.isSupportedIntermediateEventTrigger("terminate"));

    for (String result :
        List.of(
            "none",
            "message",
            "error",
            "escalation",
            "cancel",
            "compensation",
            "link",
            "signal",
            "multiple",
            "terminate")) {
      assertTrue(BpmnElementSpec.isSupportedEndEventTrigger(result));
    }
    assertFalse(BpmnElementSpec.isSupportedEndEventTrigger("timer"));
    assertFalse(BpmnElementSpec.isSupportedEndEventTrigger("conditional"));
    assertFalse(BpmnElementSpec.isSupportedEndEventTrigger("parallel_multiple"));

    for (String t :
        List.of(
            "message",
            "timer",
            "escalation",
            "conditional",
            "signal",
            "multiple",
            "parallel_multiple")) {
      assertTrue(BpmnElementSpec.supportsInterrupting(t));
    }
    assertFalse(BpmnElementSpec.supportsInterrupting("none"));
    assertFalse(BpmnElementSpec.supportsInterrupting("error"));
    assertFalse(BpmnElementSpec.supportsInterrupting("cancel"));
    assertFalse(BpmnElementSpec.supportsInterrupting("compensation"));
    assertFalse(BpmnElementSpec.supportsInterrupting("link"));
    assertFalse(BpmnElementSpec.supportsInterrupting("terminate"));

    for (String t :
        List.of("message", "escalation", "compensation", "link", "signal", "multiple")) {
      assertTrue(BpmnElementSpec.supportsThrowing(t));
    }
    assertFalse(BpmnElementSpec.supportsThrowing("none"));
    assertFalse(BpmnElementSpec.supportsThrowing("timer"));
    assertFalse(BpmnElementSpec.supportsThrowing("error"));
    assertFalse(BpmnElementSpec.supportsThrowing("conditional"));
    assertFalse(BpmnElementSpec.supportsThrowing("parallel_multiple"));

    for (String gwType :
        List.of("none", "exclusive", "parallel", "inclusive", "event_based", "complex")) {
      assertTrue(BpmnElementSpec.isSupportedGatewayType(gwType));
    }
    assertFalse(BpmnElementSpec.isSupportedGatewayType("xor"));

    for (String dir : List.of("unspecified", "converging", "diverging", "mixed")) {
      assertTrue(BpmnElementSpec.isSupportedGatewayDirection(dir));
    }
    assertFalse(BpmnElementSpec.isSupportedGatewayDirection("both"));

    BpmnElementSpec detachSpec =
        new BpmnElementSpec(
            null, null, null, null, null, null, null, null, null, null, "", null, null);
    assertTrue(detachSpec.hasAnyField());
    assertTrue(detachSpec.hasEventFields());
    assertFalse(detachSpec.hasActivityFields());
    assertFalse(detachSpec.hasGatewayFields());

    UpdateElementRequest detachUpdate =
        new UpdateElementRequest(
            null, null, List.of(), List.of(), Map.of(), List.of(), null, null, null, detachSpec);
    assertTrue(detachUpdate.hasAnyMutation());

    BpmnElementSpec gwSpec =
        new BpmnElementSpec(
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
            "exclusive",
            "diverging");
    assertTrue(gwSpec.hasAnyField());
    assertTrue(gwSpec.hasGatewayFields());
    assertFalse(gwSpec.hasEventFields());
    assertFalse(gwSpec.hasActivityFields());
  }

  @Test
  void bpmnFlowSpecAndRelationshipDtosSupportSequenceAndMessageFlows() {
    for (String condType : List.of("none", "expression", "default", "timeout")) {
      assertTrue(BpmnElementSpec.isSupportedConditionType(condType));
    }
    assertFalse(BpmnElementSpec.isSupportedConditionType("conditional"));
    assertFalse(BpmnElementSpec.isSupportedConditionType(null));

    assertEquals(
        "BPSequenceFlow", CreateRelationshipRequest.normalizeRelationshipType("SequenceFlow"));
    assertEquals(
        "BPSequenceFlow", CreateRelationshipRequest.normalizeRelationshipType("BPSequenceFlow"));
    assertEquals(
        "BPMessageFlow", CreateRelationshipRequest.normalizeRelationshipType("MessageFlow"));
    assertEquals(
        "BPMessageFlow", CreateRelationshipRequest.normalizeRelationshipType("BPMessageFlow"));
    assertEquals("Association", CreateRelationshipRequest.normalizeRelationshipType("Association"));
    assertNull(CreateRelationshipRequest.normalizeRelationshipType(null));

    BpmnElementSpec seqFlowSpec =
        new BpmnElementSpec(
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
            null,
            null,
            "expression",
            "approved == true",
            Boolean.FALSE,
            null);
    assertTrue(seqFlowSpec.hasAnyField());
    assertTrue(seqFlowSpec.hasFlowFields());
    assertTrue(seqFlowSpec.hasSequenceFlowFields());
    assertFalse(seqFlowSpec.hasMessageFlowFields());
    assertFalse(seqFlowSpec.hasActivityFields());
    assertFalse(seqFlowSpec.hasEventFields());
    assertFalse(seqFlowSpec.hasGatewayFields());

    BpmnElementSpec clearMsgSpec =
        new BpmnElementSpec(
            null, null, null, null, null, null, null, null, null, null, null, null, null, null,
            null, null, "");
    assertTrue(clearMsgSpec.hasAnyField());
    assertTrue(clearMsgSpec.hasFlowFields());
    assertTrue(clearMsgSpec.hasMessageFlowFields());
    assertFalse(clearMsgSpec.hasSequenceFlowFields());

    UpdateElementRequest clearMsgUpdate =
        new UpdateElementRequest(
            null, null, List.of(), List.of(), Map.of(), List.of(), null, null, null, clearMsgSpec);
    assertTrue(clearMsgUpdate.hasAnyMutation());

    CreateRelationshipRequest relReq =
        new CreateRelationshipRequest(
            "SequenceFlow",
            "t1",
            "t2",
            "approved",
            null,
            List.of(),
            "d1",
            null,
            null,
            null,
            null,
            null,
            seqFlowSpec);
    assertEquals(seqFlowSpec, relReq.getBpmn());

    BpmnDetailsDto flowDetails =
        BpmnDetailsDto.sequenceFlow("expression", "approved == true", false);
    CreatedRelationshipDto relDto =
        new CreatedRelationshipDto(
            "sf1",
            "BPSequenceFlow",
            "approved",
            "t1",
            "t2",
            List.of(),
            "",
            "d1",
            "c1",
            java.util.Optional.empty(),
            java.util.Optional.of(flowDetails));
    assertTrue(relDto.getBpmn().isPresent());
    assertEquals(flowDetails, relDto.getBpmn().get());
  }
}
