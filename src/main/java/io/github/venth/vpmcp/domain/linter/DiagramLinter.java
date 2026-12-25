package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.DiagramGraph;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class DiagramLinter {

  private static final List<DiagramLintRule> RULES;

  static {
    List<DiagramLintRule> all = new ArrayList<>();
    all.addAll(GeneralLintRules.rules());
    all.addAll(BpmnLintRules.rules());
    all.addAll(ActivityLintRules.rules());
    all.addAll(StateMachineLintRules.rules());
    all.addAll(ClassDiagramLintRules.rules());
    all.addAll(SequenceLintRules.rules());
    all.addAll(UseCaseLintRules.rules());
    all.addAll(ComponentDeploymentLintRules.rules());
    all.addAll(RequirementLintRules.rules());
    RULES = List.copyOf(all);
  }

  private DiagramLinter() {}

  public static DiagramValidationResultDto validate(DiagramGraph diagram) {
    return validate(diagram, ValidationSeverity.INFO);
  }

  public static DiagramValidationResultDto validate(
      DiagramGraph diagram, ValidationSeverity minSeverity) {
    Objects.requireNonNull(diagram, "diagram must not be null");
    Objects.requireNonNull(minSeverity, "minSeverity must not be null");

    DiagramLintContext ctx = new DiagramLintContext(diagram);
    List<DiagramViolationDto> allViolations = new ArrayList<>();
    int rulesEvaluated = 0;

    for (DiagramLintRule rule : RULES) {
      if (rule.appliesTo(ctx.diagramType())) {
        rulesEvaluated++;
        rule.evaluate(ctx, allViolations);
      }
    }

    allViolations.sort(DiagramViolationDto.DETERMINISTIC_COMPARATOR);

    int errorCount = 0;
    int warningCount = 0;
    int infoCount = 0;
    List<DiagramViolationDto> filteredViolations = new ArrayList<>(allViolations.size());

    for (DiagramViolationDto violation : allViolations) {
      ValidationSeverity level = violation.getSeverityLevel();
      switch (level) {
        case ERROR:
          errorCount++;
          break;
        case WARNING:
          warningCount++;
          break;
        case INFO:
          infoCount++;
          break;
      }
      if (minSeverity.includes(level)) {
        filteredViolations.add(violation);
      }
    }

    int totalCount = errorCount + warningCount + infoCount;
    boolean valid = errorCount == 0;
    ValidationSummaryDto summary =
        new ValidationSummaryDto(
            totalCount,
            errorCount,
            warningCount,
            infoCount,
            filteredViolations.size(),
            rulesEvaluated);

    return new DiagramValidationResultDto(
        diagram.getId(), diagram.getName(), diagram.getType(), valid, summary, filteredViolations);
  }
}
