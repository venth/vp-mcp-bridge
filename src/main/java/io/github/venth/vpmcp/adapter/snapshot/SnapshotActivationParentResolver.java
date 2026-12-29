package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivation;
import com.vp.plugin.model.IConcurrent;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

final class SnapshotActivationParentResolver {

  private static final SnapshotActivationParentResolver NO_OP =
      new SnapshotActivationParentResolver(false, Set.of(), Map.of(), Map.of());

  private final boolean active;
  private final Set<String> seenNodeIds;
  private final Map<String, String> byModelId;
  private final Map<String, String> byShapeId;

  private SnapshotActivationParentResolver(
      boolean active,
      Set<String> seenNodeIds,
      Map<String, String> byModelId,
      Map<String, String> byShapeId) {
    this.active = active;
    this.seenNodeIds = seenNodeIds;
    this.byModelId = byModelId;
    this.byShapeId = byShapeId;
  }

  static SnapshotActivationParentResolver forDiagram(
      IDiagramUIModel diagram,
      List<IShapeUIModel> orderedShapes,
      Set<String> seenNodeIds,
      Map<String, String> modelToShapeId,
      UnaryOperator<String> sanitizer) {
    if (diagram == null
        || !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(diagram.getType())) {
      return NO_OP;
    }

    Map<String, String> byModel = new HashMap<>();
    Map<String, String> byShape = new HashMap<>();

    for (IShapeUIModel shape : orderedShapes) {
      if (shape.getModelElement() instanceof IActivation) {
        registerActivations(
            ((IActivation) shape.getModelElement()).toActivationArray(),
            sanitize(sanitizer, shape.getId()),
            seenNodeIds,
            modelToShapeId,
            byModel,
            byShape,
            sanitizer);
      }
    }
    for (IShapeUIModel shape : orderedShapes) {
      IModelElement model = shape.getModelElement();
      IActivation[] owned = null;
      if (model instanceof IInteractionLifeLine) {
        owned = ((IInteractionLifeLine) model).toActivationArray();
      } else if (model instanceof IConcurrent) {
        owned = ((IConcurrent) model).toActivationArray();
      }
      if (owned != null) {
        registerActivations(
            owned,
            sanitize(sanitizer, shape.getId()),
            seenNodeIds,
            modelToShapeId,
            byModel,
            byShape,
            sanitizer);
      }
    }

    IConnectorUIModel[] connectors = diagram.toConnectorUIModelArray();
    if (connectors != null) {
      for (IConnectorUIModel connector : connectors) {
        if (connector == null || !(connector.getModelElement() instanceof IMessage)) {
          continue;
        }
        IMessage msg = (IMessage) connector.getModelElement();
        registerMessageActivation(
            msg.getFromActivation(),
            resolveFromEndpoint(msg),
            seenNodeIds,
            modelToShapeId,
            byModel,
            byShape,
            sanitizer);
        registerMessageActivation(
            msg.getToActivation(),
            resolveToEndpoint(msg),
            seenNodeIds,
            modelToShapeId,
            byModel,
            byShape,
            sanitizer);
      }
      for (IConnectorUIModel connector : connectors) {
        if (connector == null || !(connector.getModelElement() instanceof IMessage)) {
          continue;
        }
        IMessage msg = (IMessage) connector.getModelElement();
        registerShapeActivation(
            connector.getFromShape(),
            resolveFromEndpoint(msg),
            seenNodeIds,
            modelToShapeId,
            byShape,
            sanitizer);
        registerShapeActivation(
            connector.getToShape(),
            resolveToEndpoint(msg),
            seenNodeIds,
            modelToShapeId,
            byShape,
            sanitizer);
      }
    }

    return new SnapshotActivationParentResolver(true, seenNodeIds, byModel, byShape);
  }

  String resolveParentNodeId(
      String currentParentId,
      String nodeId,
      String shapeType,
      IModelElement model,
      String elementId) {
    if (!active) {
      return currentParentId;
    }
    if (!(model instanceof IActivation) && !"Activation".equals(shapeType)) {
      return currentParentId;
    }
    if (currentParentId != null && seenNodeIds.contains(currentParentId)) {
      return currentParentId;
    }
    String resolved = elementId != null ? byModelId.get(elementId) : null;
    if (resolved == null) {
      resolved = byShapeId.get(nodeId);
    }
    return (resolved != null && !resolved.equals(nodeId)) ? resolved : currentParentId;
  }

