package io.github.venth.vpmcp.adapter;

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

final class InteractionActivationParentResolver {

  private static final InteractionActivationParentResolver NO_OP =
      new InteractionActivationParentResolver(false, Set.of(), Map.of(), Map.of());

  private final boolean active;
  private final Set<String> exportedShapeIds;
  private final Map<String, String> parentShapeByActivationModelId;
  private final Map<String, String> parentShapeByActivationShapeId;

  private InteractionActivationParentResolver(
      boolean active,
      Set<String> exportedShapeIds,
      Map<String, String> parentShapeByActivationModelId,
      Map<String, String> parentShapeByActivationShapeId) {
    this.active = active;
    this.exportedShapeIds = exportedShapeIds;
    this.parentShapeByActivationModelId = parentShapeByActivationModelId;
    this.parentShapeByActivationShapeId = parentShapeByActivationShapeId;
  }

  static InteractionActivationParentResolver forDiagram(
      IDiagramUIModel diagram,
      List<IShapeUIModel> orderedShapes,
      Set<String> exportedShapeIds,
      Map<String, String> modelElementIdToShapeId,
      UnaryOperator<String> sanitizer) {
    if (diagram == null
        || !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(diagram.getType())) {
      return NO_OP;
    }

    Map<String, String> byActivationModelId = new HashMap<>();
    Map<String, String> byActivationShapeId = new HashMap<>();

    // 1. Nested IActivation ownership (highest priority)
    for (IShapeUIModel shape : orderedShapes) {
      IModelElement model = shape.getModelElement();
      if (model instanceof IActivation) {
        String ownerShapeId = sanitize(sanitizer, shape.getId());
        registerOwnedActivations(
            ((IActivation) model).toActivationArray(),
            ownerShapeId,
            exportedShapeIds,
            modelElementIdToShapeId,
            byActivationModelId,
            byActivationShapeId,
            sanitizer);
      }
    }

    // 2. Owning IInteractionLifeLine / IConcurrent
    for (IShapeUIModel shape : orderedShapes) {
      IModelElement model = shape.getModelElement();
      IActivation[] owned = null;
      if (model instanceof IInteractionLifeLine) {
        owned = ((IInteractionLifeLine) model).toActivationArray();
      } else if (model instanceof IConcurrent) {
        owned = ((IConcurrent) model).toActivationArray();
      }
      if (owned != null) {
        String ownerShapeId = sanitize(sanitizer, shape.getId());
        registerOwnedActivations(
            owned,
            ownerShapeId,
            exportedShapeIds,
            modelElementIdToShapeId,
            byActivationModelId,
            byActivationShapeId,
            sanitizer);
      }
    }

    // 3. IMessage endpoint fallback (covers IInteractionActor, which has no toActivationArray())
    IConnectorUIModel[] connectors = diagram.toConnectorUIModelArray();
    if (connectors != null) {
      for (IConnectorUIModel connector : connectors) {
        if (connector == null || !(connector.getModelElement() instanceof IMessage)) {
          continue;
        }
        IMessage msg = (IMessage) connector.getModelElement();
        registerMessageEndpoint(
            msg.getFromActivation(),
            resolveFromEndpoint(msg),
            exportedShapeIds,
            modelElementIdToShapeId,
            byActivationModelId,
            byActivationShapeId,
            sanitizer);
        registerMessageEndpoint(
            msg.getToActivation(),
            resolveToEndpoint(msg),
            exportedShapeIds,
            modelElementIdToShapeId,
            byActivationModelId,
            byActivationShapeId,
            sanitizer);
      }

      // 4. Model-less Activation shape fallback via connector endpoints (strictly after step 3)
      for (IConnectorUIModel connector : connectors) {
        if (connector == null || !(connector.getModelElement() instanceof IMessage)) {
          continue;
        }
        IMessage msg = (IMessage) connector.getModelElement();
        registerMessageEndpointShape(
            connector.getFromShape(),
            resolveFromEndpoint(msg),
            exportedShapeIds,
            modelElementIdToShapeId,
            byActivationShapeId,
            sanitizer);
        registerMessageEndpointShape(
            connector.getToShape(),
            resolveToEndpoint(msg),
            exportedShapeIds,
            modelElementIdToShapeId,
            byActivationShapeId,
            sanitizer);
      }
    }

    return new InteractionActivationParentResolver(
        true, exportedShapeIds, byActivationModelId, byActivationShapeId);
  }

  String resolveParentId(
      String currentParentId,
      String shapeId,
      String shapeType,
      IModelElement model,
      String modelElementId) {
    if (!active) {
      return currentParentId;
    }
    if (!(model instanceof IActivation) && !"Activation".equals(shapeType)) {
      return currentParentId;
    }
    if (currentParentId != null
        && !currentParentId.isEmpty()
        && exportedShapeIds.contains(currentParentId)) {
      return currentParentId;
    }
    String resolved =
        modelElementId != null && !modelElementId.isEmpty()
            ? parentShapeByActivationModelId.get(modelElementId)
            : null;
    if (resolved == null || resolved.isEmpty()) {
      resolved =
          shapeId != null && !shapeId.isEmpty()
              ? parentShapeByActivationShapeId.get(shapeId)
              : null;
    }
    if (resolved != null && !resolved.isEmpty() && !resolved.equals(shapeId)) {
      return resolved;
    }
    return currentParentId;
  }

