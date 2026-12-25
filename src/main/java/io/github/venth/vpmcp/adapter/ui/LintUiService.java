package io.github.venth.vpmcp.adapter.ui;

import io.github.venth.vpmcp.adapter.VpPluginRuntime;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.linter.DiagramLinter;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import io.github.venth.vpmcp.domain.linter.DiagramViolationDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import io.github.venth.vpmcp.domain.linter.ValidationSummaryDto;
import io.github.venth.vpmcp.ports.VpGateway;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Headless-safe presenter and validation service for the Visual Paradigm UI linter pane. Executes
 * {@link DiagramLinter} directly in-process against {@link VpGateway} with zero HTTP calls.
 */
public final class LintUiService {

  private final Supplier<VpGateway> gatewaySupplier;

  public LintUiService() {
    this(VpPluginRuntime::getOrCreateGateway);
  }

  public LintUiService(Supplier<VpGateway> gatewaySupplier) {
    this.gatewaySupplier =
        Objects.requireNonNull(gatewaySupplier, "gatewaySupplier must not be null");
  }

  public Optional<DiagramValidationResultDto> lintActiveDiagram(ValidationSeverity minSeverity) {
    ValidationSeverity severity =
        Objects.requireNonNull(minSeverity, "minSeverity must not be null");
    VpGateway gateway = gatewaySupplier.get();
    if (gateway == null) {
      return Optional.empty();
    }
    Optional<DiagramGraph> active = gateway.getActiveDiagram(false, false);
    return active.map(graph -> DiagramLinter.validate(graph, severity));
  }

  public Optional<DiagramValidationResultDto> lintDiagram(
      String diagramId, ValidationSeverity minSeverity) {
    ValidationSeverity severity =
        Objects.requireNonNull(minSeverity, "minSeverity must not be null");
    if (diagramId == null || diagramId.isBlank()) {
      return Optional.empty();
    }
    VpGateway gateway = gatewaySupplier.get();
    if (gateway == null) {
      return Optional.empty();
    }
    Optional<DiagramGraph> diagram = gateway.getDiagram(diagramId.trim(), false, false);
    return diagram.map(graph -> DiagramLinter.validate(graph, severity));
  }

  public static String formatStatusBadge(DiagramValidationResultDto result) {
    Objects.requireNonNull(result, "result must not be null");
    return result.isValid() ? "Valid" : "Invalid";
  }

  public static String formatSummaryCounts(DiagramValidationResultDto result) {
    Objects.requireNonNull(result, "result must not be null");
    ValidationSummaryDto summary = result.getSummary();
    String base =
        summary.getErrorCount()
            + "E / "
            + summary.getWarningCount()
            + "W / "
            + summary.getInfoCount()
            + "I";
    if (summary.getFilteredCount() < summary.getTotalCount()) {
      return base + " (" + summary.getFilteredCount() + "/" + summary.getTotalCount() + ")";
    }
    return base;
  }

  public static String formatElementLabel(DiagramViolationDto violation) {
    Objects.requireNonNull(violation, "violation must not be null");
    Optional<String> name = violation.getElementName().filter(n -> !n.isBlank());
    if (name.isPresent()) {
      return name.get();
    }
    if (violation.getDiagramElementId().isPresent() || violation.getModelElementId().isPresent()) {
      return "(unnamed)";
    }
    return "(diagram)";
  }

  public static String formatViolationDetails(DiagramViolationDto violation) {
    Objects.requireNonNull(violation, "violation must not be null");
    StringBuilder sb = new StringBuilder();
    sb.append(violation.getRuleId())
        .append(" [")
        .append(violation.getSeverity().toUpperCase(Locale.ROOT))
        .append("] (")
        .append(violation.getCategory())
        .append(")");

    String elementName = formatElementLabel(violation);
    String elementType = violation.getElementType().orElse("Diagram");
    sb.append(" — ").append(elementName).append(" [").append(elementType).append("]\n\n");

    sb.append("Message:\n").append(violation.getMessage()).append("\n\n");
    sb.append("Why (Rationale):\n").append(violation.getRationale()).append("\n\n");
    sb.append("Suggestion:\n").append(violation.getSuggestion());
    return sb.toString();
  }

  public static String formatCleanStateDetails(
      DiagramValidationResultDto result, ValidationSeverity minSeverity) {
    Objects.requireNonNull(result, "result must not be null");
    Objects.requireNonNull(minSeverity, "minSeverity must not be null");
    ValidationSummaryDto summary = result.getSummary();
    if (summary.getTotalCount() == 0) {
      return "No notation violations found. All "
          + summary.getRulesEvaluated()
          + " applicable rules passed.";
    }
    return "No violations at severity "
        + minSeverity.getWireValue().toUpperCase(Locale.ROOT)
        + " or higher ("
        + summary.getTotalCount()
        + " lower-severity item(s) hidden by the current filter).";
  }
}
