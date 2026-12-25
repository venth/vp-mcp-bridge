package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class ActivityElementSpec {

  private final String guard;
  private final String representsId;

  public ActivityElementSpec(String guard, String representsId) {
    this.guard = guard;
    this.representsId = representsId;
  }

  public String getGuard() {
    return guard;
  }

  public String getRepresentsId() {
    return representsId;
  }

  public boolean hasAnyField() {
    return hasFlowFields() || hasPartitionFields();
  }

  public boolean hasFlowFields() {
    return guard != null;
  }

  public boolean hasPartitionFields() {
    return representsId != null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ActivityElementSpec)) {
      return false;
    }
    ActivityElementSpec that = (ActivityElementSpec) o;
    return Objects.equals(guard, that.guard) && Objects.equals(representsId, that.representsId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(guard, representsId);
  }

  @Override
  public String toString() {
    return "ActivityElementSpec{guard='" + guard + "', representsId='" + representsId + "'}";
  }
}
