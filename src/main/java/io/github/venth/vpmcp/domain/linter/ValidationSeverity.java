package io.github.venth.vpmcp.domain.linter;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public enum ValidationSeverity {
  ERROR("error", 0),
  WARNING("warning", 1),
  INFO("info", 2);

  private final String wireValue;
  private final int rank;

  ValidationSeverity(String wireValue, int rank) {
    this.wireValue = Objects.requireNonNull(wireValue, "wireValue must not be null");
    this.rank = rank;
  }

  public String getWireValue() {
    return wireValue;
  }

  public int getRank() {
    return rank;
  }

  public boolean includes(ValidationSeverity candidate) {
    Objects.requireNonNull(candidate, "candidate must not be null");
    return candidate.rank <= this.rank;
  }

  public static Optional<ValidationSeverity> tryParse(String raw) {
    if (raw == null || raw.isEmpty()) {
      return Optional.of(INFO);
    }
    String normalized = raw.trim().toLowerCase(Locale.ROOT);
    if (normalized.isEmpty()) {
      return Optional.empty();
    }
    switch (normalized) {
      case "error":
        return Optional.of(ERROR);
      case "warning":
        return Optional.of(WARNING);
      case "info":
        return Optional.of(INFO);
      default:
        return Optional.empty();
    }
  }

  public static ValidationSeverity fromWireValue(String raw) {
    return tryParse(raw)
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "Invalid minSeverity '" + raw + "'; expected one of: error, warning, info"));
  }
}
