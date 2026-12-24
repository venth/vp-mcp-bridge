package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class MessageDetailsDto {

  private final String messageKind;
  private final String sequenceNumber;
  private final String guard;
  private final String operationId;
  private final String operationName;

  public MessageDetailsDto(
      Optional<String> messageKind,
      Optional<String> sequenceNumber,
      Optional<String> guard,
      Optional<String> operationId,
      Optional<String> operationName) {
    this.messageKind = normalizeOptional(messageKind, "messageKind");
    this.sequenceNumber = normalizeOptional(sequenceNumber, "sequenceNumber");
    this.guard = normalizeOptional(guard, "guard");
    this.operationId = normalizeOptional(operationId, "operationId");
    this.operationName = normalizeOptional(operationName, "operationName");
  }

  public Optional<String> getMessageKind() {
    return Optional.ofNullable(messageKind);
  }

  public Optional<String> getSequenceNumber() {
    return Optional.ofNullable(sequenceNumber);
  }

  public Optional<String> getGuard() {
    return Optional.ofNullable(guard);
  }

  public Optional<String> getOperationId() {
    return Optional.ofNullable(operationId);
  }

  public Optional<String> getOperationName() {
    return Optional.ofNullable(operationName);
  }

  private static String normalizeOptional(Optional<String> optional, String fieldName) {
    String raw = Objects.requireNonNull(optional, fieldName + " must not be null").orElse(null);
    return (raw == null || raw.isEmpty()) ? null : raw;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof MessageDetailsDto)) {
      return false;
    }
    MessageDetailsDto that = (MessageDetailsDto) o;
    return Objects.equals(messageKind, that.messageKind)
        && Objects.equals(sequenceNumber, that.sequenceNumber)
        && Objects.equals(guard, that.guard)
        && Objects.equals(operationId, that.operationId)
        && Objects.equals(operationName, that.operationName);
  }

  @Override
  public int hashCode() {
    return Objects.hash(messageKind, sequenceNumber, guard, operationId, operationName);
  }

  @Override
  public String toString() {
    return "MessageDetailsDto{messageKind="
        + Optional.ofNullable(messageKind)
        + ", sequenceNumber="
        + Optional.ofNullable(sequenceNumber)
        + ", guard="
        + Optional.ofNullable(guard)
        + ", operationId="
        + Optional.ofNullable(operationId)
        + ", operationName="
        + Optional.ofNullable(operationName)
        + "}";
  }
}
