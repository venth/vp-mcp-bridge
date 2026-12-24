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

  private final String taskType;
  private final String subProcessType;
  private final String loopType;
  private final Boolean adHoc;
  private final Boolean triggeredByEvent;
  private final Boolean isTransaction;
  private final Boolean isForCompensation;

  public BpmnElementSpec(
      String taskType,
      String subProcessType,
      String loopType,
      Boolean adHoc,
      Boolean triggeredByEvent,
      Boolean isTransaction,
      Boolean isForCompensation) {
    this.taskType = taskType;
    this.subProcessType = subProcessType;
    this.loopType = loopType;
    this.adHoc = adHoc;
    this.triggeredByEvent = triggeredByEvent;
    this.isTransaction = isTransaction;
    this.isForCompensation = isForCompensation;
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

  public boolean hasAnyField() {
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
        && Objects.equals(isForCompensation, that.isForCompensation);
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
        isForCompensation);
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
        + "}";
  }
}
