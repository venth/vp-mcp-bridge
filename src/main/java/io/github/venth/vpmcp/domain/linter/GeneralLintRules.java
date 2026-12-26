package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class GeneralLintRules {

  static final String CATEGORY = "general";

  private GeneralLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(gen001BlankName(), gen002DuplicateName(), gen003DanglingEdge());
  }

  private static DiagramLintRule gen001BlankName() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "GEN-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return true;
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (DiagramLintContext.isControlOrAuxiliaryNode(node)) {
            continue;
          }
          if (node.getName().trim().isEmpty()) {
            String type = DiagramLintContext.effectiveType(node);
            out.add(
                DiagramViolationDto.forNode(
                    "GEN-001",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    type,
                    "Unnamed " + type + " has a blank name.",
                    "Named model elements communicate domain intent and traceability across"
                        + " views; leaving a semantic element unnamed creates ambiguity in"
                        + " reviews, code/spec generation, and search.",
                    "Assign a clear, domain-meaningful name to this "
                        + type
                        + " element (or bind a base classifier where applicable)."));
          }
        }
      }
    };
  }

  private static DiagramLintRule gen002DuplicateName() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "GEN-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return true;
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        Map<String, List<NodeDto>> groups = new LinkedHashMap<>();
        for (NodeDto node : ctx.nodes()) {
          if (DiagramLintContext.isControlOrAuxiliaryNode(node)) {
            continue;
          }
          String trimmedName = node.getName().trim();
          String type = DiagramLintContext.effectiveType(node);
          if (trimmedName.isEmpty() || type.isEmpty()) {
            continue;
          }
          String key = type.toLowerCase(Locale.ROOT) + "::" + trimmedName.toLowerCase(Locale.ROOT);
          groups.computeIfAbsent(key, k -> new ArrayList<>()).add(node);
        }

        Comparator<NodeDto> deterministicNodeOrder =
            Comparator.comparing(NodeDto::getId).thenComparing(NodeDto::getModelElementId);

        for (List<NodeDto> candidates : groups.values()) {
          if (candidates.size() < 2) {
            continue;
          }
          List<NodeDto> sorted = new ArrayList<>(candidates);
          sorted.sort(deterministicNodeOrder);

          Map<String, NodeDto> distinctElements = new LinkedHashMap<>();
          for (NodeDto node : sorted) {
            String identity =
                !node.getModelElementId().isEmpty()
                    ? "m:" + node.getModelElementId()
                    : "s:" + node.getId();
            distinctElements.putIfAbsent(identity, node);
          }
          if (distinctElements.size() < 2) {
            continue;
          }

          List<NodeDto> distinctList = new ArrayList<>(distinctElements.values());
          NodeDto canonical = distinctList.get(0);
          String type = DiagramLintContext.effectiveType(canonical);
          for (int i = 1; i < distinctList.size(); i++) {
            NodeDto duplicate = distinctList.get(i);
            out.add(
                DiagramViolationDto.forNode(
                    "GEN-002",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    duplicate,
                    type,
                    "Duplicate "
                        + type
                        + " name '"
                        + duplicate.getName().trim()
                        + "' on diagram (conflicts with another "
                        + type
                        + " with the same name).",
                    "Multiple distinct model elements of the same type sharing an identical"
                        + " name on one diagram confuse readers and often indicate an accidental"
                        + " duplicate model element instead of a reused master view.",
                    "Rename this "
                        + type
                        + " to distinguish its responsibility, or replace the duplicate model"
                        + " element with a view of the existing element."));
          }
        }
      }
    };
  }

  private static DiagramLintRule gen003DanglingEdge() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "GEN-003";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return true;
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (EdgeDto edge : ctx.edges()) {
          if (DiagramLintContext.isNoteAnchorEdge(edge)) {
            continue;
          }
          String src = edge.getSourceId().trim();
          String tgt = edge.getTargetId().trim();
          boolean srcOk = ctx.isDiagramElementPresent(src);
          boolean tgtOk = ctx.isDiagramElementPresent(tgt);
          if (!srcOk || !tgtOk) {
            String type = DiagramLintContext.effectiveType(edge);
            String endpointDetail;
            if (!srcOk && !tgtOk) {
              endpointDetail = "both source ('from') and target ('to') endpoints";
            } else if (!srcOk) {
              endpointDetail =
                  src.isEmpty()
                      ? "its source ('from') endpoint"
                      : "a missing source ('from') endpoint";
            } else {
              endpointDetail =
                  tgt.isEmpty() ? "its target ('to') endpoint" : "a missing target ('to') endpoint";
            }
            String effectiveType = type.isEmpty() ? "Connector" : type;
            String edgeName = edge.getName().trim();
            String connectorLabel =
                edgeName.isEmpty()
                    ? "Unnamed " + effectiveType
                    : effectiveType + " '" + edgeName + "'";
            out.add(
                DiagramViolationDto.forEdge(
                    "GEN-003",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    edge,
                    effectiveType,
                    connectorLabel + " is dangling and references " + endpointDetail + ".",
                    "Every semantic connector on a diagram must attach to valid source and"
                        + " target diagram views; dangling connectors break graph traversal and"
                        + " make the relationship invalid.",
                    "Reconnect the connector to valid source and target shapes on the diagram,"
                        + " or delete the orphaned connector view."));
          }
        }
      }
    };
  }
}