  private static void registerOwnedActivations(
      IActivation[] owned,
      String ownerShapeId,
      Set<String> exportedShapeIds,
      Map<String, String> modelElementIdToShapeId,
      Map<String, String> byActivationModelId,
      Map<String, String> byActivationShapeId,
      UnaryOperator<String> sanitizer) {
    if (owned == null || ownerShapeId.isEmpty()) {
      return;
    }
    for (IActivation activation : owned) {
      registerCandidate(
          activation,
          ownerShapeId,
          exportedShapeIds,
          modelElementIdToShapeId,
          byActivationModelId,
          byActivationShapeId,
          sanitizer);
    }
  }

  private static void registerMessageEndpoint(
      IActivation activation,
      IModelElement resolvedEndpoint,
      Set<String> exportedShapeIds,
      Map<String, String> modelElementIdToShapeId,
      Map<String, String> byActivationModelId,
      Map<String, String> byActivationShapeId,
      UnaryOperator<String> sanitizer) {
    if (activation == null || !isValidMessageEndpointOwner(resolvedEndpoint)) {
      return;
    }
    String endpointId = sanitize(sanitizer, resolvedEndpoint.getId());
    if (endpointId.isEmpty()) {
      return;
    }
    String ownerShapeId = modelElementIdToShapeId.get(endpointId);
    registerCandidate(
        activation,
        ownerShapeId,
        exportedShapeIds,
        modelElementIdToShapeId,
        byActivationModelId,
        byActivationShapeId,
        sanitizer);
  }

  private static void registerMessageEndpointShape(
      IShapeUIModel endpointShape,
      IModelElement resolvedEndpoint,
      Set<String> exportedShapeIds,
      Map<String, String> modelElementIdToShapeId,
      Map<String, String> byActivationShapeId,
      UnaryOperator<String> sanitizer) {
    if (endpointShape == null || !isValidMessageEndpointOwner(resolvedEndpoint)) {
      return;
    }
    boolean isActivation =
        endpointShape.getModelElement() instanceof IActivation
            || "Activation".equals(sanitize(sanitizer, endpointShape.getShapeType()));
    if (!isActivation) {
      return;
    }
    String actShapeId = sanitize(sanitizer, endpointShape.getId());
    String endpointId = sanitize(sanitizer, resolvedEndpoint.getId());
    if (actShapeId.isEmpty() || endpointId.isEmpty()) {
      return;
    }
    String ownerShapeId = modelElementIdToShapeId.get(endpointId);
    if (ownerShapeId == null
        || ownerShapeId.isEmpty()
        || !exportedShapeIds.contains(ownerShapeId)
        || byActivationShapeId.containsKey(actShapeId)
        || wouldCreateCycle(actShapeId, ownerShapeId, byActivationShapeId)) {
      return;
    }
    byActivationShapeId.put(actShapeId, ownerShapeId);
  }

  private static void registerCandidate(
      IActivation activation,
      String ownerShapeId,
      Set<String> exportedShapeIds,
      Map<String, String> modelElementIdToShapeId,
      Map<String, String> byActivationModelId,
      Map<String, String> byActivationShapeId,
      UnaryOperator<String> sanitizer) {
    if (activation == null
        || ownerShapeId == null
        || ownerShapeId.isEmpty()
        || !exportedShapeIds.contains(ownerShapeId)) {
      return;
    }
    String actModelId = sanitize(sanitizer, activation.getId());
    if (actModelId.isEmpty() || byActivationModelId.containsKey(actModelId)) {
      return;
    }
    String actShapeId = modelElementIdToShapeId.get(actModelId);
    if (actShapeId != null && wouldCreateCycle(actShapeId, ownerShapeId, byActivationShapeId)) {
      return;
    }
    byActivationModelId.put(actModelId, ownerShapeId);
    if (actShapeId != null && !actShapeId.isEmpty()) {
      byActivationShapeId.put(actShapeId, ownerShapeId);
    }
  }

  private static boolean wouldCreateCycle(
      String childShapeId, String parentShapeId, Map<String, String> parentByShapeId) {
    if (childShapeId.equals(parentShapeId)) {
      return true;
    }
    Set<String> visited = new HashSet<>();
    String current = parentShapeId;
    while (current != null && !current.isEmpty()) {
      if (childShapeId.equals(current) || !visited.add(current)) {
        return true;
      }
      current = parentByShapeId.get(current);
    }
    return false;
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

  private static boolean isValidMessageEndpointOwner(IModelElement endpoint) {
    return endpoint != null && !(endpoint instanceof IActivation);
  }

  private static String sanitize(UnaryOperator<String> sanitizer, String value) {
    if (value == null) {
      return "";
    }
    String cleaned = sanitizer.apply(value);
    return cleaned != null ? cleaned : "";
  }
}
