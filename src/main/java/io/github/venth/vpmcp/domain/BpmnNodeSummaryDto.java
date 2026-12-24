package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class BpmnNodeSummaryDto {

  private final String elementKind;
  private final Boolean blackBox;
  private final String taskType;
  private final String subProcessType;
  private final String loopType;
  private final Boolean adHoc;
  private final Boolean triggeredByEvent;
  private final Boolean isForCompensation;
  private final Boolean collapsed;
  private final String calledElementId;
  private final String eventPosition;
  private final String eventTrigger;
  private final Boolean interrupting;
  private final Boolean throwing;
  private final String attachedToId;
  private final String gatewayType;

  private BpmnNodeSummaryDto(Builder builder) {
    this.elementKind = Objects.requireNonNull(builder.elementKind, "elementKind must not be null");
    this.blackBox = builder.blackBox;
    this.taskType = normalizeNonEmpty(builder.taskType);
    this.subProcessType = normalizeNonEmpty(builder.subProcessType);
    this.loopType = normalizeNonEmpty(builder.loopType);
    this.adHoc = builder.adHoc;
    this.triggeredByEvent = builder.triggeredByEvent;
    this.isForCompensation = builder.isForCompensation;
    this.collapsed = builder.collapsed;
    this.calledElementId = normalizeNonEmpty(builder.calledElementId);
    this.eventPosition = normalizeNonEmpty(builder.eventPosition);
    this.eventTrigger = normalizeNonEmpty(builder.eventTrigger);
    this.interrupting = builder.interrupting;
    this.throwing = builder.throwing;
    this.attachedToId = normalizeNonEmpty(builder.attachedToId);
    this.gatewayType = normalizeNonEmpty(builder.gatewayType);
  }

  public static BpmnNodeSummaryDto pool(boolean blackBox) {
    return new Builder(BpmnDetailsDto.KIND_POOL).blackBox(blackBox).build();
  }

  public static BpmnNodeSummaryDto lane() {
    return new Builder(BpmnDetailsDto.KIND_LANE).build();
  }

  public static BpmnNodeSummaryDto task(
      String taskType, String loopType, boolean isForCompensation) {
    return new Builder(BpmnDetailsDto.KIND_TASK)
        .taskType(Objects.requireNonNull(taskType, "taskType must not be null"))
        .loopType(Objects.requireNonNull(loopType, "loopType must not be null"))
        .isForCompensation(isForCompensation)
        .build();
  }

  public static BpmnNodeSummaryDto subProcess(
      String subProcessType,
      String loopType,
      boolean adHoc,
      boolean triggeredByEvent,
      boolean isForCompensation,
      Boolean collapsed) {
    return new Builder(BpmnDetailsDto.KIND_SUB_PROCESS)
        .subProcessType(Objects.requireNonNull(subProcessType, "subProcessType must not be null"))
        .loopType(Objects.requireNonNull(loopType, "loopType must not be null"))
        .adHoc(adHoc)
        .triggeredByEvent(triggeredByEvent)
        .isForCompensation(isForCompensation)
        .collapsed(collapsed)
        .build();
  }

  public static BpmnNodeSummaryDto callActivity(String calledElementId, Boolean collapsed) {
    return new Builder(BpmnDetailsDto.KIND_CALL_ACTIVITY)
        .calledElementId(calledElementId)
        .collapsed(collapsed)
        .build();
  }

  public static BpmnNodeSummaryDto event(
      String eventPosition,
      String eventTrigger,
      Boolean interrupting,
      Boolean throwing,
      String attachedToId) {
    return new Builder(BpmnDetailsDto.KIND_EVENT)
        .eventPosition(Objects.requireNonNull(eventPosition, "eventPosition must not be null"))
        .eventTrigger(Objects.requireNonNull(eventTrigger, "eventTrigger must not be null"))
        .interrupting(interrupting)
        .throwing(throwing)
        .attachedToId(attachedToId)
        .build();
  }

  public static BpmnNodeSummaryDto gateway(String gatewayType) {
    return new Builder(BpmnDetailsDto.KIND_GATEWAY)
        .gatewayType(Objects.requireNonNull(gatewayType, "gatewayType must not be null"))
        .build();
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

  public Optional<Boolean> getIsForCompensation() {
    return Optional.ofNullable(isForCompensation);
  }

  public Optional<Boolean> getCollapsed() {
    return Optional.ofNullable(collapsed);
  }

  public Optional<String> getCalledElementId() {
    return Optional.ofNullable(calledElementId);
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

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BpmnNodeSummaryDto)) {
      return false;
    }
    BpmnNodeSummaryDto that = (BpmnNodeSummaryDto) o;
    return elementKind.equals(that.elementKind)
        && Objects.equals(blackBox, that.blackBox)
        && Objects.equals(taskType, that.taskType)
        && Objects.equals(subProcessType, that.subProcessType)
        && Objects.equals(loopType, that.loopType)
        && Objects.equals(adHoc, that.adHoc)
        && Objects.equals(triggeredByEvent, that.triggeredByEvent)
        && Objects.equals(isForCompensation, that.isForCompensation)
        && Objects.equals(collapsed, that.collapsed)
        && Objects.equals(calledElementId, that.calledElementId)
        && Objects.equals(eventPosition, that.eventPosition)
        && Objects.equals(eventTrigger, that.eventTrigger)
        && Objects.equals(interrupting, that.interrupting)
        && Objects.equals(throwing, that.throwing)
        && Objects.equals(attachedToId, that.attachedToId)
        && Objects.equals(gatewayType, that.gatewayType);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        elementKind,
        blackBox,
        taskType,
        subProcessType,
        loopType,
        adHoc,
        triggeredByEvent,
        isForCompensation,
        collapsed,
        calledElementId,
        eventPosition,
        eventTrigger,
        interrupting,
        throwing,
        attachedToId,
        gatewayType);
  }

  @Override
  public String toString() {
    return "BpmnNodeSummaryDto{elementKind='" + elementKind + "'}";
  }

  private static final class Builder {
    private final String elementKind;
    private Boolean blackBox;
    private String taskType;
    private String subProcessType;
    private String loopType;
    private Boolean adHoc;
    private Boolean triggeredByEvent;
    private Boolean isForCompensation;
    private Boolean collapsed;
    private String calledElementId;
    private String eventPosition;
    private String eventTrigger;
    private Boolean interrupting;
    private Boolean throwing;
    private String attachedToId;
    private String gatewayType;

    private Builder(String elementKind) {
      this.elementKind = elementKind;
    }

    Builder blackBox(Boolean value) {
      this.blackBox = value;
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

    Builder isForCompensation(Boolean value) {
      this.isForCompensation = value;
      return this;
    }

    Builder collapsed(Boolean value) {
      this.collapsed = value;
      return this;
    }

    Builder calledElementId(String value) {
      this.calledElementId = value;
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

    BpmnNodeSummaryDto build() {
      return new BpmnNodeSummaryDto(this);
    }
  }
}
