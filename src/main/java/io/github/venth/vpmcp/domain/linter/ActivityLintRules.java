package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.ActivityEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.List;
import java.util.stream.Collectors;

final class ActivityLintRules {

  static final String CATEGORY = "activity";
  private static final String DIAGRAM_TYPE = "ActivityDiagram";

  private ActivityLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(
        act001InitialAndFinalFlows(),
        act002DecisionGuards(),
        act003ForkAndJoinArity(),
        act004IsolatedActionOrObjectNode());
  }

  private static boolean applies(String diagramType) {
    return DIAGRAM_TYPE.equals(diagramType);
  }

  private static DiagramLintRule act001InitialAndFinalFlows() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-ACT-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (isInitialNode(node)) {
            long incoming =
                ctx.incomingEdges(node.getId()).stream()
                    .filter(ActivityLintRules::isActivityFlow)
                    .count();
            if (incoming > 0) {
              out.add(
                  DiagramViolationDto.forNode(
                      "UML-ACT-001",
                      ValidationSeverity.ERROR,
                      CATEGORY,
                      node,
                      "InitialNode",
                      "InitialNode "
                          + DiagramLintContext.displayLabel(node)
                          + " has "
                          + incoming
                          + " incoming flow(s).",
                      "In UML Activity Diagrams, an InitialNode marks where activity invocation"
                          + " begins and cannot have incoming ControlFlow or ObjectFlow edges.",
                      "Remove incoming flows to the InitialNode; use a MergeNode if loop-back"
                          + " behavior is intended."));
            }
          } else if (isFinalNode(node)) {
            long outgoing =
                ctx.outgoingEdges(node.getId()).stream()
                    .filter(ActivityLintRules::isActivityFlow)
                    .count();
            if (outgoing > 0) {
              String type = DiagramLintContext.effectiveType(node);
              out.add(
                  DiagramViolationDto.forNode(
                      "UML-ACT-001",
                      ValidationSeverity.ERROR,
                      CATEGORY,
                      node,
                      type,
                      type
                          + " "
                          + DiagramLintContext.displayLabel(node)
                          + " has "
                          + outgoing
                          + " outgoing flow(s).",
                      "In UML Activity Diagrams, ActivityFinalNode and FlowFinalNode destroy"
                          + " arriving tokens and MUST NOT have outgoing flows.",
                      "Remove outgoing flows from the final node, or replace it with an"
                          + " intermediate Action or MergeNode."));
            }
          }
        }
      }
    };
  }

  private static DiagramLintRule act002DecisionGuards() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-ACT-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!isDecisionNode(node)) {
            continue;
          }
          List<EdgeDto> outgoing =
              ctx.outgoingEdges(node.getId()).stream()
                  .filter(ActivityLintRules::isActivityFlow)
                  .collect(Collectors.toList());
          if (outgoing.size() <= 1) {
            continue;
          }
          long unguarded = outgoing.stream().filter(e -> !hasGuard(e)).count();
          if (unguarded > 0) {
            out.add(
                DiagramViolationDto.forNode(
                    "UML-ACT-002",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    "DecisionNode",
                    "Diverging DecisionNode "
                        + DiagramLintContext.displayLabel(node)
                        + " has "
                        + unguarded
                        + " outgoing flow(s) without a guard condition.",
                    "In UML Activity Diagrams, every outgoing branch from a DecisionNode must"
                        + " carry a mutually exclusive guard expression (with 'else' for any"
                        + " fallback branch) so token routing is deterministic.",
                    "Set a non-empty guard expression on each outgoing flow from this"
                        + " DecisionNode (use 'else' for the default branch), or use a"
                        + " ForkNode if concurrent parallel execution was intended."));
          }
        }
      }
    };
  }

  private static DiagramLintRule act003ForkAndJoinArity() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-ACT-003";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (isForkNode(node)) {
            long outgoing =
                ctx.outgoingEdges(node.getId()).stream()
                    .filter(ActivityLintRules::isActivityFlow)
                    .count();
            if (outgoing < 2) {
              out.add(
                  DiagramViolationDto.forNode(
                      "UML-ACT-003",
                      ValidationSeverity.WARNING,
                      CATEGORY,
                      node,
                      "ForkNode",
                      "ForkNode "
                          + DiagramLintContext.displayLabel(node)
                          + " has "
                          + outgoing
                          + " outgoing flow(s) (expected at least 2).",
                      "A UML ForkNode splits a single incoming token into two or more"
                          + " concurrent outgoing flows; a ForkNode with fewer than 2 outgoing"
                          + " flows introduces no concurrency.",
                      "Connect at least 2 concurrent outgoing flows from the ForkNode, or"
                          + " remove the redundant ForkNode."));
            }
          } else if (isJoinNode(node)) {
            long incoming =
                ctx.incomingEdges(node.getId()).stream()
                    .filter(ActivityLintRules::isActivityFlow)
                    .count();
            if (incoming < 2) {
              out.add(
                  DiagramViolationDto.forNode(
                      "UML-ACT-003",
                      ValidationSeverity.WARNING,
                      CATEGORY,
                      node,
                      "JoinNode",
                      "JoinNode "
                          + DiagramLintContext.displayLabel(node)
                          + " has "
                          + incoming
                          + " incoming flow(s) (expected at least 2).",
                      "A UML JoinNode synchronizes two or more concurrent incoming flows into a"
                          + " single outgoing token; a JoinNode with fewer than 2 incoming"
                          + " flows performs no synchronization.",
                      "Connect at least 2 concurrent incoming flows to the JoinNode, or"
                          + " replace it with a MergeNode / direct flow."));
            }
          }
        }
      }
    };
  }

  private static DiagramLintRule act004IsolatedActionOrObjectNode() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-ACT-004";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        long totalActivityNodes =
            ctx.nodes().stream().filter(ActivityLintRules::isActivityGraphNode).count();
        if (totalActivityNodes < 2) {
          return;
        }
        for (NodeDto node : ctx.nodes()) {
          if (!isActionOrObjectNode(node)) {
            continue;
          }
          boolean connected =
              ctx.incomingEdges(node.getId()).stream().anyMatch(ActivityLintRules::isActivityFlow)
                  || ctx.outgoingEdges(node.getId()).stream()
                      .anyMatch(ActivityLintRules::isActivityFlow);
          if (!connected) {
            String type = DiagramLintContext.effectiveType(node);
            out.add(
                DiagramViolationDto.forNode(
                    "UML-ACT-004",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    type,
                    "Isolated "
                        + type
                        + " "
                        + DiagramLintContext.displayLabel(node)
                        + " has zero incident ControlFlow or ObjectFlow edges.",
                    "Actions and ObjectNodes in an Activity Diagram must be connected by"
                        + " ControlFlows or ObjectFlows to receive or produce tokens.",
                    "Connect this "
                        + type
                        + " to the activity flow using ControlFlow or ObjectFlow edges, or"
                        + " remove it from the diagram."));
          }
        }
      }
    };
  }

  private static String nodeKind(NodeDto node) {
    return node.getActivity().flatMap(ActivityNodeSummaryDto::getNodeKind).orElse("");
  }

  private static boolean isInitialNode(NodeDto node) {
    return "initial".equals(nodeKind(node)) || DiagramLintContext.hasType(node, "InitialNode");
  }

  private static boolean isFinalNode(NodeDto node) {
    String kind = nodeKind(node);
    return "activity_final".equals(kind)
        || "flow_final".equals(kind)
        || DiagramLintContext.hasType(node, "ActivityFinalNode", "FlowFinalNode");
  }

  private static boolean isDecisionNode(NodeDto node) {
    return "decision".equals(nodeKind(node)) || DiagramLintContext.hasType(node, "DecisionNode");
  }

  private static boolean isForkNode(NodeDto node) {
    return "fork".equals(nodeKind(node)) || DiagramLintContext.hasType(node, "ForkNode");
  }

  private static boolean isJoinNode(NodeDto node) {
    return "join".equals(nodeKind(node)) || DiagramLintContext.hasType(node, "JoinNode");
  }

  private static boolean isActionOrObjectNode(NodeDto node) {
    String kind = nodeKind(node);
    if ("action".equals(kind) || "object".equals(kind)) {
      return true;
    }
    return DiagramLintContext.hasType(
        node,
        "ActivityAction",
        "Action",
        "AcceptEventAction",
        "SendSignalAction",
        "CallBehaviorAction",
        "CallOperationAction",
        "ObjectNode",
        "CentralBufferNode",
        "DataStoreNode",
        "ActivityParameterNode");
  }

  private static boolean isActivityGraphNode(NodeDto node) {
    return isInitialNode(node)
        || isFinalNode(node)
        || isDecisionNode(node)
        || "merge".equals(nodeKind(node))
        || DiagramLintContext.hasType(node, "MergeNode")
        || isForkNode(node)
        || isJoinNode(node)
        || isActionOrObjectNode(node);
  }

  private static boolean isActivityFlow(EdgeDto edge) {
    if (edge.getActivity().isPresent()) {
      return true;
    }
    return DiagramLintContext.hasType(edge, "ControlFlow", "ActivityObjectFlow", "ObjectFlow");
  }

  private static boolean hasGuard(EdgeDto edge) {
    return edge.getActivity()
        .flatMap(ActivityEdgeSummaryDto::getGuard)
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .isPresent();
  }
}
