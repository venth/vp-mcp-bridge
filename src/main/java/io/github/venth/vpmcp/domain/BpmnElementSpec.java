package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Set;

public final class BpmnElementSpec {

  public static final Set<String> SUPPORTED_TASK_TYPES =
      Set.of("none", "service", "user", "script", "manual", "send", "receive", "business_rule");

  public static final Set<String> SUPPORTED_SUB_PROCESS_TYPES =
      Set.of("none", "embedded", "independent", "reference");

  public static final Set<String> SUPPORTED_LOOP_TYPES =
      Set.of("none", "standard", "mi_parallel", "mi_sequential");

  public static final Set<String> SUPPORTED_START_EVENT_TRIGGERS =
      Set.of(
          "none",
          "message",
          "timer",
          "error",
          "escalation",
          "compensation",
          "conditional",
          "signal",
          "multiple",
          "parallel_multiple");

  public static final Set<String> SUPPORTED_INTERMEDIATE_EVENT_TRIGGERS =
      Set.of(
          "none",
          "message",
          "timer",
          "error",
          "escalation",
          "cancel",
          "compensation",
          "conditional",
          "link",
          "signal",
          "multiple",
          "parallel_multiple");

  public static final Set<String> SUPPORTED_END_EVENT_TRIGGERS =
      Set.of(
          "none",
          "message",
          "error",
          "escalation",
          "cancel",
          "compensation",
          "link",
          "signal",
          "multiple",
          "terminate");

  public static final Set<String> INTERRUPTING_SUPPORTED_TRIGGERS =
      Set.of(
          "message",
          "timer",
          "escalation",
          "conditional",
          "signal",
          "multiple",
          "parallel_multiple");

  public static final Set<String> THROWING_SUPPORTED_TRIGGERS =
      Set.of("message", "escalation", "compensation", "link", "signal", "multiple");

  public static final Set<String> SUPPORTED_GATEWAY_TYPES =
      Set.of("none", "exclusive", "parallel", "inclusive", "event_based", "complex");

  public static final Set<String> SUPPORTED_GATEWAY_DIRECTIONS =
      Set.of("unspecified", "converging", "diverging", "mixed");

  public static final Set<String> SUPPORTED_CONDITION_TYPES =
      Set.of("none", "expression", "default", "timeout");

  private final String taskType;
  private final String subProcessType;
  private final String loopType;
  private final Boolean adHoc;
  private final Boolean triggeredByEvent;
  private final Boolean isTransaction;
  private final Boolean isForCompensation;
  private final String eventTrigger;
  private final Boolean interrupting;
  private final Boolean throwing;
  private final String attachedToId;
  private final String gatewayType;
  private final String gatewayDirection;
  private final String conditionType;
  private final String conditionExpression;
  private final Boolean isDefault;
  private final String messageName;

