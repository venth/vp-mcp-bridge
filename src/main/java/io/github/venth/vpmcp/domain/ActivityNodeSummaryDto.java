package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class ActivityNodeSummaryDto {

  private final String nodeKind;

  public ActivityNodeSummaryDto(String nodeKind) {
    this.nodeKind = normalizeNonEmpty(nodeKind);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getNodeKind() {
    return Optional.ofNullable(nodeKind);
  }

  public boolean isEmpty() {
    return nodeKind == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ActivityNodeSummaryDto)) {
      return false;
    }
    ActivityNodeSummaryDto that = (ActivityNodeSummaryDto) o;
    return Objects.equals(nodeKind, that.nodeKind);
  }

  @Override
  public int hashCode() {
    return Objects.hash(nodeKind);
  }

  @Override
  public String toString() {
    return "ActivityNodeSummaryDto{nodeKind='" + nodeKind + "'}";
  }
}
