package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class BpmnDetailsDto {

  public static final String KIND_POOL = "pool";
  public static final String KIND_LANE = "lane";
  public static final String KIND_TASK = "task";
  public static final String KIND_SUB_PROCESS = "sub_process";
  public static final String KIND_CALL_ACTIVITY = "call_activity";
  public static final String KIND_EVENT = "event";
  public static final String KIND_GATEWAY = "gateway";
  public static final String KIND_SEQUENCE_FLOW = "sequence_flow";
  public static final String KIND_MESSAGE_FLOW = "message_flow";

  private final String elementKind;
  private final Boolean blackBox;
  private final Boolean multiInstance;
  private final String poolId;
  private final String parentLaneId;
  private final String taskType;
  private final String subProcessType;
  private final String loopType;
  private final Boolean adHoc;
  private final Boolean triggeredByEvent;
  private final Boolean isTransaction;
  private final Boolean isForCompensation;
  private final String calledElementId;
  private final String calledElementName;
  private final String eventPosition;
  private final String eventTrigger;
  private final Boolean interrupting;
  private final Boolean throwing;
  private final String attachedToId;
  private final String gatewayType;
  private final String gatewayDirection;
  private final String conditionType;
  private final String conditionExpression;
  private final Boolean isDefault;
  private final String messageId;
  private final String messageName;

  private BpmnDetailsDto(Builder builder) {
    this.elementKind = Objects.requireNonNull(builder.elementKind, "elementKind must not be null");
    this.blackBox = builder.blackBox;
    this.multiInstance = builder.multiInstance;
    this.poolId = normalizeNonEmpty(builder.poolId);
    this.parentLaneId = normalizeNonEmpty(builder.parentLaneId);
    this.taskType = normalizeNonEmpty(builder.taskType);
    this.subProcessType = normalizeNonEmpty(builder.subProcessType);
    this.loopType = normalizeNonEmpty(builder.loopType);
    this.adHoc = builder.adHoc;
    this.triggeredByEvent = builder.triggeredByEvent;
    this.isTransaction = builder.isTransaction;
    this.isForCompensation = builder.isForCompensation;
    this.calledElementId = normalizeNonEmpty(builder.calledElementId);
    this.calledElementName = normalizeNonEmpty(builder.calledElementName);
    this.eventPosition = normalizeNonEmpty(builder.eventPosition);
    this.eventTrigger = normalizeNonEmpty(builder.eventTrigger);
    this.interrupting = builder.interrupting;
    this.throwing = builder.throwing;
    this.attachedToId = normalizeNonEmpty(builder.attachedToId);
    this.gatewayType = normalizeNonEmpty(builder.gatewayType);
    this.gatewayDirection = normalizeNonEmpty(builder.gatewayDirection);
    this.conditionType = normalizeNonEmpty(builder.conditionType);
    this.conditionExpression = normalizeNonEmpty(builder.conditionExpression);
    this.isDefault = builder.isDefault;
    this.messageId = normalizeNonEmpty(builder.messageId);
    this.messageName = normalizeNonEmpty(builder.messageName);
  }

  public static BpmnDetailsDto pool(boolean blackBox, boolean multiInstance) {
    return new Builder(KIND_POOL).blackBox(blackBox).multiInstance(multiInstance).build();
  }

  public static BpmnDetailsDto lane(String poolId, String parentLaneId) {
    return new Builder(KIND_LANE).poolId(poolId).parentLaneId(parentLaneId).build();
  }

  public static BpmnDetailsDto task(String taskType, String loopType, boolean isForCompensation) {
    return new Builder(KIND_TASK)
        .taskType(Objects.requireNonNull(taskType, "taskType must not be null"))
        .loopType(Objects.requireNonNull(loopType, "loopType must not be null"))
        .isForCompensation(isForCompensation)
        .build();
  }

  public static BpmnDetailsDto subProcess(
      String subProcessType,
      String loopType,
      boolean adHoc,
      boolean triggeredByEvent,
      boolean isTransaction,
      boolean isForCompensation) {
    return new Builder(KIND_SUB_PROCESS)
        .subProcessType(Objects.requireNonNull(subProcessType, "subProcessType must not be null"))
        .loopType(Objects.requireNonNull(loopType, "loopType must not be null"))
        .adHoc(adHoc)
        .triggeredByEvent(triggeredByEvent)
        .isTransaction(isTransaction)
        .isForCompensation(isForCompensation)
        .build();
  }

  public static BpmnDetailsDto callActivity(String calledElementId, String calledElementName) {
    return new Builder(KIND_CALL_ACTIVITY)
        .calledElementId(calledElementId)
        .calledElementName(calledElementName)
        .build();
  }

  public static BpmnDetailsDto event(
      String eventPosition,
      String eventTrigger,
      Boolean interrupting,
      Boolean throwing,
      String attachedToId) {
    return new Builder(KIND_EVENT)
        .eventPosition(Objects.requireNonNull(eventPosition, "eventPosition must not be null"))
        .eventTrigger(Objects.requireNonNull(eventTrigger, "eventTrigger must not be null"))
        .interrupting(interrupting)
        .throwing(throwing)
        .attachedToId(attachedToId)
        .build();
  }

  public static BpmnDetailsDto gateway(String gatewayType, String gatewayDirection) {
    return new Builder(KIND_GATEWAY)
        .gatewayType(Objects.requireNonNull(gatewayType, "gatewayType must not be null"))
        .gatewayDirection(
            Objects.requireNonNull(gatewayDirection, "gatewayDirection must not be null"))
        .build();
  }

  public static BpmnDetailsDto sequenceFlow(
      String conditionType, String conditionExpression, boolean isDefault) {
    return new Builder(KIND_SEQUENCE_FLOW)
        .conditionType(Objects.requireNonNull(conditionType, "conditionType must not be null"))
        .conditionExpression(conditionExpression)
        .isDefault(isDefault)
        .build();
  }

  public static BpmnDetailsDto messageFlow(String messageId, String messageName) {
    return new Builder(KIND_MESSAGE_FLOW).messageId(messageId).messageName(messageName).build();
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public String getElementKind() {
    return elementKind;
  }

  public Optional<Boolean> getBlackBox() {
    return Optional.ofNullable(blackBox);
  }

  public Optional<Boolean> getMultiInstance() {
    return Optional.ofNullable(multiInstance);
  }

  public Optional<String> getPoolId() {
    return Optional.ofNullable(poolId);
  }

  public Optional<String> getParentLaneId() {
    return Optional.ofNullable(parentLaneId);
  }

  public Optional<String> getTaskType() {
    return Optional.ofNullable(taskType);
  }

  public Optional<String> getSubProcessType() {
    return Optional.ofNullable(subProcessType);
  }

  public Optional<String> getLoopType() {
    return Optional.ofNullable(loopType);
  }

  public Optional<Boolean> getAdHoc() {
    return Optional.ofNullable(adHoc);
  }

  public Optional<Boolean> getTriggeredByEvent() {
    return Optional.ofNullable(triggeredByEvent);
  }

  public Optional<Boolean> getIsTransaction() {
    return Optional.ofNullable(isTransaction);
  }

  public Optional<Boolean> getIsForCompensation() {
    return Optional.ofNullable(isForCompensation);
  }

  public Optional<String> getCalledElementId() {
    return Optional.ofNullable(calledElementId);
  }

  public Optional<String> getCalledElementName() {
    return Optional.ofNullable(calledElementName);
  }

  public Optional<String> getEventPosition() {
    return Optional.ofNullable(eventPosition);
  }

  public Optional<String> getEventTrigger() {
    return Optional.ofNullable(eventTrigger);
  }

  public Optional<Boolean> getInterrupting() {
    return Optional.ofNullable(interrupting);
  }

  public Optional<Boolean> getThrowing() {
    return Optional.ofNullable(throwing);
  }

  public Optional<String> getAttachedToId() {
    return Optional.ofNullable(attachedToId);
  }

  public Optional<String> getGatewayType() {
    return Optional.ofNullable(gatewayType);
  }

  public Optional<String> getGatewayDirection() {
    return Optional.ofNullable(gatewayDirection);
  }

  public Optional<String> getConditionType() {
    return Optional.ofNullable(conditionType);
  }

  public Optional<String> getConditionExpression() {
    return Optional.ofNullable(conditionExpression);
  }

  public Optional<Boolean> getIsDefault() {
    return Optional.ofNullable(isDefault);
  }

  public Optional<String> getMessageId() {
    return Optional.ofNullable(messageId);
  }

  public Optional<String> getMessageName() {
    return Optional.ofNullable(messageName);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BpmnDetailsDto)) {
      return false;
    }
    BpmnDetailsDto that = (BpmnDetailsDto) o;
    return elementKind.equals(that.elementKind)
        && Objects.equals(blackBox, that.blackBox)
        && Objects.equals(multiInstance, that.multiInstance)
        && Objects.equals(poolId, that.poolId)
        && Objects.equals(parentLaneId, that.parentLaneId)
        && Objects.equals(taskType, that.taskType)
        && Objects.equals(subProcessType, that.subProcessType)
        && Objects.equals(loopType, that.loopType)
        && Objects.equals(adHoc, that.adHoc)
        && Objects.equals(triggeredByEvent, that.triggeredByEvent)
        && Objects.equals(isTransaction, that.isTransaction)
        && Objects.equals(isForCompensation, that.isForCompensation)
        && Objects.equals(calledElementId, that.calledElementId)
        && Objects.equals(calledElementName, that.calledElementName)
        && Objects.equals(eventPosition, that.eventPosition)
        && Objects.equals(eventTrigger, that.eventTrigger)
        && Objects.equals(interrupting, that.interrupting)
        && Objects.equals(throwing, that.throwing)
        && Objects.equals(attachedToId, that.attachedToId)
        && Objects.equals(gatewayType, that.gatewayType)
        && Objects.equals(gatewayDirection, that.gatewayDirection)
        && Objects.equals(conditionType, that.conditionType)
        && Objects.equals(conditionExpression, that.conditionExpression)
        && Objects.equals(isDefault, that.isDefault)
        && Objects.equals(messageId, that.messageId)
        && Objects.equals(messageName, that.messageName);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        elementKind,
        blackBox,
        multiInstance,
        poolId,
        parentLaneId,
        taskType,
        subProcessType,
        loopType,
        adHoc,
        triggeredByEvent,
        isTransaction,
        isForCompensation,
        calledElementId,
        calledElementName,
        eventPosition,
        eventTrigger,
        interrupting,
        throwing,
        attachedToId,
        gatewayType,
        gatewayDirection,
        conditionType,
        conditionExpression,
        isDefault,
        messageId,
        messageName);
  }

  @Override
  public String toString() {
    return "BpmnDetailsDto{elementKind='" + elementKind + "'}";
  }

  private static final class Builder {
    private final String elementKind;
    private Boolean blackBox;
    private Boolean multiInstance;
    private String poolId;
    private String parentLaneId;
    private String taskType;
    private String subProcessType;
    private String loopType;
    private Boolean adHoc;
    private Boolean triggeredByEvent;
    private Boolean isTransaction;
    private Boolean isForCompensation;
    private String calledElementId;
    private String calledElementName;
    private String eventPosition;
    private String eventTrigger;
    private Boolean interrupting;
    private Boolean throwing;
    private String attachedToId;
    private String gatewayType;
    private String gatewayDirection;
    private String conditionType;
    private String conditionExpression;
    private Boolean isDefault;
    private String messageId;
    private String messageName;

    private Builder(String elementKind) {
      this.elementKind = elementKind;
    }

    Builder blackBox(Boolean value) {
      this.blackBox = value;
      return this;
    }

    Builder multiInstance(Boolean value) {
      this.multiInstance = value;
      return this;
    }

    Builder poolId(String value) {
      this.poolId = value;
      return this;
    }

    Builder parentLaneId(String value) {
      this.parentLaneId = value;
      return this;
    }

    Builder taskType(String value) {
      this.taskType = value;
      return this;
    }

    Builder subProcessType(String value) {
      this.subProcessType = value;
      return this;
    }

    Builder loopType(String value) {
      this.loopType = value;
      return this;
    }

    Builder adHoc(Boolean value) {
      this.adHoc = value;
      return this;
    }

    Builder triggeredByEvent(Boolean value) {
      this.triggeredByEvent = value;
      return this;
    }

    Builder isTransaction(Boolean value) {
      this.isTransaction = value;
      return this;
    }

    Builder isForCompensation(Boolean value) {
      this.isForCompensation = value;
      return this;
    }

    Builder calledElementId(String value) {
      this.calledElementId = value;
      return this;
    }

    Builder calledElementName(String value) {
      this.calledElementName = value;
      return this;
    }

    Builder eventPosition(String value) {
      this.eventPosition = value;
      return this;
    }

    Builder eventTrigger(String value) {
      this.eventTrigger = value;
      return this;
    }

    Builder interrupting(Boolean value) {
      this.interrupting = value;
      return this;
    }

    Builder throwing(Boolean value) {
      this.throwing = value;
      return this;
    }

    Builder attachedToId(String value) {
      this.attachedToId = value;
      return this;
    }

    Builder gatewayType(String value) {
      this.gatewayType = value;
      return this;
    }

    Builder gatewayDirection(String value) {
      this.gatewayDirection = value;
      return this;
    }

    Builder conditionType(String value) {
      this.conditionType = value;
      return this;
    }

    Builder conditionExpression(String value) {
      this.conditionExpression = value;
      return this;
    }

    Builder isDefault(Boolean value) {
      this.isDefault = value;
      return this;
    }

    Builder messageId(String value) {
      this.messageId = value;
      return this;
    }

    Builder messageName(String value) {
      this.messageName = value;
      return this;
    }

    BpmnDetailsDto build() {
      return new BpmnDetailsDto(this);
    }
  }
}
