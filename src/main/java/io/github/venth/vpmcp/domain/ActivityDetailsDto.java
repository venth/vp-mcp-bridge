package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ActivityDetailsDto {

  private final String partitionId;
  private final String representsId;
  private final List<String> containedElementIds;
  private final String guard;

  public ActivityDetailsDto(
      String partitionId, String representsId, List<String> containedElementIds, String guard) {
    this.partitionId = normalizeNonEmpty(partitionId);
    this.representsId = normalizeNonEmpty(representsId);
    this.containedElementIds =
        (containedElementIds == null || containedElementIds.isEmpty())
            ? null
            : List.copyOf(containedElementIds);
    this.guard = normalizeNonEmpty(guard);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getPartitionId() {
    return Optional.ofNullable(partitionId);
  }

  public Optional<String> getRepresentsId() {
    return Optional.ofNullable(representsId);
  }

  public List<String> getContainedElementIds() {
    return containedElementIds != null ? containedElementIds : List.of();
  }

  public Optional<String> getGuard() {
    return Optional.ofNullable(guard);
  }

  public boolean isEmpty() {
    return partitionId == null
        && representsId == null
        && containedElementIds == null
        && guard == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ActivityDetailsDto)) {
      return false;
    }
    ActivityDetailsDto that = (ActivityDetailsDto) o;
    return Objects.equals(partitionId, that.partitionId)
        && Objects.equals(representsId, that.representsId)
        && Objects.equals(containedElementIds, that.containedElementIds)
        && Objects.equals(guard, that.guard);
  }

  @Override
  public int hashCode() {
    return Objects.hash(partitionId, representsId, containedElementIds, guard);
  }

  @Override
  public String toString() {
    return "ActivityDetailsDto{partitionId='"
        + partitionId
        + "', representsId='"
        + representsId
        + "', containedElementIds="
        + getContainedElementIds()
        + ", guard='"
        + guard
        + "'}";
  }
}
