package io.github.venth.vpmcp.domain.linter;

import java.util.Objects;

public final class ValidationSummaryDto {

  private final int totalCount;
  private final int errorCount;
  private final int warningCount;
  private final int infoCount;
  private final int filteredCount;
  private final int rulesEvaluated;

  public ValidationSummaryDto(
      int totalCount,
      int errorCount,
      int warningCount,
      int infoCount,
      int filteredCount,
      int rulesEvaluated) {
    if (errorCount < 0
        || warningCount < 0
        || infoCount < 0
        || filteredCount < 0
        || rulesEvaluated < 0) {
      throw new IllegalArgumentException("Summary counts must not be negative");
    }
    if (totalCount != errorCount + warningCount + infoCount) {
      throw new IllegalArgumentException(
          "totalCount must equal errorCount + warningCount + infoCount");
    }
    this.totalCount = totalCount;
    this.errorCount = errorCount;
    this.warningCount = warningCount;
    this.infoCount = infoCount;
    this.filteredCount = filteredCount;
    this.rulesEvaluated = rulesEvaluated;
  }

  public int getTotalCount() {
    return totalCount;
  }

  public int getErrorCount() {
    return errorCount;
  }

  public int getWarningCount() {
    return warningCount;
  }

  public int getInfoCount() {
    return infoCount;
  }

  public int getFilteredCount() {
    return filteredCount;
  }

  public int getRulesEvaluated() {
    return rulesEvaluated;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ValidationSummaryDto)) {
      return false;
    }
    ValidationSummaryDto that = (ValidationSummaryDto) o;
    return totalCount == that.totalCount
        && errorCount == that.errorCount
        && warningCount == that.warningCount
        && infoCount == that.infoCount
        && filteredCount == that.filteredCount
        && rulesEvaluated == that.rulesEvaluated;
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        totalCount, errorCount, warningCount, infoCount, filteredCount, rulesEvaluated);
  }

  @Override
  public String toString() {
    return "ValidationSummaryDto{totalCount="
        + totalCount
        + ", errorCount="
        + errorCount
        + ", warningCount="
        + warningCount
        + ", infoCount="
        + infoCount
        + ", filteredCount="
        + filteredCount
        + ", rulesEvaluated="
        + rulesEvaluated
        + "}";
  }
}
