package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class ComponentEdgeSummaryDto {

  private final String kind;

  public ComponentEdgeSummaryDto(String kind) {
    this.kind = normalizeNonEmpty(kind);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getKind() {
    return Optional.ofNullable(kind);
  }

  public boolean isEmpty() {
    return kind == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ComponentEdgeSummaryDto)) {
      return false;
    }
    ComponentEdgeSummaryDto that = (ComponentEdgeSummaryDto) o;
    return Objects.equals(kind, that.kind);
  }

  @Override
  public int hashCode() {
    return Objects.hash(kind);
  }

  @Override
  public String toString() {
    return "ComponentEdgeSummaryDto{kind='" + kind + "'}";
  }
}
