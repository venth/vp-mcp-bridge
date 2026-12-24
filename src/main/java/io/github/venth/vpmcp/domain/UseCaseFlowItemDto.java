package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class UseCaseFlowItemDto {

  private final int sequenceNumber;
  private final String eventType;
  private final String value;

  public UseCaseFlowItemDto(int sequenceNumber, String eventType, String value) {
    this.sequenceNumber = sequenceNumber;
    this.eventType = Objects.requireNonNull(eventType, "eventType must not be null");
    this.value = Objects.requireNonNull(value, "value must not be null");
  }

  public int getSequenceNumber() {
    return sequenceNumber;
  }

  public String getEventType() {
    return eventType;
  }

  public String getValue() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UseCaseFlowItemDto)) {
      return false;
    }
    UseCaseFlowItemDto that = (UseCaseFlowItemDto) o;
    return sequenceNumber == that.sequenceNumber
        && eventType.equals(that.eventType)
        && value.equals(that.value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(sequenceNumber, eventType, value);
  }

  @Override
  public String toString() {
    return "UseCaseFlowItemDto{sequenceNumber="
        + sequenceNumber
        + ", eventType='"
        + eventType
        + "', value='"
        + value
        + "'}";
  }
}
