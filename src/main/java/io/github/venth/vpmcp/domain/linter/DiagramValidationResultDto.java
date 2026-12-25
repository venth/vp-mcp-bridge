package io.github.venth.vpmcp.domain.linter;

import java.util.List;
import java.util.Objects;

public final class DiagramValidationResultDto {

  private final String diagramId;
  private final String diagramName;
  private final String diagramType;
  private final boolean valid;
  private final ValidationSummaryDto summary;
  private final List<DiagramViolationDto> violations;

  public DiagramValidationResultDto(
      String diagramId,
      String diagramName,
      String diagramType,
      boolean valid,
      ValidationSummaryDto summary,
      List<DiagramViolationDto> violations) {
    this.diagramId = Objects.requireNonNull(diagramId, "diagramId must not be null");
    this.diagramName = Objects.requireNonNull(diagramName, "diagramName must not be null");
    this.diagramType = Objects.requireNonNull(diagramType, "diagramType must not be null");
    this.summary = Objects.requireNonNull(summary, "summary must not be null");
    if (valid != (summary.getErrorCount() == 0)) {
      throw new IllegalArgumentException("valid must be true iff summary.errorCount == 0");
    }
    this.valid = valid;
    this.violations =
        List.copyOf(Objects.requireNonNull(violations, "violations must not be null"));
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getDiagramName() {
    return diagramName;
  }

  public String getDiagramType() {
    return diagramType;
  }

  public boolean isValid() {
    return valid;
  }

  public ValidationSummaryDto getSummary() {
    return summary;
  }

  public List<DiagramViolationDto> getViolations() {
    return violations;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramValidationResultDto)) {
      return false;
    }
    DiagramValidationResultDto that = (DiagramValidationResultDto) o;
    return valid == that.valid
        && diagramId.equals(that.diagramId)
        && diagramName.equals(that.diagramName)
        && diagramType.equals(that.diagramType)
        && summary.equals(that.summary)
        && violations.equals(that.violations);
  }

  @Override
  public int hashCode() {
    return Objects.hash(diagramId, diagramName, diagramType, valid, summary, violations);
  }

  @Override
  public String toString() {
    return "DiagramValidationResultDto{diagramId='"
        + diagramId
        + "', diagramName='"
        + diagramName
        + "', diagramType='"
        + diagramType
        + "', valid="
        + valid
        + ", summary="
        + summary
        + ", violations="
        + violations
        + "}";
  }
}
