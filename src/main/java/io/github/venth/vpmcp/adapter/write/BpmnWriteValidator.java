package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IBPCallActivity;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Objects;

/** Validation and host-resolution helpers for BPMN 2.0 write operations. */
public final class BpmnWriteValidator {

  private final VpWriteSupport support;

  public BpmnWriteValidator(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public static void validateBpmnSpecEnums(BpmnElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getTaskType() != null && !BpmnElementSpec.isSupportedTaskType(spec.getTaskType())) {
      throw new VpValidationException("Unsupported bpmn.taskType: " + spec.getTaskType());
    }
    if (spec.getSubProcessType() != null
        && !BpmnElementSpec.isSupportedSubProcessType(spec.getSubProcessType())) {
      throw new VpValidationException(
          "Unsupported bpmn.subProcessType: " + spec.getSubProcessType());
    }
    if (spec.getLoopType() != null && !BpmnElementSpec.isSupportedLoopType(spec.getLoopType())) {
      throw new VpValidationException("Unsupported bpmn.loopType: " + spec.getLoopType());
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedAnyEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException("Unsupported bpmn.eventTrigger: " + spec.getEventTrigger());
    }
    if (spec.getGatewayType() != null
        && !BpmnElementSpec.isSupportedGatewayType(spec.getGatewayType())) {
      throw new VpValidationException("Unsupported bpmn.gatewayType: " + spec.getGatewayType());
    }
    if (spec.getGatewayDirection() != null
        && !BpmnElementSpec.isSupportedGatewayDirection(spec.getGatewayDirection())) {
      throw new VpValidationException(
          "Unsupported bpmn.gatewayDirection: " + spec.getGatewayDirection());
    }
    if (spec.getConditionType() != null
        && !BpmnElementSpec.isSupportedConditionType(spec.getConditionType())) {
      throw new VpValidationException("Unsupported bpmn.conditionType: " + spec.getConditionType());
    }
  }

  public static void validateBpmnSpecForRelationshipType(BpmnElementSpec spec, String relType) {
    validateBpmnSpecEnums(spec);
    if ("BPSequenceFlow".equals(relType)) {
      validateSequenceFlowSpec(spec);
      return;
    }
    if ("BPMessageFlow".equals(relType)) {
      validateMessageFlowSpec(spec);
      return;
    }
    throw new VpValidationException(
        "bpmn payload is only valid for BPSequenceFlow and BPMessageFlow, got: " + relType);
  }

