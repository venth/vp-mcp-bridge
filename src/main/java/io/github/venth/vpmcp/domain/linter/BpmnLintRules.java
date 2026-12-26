package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.BpmnEdgeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

final class BpmnLintRules {

  static final String CATEGORY = "bpmn";
  private static final String DIAGRAM_TYPE = "BusinessProcessDiagram";

  private BpmnLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(
        bpmn001StartIncomingSequenceFlow(),
        bpmn002EndOutgoingSequenceFlow(),
        bpmn003ProcessStartAndEndPresence(),
        bpmn004CrossPoolSequenceFlow(),
        bpmn005SamePoolMessageFlow(),
        bpmn006DivergingGatewayConditions(),
        bpmn007DisconnectedFlowNode(),
        bpmn008BoundaryEventAttachment());
  }

  private static boolean applies(String diagramType) {
    return DIAGRAM_TYPE.equals(diagramType);
  }

  private static DiagramLintRule bpmn001StartIncomingSequenceFlow() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!isStartEvent(node)) {
            continue;
          }
          List<EdgeDto> incomingSeq =
              ctx.incomingEdges(node.getId()).stream()
                  .filter(BpmnLintRules::isSequenceFlow)
                  .collect(Collectors.toList());
          if (!incomingSeq.isEmpty()) {
            out.add(
                DiagramViolationDto.forNode(
                    "BPMN-001",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    node,
                    "StartEvent",
                    "StartEvent "
                        + DiagramLintContext.displayLabel(node)
                        + " has "
                        + incomingSeq.size()
                        + " incoming SequenceFlow(s).",
                    "In BPMN 2.0, a Start Event initiates a process or sub-process token and"
                        + " MUST NOT have any incoming Sequence Flows (only incoming Message"
                        + " Flows are permitted on message-triggered Start Events).",
                    "Remove the incoming SequenceFlow from the StartEvent, or change this event"
                        + " to an IntermediateEvent if it occurs mid-process."));
          }
        }
      }
    };
  }

  private static DiagramLintRule bpmn002EndOutgoingSequenceFlow() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!isEndEvent(node)) {
            continue;
          }
          List<EdgeDto> outgoingSeq =
              ctx.outgoingEdges(node.getId()).stream()
                  .filter(BpmnLintRules::isSequenceFlow)
                  .collect(Collectors.toList());
          if (!outgoingSeq.isEmpty()) {
            out.add(
                DiagramViolationDto.forNode(
                    "BPMN-002",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    node,
                    "EndEvent",
                    "EndEvent "
                        + DiagramLintContext.displayLabel(node)
                        + " has "
                        + outgoingSeq.size()
                        + " outgoing SequenceFlow(s).",
                    "In BPMN 2.0, an End Event consumes a process token and MUST NOT have any"
                        + " outgoing Sequence Flows (only outgoing Message Flows are permitted"
                        + " on message End Events).",
                    "Remove the outgoing SequenceFlow from the EndEvent, or replace the"
                        + " EndEvent with an IntermediateEvent or Task."));
          }
        }
      }
    };
  }

  private static DiagramLintRule bpmn003ProcessStartAndEndPresence() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-003";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        Map<String, List<NodeDto>> flowNodesByProcessScope = new LinkedHashMap<>();
        for (NodeDto node : ctx.nodes()) {
          if (!isFlowNode(node) || findEnclosingSubProcess(ctx, node).isPresent()) {
            continue;
          }
          String poolId = resolveEnclosingPoolId(ctx, node).orElse("");
          flowNodesByProcessScope.computeIfAbsent(poolId, k -> new ArrayList<>()).add(node);
        }

        for (Map.Entry<String, List<NodeDto>> entry : flowNodesByProcessScope.entrySet()) {
          List<NodeDto> scopeNodes = entry.getValue();
          if (scopeNodes.isEmpty()) {
            continue;
          }
          boolean hasStart = scopeNodes.stream().anyMatch(BpmnLintRules::isStartEvent);
          boolean hasEnd = scopeNodes.stream().anyMatch(BpmnLintRules::isEndEvent);
          if (hasStart && hasEnd) {
            continue;
          }

          String missing;
          if (!hasStart && !hasEnd) {
            missing = "both a StartEvent and an EndEvent";
          } else if (!hasStart) {
            missing = "a StartEvent";
          } else {
            missing = "an EndEvent";
          }

          String poolId = entry.getKey();
          Optional<NodeDto> poolNode = ctx.findNodeById(poolId);
          String rationale =
              "Explicit Start and End Events make process instantiation and completion states"
                  + " unambiguous in BPMN 2.0; omitting them hides where tokens originate or"
                  + " terminate.";
          String suggestion =
              "Add explicit StartEvent and EndEvent elements at the process level and connect"
                  + " the entry and exit activities with SequenceFlows.";

          if (poolNode.isPresent()) {
            NodeDto pool = poolNode.get();
            out.add(
                DiagramViolationDto.forNode(
                    "BPMN-003",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    pool,
                    "Pool",
                    "Process Pool "
                        + DiagramLintContext.displayLabel(pool)
                        + " contains flow nodes but is missing "
                        + missing
                        + ".",
                    rationale,
                    suggestion));
          } else {
            out.add(
                DiagramViolationDto.forDiagram(
                    "BPMN-003",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    "BPMN process diagram contains flow nodes but is missing " + missing + ".",
                    rationale,
                    suggestion));
          }
        }
      }
    };
  }

  private static DiagramLintRule bpmn004CrossPoolSequenceFlow() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-004";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (EdgeDto edge : ctx.edges()) {
          if (!isSequenceFlow(edge)) {
            continue;
          }
          Optional<NodeDto> src = ctx.findNodeById(edge.getSourceId());
          Optional<NodeDto> tgt = ctx.findNodeById(edge.getTargetId());
          if (src.isEmpty() || tgt.isEmpty()) {
            continue;
          }
          Optional<String> srcPool = resolveEnclosingPoolId(ctx, src.get());
          Optional<String> tgtPool = resolveEnclosingPoolId(ctx, tgt.get());
          if (!srcPool.equals(tgtPool)) {
            out.add(
                DiagramViolationDto.forEdge(
                    "BPMN-004",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    edge,
                    "SequenceFlow",
                    "SequenceFlow "
                        + DiagramLintContext.displayLabel(edge)
                        + " crosses Pool boundaries.",
                    "In BPMN 2.0, each Pool represents an independent process orchestration"
                        + " boundary; Sequence Flows may cross Lanes within the same Pool, but"
                        + " MUST NOT cross between different Pools.",
                    "Replace the cross-Pool SequenceFlow with a MessageFlow, or move both"
                        + " connected elements into Lanes within the same Pool."));
          }
        }
      }
    };
  }

  private static DiagramLintRule bpmn005SamePoolMessageFlow() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-005";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (EdgeDto edge : ctx.edges()) {
          if (!isMessageFlow(edge)) {
            continue;
          }
          Optional<NodeDto> src = ctx.findNodeById(edge.getSourceId());
          Optional<NodeDto> tgt = ctx.findNodeById(edge.getTargetId());
          if (src.isEmpty() || tgt.isEmpty()) {
            continue;
          }
          Optional<String> srcPool = resolveEnclosingPoolId(ctx, src.get());
          Optional<String> tgtPool = resolveEnclosingPoolId(ctx, tgt.get());
          if (srcPool.equals(tgtPool)) {
            String scope = srcPool.isPresent() ? "the same Pool." : "the same unpooled process.";
            out.add(
                DiagramViolationDto.forEdge(
                    "BPMN-005",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    edge,
                    "MessageFlow",
                    "MessageFlow "
                        + DiagramLintContext.displayLabel(edge)
                        + " connects elements inside "
                        + scope,
                    "In BPMN 2.0, Message Flows model inter-participant communication between"
                        + " separate Pools and MUST NOT connect flow nodes within the same Pool"
                        + " or implicit unpooled process.",
                    "Replace this intra-process MessageFlow with a SequenceFlow, or place the"
                        + " communicating participants in distinct Pools."));
          }
        }
      }
    };
  }

  private static DiagramLintRule bpmn006DivergingGatewayConditions() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-006";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!isExclusiveOrInclusiveGateway(node)) {
            continue;
          }
          List<EdgeDto> outgoingSeq =
              ctx.outgoingEdges(node.getId()).stream()
                  .filter(BpmnLintRules::isSequenceFlow)
                  .collect(Collectors.toList());
          if (outgoingSeq.size() <= 1) {
            continue;
          }

          int defaultCount = 0;
          int missingCondCount = 0;
          for (EdgeDto flow : outgoingSeq) {
            if (isDefaultSequenceFlow(flow)) {
              defaultCount++;
            } else if (!hasConditionExpression(flow)) {
              missingCondCount++;
            }
          }

          if (defaultCount > 1) {
            out.add(
                DiagramViolationDto.forNode(
                    "BPMN-006",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    node,
                    "Gateway",
                    "Diverging Gateway "
                        + DiagramLintContext.displayLabel(node)
                        + " has "
                        + defaultCount
                        + " default outgoing SequenceFlows (at most 1 is allowed).",
                    "In BPMN 2.0, an Exclusive or Inclusive Gateway may designate at most one"
                        + " outgoing Sequence Flow as the default fallback branch.",
                    "Keep only one outgoing SequenceFlow marked as default and configure"
                        + " explicit conditionExpression values on all other branches."));
          }
          if (missingCondCount > 0) {
            out.add(
                DiagramViolationDto.forNode(
                    "BPMN-006",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    node,
                    "Gateway",
                    "Diverging Gateway "
                        + DiagramLintContext.displayLabel(node)
                        + " has "
                        + missingCondCount
                        + " non-default outgoing SequenceFlow(s) without a"
                        + " conditionExpression.",
                    "Diverging Exclusive (XOR) and Inclusive (OR) Gateways route tokens by"
                        + " evaluating formal branch conditions; omitting conditionExpression"
                        + " on non-default branches leaves routing semantics ambiguous.",
                    "Specify a conditionExpression on each conditional outgoing SequenceFlow,"
                        + " and mark at most one fallback branch as the default flow."));
          }
        }
      }
    };
  }

  private static DiagramLintRule bpmn007DisconnectedFlowNode() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-007";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        List<NodeDto> candidateFlowNodes =
            ctx.nodes().stream()
                .filter(n -> isFlowNode(n) && !isBoundaryEvent(ctx, n))
                .collect(Collectors.toList());
        if (candidateFlowNodes.size() < 2) {
          return;
        }

        for (NodeDto node : candidateFlowNodes) {
          if (isCompensationOrEventSubProcess(node) || isInsideAdHocSubProcess(ctx, node)) {
            continue;
          }
          boolean hasIncidentSeq =
              ctx.incomingEdges(node.getId()).stream().anyMatch(BpmnLintRules::isSequenceFlow)
                  || ctx.outgoingEdges(node.getId()).stream()
                      .anyMatch(BpmnLintRules::isSequenceFlow);
          if (hasIncidentSeq) {
            continue;
          }
          if (isBpmnEvent(node)) {
            boolean hasIncidentMsg =
                ctx.incomingEdges(node.getId()).stream().anyMatch(BpmnLintRules::isMessageFlow)
                    || ctx.outgoingEdges(node.getId()).stream()
                        .anyMatch(BpmnLintRules::isMessageFlow);
            if (hasIncidentMsg) {
              continue;
            }
          }
          String type = DiagramLintContext.effectiveType(node);
          out.add(
              DiagramViolationDto.forNode(
                  "BPMN-007",
                  ValidationSeverity.WARNING,
                  CATEGORY,
                  node,
                  type,
                  "Disconnected BPMN flow node "
                      + DiagramLintContext.displayLabel(node)
                      + " has no incident SequenceFlows.",
                  "Flow nodes (Tasks, Sub-Processes, Gateways, and non-boundary Events) must"
                      + " connect to the process flow to participate in token execution.",
                  "Connect this flow node to upstream and/or downstream elements using"
                      + " SequenceFlows, or remove it if obsolete."));
        }
      }
    };
  }

  private static DiagramLintRule bpmn008BoundaryEventAttachment() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "BPMN-008";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!isBoundaryEvent(ctx, node)) {
            continue;
          }
          boolean missingAttachedTo =
              node.getBpmn()
                  .flatMap(BpmnNodeSummaryDto::getAttachedToId)
                  .map(String::trim)
                  .filter(s -> !s.isEmpty())
                  .isEmpty();
          boolean hasIncomingSeq =
              ctx.incomingEdges(node.getId()).stream().anyMatch(BpmnLintRules::isSequenceFlow);

          if (missingAttachedTo || hasIncomingSeq) {
            String detail;
            if (missingAttachedTo && hasIncomingSeq) {
              detail = "is missing attachedToId and has an incoming SequenceFlow";
            } else if (missingAttachedTo) {
              detail = "is missing attachedToId (not attached to a host Activity boundary)";
            } else {
              detail = "has an incoming SequenceFlow";
            }
            out.add(
                DiagramViolationDto.forNode(
                    "BPMN-008",
                    ValidationSeverity.ERROR,
                    CATEGORY,
                    node,
                    "BoundaryEvent",
                    "BoundaryEvent " + DiagramLintContext.displayLabel(node) + " " + detail + ".",
                    "In BPMN 2.0, a Boundary Intermediate Event is triggered exclusively by"
                        + " its attachment to an Activity boundary (attachedToId) while that"
                        + " Activity is active, and MUST NOT receive incoming Sequence Flows.",
                    "Attach the BoundaryEvent to a host Task, SubProcess, or CallActivity"
                        + " boundary and connect only outgoing exception/timeout SequenceFlows"
                        + " from it."));
          }
        }
      }
    };
  }

  static boolean isSequenceFlow(EdgeDto edge) {
    return edge.getBpmn().map(b -> "sequence_flow".equals(b.getElementKind())).orElse(false)
        || DiagramLintContext.hasType(edge, "BPSequenceFlow", "SequenceFlow");
  }

  static boolean isMessageFlow(EdgeDto edge) {
    return edge.getBpmn().map(b -> "message_flow".equals(b.getElementKind())).orElse(false)
        || DiagramLintContext.hasType(edge, "BPMessageFlow", "MessageFlow");
  }

  static boolean isPool(NodeDto node) {
    return node.getBpmn().map(b -> "pool".equals(b.getElementKind())).orElse(false)
        || DiagramLintContext.hasType(node, "BPPool", "Pool");
  }

  static boolean isSubProcess(NodeDto node) {
    return node.getBpmn().map(b -> "sub_process".equals(b.getElementKind())).orElse(false)
        || DiagramLintContext.hasType(node, "BPSubProcess", "SubProcess");
  }

  static boolean isTaskOrCallActivity(NodeDto node) {
    if (node.getBpmn()
        .map(b -> "task".equals(b.getElementKind()) || "call_activity".equals(b.getElementKind()))
        .orElse(false)) {
      return true;
    }
    return DiagramLintContext.hasType(node, "BPTask", "Task", "BPCallActivity", "CallActivity");
  }

  static boolean isStartEvent(NodeDto node) {
    return isEventWithPosition(node, "start", "BPStartEvent", "StartEvent");
  }

  static boolean isEndEvent(NodeDto node) {
    return isEventWithPosition(node, "end", "BPEndEvent", "EndEvent");
  }

  static boolean isIntermediateEvent(NodeDto node) {
    return isEventWithPosition(
        node,
        "intermediate",
        "BPIntermediateEvent",
        "IntermediateEvent",
        "BoundaryEvent",
        "BPBoundaryEvent");
  }

  private static boolean isEventWithPosition(NodeDto node, String position, String... types) {
    return node.getBpmn()
            .map(
                b ->
                    "event".equals(b.getElementKind())
                        && position.equals(b.getEventPosition().orElse("")))
            .orElse(false)
        || DiagramLintContext.hasType(node, types);
  }

  static boolean isBpmnEvent(NodeDto node) {
    return isStartEvent(node) || isIntermediateEvent(node) || isEndEvent(node);
  }

  static boolean isGateway(NodeDto node) {
    if (node.getBpmn().map(b -> "gateway".equals(b.getElementKind())).orElse(false)) {
      return true;
    }
    return DiagramLintContext.hasType(
        node,
        "BPGateway",
        "Gateway",
        "ExclusiveGateway",
        "InclusiveGateway",
        "ParallelGateway",
        "EventBasedGateway",
        "ComplexGateway");
  }

  static boolean isExclusiveOrInclusiveGateway(NodeDto node) {
    Optional<BpmnNodeSummaryDto> bpmn = node.getBpmn();
    if (bpmn.isPresent() && "gateway".equals(bpmn.get().getElementKind())) {
      String gwType = bpmn.get().getGatewayType().orElse("exclusive");
      return "exclusive".equals(gwType) || "inclusive".equals(gwType) || "none".equals(gwType);
    }
    return DiagramLintContext.hasType(
        node, "ExclusiveGateway", "InclusiveGateway", "BPGateway", "Gateway");
  }

  static boolean isFlowNode(NodeDto node) {
    return isTaskOrCallActivity(node) || isSubProcess(node) || isGateway(node) || isBpmnEvent(node);
  }

  static boolean isBoundaryEvent(DiagramLintContext ctx, NodeDto node) {
    if (DiagramLintContext.hasType(node, "BoundaryEvent", "BPBoundaryEvent")) {
      return true;
    }
    Optional<BpmnNodeSummaryDto> bpmn = node.getBpmn();
    if (bpmn.isPresent() && "event".equals(bpmn.get().getElementKind())) {
      if (bpmn.get().getAttachedToId().isPresent()) {
        return true;
      }
      if ("intermediate".equals(bpmn.get().getEventPosition().orElse(""))) {
        String trigger = bpmn.get().getEventTrigger().orElse("");
        boolean catching = !bpmn.get().getThrowing().orElse(false);
        if (catching && ("error".equals(trigger) || "cancel".equals(trigger))) {
          return true;
        }
      }
    }
    if (isIntermediateEvent(node)) {
      Optional<NodeDto> parent = ctx.resolveParentNode(node);
      if (parent.isPresent() && isTaskOrCallActivity(parent.get())) {
        return true;
      }
    }
    return false;
  }

  private static boolean isCompensationOrEventSubProcess(NodeDto node) {
    Optional<BpmnNodeSummaryDto> bpmn = node.getBpmn();
    if (bpmn.isEmpty()) {
      return false;
    }
    return bpmn.get().getIsForCompensation().orElse(false)
        || bpmn.get().getTriggeredByEvent().orElse(false);
  }

  private static boolean isDefaultSequenceFlow(EdgeDto edge) {
    Optional<BpmnEdgeSummaryDto> bpmn = edge.getBpmn();
    if (bpmn.isEmpty()) {
      return false;
    }
    return bpmn.get().getIsDefault().orElse(false)
        || "default".equalsIgnoreCase(bpmn.get().getConditionType().orElse(""));
  }

  private static boolean hasConditionExpression(EdgeDto edge) {
    return edge.getBpmn()
        .flatMap(BpmnEdgeSummaryDto::getConditionExpression)
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .isPresent();
  }

  private static boolean isInsideAdHocSubProcess(DiagramLintContext ctx, NodeDto start) {
    return findEnclosingSubProcess(ctx, start)
        .flatMap(NodeDto::getBpmn)
        .flatMap(BpmnNodeSummaryDto::getAdHoc)
        .orElse(false);
  }

  private static Optional<NodeDto> findEnclosingSubProcess(DiagramLintContext ctx, NodeDto start) {
    Set<String> visited = new HashSet<>();
    visited.add(start.getId());
    Optional<NodeDto> current = resolveNextContainer(ctx, start);
    while (current.isPresent() && visited.add(current.get().getId())) {
      NodeDto ancestor = current.get();
      if (isSubProcess(ancestor)) {
        return Optional.of(ancestor);
      }
      if (isPool(ancestor)) {
        return Optional.empty();
      }
      current = resolveNextContainer(ctx, ancestor);
    }
    return Optional.empty();
  }

  static Optional<String> resolveEnclosingPoolId(DiagramLintContext ctx, NodeDto start) {
    if (isPool(start)) {
      return Optional.of(start.getId());
    }
    Set<String> visited = new HashSet<>();
    visited.add(start.getId());
    Optional<NodeDto> current = resolveNextContainer(ctx, start);
    while (current.isPresent() && visited.add(current.get().getId())) {
      NodeDto ancestor = current.get();
      if (isPool(ancestor)) {
        return Optional.of(ancestor.getId());
      }
      current = resolveNextContainer(ctx, ancestor);
    }
    return Optional.empty();
  }

  private static Optional<NodeDto> resolveNextContainer(DiagramLintContext ctx, NodeDto node) {
    Optional<NodeDto> parent = ctx.resolveParentNode(node);
    if (parent.isPresent()) {
      return parent;
    }
    return node.getBpmn()
        .flatMap(BpmnNodeSummaryDto::getAttachedToId)
        .flatMap(ctx::findNodeByShapeOrModelId);
  }
}
