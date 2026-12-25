package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

public final class DiagramViolationDto {

  private static final Comparator<String> NULLS_LAST_ASC = Comparator.nullsLast(String::compareTo);

  public static final Comparator<DiagramViolationDto> DETERMINISTIC_COMPARATOR =
      Comparator.comparingInt((DiagramViolationDto v) -> v.getSeverityLevel().getRank())
          .thenComparing(DiagramViolationDto::getRuleId)
          .thenComparing(v -> v.elementName, NULLS_LAST_ASC)
          .thenComparing(v -> v.diagramElementId, NULLS_LAST_ASC)
          .thenComparing(v -> v.modelElementId, NULLS_LAST_ASC)
          .thenComparing(DiagramViolationDto::getMessage);

  private final String ruleId;
  private final String severity;
  private final String category;
  private final String message;
  private final String rationale;
  private final String suggestion;
  private final String diagramElementId;
  private final String modelElementId;
  private final String elementName;
  private final String elementType;

  public DiagramViolationDto(
      String ruleId,
      ValidationSeverity severity,
      String category,
      String message,
      String rationale,
      String suggestion,
      String diagramElementId,
      String modelElementId,
      String elementName,
      String elementType) {
    this.ruleId = requireNonBlank(ruleId, "ruleId");
    this.severity = Objects.requireNonNull(severity, "severity must not be null").getWireValue();
    this.category = requireNonBlank(category, "category");
    this.message = requireNonBlank(message, "message");
    this.rationale = requireNonBlank(rationale, "rationale");
    this.suggestion = requireNonBlank(suggestion, "suggestion");
    this.diagramElementId = normalizeOptional(diagramElementId);
    this.modelElementId = normalizeOptional(modelElementId);
    this.elementName = normalizeOptional(elementName);
    this.elementType = normalizeOptional(elementType);
  }

  public static DiagramViolationDto forNode(
      String ruleId,
      ValidationSeverity severity,
      String category,
      NodeDto node,
      String resolvedType,
      String message,
      String rationale,
      String suggestion) {
    Objects.requireNonNull(node, "node must not be null");
    return new DiagramViolationDto(
        ruleId,
        severity,
        category,
        message,
        rationale,
        suggestion,
        node.getId(),
        node.getModelElementId(),
        node.getName(),
        resolvedType);
  }

  public static DiagramViolationDto forEdge(
      String ruleId,
      ValidationSeverity severity,
      String category,
      EdgeDto edge,
      String resolvedType,
      String message,
      String rationale,
      String suggestion) {
    Objects.requireNonNull(edge, "edge must not be null");
    return new DiagramViolationDto(
        ruleId,
        severity,
        category,
        message,
        rationale,
        suggestion,
        edge.getId(),
        edge.getModelElementId(),
        edge.getName(),
        resolvedType);
  }

  public static DiagramViolationDto forDiagram(
      String ruleId,
      ValidationSeverity severity,
      String category,
      String message,
      String rationale,
      String suggestion) {
    return new DiagramViolationDto(
        ruleId, severity, category, message, rationale, suggestion, null, null, null, null);
  }

  private static String requireNonBlank(String value, String fieldName) {
    Objects.requireNonNull(value, fieldName + " must not be null");
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(fieldName + " must not be blank");
    }
    return trimmed;
  }

  private static String normalizeOptional(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  public String getRuleId() {
    return ruleId;
  }

  public String getSeverity() {
    return severity;
  }

  public ValidationSeverity getSeverityLevel() {
    return ValidationSeverity.fromWireValue(severity);
  }

  public String getCategory() {
    return category;
  }

  public String getMessage() {
    return message;
  }

  public String getRationale() {
    return rationale;
  }

  public String getSuggestion() {
    return suggestion;
  }

  public Optional<String> getDiagramElementId() {
    return Optional.ofNullable(diagramElementId);
  }

  public Optional<String> getModelElementId() {
    return Optional.ofNullable(modelElementId);
  }

  public Optional<String> getElementName() {
    return Optional.ofNullable(elementName);
  }

  public Optional<String> getElementType() {
    return Optional.ofNullable(elementType);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramViolationDto)) {
      return false;
    }
    DiagramViolationDto that = (DiagramViolationDto) o;
    return ruleId.equals(that.ruleId)
        && severity.equals(that.severity)
        && category.equals(that.category)
        && message.equals(that.message)
        && rationale.equals(that.rationale)
        && suggestion.equals(that.suggestion)
        && Objects.equals(diagramElementId, that.diagramElementId)
        && Objects.equals(modelElementId, that.modelElementId)
        && Objects.equals(elementName, that.elementName)
        && Objects.equals(elementType, that.elementType);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        ruleId,
        severity,
        category,
        message,
        rationale,
        suggestion,
        diagramElementId,
        modelElementId,
        elementName,
        elementType);
  }

  @Override
  public String toString() {
    return "DiagramViolationDto{ruleId='"
        + ruleId
        + "', severity='"
        + severity
        + "', category='"
        + category
        + "', diagramElementId="
        + Optional.ofNullable(diagramElementId)
        + ", modelElementId="
        + Optional.ofNullable(modelElementId)
        + ", elementName="
        + Optional.ofNullable(elementName)
        + ", elementType="
        + Optional.ofNullable(elementType)
        + ", message='"
        + message
        + "'}";
  }
}
