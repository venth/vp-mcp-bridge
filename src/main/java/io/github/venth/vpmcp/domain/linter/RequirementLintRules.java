package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

final class RequirementLintRules {

  static final String CATEGORY = "requirement";
  private static final String DIAGRAM_TYPE = "RequirementDiagram";

  private RequirementLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(req001MissingIdOrText(), req002LeafWithoutVisibleTraceability());
  }

  private static boolean applies(String diagramType) {
    return DIAGRAM_TYPE.equals(diagramType);
  }

  private static DiagramLintRule req001MissingIdOrText() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-REQ-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!isRequirement(node)) {
            continue;
          }
          Optional<RequirementNodeSummaryDto> req = node.getRequirement();
          boolean hasId =
              req.flatMap(RequirementNodeSummaryDto::getRequirementId)
                  .map(String::trim)
                  .filter(s -> !s.isEmpty())
                  .isPresent();
          boolean hasText =
              req.flatMap(RequirementNodeSummaryDto::getText)
                  .map(String::trim)
                  .filter(s -> !s.isEmpty())
                  .isPresent();

          if (!hasId || !hasText) {
            String missing;
            if (!hasId && !hasText) {
              missing = "both requirementId and text";
            } else if (!hasId) {
              missing = "requirementId";
            } else {
              missing = "text";
            }
            out.add(
                DiagramViolationDto.forNode(
                    "UML-REQ-001",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    "Requirement",
                    "Requirement "
                        + DiagramLintContext.displayLabel(node)
                        + " is missing "
                        + missing
                        + ".",
                    "SysML / UML Requirements need both a stable requirementId for external"
                        + " reference and a verifiable specification text describing the"
                        + " required capability or constraint.",
                    "Populate both the requirementId (e.g., 'REQ-001') and specification text"
                        + " fields on this Requirement element."));
          }
        }
      }
    };
  }

  private static DiagramLintRule req002LeafWithoutVisibleTraceability() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-REQ-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        List<NodeDto> requirements =
            ctx.nodes().stream()
                .filter(RequirementLintRules::isRequirement)
                .collect(Collectors.toList());
        if (requirements.isEmpty()) {
          return;
        }

        Set<String> nonLeafRequirementShapeIds = new HashSet<>();
        for (NodeDto req : requirements) {
          ctx.resolveParentNode(req)
              .filter(RequirementLintRules::isRequirement)
              .ifPresent(parent -> nonLeafRequirementShapeIds.add(parent.getId()));
          req.getRequirement()
              .flatMap(RequirementNodeSummaryDto::getParentId)
              .flatMap(ctx::findNodeByShapeOrModelId)
              .filter(RequirementLintRules::isRequirement)
              .ifPresent(parent -> nonLeafRequirementShapeIds.add(parent.getId()));
        }

        for (EdgeDto edge : ctx.edges()) {
          // VP 18.1 RequirementDerive verified direction: from = base/parent Requirement, to =
          // derived Requirement
          if (DiagramLintContext.hasType(edge, "RequirementDerive", "DeriveReqt", "Containment")) {
            Optional<NodeDto> src = ctx.findNodeById(edge.getSourceId());
            Optional<NodeDto> tgt = ctx.findNodeById(edge.getTargetId());
            if (src.isPresent()
                && tgt.isPresent()
                && isRequirement(src.get())
                && isRequirement(tgt.get())) {
              nonLeafRequirementShapeIds.add(src.get().getId());
            }
          }
        }

        for (NodeDto req : requirements) {
          if (nonLeafRequirementShapeIds.contains(req.getId())) {
            continue;
          }
          boolean hasVisibleTraceEdge =
              ctx.incomingEdges(req.getId()).stream()
                      .anyMatch(RequirementLintRules::isTraceabilityEdge)
                  || ctx.outgoingEdges(req.getId()).stream()
                      .anyMatch(RequirementLintRules::isTraceabilityEdge);
          if (!hasVisibleTraceEdge) {
            out.add(
                DiagramViolationDto.forNode(
                    "UML-REQ-002",
                    ValidationSeverity.INFO,
                    CATEGORY,
                    req,
                    "Requirement",
                    "Leaf Requirement "
                        + DiagramLintContext.displayLabel(req)
                        + " has no visible Verify, Satisfy, RQTrace, or RQRefine link on this"
                        + " diagram.",
                    "Leaf requirements are typically traced to realizing design elements"
                        + " (Satisfy / RQTrace / RQRefine) or verification TestCases (Verify);"
                        + " note that traceability links may still exist in the repository"
                        + " off-diagram.",
                    "Check repository-level traceability (e.g., vp_get_traceability) or place"
                        + " the satisfying Component/Class or verifying TestCase and link it"
                        + " on this RequirementDiagram."));
          }
        }
      }
    };
  }

  private static boolean isRequirement(NodeDto node) {
    return node.getRequirement().isPresent() || DiagramLintContext.hasType(node, "Requirement");
  }

  private static boolean isTraceabilityEdge(EdgeDto edge) {
    return DiagramLintContext.hasType(edge, "Verify", "Satisfy", "RQTrace", "Trace", "RQRefine");
  }
}
