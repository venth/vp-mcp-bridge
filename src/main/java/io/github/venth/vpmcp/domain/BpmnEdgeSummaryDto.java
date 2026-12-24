package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class BpmnEdgeSummaryDto {

  private final String elementKind;
  private final String conditionType;
  private final String conditionExpression;
  private final Boolean isDefault;
  private final String messageName;

  private BpmnEdgeSummaryDto(
      String elementKind,
      String conditionType,
      String conditionExpression,
      Boolean isDefault,
      String messageName) {
    this.elementKind = Objects.requireNonNull(elementKind, "elementKind must not be null");
    this.conditionType = normalizeNonEmpty(conditionType);
    this.conditionExpression = normalizeNonEmpty(conditionExpression);
    this.isDefault = isDefault;
    this.messageName = normalizeNonEmpty(messageName);
  }

  public static BpmnEdgeSummaryDto sequenceFlow(
      String conditionType, String conditionExpression, boolean isDefault) {
    return new BpmnEdgeSummaryDto(
        BpmnDetailsDto.KIND_SEQUENCE_FLOW,
        Objects.requireNonNull(conditionType, "conditionType must not be null"),
        conditionExpression,
        isDefault,
        null);
  }

  public static BpmnEdgeSummaryDto messageFlow(String messageName) {
    return new BpmnEdgeSummaryDto(BpmnDetailsDto.KIND_MESSAGE_FLOW, null, null, null, messageName);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public String getElementKind() {
    return elementKind;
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

  public Optional<String> getMessageName() {
    return Optional.ofNullable(messageName);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BpmnEdgeSummaryDto)) {
      return false;
    }
    BpmnEdgeSummaryDto that = (BpmnEdgeSummaryDto) o;
    return elementKind.equals(that.elementKind)
        && Objects.equals(conditionType, that.conditionType)
        && Objects.equals(conditionExpression, that.conditionExpression)
        && Objects.equals(isDefault, that.isDefault)
        && Objects.equals(messageName, that.messageName);
  }

  @Override
  public int hashCode() {
    return Objects.hash(elementKind, conditionType, conditionExpression, isDefault, messageName);
  }

  @Override
  public String toString() {
    return "BpmnEdgeSummaryDto{elementKind='" + elementKind + "'}";
  }
}