  private static void registerActivations(
      IActivation[] owned,
      String ownerShapeId,
      Set<String> seenNodeIds,
      Map<String, String> modelToShapeId,
      Map<String, String> byModel,
      Map<String, String> byShape,
      UnaryOperator<String> sanitizer) {
    if (owned == null || ownerShapeId.isEmpty() || !seenNodeIds.contains(ownerShapeId)) {
      return;
    }
    for (IActivation act : owned) {
      if (act == null) {
        continue;
      }
      String actModelId = sanitize(sanitizer, act.getId());
      if (!actModelId.isEmpty() && !byModel.containsKey(actModelId)) {
        String actShapeId = modelToShapeId.get(actModelId);
        if (actShapeId == null || !wouldCreateCycle(actShapeId, ownerShapeId, byShape)) {
          byModel.put(actModelId, ownerShapeId);
          if (actShapeId != null && !actShapeId.isEmpty()) {
            byShape.put(actShapeId, ownerShapeId);
          }
        }
      }
    }
  }

  private static void registerMessageActivation(
      IActivation act,
      IModelElement endpoint,
      Set<String> seenNodeIds,
      Map<String, String> modelToShapeId,
      Map<String, String> byModel,
      Map<String, String> byShape,
      UnaryOperator<String> sanitizer) {
    if (act == null || endpoint == null || endpoint instanceof IActivation) {
      return;
    }
    String ownerShapeId = modelToShapeId.get(sanitize(sanitizer, endpoint.getId()));
    if (ownerShapeId != null) {
      registerActivations(
          new IActivation[] {act},
          ownerShapeId,
          seenNodeIds,
          modelToShapeId,
          byModel,
          byShape,
          sanitizer);
    }
  }

  private static void registerShapeActivation(
      IShapeUIModel endpointShape,
      IModelElement endpoint,
      Set<String> seenNodeIds,
      Map<String, String> modelToShapeId,
      Map<String, String> byShape,
      UnaryOperator<String> sanitizer) {
    if (endpointShape == null || endpoint == null || endpoint instanceof IActivation) {
      return;
    }
    boolean isAct =
        endpointShape.getModelElement() instanceof IActivation
            || "Activation".equals(sanitize(sanitizer, endpointShape.getShapeType()));
    if (!isAct) {
      return;
    }
    String actShapeId = sanitize(sanitizer, endpointShape.getId());
    String ownerShapeId = modelToShapeId.get(sanitize(sanitizer, endpoint.getId()));
    if (actShapeId.isEmpty()
        || ownerShapeId == null
        || !seenNodeIds.contains(ownerShapeId)
        || byShape.containsKey(actShapeId)
        || wouldCreateCycle(actShapeId, ownerShapeId, byShape)) {
      return;
    }
    byShape.put(actShapeId, ownerShapeId);
  }

  private static IModelElement resolveFromEndpoint(IMessage msg) {
    return msg.getFrom() != null
        ? msg.getFrom()
        : (msg.getFromEnd() != null ? msg.getFromEnd().getModelElement() : null);
  }

  private static IModelElement resolveToEndpoint(IMessage msg) {
    return msg.getTo() != null
        ? msg.getTo()
        : (msg.getToEnd() != null ? msg.getToEnd().getModelElement() : null);
  }

  private static boolean wouldCreateCycle(
      String childShapeId, String parentShapeId, Map<String, String> parentByShape) {
    if (childShapeId.equals(parentShapeId)) {
      return true;
    }
    Set<String> visited = new HashSet<>();
    String current = parentShapeId;
    while (current != null && !current.isEmpty()) {
      if (childShapeId.equals(current) || !visited.add(current)) {
        return true;
      }
      current = parentByShape.get(current);
    }
    return false;
  }

  private static String sanitize(UnaryOperator<String> sanitizer, String value) {
    if (value == null) {
      return "";
    }
    String cleaned = sanitizer.apply(value);
    return cleaned != null ? cleaned : "";
  }
}
