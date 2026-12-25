package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class ActivityEdgeSummaryDto {

  private final String guard;

  public ActivityEdgeSummaryDto(String guard) {
    this.guard = normalizeNonEmpty(guard);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getGuard() {
    return Optional.ofNullable(guard);
  }

  public boolean isEmpty() {
    return guard == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ActivityEdgeSummaryDto)) {
      return false;
    }
    ActivityEdgeSummaryDto that = (ActivityEdgeSummaryDto) o;
    return Objects.equals(guard, that.guard);
  }

  @Override
  public int hashCode() {
    return Objects.hash(guard);
  }

  @Override
  public String toString() {
    return "ActivityEdgeSummaryDto{guard='" + guard + "'}";
  }
}