  private static void validateSequenceFlowSpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields()
        || spec.hasEventFields()
        || spec.hasGatewayFields()
        || spec.hasMessageFlowFields()) {
      throw new VpValidationException(
          "Only conditionType, conditionExpression, and isDefault are valid for BPSequenceFlow");
    }
    String condType = spec.getConditionType();
    String condExpr = spec.getConditionExpression();
    Boolean isDefault = spec.getIsDefault();
    boolean hasNonEmptyExpr = condExpr != null && !condExpr.isBlank();

    if (Boolean.TRUE.equals(isDefault)) {
      if (condType != null && !"default".equals(condType)) {
        throw new VpValidationException(
            "bpmn.isDefault=true conflicts with bpmn.conditionType '" + condType + "'");
      }
      if (hasNonEmptyExpr) {
        throw new VpValidationException(
            "bpmn.isDefault=true cannot be combined with a non-empty bpmn.conditionExpression");
      }
    }
    if ("default".equals(condType) && Boolean.FALSE.equals(isDefault)) {
      throw new VpValidationException(
          "bpmn.conditionType 'default' conflicts with bpmn.isDefault=false");
    }
    if (hasNonEmptyExpr && ("none".equals(condType) || "default".equals(condType))) {
      throw new VpValidationException(
          "Non-empty bpmn.conditionExpression conflicts with bpmn.conditionType '"
              + condType
              + "'");
    }
    if ("expression".equals(condType) && (condExpr == null || condExpr.isBlank())) {
      throw new VpValidationException(
          "bpmn.conditionType 'expression' requires a non-empty bpmn.conditionExpression");
    }
  }

  private static void validateMessageFlowSpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields()
        || spec.hasEventFields()
        || spec.hasGatewayFields()
        || spec.hasSequenceFlowFields()) {
      throw new VpValidationException("Only messageName is valid for BPMessageFlow");
    }
  }

  public void validateSequenceFlowEndpoints(IModelElement fromElement, IModelElement toElement) {
    if (!isBpmnFlowNode(fromElement)) {
      throw new VpValidationException(
          "BPSequenceFlow fromId must reference a BPMN flow node, got: "
              + support.sanitizePlain(fromElement.getModelType()));
    }
    if (!isBpmnFlowNode(toElement)) {
      throw new VpValidationException(
          "BPSequenceFlow toId must reference a BPMN flow node, got: "
              + support.sanitizePlain(toElement.getModelType()));
    }
  }

  public void validateMessageFlowEndpoints(IModelElement fromElement, IModelElement toElement) {
    if (!isBpmnMessageEndpoint(fromElement)) {
      throw new VpValidationException(
          "BPMessageFlow fromId must reference a BPMN Pool or message-capable flow node, got: "
              + support.sanitizePlain(fromElement.getModelType()));
    }
    if (!isBpmnMessageEndpoint(toElement)) {
      throw new VpValidationException(
          "BPMessageFlow toId must reference a BPMN Pool or message-capable flow node, got: "
              + support.sanitizePlain(toElement.getModelType()));
    }
  }

  private static boolean isBpmnFlowNode(IModelElement element) {
    return element instanceof IBPTask
        || element instanceof IBPSubProcess
        || element instanceof IBPCallActivity
        || element instanceof IBPStartEvent
        || element instanceof IBPIntermediateEvent
        || element instanceof IBPEndEvent
        || element instanceof IBPGateway;
  }

  private static boolean isBpmnMessageEndpoint(IModelElement element) {
    return element instanceof IBPPool
        || element instanceof IBPTask
        || element instanceof IBPSubProcess
        || element instanceof IBPCallActivity
        || element instanceof IBPStartEvent
        || element instanceof IBPIntermediateEvent
        || element instanceof IBPEndEvent;
  }

  public static void validateBpmnSpecForModelType(BpmnElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateBpmnSpecEnums(spec);
    if ("BPPool".equals(normalizedType)) {
      throw new VpValidationException(
          "bpmn payload is not supported for BPPool; Pool black_box is a diagram view property"
              + " configured via vp_add_node_to_diagram or vp_update_diagram_element");
    }
    if ("BPTask".equals(normalizedType)) {
      if (spec.hasSubProcessOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only taskType, loopType, and isForCompensation are valid for BPTask");
      }
      return;
    }
    if ("BPSubProcess".equals(normalizedType)) {
      if (spec.hasTaskOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only subProcessType, loopType, adHoc, triggeredByEvent, isTransaction, and"
                + " isForCompensation are valid for BPSubProcess");
      }
      return;
    }
    if ("BPStartEvent".equals(normalizedType)) {
      validateStartEventSpec(spec, "none");
      return;
    }
    if ("BPIntermediateEvent".equals(normalizedType)) {
      validateIntermediateEventSpec(spec, "none", false);
      return;
    }
    if ("BPEndEvent".equals(normalizedType)) {
      validateEndEventSpec(spec);
      return;
    }
    if ("BPGateway".equals(normalizedType)) {
      validateGatewaySpec(spec);
      return;
    }
    throw new VpValidationException(
        "bpmn payload is only valid for BPTask, BPSubProcess, BPStartEvent, BPIntermediateEvent,"
            + " BPEndEvent, and BPGateway, got: "
            + normalizedType);
  }

  public void validateBpmnSpecForTargetElement(BpmnElementSpec spec, IModelElement element) {
    if (element instanceof IBPPool) {
      throw new VpValidationException(
          "bpmn payload is not supported for BPPool; Pool black_box is a diagram view property"
              + " configured via vp_add_node_to_diagram or vp_update_diagram_element");
    }
    if (element instanceof IBPTask) {
      if (spec.hasSubProcessOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only taskType, loopType, and isForCompensation are valid for BPTask");
      }
      return;
    }
    if (element instanceof IBPSubProcess) {
      if (spec.hasTaskOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only subProcessType, loopType, adHoc, triggeredByEvent, isTransaction, and"
                + " isForCompensation are valid for BPSubProcess");
      }
      return;
    }
    if (element instanceof IBPStartEvent) {
      validateStartEventSpec(
          spec,
          BpmnEventGatewayWriteApplier.resolveCurrentTriggerName(
              ((IBPStartEvent) element).getTrigger()));
      return;
    }
    if (element instanceof IBPIntermediateEvent) {
      validateIntermediateEventSpec(
          spec,
          BpmnEventGatewayWriteApplier.resolveCurrentTriggerName(
              ((IBPIntermediateEvent) element).getTrigger()),
          true);
      return;
    }
    if (element instanceof IBPEndEvent) {
      validateEndEventSpec(spec);
      return;
    }
    if (element instanceof IBPGateway) {
      validateGatewaySpec(spec);
      return;
    }
    if (element instanceof IBPSequenceFlow) {
      validateSequenceFlowSpec(spec);
      return;
    }
    if (element instanceof IBPMessageFlow) {
      validateMessageFlowSpec(spec);
      return;
    }
    throw new VpValidationException(
        "bpmn payload is only valid for BPTask, BPSubProcess, BPStartEvent, BPIntermediateEvent,"
            + " BPEndEvent, BPGateway, BPSequenceFlow, and BPMessageFlow, got: "
            + support.sanitizePlain(element.getModelType()));
  }

  private static void validateStartEventSpec(BpmnElementSpec spec, String currentTrigger) {
    if (spec.hasActivityFields() || spec.hasGatewayFields() || spec.hasFlowFields()) {
      throw new VpValidationException(
          "Only eventTrigger and interrupting are valid for BPStartEvent");
    }
    if (spec.getThrowing() != null) {
      throw new VpValidationException("bpmn.throwing is only valid for BPIntermediateEvent");
    }
    if (spec.getAttachedToId() != null) {
      throw new VpValidationException("bpmn.attachedToId is only valid for BPIntermediateEvent");
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedStartEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException(
          "Unsupported bpmn.eventTrigger for BPStartEvent: " + spec.getEventTrigger());
    }
    String effectiveTrigger =
        spec.getEventTrigger() != null ? spec.getEventTrigger() : currentTrigger;
    if (spec.getInterrupting() != null && !BpmnElementSpec.supportsInterrupting(effectiveTrigger)) {
      throw new VpValidationException(
          "bpmn.interrupting is not supported for eventTrigger '" + effectiveTrigger + "'");
    }
  }

  private static void validateIntermediateEventSpec(
      BpmnElementSpec spec, String currentTrigger, boolean allowEmptyDetach) {
    if (spec.hasActivityFields() || spec.hasGatewayFields() || spec.hasFlowFields()) {
      throw new VpValidationException(
          "Only eventTrigger, interrupting, throwing, and attachedToId are valid for"
              + " BPIntermediateEvent");
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedIntermediateEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException(
          "Unsupported bpmn.eventTrigger for BPIntermediateEvent: " + spec.getEventTrigger());
    }
    if (spec.getAttachedToId() != null) {
      if (spec.getAttachedToId().isEmpty()) {
        if (!allowEmptyDetach) {
          throw new VpValidationException("bpmn.attachedToId must not be empty on create");
        }
      } else {
        VpWriteSupport.requireValidId(spec.getAttachedToId(), "bpmn.attachedToId");
      }
    }
    String effectiveTrigger =
        spec.getEventTrigger() != null ? spec.getEventTrigger() : currentTrigger;
    if (spec.getInterrupting() != null && !BpmnElementSpec.supportsInterrupting(effectiveTrigger)) {
      throw new VpValidationException(
          "bpmn.interrupting is not supported for eventTrigger '" + effectiveTrigger + "'");
    }
    if (spec.getThrowing() != null && !BpmnElementSpec.supportsThrowing(effectiveTrigger)) {
      throw new VpValidationException(
          "bpmn.throwing is not supported for eventTrigger '" + effectiveTrigger + "'");
    }
  }

  private static void validateEndEventSpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields() || spec.hasGatewayFields() || spec.hasFlowFields()) {
      throw new VpValidationException("Only eventTrigger is valid for BPEndEvent");
    }
    if (spec.getInterrupting() != null) {
      throw new VpValidationException("bpmn.interrupting is not valid for BPEndEvent");
    }
    if (spec.getThrowing() != null) {
      throw new VpValidationException("bpmn.throwing is not valid for BPEndEvent");
    }
    if (spec.getAttachedToId() != null) {
      throw new VpValidationException("bpmn.attachedToId is not valid for BPEndEvent");
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedEndEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException(
          "Unsupported bpmn.eventTrigger for BPEndEvent: " + spec.getEventTrigger());
    }
  }

  private static void validateGatewaySpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields() || spec.hasEventFields() || spec.hasFlowFields()) {
      throw new VpValidationException(
          "Only gatewayType and gatewayDirection are valid for BPGateway");
    }
  }

  public IModelElement resolveOptionalAttachedHost(IProject project, BpmnElementSpec spec) {
    if (spec == null || spec.getAttachedToId() == null || spec.getAttachedToId().isEmpty()) {
      return null;
    }
    IModelElement host = support.findModelElementById(project, spec.getAttachedToId());
    if (host == null) {
      throw new VpNotFoundException("Attached host element not found: " + spec.getAttachedToId());
    }
    if (!isBoundaryHost(host)) {
      throw new VpValidationException(
          "bpmn.attachedToId must reference a BPTask, BPSubProcess, or BPCallActivity, got: "
              + support.sanitizePlain(host.getModelType()));
    }
    return host;
  }

  public static boolean isBoundaryHost(IModelElement candidate) {
    return candidate instanceof IBPTask
        || candidate instanceof IBPSubProcess
        || candidate instanceof IBPCallActivity;
  }
}
