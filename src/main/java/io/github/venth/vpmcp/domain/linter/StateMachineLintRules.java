package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.StateMachineEdgeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

final class StateMachineLintRules {

  static final String CATEGORY = "state_machine";
  private static final String ROOT_KEY = "<root>";

  private StateMachineLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(
        sm001InitialAndFinalTransitions(), sm002ChoiceGuards(), sm003UnreachableStates());
  }

  private static boolean applies(String diagramType) {
    return "StateDiagram".equals(diagramType) || "StateMachineDiagram".equals(diagramType);
  }

  private static DiagramLintRule sm001InitialAndFinalTransitions() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-SM-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (isInitialPseudoState(node)) {
            long incoming =
                ctx.incomingEdges(node.getId()).stream()
                    .filter(StateMachineLintRules::isTransition)
                    .count();
            long outgoing =
                ctx.outgoingEdges(node.getId()).stream()
                    .filter(StateMachineLintRules::isTransition)
                    .count();
            if (incoming > 0 || outgoing != 1) {
              String detail;
              if (incoming > 0 && outgoing != 1) {
                detail =
                    "has "
                        + incoming
                        + " incoming and "
                        + outgoing
                        + " outgoing Transition(s) (expected 0 incoming and 1 outgoing)";
              } else if (incoming > 0) {
                detail = "has " + incoming + " incoming Transition(s) (expected 0)";
              } else {
                detail = "has " + outgoing + " outgoing Transition(s) (expected exactly 1)";
              }
              out.add(
                  DiagramViolationDto.forNode(
                      "UML-SM-001",
                      ValidationSeverity.ERROR,
                      CATEGORY,
                      node,
                      "InitialPseudoState",
                      "InitialPseudoState "
                          + DiagramLintContext.displayLabel(node)
                          + " "
                          + detail
                          + ".",
                      "In UML State Machines, an InitialPseudostate represents default region"
                          + " entry: it MUST NOT have incoming transitions and MUST have"
                          + " exactly one outgoing transition to the initial target vertex.",
                      "Ensure the InitialPseudoState has zero incoming Transitions and"
                          + " exactly one outgoing Transition (route conditional startup logic"
                          + " through a Choice pseudostate if needed)."));
            }
          } else if (isFinalOrTerminate(node)) {
            long outgoing =
                ctx.outgoingEdges(node.getId()).stream()
                    .filter(StateMachineLintRules::isTransition)
                    .count();
            if (outgoing > 0) {
              String type = DiagramLintContext.effectiveType(node);
              out.add(
                  DiagramViolationDto.forNode(
                      "UML-SM-001",
                      ValidationSeverity.ERROR,
                      CATEGORY,
                      node,
                      type,
                      type
                          + " "
                          + DiagramLintContext.displayLabel(node)
                          + " has "
                          + outgoing
                          + " outgoing Transition(s).",
                      "In UML State Machines, reaching a FinalState completes its enclosing"
                          + " region and reaching a Terminate pseudostate terminates the state"
                          + " machine execution; neither may have outgoing Transitions.",
                      "Remove outgoing Transitions from this "
                          + type
                          + ", or model it as a regular State if further transitions are"
                          + " possible."));
            }
          }
        }
      }
    };
  }

  private static DiagramLintRule sm002ChoiceGuards() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-SM-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!isChoicePseudoState(node)) {
            continue;
          }
          List<EdgeDto> outgoing =
              ctx.outgoingEdges(node.getId()).stream()
                  .filter(StateMachineLintRules::isTransition)
                  .collect(Collectors.toList());
          if (outgoing.size() <= 1) {
            continue;
          }
          long unguarded = outgoing.stream().filter(e -> !hasGuard(e)).count();
          if (unguarded > 0) {
            out.add(
                DiagramViolationDto.forNode(
                    "UML-SM-002",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    "Choice",
                    "Diverging Choice pseudostate "
                        + DiagramLintContext.displayLabel(node)
                        + " has "
                        + unguarded
                        + " unguarded outgoing Transition(s).",
                    "In UML State Machines, a Choice pseudostate evaluates branch guards"
                        + " dynamically when reached; unguarded branches leave transition"
                        + " selection ill-defined if multiple paths exist.",
                    "Define guard expressions on every outgoing Transition from the Choice"
                        + " pseudostate (including an 'else' fallback branch)."));
          }
        }
      }
    };
  }

  private static DiagramLintRule sm003UnreachableStates() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-SM-003";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        Map<String, Optional<String>> enclosingStateByNodeId = new HashMap<>();
        Map<String, String> immediateScopeByNodeId = new HashMap<>();
        Map<String, List<NodeDto>> initialsByEnclosingState = new HashMap<>();
        Set<String> scopesWithInitial = new HashSet<>();

        for (NodeDto node : ctx.nodes()) {
          Optional<String> encState = resolveEnclosingStateId(ctx, node);
          String immScope = resolveImmediateScopeKey(ctx, node);
          enclosingStateByNodeId.put(node.getId(), encState);
          immediateScopeByNodeId.put(node.getId(), immScope);
          if (isInitialPseudoState(node)) {
            String key = encState.orElse(ROOT_KEY);
            initialsByEnclosingState.computeIfAbsent(key, k -> new ArrayList<>()).add(node);
            scopesWithInitial.add(immScope);
          }
        }

        if (initialsByEnclosingState.isEmpty()) {
          return;
        }

        boolean hasTopLevelInitial = initialsByEnclosingState.containsKey(ROOT_KEY);
        Set<String> reachable = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();

        if (hasTopLevelInitial) {
          for (NodeDto topInit : initialsByEnclosingState.get(ROOT_KEY)) {
            markReachable(
                ctx,
                topInit.getId(),
                enclosingStateByNodeId,
                initialsByEnclosingState,
                reachable,
                queue);
          }
        } else {
          for (Map.Entry<String, List<NodeDto>> entry : initialsByEnclosingState.entrySet()) {
            for (NodeDto subInit : entry.getValue()) {
              markReachable(
                  ctx,
                  subInit.getId(),
                  enclosingStateByNodeId,
                  initialsByEnclosingState,
                  reachable,
                  queue);
            }
          }
        }

        while (!queue.isEmpty()) {
          String currentId = queue.removeFirst();
          for (EdgeDto edge : ctx.outgoingEdges(currentId)) {
            if (!isTransition(edge)) {
              continue;
            }
            if (ctx.findNodeById(edge.getTargetId()).isPresent()) {
              markReachable(
                  ctx,
                  edge.getTargetId(),
                  enclosingStateByNodeId,
                  initialsByEnclosingState,
                  reachable,
                  queue);
            }
          }
        }

        for (NodeDto node : ctx.nodes()) {
          if (!isStateNode(node)) {
            continue;
          }
          if (reachable.contains(node.getId())) {
            continue;
          }

          Optional<String> parentStateId =
              enclosingStateByNodeId.getOrDefault(node.getId(), Optional.empty());
          String immScope = immediateScopeByNodeId.getOrDefault(node.getId(), ROOT_KEY);

          boolean shouldFlag = false;
          if (parentStateId.isEmpty()) {
            shouldFlag = hasTopLevelInitial;
          } else {
            String pid = parentStateId.get();
            boolean parentHasInitial =
                scopesWithInitial.contains(immScope) || initialsByEnclosingState.containsKey(pid);
            if (hasTopLevelInitial) {
              // Avoid cascading warnings inside an already-unreachable composite state
              if (reachable.contains(pid)) {
                shouldFlag = true;
              }
            } else if (parentHasInitial) {
              shouldFlag = true;
            }
          }

          if (shouldFlag) {
            String type = DiagramLintContext.effectiveType(node);
            out.add(
                DiagramViolationDto.forNode(
                    "UML-SM-003",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    type,
                    "State "
                        + DiagramLintContext.displayLabel(node)
                        + " is unreachable from any InitialPseudoState.",
                    "Every State within a region that defines an InitialPseudoState should be"
                        + " reachable via directed Transitions (or composite-state entry), or"
                        + " else it represents dead behavioral specification.",
                    "Add an incoming Transition path from the InitialPseudoState or another"
                        + " reachable State, or remove the unreachable State."));
          }
        }
      }
    };
  }

  private static void markReachable(
      DiagramLintContext ctx,
      String nodeId,
      Map<String, Optional<String>> enclosingStateByNodeId,
      Map<String, List<NodeDto>> initialsByEnclosingState,
      Set<String> reachable,
      Deque<String> queue) {
    if (!reachable.add(nodeId)) {
      return;
    }
    queue.addLast(nodeId);
    Optional<NodeDto> nodeOpt = ctx.findNodeById(nodeId);
    if (nodeOpt.isEmpty()) {
      return;
    }
    NodeDto node = nodeOpt.get();
    if (isStateNode(node)) {
      List<NodeDto> subInitials = initialsByEnclosingState.get(node.getId());
      if (subInitials != null) {
        for (NodeDto subInit : subInitials) {
          markReachable(
              ctx,
              subInit.getId(),
              enclosingStateByNodeId,
              initialsByEnclosingState,
              reachable,
              queue);
        }
      }
    }
    Optional<String> parentStateId = enclosingStateByNodeId.getOrDefault(nodeId, Optional.empty());
    if (parentStateId.isPresent()) {
      markReachable(
          ctx,
          parentStateId.get(),
          enclosingStateByNodeId,
          initialsByEnclosingState,
          reachable,
          queue);
    }
  }

  private static Optional<String> resolveEnclosingStateId(DiagramLintContext ctx, NodeDto start) {
    Set<String> visited = new HashSet<>();
    visited.add(start.getId());
    Optional<NodeDto> current = ctx.resolveParentNode(start);
    while (current.isPresent() && visited.add(current.get().getId())) {
      NodeDto ancestor = current.get();
      if (isStateNode(ancestor)) {
        return Optional.of(ancestor.getId());
      }
      current = ctx.resolveParentNode(ancestor);
    }
    return Optional.empty();
  }

  private static String resolveImmediateScopeKey(DiagramLintContext ctx, NodeDto start) {
    Set<String> visited = new HashSet<>();
    visited.add(start.getId());
    Optional<NodeDto> current = ctx.resolveParentNode(start);
    while (current.isPresent() && visited.add(current.get().getId())) {
      NodeDto ancestor = current.get();
      if (DiagramLintContext.hasType(ancestor, "Region") || isStateNode(ancestor)) {
        return "scope:" + ancestor.getId();
      }
      current = ctx.resolveParentNode(ancestor);
    }
    return ROOT_KEY;
  }

  private static String pseudoKind(NodeDto node) {
    return node.getStateMachine()
        .flatMap(StateMachineNodeSummaryDto::getPseudoStateKind)
        .orElse("");
  }

  private static boolean isInitialPseudoState(NodeDto node) {
    return "initial".equals(pseudoKind(node))
        || DiagramLintContext.hasType(node, "InitialPseudoState");
  }

  private static boolean isFinalOrTerminate(NodeDto node) {
    String kind = pseudoKind(node);
    return "final".equals(kind)
        || "terminate".equals(kind)
        || DiagramLintContext.hasType(
            node, "FinalState2", "FinalState", "Terminate", "TerminatePseudoState");
  }

  private static boolean isChoicePseudoState(NodeDto node) {
    return "choice".equals(pseudoKind(node))
        || DiagramLintContext.hasType(node, "Choice", "ChoicePseudoState");
  }

  private static boolean isStateNode(NodeDto node) {
    if (!pseudoKind(node).isEmpty() || DiagramLintContext.isControlOrAuxiliaryNode(node)) {
      return false;
    }
    if (node.getStateMachine().isPresent()) {
      return true;
    }
    return DiagramLintContext.hasType(
        node, "State2", "State", "SubmachineState2", "SubmachineState");
  }

  private static boolean isTransition(EdgeDto edge) {
    if (edge.getStateMachine().isPresent()) {
      return true;
    }
    return DiagramLintContext.hasType(edge, "Transition2", "Transition");
  }

  private static boolean hasGuard(EdgeDto edge) {
    return edge.getStateMachine()
        .flatMap(StateMachineEdgeSummaryDto::getGuard)
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .isPresent();
  }
}