  public BpmnElementSpec(
      String taskType,
      String subProcessType,
      String loopType,
      Boolean adHoc,
      Boolean triggeredByEvent,
      Boolean isTransaction,
      Boolean isForCompensation) {
    this(
        taskType,
        subProcessType,
        loopType,
        adHoc,
        triggeredByEvent,
        isTransaction,
        isForCompensation,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  public BpmnElementSpec(
      String taskType,
      String subProcessType,
      String loopType,
      Boolean adHoc,
      Boolean triggeredByEvent,
      Boolean isTransaction,
      Boolean isForCompensation,
      String eventTrigger,
      Boolean interrupting,
      Boolean throwing,
      String attachedToId,
      String gatewayType,
      String gatewayDirection) {
    this(
        taskType,
        subProcessType,
        loopType,
        adHoc,
        triggeredByEvent,
        isTransaction,
        isForCompensation,
        eventTrigger,
        interrupting,
        throwing,
        attachedToId,
        gatewayType,
        gatewayDirection,
        null,
        null,
        null,
        null);
  }

  public BpmnElementSpec(
      String taskType,
      String subProcessType,
      String loopType,
      Boolean adHoc,
      Boolean triggeredByEvent,
      Boolean isTransaction,
      Boolean isForCompensation,
      String eventTrigger,
      Boolean interrupting,
      Boolean throwing,
      String attachedToId,
      String gatewayType,
      String gatewayDirection,
      String conditionType,
      String conditionExpression,
      Boolean isDefault,
      String messageName) {
    this.taskType = taskType;
    this.subProcessType = subProcessType;
    this.loopType = loopType;
    this.adHoc = adHoc;
    this.triggeredByEvent = triggeredByEvent;
    this.isTransaction = isTransaction;
    this.isForCompensation = isForCompensation;
    this.eventTrigger = eventTrigger;
    this.interrupting = interrupting;
    this.throwing = throwing;
    this.attachedToId = attachedToId;
    this.gatewayType = gatewayType;
    this.gatewayDirection = gatewayDirection;
    this.conditionType = conditionType;
    this.conditionExpression = conditionExpression;
    this.isDefault = isDefault;
    this.messageName = messageName;
  }

  public static boolean isSupportedTaskType(String taskType) {
    return taskType != null && SUPPORTED_TASK_TYPES.contains(taskType);
  }

  public static boolean isSupportedSubProcessType(String subProcessType) {
    return subProcessType != null && SUPPORTED_SUB_PROCESS_TYPES.contains(subProcessType);
  }

  public static boolean isSupportedLoopType(String loopType) {
    return loopType != null && SUPPORTED_LOOP_TYPES.contains(loopType);
  }

  public static boolean isSupportedStartEventTrigger(String trigger) {
    return trigger != null && SUPPORTED_START_EVENT_TRIGGERS.contains(trigger);
  }

  public static boolean isSupportedIntermediateEventTrigger(String trigger) {
    return trigger != null && SUPPORTED_INTERMEDIATE_EVENT_TRIGGERS.contains(trigger);
  }

  public static boolean isSupportedEndEventTrigger(String trigger) {
    return trigger != null && SUPPORTED_END_EVENT_TRIGGERS.contains(trigger);
  }

  public static boolean isSupportedAnyEventTrigger(String trigger) {
    return trigger != null
        && (SUPPORTED_START_EVENT_TRIGGERS.contains(trigger)
            || SUPPORTED_INTERMEDIATE_EVENT_TRIGGERS.contains(trigger)
            || SUPPORTED_END_EVENT_TRIGGERS.contains(trigger));
  }

  public static boolean supportsInterrupting(String trigger) {
    return trigger != null && INTERRUPTING_SUPPORTED_TRIGGERS.contains(trigger);
  }

  public static boolean supportsThrowing(String trigger) {
    return trigger != null && THROWING_SUPPORTED_TRIGGERS.contains(trigger);
  }

  public static boolean isSupportedGatewayType(String gatewayType) {
    return gatewayType != null && SUPPORTED_GATEWAY_TYPES.contains(gatewayType);
  }

  public static boolean isSupportedGatewayDirection(String gatewayDirection) {
    return gatewayDirection != null && SUPPORTED_GATEWAY_DIRECTIONS.contains(gatewayDirection);
  }

  public static boolean isSupportedConditionType(String conditionType) {
    return conditionType != null && SUPPORTED_CONDITION_TYPES.contains(conditionType);
  }

  public String getTaskType() {
    return taskType;
  }

  public String getSubProcessType() {
    return subProcessType;
  }

  public String getLoopType() {
    return loopType;
  }

  public Boolean getAdHoc() {
    return adHoc;
  }

  public Boolean getTriggeredByEvent() {
    return triggeredByEvent;
  }

  public Boolean getIsTransaction() {
    return isTransaction;
  }

  public Boolean getIsForCompensation() {
    return isForCompensation;
  }

  public String getEventTrigger() {
    return eventTrigger;
  }

  public Boolean getInterrupting() {
    return interrupting;
  }

  public Boolean getThrowing() {
    return throwing;
  }

  public String getAttachedToId() {
    return attachedToId;
  }

  public String getGatewayType() {
    return gatewayType;
  }

  public String getGatewayDirection() {
    return gatewayDirection;
  }

  public String getConditionType() {
    return conditionType;
  }

  public String getConditionExpression() {
    return conditionExpression;
  }

  public Boolean getIsDefault() {
    return isDefault;
  }

  public String getMessageName() {
    return messageName;
  }

  public boolean hasAnyField() {
    return hasActivityFields() || hasEventFields() || hasGatewayFields() || hasFlowFields();
  }

  public boolean hasActivityFields() {
    return taskType != null
        || subProcessType != null
        || loopType != null
        || adHoc != null
        || triggeredByEvent != null
        || isTransaction != null
        || isForCompensation != null;
  }

  public boolean hasTaskOnlyFields() {
    return taskType != null;
  }

  public boolean hasSubProcessOnlyFields() {
    return subProcessType != null
        || adHoc != null
        || triggeredByEvent != null
        || isTransaction != null;
  }

  public boolean hasEventFields() {
    return eventTrigger != null || interrupting != null || throwing != null || attachedToId != null;
  }

  public boolean hasGatewayFields() {
    return gatewayType != null || gatewayDirection != null;
  }

  public boolean hasSequenceFlowFields() {
    return conditionType != null || conditionExpression != null || isDefault != null;
  }

  public boolean hasMessageFlowFields() {
    return messageName != null;
  }

  public boolean hasFlowFields() {
    return hasSequenceFlowFields() || hasMessageFlowFields();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BpmnElementSpec)) {
      return false;
    }
    BpmnElementSpec that = (BpmnElementSpec) o;
    return Objects.equals(taskType, that.taskType)
        && Objects.equals(subProcessType, that.subProcessType)
        && Objects.equals(loopType, that.loopType)
        && Objects.equals(adHoc, that.adHoc)
        && Objects.equals(triggeredByEvent, that.triggeredByEvent)
        && Objects.equals(isTransaction, that.isTransaction)
        && Objects.equals(isForCompensation, that.isForCompensation)
        && Objects.equals(eventTrigger, that.eventTrigger)
        && Objects.equals(interrupting, that.interrupting)
        && Objects.equals(throwing, that.throwing)
        && Objects.equals(attachedToId, that.attachedToId)
        && Objects.equals(gatewayType, that.gatewayType)
        && Objects.equals(gatewayDirection, that.gatewayDirection)
        && Objects.equals(conditionType, that.conditionType)
        && Objects.equals(conditionExpression, that.conditionExpression)
        && Objects.equals(isDefault, that.isDefault)
        && Objects.equals(messageName, that.messageName);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        taskType,
        subProcessType,
        loopType,
        adHoc,
        triggeredByEvent,
        isTransaction,
        isForCompensation,
        eventTrigger,
        interrupting,
        throwing,
        attachedToId,
        gatewayType,
        gatewayDirection,
        conditionType,
        conditionExpression,
        isDefault,
        messageName);
  }

  @Override
  public String toString() {
    return "BpmnElementSpec{taskType='"
        + taskType
        + "', subProcessType='"
        + subProcessType
        + "', loopType='"
        + loopType
        + "', adHoc="
        + adHoc
        + ", triggeredByEvent="
        + triggeredByEvent
        + ", isTransaction="
        + isTransaction
        + ", isForCompensation="
        + isForCompensation
        + ", eventTrigger='"
        + eventTrigger
        + "', interrupting="
        + interrupting
        + ", throwing="
        + throwing
        + ", attachedToId='"
        + attachedToId
        + "', gatewayType='"
        + gatewayType
        + "', gatewayDirection='"
        + gatewayDirection
        + "', conditionType='"
        + conditionType
        + "', conditionExpression='"
        + conditionExpression
        + "', isDefault="
        + isDefault
        + ", messageName='"
        + messageName
        + "'}";
  }
}
