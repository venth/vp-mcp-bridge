package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

final class DiagramLintContext {

  private static final Set<String> AUXILIARY_AND_CONTROL_NODE_TYPES =
      Set.of(
          "note",
          "htmlnote",
          "anchor",
          "noteanchor",
          "frame",
          "combinedfragment",
          "interactionoperand",
          "activation",
          "region",
          "constraint",
          "containment",
          "text",
          "freehand",
          "diagramoverview",
          "bptextannotation",
          "bpgroup",
          // BPMN events & gateways
          "bpstartevent",
          "bpintermediateevent",
          "bpendevent",
          "bpboundaryevent",
          "bpgateway",
          "startevent",
          "intermediateevent",
          "endevent",
          "boundaryevent",
          "gateway",
          "exclusivegateway",
          "inclusivegateway",
          "parallelgateway",
          "eventbasedgateway",
          "complexgateway",
          // Activity control nodes
          "initialnode",
          "activityfinalnode",
          "flowfinalnode",
          "decisionnode",
          "mergenode",
          "forknode",
          "joinnode",
          // State Machine pseudo-states & final states
          "initialpseudostate",
          "finalstate",
          "finalstate2",
          "choice",
          "choicepseudostate",
          "junction",
          "junctionpseudostate",
          "fork",
          "forkpseudostate",
          "join",
          "joinpseudostate",
          "shallowhistory",
          "shallowhistorypseudostate",
          "deephistory",
          "deephistorypseudostate",
          "terminate",
          "terminatepseudostate",
          "entrypoint",
          "exitpoint");

  private static final Set<String> ACTIVITY_CONTROL_KINDS =
      Set.of("initial", "activity_final", "flow_final", "decision", "merge", "fork", "join");

  private static final Set<String> NOTE_ANCHOR_TYPES = Set.of("anchor", "noteanchor", "notelink");

  private final DiagramGraph diagram;
  private final Map<String, NodeDto> nodeById;
  private final Map<String, NodeDto> firstNodeByModelId;
  private final Set<String> presentElementIds;
  private final Map<String, List<EdgeDto>> outgoingByNodeId;
  private final Map<String, List<EdgeDto>> incomingByNodeId;

  DiagramLintContext(DiagramGraph diagram) {
    this.diagram = Objects.requireNonNull(diagram, "diagram must not be null");

    Map<String, NodeDto> byId = new LinkedHashMap<>(diagram.getNodes().size());
    Map<String, NodeDto> byModelId = new LinkedHashMap<>(diagram.getNodes().size());
    Set<String> ids = new HashSet<>(diagram.getNodes().size() + diagram.getEdges().size());

    for (NodeDto node : diagram.getNodes()) {
      if (!node.getId().isEmpty()) {
        byId.putIfAbsent(node.getId(), node);
        ids.add(node.getId());
      }
      if (!node.getModelElementId().isEmpty()) {
        byModelId.putIfAbsent(node.getModelElementId(), node);
      }
    }

    Map<String, List<EdgeDto>> outgoing = new HashMap<>();
    Map<String, List<EdgeDto>> incoming = new HashMap<>();
    for (EdgeDto edge : diagram.getEdges()) {
      if (!edge.getId().isEmpty()) {
        ids.add(edge.getId());
      }
      if (!edge.getSourceId().isEmpty()) {
        outgoing.computeIfAbsent(edge.getSourceId(), k -> new ArrayList<>()).add(edge);
      }
      if (!edge.getTargetId().isEmpty()) {
        incoming.computeIfAbsent(edge.getTargetId(), k -> new ArrayList<>()).add(edge);
      }
    }

    this.nodeById = Collections.unmodifiableMap(byId);
    this.firstNodeByModelId = Collections.unmodifiableMap(byModelId);
    this.presentElementIds = Collections.unmodifiableSet(ids);
    this.outgoingByNodeId = Collections.unmodifiableMap(outgoing);
    this.incomingByNodeId = Collections.unmodifiableMap(incoming);
  }

  DiagramGraph diagram() {
    return diagram;
  }

  String diagramType() {
    return diagram.getType();
  }

  List<NodeDto> nodes() {
    return diagram.getNodes();
  }

  List<EdgeDto> edges() {
    return diagram.getEdges();
  }

  Optional<NodeDto> findNodeById(String shapeId) {
    if (shapeId == null || shapeId.isEmpty()) {
      return Optional.empty();
    }
    return Optional.ofNullable(nodeById.get(shapeId));
  }

