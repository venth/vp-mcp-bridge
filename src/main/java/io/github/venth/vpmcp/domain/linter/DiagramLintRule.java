package io.github.venth.vpmcp.domain.linter;

import java.util.List;

interface DiagramLintRule {

  String ruleId();

  boolean appliesTo(String diagramType);

  void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out);
}
