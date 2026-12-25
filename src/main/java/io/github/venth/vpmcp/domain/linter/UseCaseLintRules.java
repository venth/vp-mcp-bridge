package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

final class UseCaseLintRules {

  static final String CATEGORY = "use_case";
  private static final String DIAGRAM_TYPE = "UseCaseDiagram";

  private UseCaseLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(uc001IsolatedActorOrUseCase(), uc002IncludeExtendEndpointType());
  }

  private static boolean applies(String diagramType) {
    return DIAGRAM_TYPE.equals(diagramType);
  }

  private static DiagramLintRule uc001IsolatedActorOrUseCase() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-UC-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        List<NodeDto> actorsAndUseCases =
            ctx.nodes().stream()
                .filter(n -> isActor(n) || isUseCase(n))
                .collect(Collectors.toList());
        if (actorsAndUseCases.size() < 2) {
          return;
        }

        for (NodeDto node : actorsAndUseCases) {
          boolean hasSemanticEdge =
              ctx.incomingEdges(node.getId()).stream().anyMatch(UseCaseLintRules::isSemanticEdge)
                  || ctx.outgoingEdges(node.getId()).stream()
                      .anyMatch(UseCaseLintRules::isSemanticEdge);
          if (!hasSemanticEdge) {
            String type = isActor(node) ? "Actor" : "UseCase";
            out.add(
                DiagramViolationDto.forNode(
                    "UML-UC-001",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    type,
                    "Isolated "
                        + type
                        + " "
                        + DiagramLintContext.displayLabel(node)
                        + " has zero incident relationships.",
                    "In UML Use Case Diagrams, Actors and Use Cases derive meaning from their"
                        + " participation in Associations, Generalizations, Include, or Extend"
                        + " relationships.",
                    "Connect this "
                        + type
                        + " via an Association, Include, Extend, or Generalization, or remove"
                        + " it from the diagram."));
          }
        }
      }
    };
  }

  private static DiagramLintRule uc002IncludeExtendEndpointType() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-UC-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (EdgeDto edge : ctx.edges()) {
          if (!isIncludeOrExtend(edge)) {
            continue;
          }
          Optional<NodeDto> src = ctx.findNodeById(edge.getSourceId());
          Optional<NodeDto> tgt = ctx.findNodeById(edge.getTargetId());
          if (src.isEmpty() || tgt.isEmpty()) {
            continue;
          }
          if (!isUseCase(src.get()) || !isUseCase(tgt.get())) {
            String type = DiagramLintContext.effectiveType(edge);
            out.add(
                DiagramViolationDto.forEdge(
                    "UML-UC-002",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    edge,
                    type,
                    type
                        + " relationship "
                        + DiagramLintContext.displayLabel(edge)
                        + " connects "
                        + DiagramLintContext.effectiveType(src.get())
                        + " -> "
                        + DiagramLintContext.effectiveType(tgt.get())
                        + " (must connect UseCase -> UseCase).",
                    "In UML, Include and Extend are behavioral decomposition relationships"
                        + " defined strictly between two UseCase elements and MUST NOT attach"
                        + " to an Actor.",
                    "Use an Association between an Actor and a UseCase, and reserve Include /"
                        + " Extend strictly for UseCase-to-UseCase relationships."));
          }
        }
      }
    };
  }

  private static boolean isActor(NodeDto node) {
    return DiagramLintContext.hasType(node, "Actor");
  }

  private static boolean isUseCase(NodeDto node) {
    return DiagramLintContext.hasType(node, "UseCase");
  }

  private static boolean isIncludeOrExtend(EdgeDto edge) {
    return DiagramLintContext.hasType(edge, "Include", "Extend");
  }

  private static boolean isSemanticEdge(EdgeDto edge) {
    return !DiagramLintContext.isNoteAnchorEdge(edge)
        && !DiagramLintContext.hasType(edge, "Containment");
  }
}