  Optional<NodeDto> findNodeByShapeOrModelId(String id) {
    if (id == null || id.isEmpty()) {
      return Optional.empty();
    }
    NodeDto byShape = nodeById.get(id);
    if (byShape != null) {
      return Optional.of(byShape);
    }
    return Optional.ofNullable(firstNodeByModelId.get(id));
  }

  Optional<NodeDto> resolveParentNode(NodeDto node) {
    if (node == null || node.getParentId().isEmpty()) {
      return Optional.empty();
    }
    return findNodeByShapeOrModelId(node.getParentId());
  }

  boolean isDiagramElementPresent(String elementId) {
    return elementId != null && !elementId.isEmpty() && presentElementIds.contains(elementId);
  }

  List<EdgeDto> outgoingEdges(String nodeId) {
    List<EdgeDto> list = outgoingByNodeId.get(nodeId);
    return list != null ? Collections.unmodifiableList(list) : List.of();
  }

  List<EdgeDto> incomingEdges(String nodeId) {
    List<EdgeDto> list = incomingByNodeId.get(nodeId);
    return list != null ? Collections.unmodifiableList(list) : List.of();
  }

  static String effectiveType(NodeDto node) {
    String modelType = node.getModelType().trim();
    if (!modelType.isEmpty()) {
      return modelType;
    }
    return node.getShapeType().trim();
  }

  static String effectiveType(EdgeDto edge) {
    String modelType = edge.getModelType().trim();
    if (!modelType.isEmpty()) {
      return modelType;
    }
    return edge.getShapeType().trim();
  }

  static String lowerType(NodeDto node) {
    return effectiveType(node).toLowerCase(Locale.ROOT);
  }

  static String lowerType(EdgeDto edge) {
    return effectiveType(edge).toLowerCase(Locale.ROOT);
  }

  static boolean hasType(NodeDto node, String... candidates) {
    String mt = node.getModelType().trim();
    String st = node.getShapeType().trim();
    for (String c : candidates) {
      if (c.equalsIgnoreCase(mt) || c.equalsIgnoreCase(st)) {
        return true;
      }
    }
    return false;
  }

  static boolean hasType(EdgeDto edge, String... candidates) {
    String mt = edge.getModelType().trim();
    String st = edge.getShapeType().trim();
    for (String c : candidates) {
      if (c.equalsIgnoreCase(mt) || c.equalsIgnoreCase(st)) {
        return true;
      }
    }
    return false;
  }

  static boolean isNoteAnchorEdge(EdgeDto edge) {
    String mt = edge.getModelType().trim().toLowerCase(Locale.ROOT);
    String st = edge.getShapeType().trim().toLowerCase(Locale.ROOT);
    return NOTE_ANCHOR_TYPES.contains(mt) || NOTE_ANCHOR_TYPES.contains(st);
  }

  static boolean isControlOrAuxiliaryNode(NodeDto node) {
    String mt = node.getModelType().trim().toLowerCase(Locale.ROOT);
    String st = node.getShapeType().trim().toLowerCase(Locale.ROOT);
    if (mt.isEmpty() && st.isEmpty()) {
      return true;
    }
    if (mt.isEmpty() && node.getModelElementId().trim().isEmpty()) {
      return true;
    }
    if (AUXILIARY_AND_CONTROL_NODE_TYPES.contains(mt)
        || AUXILIARY_AND_CONTROL_NODE_TYPES.contains(st)) {
      return true;
    }
    Optional<BpmnNodeSummaryDto> bpmn = node.getBpmn();
    if (bpmn.isPresent()) {
      String kind = bpmn.get().getElementKind();
      if ("event".equals(kind) || "gateway".equals(kind)) {
        return true;
      }
    }
    Optional<ActivityNodeSummaryDto> activity = node.getActivity();
    if (activity.isPresent()) {
      String kind = activity.get().getNodeKind().orElse("");
      if (ACTIVITY_CONTROL_KINDS.contains(kind)) {
        return true;
      }
    }
    Optional<StateMachineNodeSummaryDto> sm = node.getStateMachine();
    if (sm.isPresent() && sm.get().getPseudoStateKind().isPresent()) {
      return true;
    }
    return false;
  }

  static String displayLabel(NodeDto node) {
    String trimmed = node.getName().trim();
    if (!trimmed.isEmpty()) {
      return "'" + trimmed + "'";
    }
    return "(unnamed)";
  }

  static String displayLabel(EdgeDto edge) {
    String trimmed = edge.getName().trim();
    if (!trimmed.isEmpty()) {
      return "'" + trimmed + "'";
    }
    return "(unnamed)";
  }
}
