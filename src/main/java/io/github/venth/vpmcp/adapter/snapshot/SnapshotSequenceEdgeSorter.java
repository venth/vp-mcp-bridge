package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivation;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.adapter.ModelLabelResolver;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramEdgeDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class SnapshotSequenceEdgeSorter {

  private static final Comparator<SortableEdge> INTERACTION_EDGE_COMPARATOR =
      Comparator.comparingInt((SortableEdge e) -> e.sortY)
          .thenComparingInt(e -> e.sortX)
          .thenComparing(e -> e.sourceShapeType)
          .thenComparing(e -> e.sourceName)
          .thenComparing(e -> e.targetShapeType)
          .thenComparing(e -> e.targetName)
          .thenComparing(e -> e.messageKind)
          .thenComparing(e -> e.name)
          .thenComparing(e -> e.operationName)
          .thenComparing(e -> e.guard);

  private final TextSanitizer textSanitizer;
  private final ModelLabelResolver labelResolver;

  SnapshotSequenceEdgeSorter(TextSanitizer textSanitizer, ModelLabelResolver labelResolver) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
    this.labelResolver = Objects.requireNonNull(labelResolver, "labelResolver must not be null");
  }

  EndpointSemantic resolveEndpointSemantic(
      String endpointNodeId,
      Map<String, IShapeUIModel> shapeById,
      Map<String, String> parentNodeByNodeId,
      IModelElement messageModel,
      boolean source) {
    IShapeUIModel initialShape = endpointNodeId != null ? shapeById.get(endpointNodeId) : null;
    if (initialShape != null && !isActivationShape(initialShape)) {
      return fromShape(initialShape);
    }
    if (initialShape != null) {
      String currentId = parentNodeByNodeId.get(endpointNodeId);
      Set<String> visited = new HashSet<>();
      visited.add(endpointNodeId);
      while (currentId != null && visited.add(currentId)) {
        IShapeUIModel ancestor = shapeById.get(currentId);
        if (ancestor == null) {
          break;
        }
        if (!isActivationShape(ancestor)) {
          return fromShape(ancestor);
        }
        currentId = parentNodeByNodeId.get(currentId);
      }
    }
    IModelElement fallbackModel = resolveMessageEndpoint(messageModel, source);
    if (fallbackModel != null && !(fallbackModel instanceof IActivation)) {
      String modelType = sanitizePlain(fallbackModel.getModelType());
      String modelName = sanitizePlain(labelResolver.resolve(fallbackModel).name());
      return new EndpointSemantic(modelType, modelName);
    }
    return initialShape != null ? fromShape(initialShape) : EndpointSemantic.EMPTY;
  }

  List<SnapshotDiagramEdgeDto> sortAndIndexInteractionEdges(List<SortableEdge> sortable) {
    // Semantic tie-break: never break (sortY, sortX) ties by random edge.getId().
    sortable.sort(INTERACTION_EDGE_COMPARATOR);
    List<SnapshotDiagramEdgeDto> edges = new ArrayList<>(sortable.size());
    int seqIndex = 0;
    for (SortableEdge e : sortable) {
      Integer assignedSeq = e.isMessage ? Integer.valueOf(seqIndex++) : null;
      edges.add(
          new SnapshotDiagramEdgeDto(
              e.edgeId,
              e.relationshipId,
              e.modelType,
              e.sourceNodeId,
              e.targetNodeId,
              e.name,
              e.stereotypes,
              assignedSeq));
    }
    return List.copyOf(edges);
  }

  private boolean isActivationShape(IShapeUIModel shape) {
    return shape.getModelElement() instanceof IActivation
        || "Activation".equals(sanitizePlain(shape.getShapeType()));
  }

  private EndpointSemantic fromShape(IShapeUIModel shape) {
    String shapeType = sanitizePlain(shape.getShapeType());
    String name = sanitizePlain(labelResolver.resolve(shape.getModelElement(), shape).name());
    return new EndpointSemantic(shapeType, name);
  }

  private static IModelElement resolveMessageEndpoint(IModelElement model, boolean source) {
    if (!(model instanceof IMessage)) {
      return null;
    }
    IMessage msg = (IMessage) model;
    if (source) {
      return msg.getFrom() != null
          ? msg.getFrom()
          : (msg.getFromEnd() != null ? msg.getFromEnd().getModelElement() : null);
    }
    return msg.getTo() != null
        ? msg.getTo()
        : (msg.getToEnd() != null ? msg.getToEnd().getModelElement() : null);
  }

  private String sanitizePlain(String value) {
    return textSanitizer.sanitize(value, false);
  }

  static final class EndpointSemantic {
    static final EndpointSemantic EMPTY = new EndpointSemantic("", "");

    final String shapeType;
    final String name;

    EndpointSemantic(String shapeType, String name) {
      this.shapeType = shapeType;
      this.name = name;
    }
  }

  static final class SortableEdge {
    final String edgeId;
    final String relationshipId;
    final String modelType;
    final String sourceNodeId;
    final String targetNodeId;
    final String name;
    final List<String> stereotypes;
    final boolean isMessage;
    final int sortY;
    final int sortX;
    final String sourceShapeType;
    final String sourceName;
    final String targetShapeType;
    final String targetName;
    final String messageKind;
    final String operationName;
    final String guard;

    SortableEdge(
        String edgeId,
        String relationshipId,
        String modelType,
        String sourceNodeId,
        String targetNodeId,
        String name,
        List<String> stereotypes,
        boolean isMessage,
        int sortY,
        int sortX,
        String sourceShapeType,
        String sourceName,
        String targetShapeType,
        String targetName,
        String messageKind,
        String operationName,
        String guard) {
      this.edgeId = edgeId;
      this.relationshipId = relationshipId;
      this.modelType = modelType;
      this.sourceNodeId = sourceNodeId;
      this.targetNodeId = targetNodeId;
      this.name = name;
      this.stereotypes = stereotypes;
      this.isMessage = isMessage;
      this.sortY = sortY;
      this.sortX = sortX;
      this.sourceShapeType = sourceShapeType;
      this.sourceName = sourceName;
      this.targetShapeType = targetShapeType;
      this.targetName = targetName;
      this.messageKind = messageKind;
      this.operationName = operationName;
      this.guard = guard;
    }
  }
}
