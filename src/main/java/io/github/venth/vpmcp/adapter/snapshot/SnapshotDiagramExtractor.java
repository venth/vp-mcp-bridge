package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.diagram.IBaseDiagramElement;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPCallActivityUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.adapter.ModelLabelResolver;
import io.github.venth.vpmcp.adapter.SemanticDetailExtractor;
import io.github.venth.vpmcp.adapter.VpRelationshipDirection;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramEdgeDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramNodeDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

final class SnapshotDiagramExtractor {

  private static final Comparator<SnapshotDiagramNodeDto> NODE_COMPARATOR =
      Comparator.comparing(
              SnapshotDiagramNodeDto::getParentNodeId,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramNodeDto::getShapeType,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramNodeDto::getElementId,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramNodeDto::getNodeId, Comparator.nullsFirst(Comparator.naturalOrder()));

  private static final Comparator<SnapshotDiagramEdgeDto> STANDARD_EDGE_COMPARATOR =
      Comparator.comparing(
              SnapshotDiagramEdgeDto::getModelType,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramEdgeDto::getSourceNodeId,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramEdgeDto::getTargetNodeId,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramEdgeDto::getName, Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramEdgeDto::getEdgeId, Comparator.nullsFirst(Comparator.naturalOrder()));

  private final TextSanitizer textSanitizer;
  private final SemanticDetailExtractor semanticDetailExtractor;
  private final SnapshotSequenceEdgeSorter sequenceEdgeSorter;

  SnapshotDiagramExtractor(
      TextSanitizer textSanitizer,
      ModelLabelResolver labelResolver,
      SemanticDetailExtractor semanticDetailExtractor) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
    Objects.requireNonNull(labelResolver, "labelResolver must not be null");
    this.semanticDetailExtractor =
        Objects.requireNonNull(semanticDetailExtractor, "semanticDetailExtractor must not be null");
    this.sequenceEdgeSorter = new SnapshotSequenceEdgeSorter(textSanitizer, labelResolver);
  }

  ExtractedDiagram extract(
      IDiagramUIModel diagram, Set<String> attachedBehaviorIds, boolean includeDocs) {
    String id = sanitizePlain(diagram.getId());
    String diagramType = sanitizePlain(diagram.getType());
    String name = sanitizePlain(diagram.getName());
    String documentation = includeDocs ? extractDiagramDocumentation(diagram) : null;

    boolean isInteraction =
        IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(diagramType);
    boolean isActivity = IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM.equals(diagramType);

    List<IShapeUIModel> orderedShapes = collectShapes(diagram);
    Set<String> seenNodeIds = new HashSet<>();
    Map<String, String> modelToShapeId = new HashMap<>();
    Map<String, String> partitionShapeByContainedId = new HashMap<>();
    Map<String, IShapeUIModel> shapeById = new HashMap<>();
    Map<String, String> inferredParents = buildInferredParents(diagram);

    for (IShapeUIModel shape : orderedShapes) {
      String shapeId = sanitizePlain(shape.getId());
      if (shapeId.isEmpty()) {
        continue;
      }
      seenNodeIds.add(shapeId);
      shapeById.putIfAbsent(shapeId, shape);
      IModelElement model = shape.getModelElement();
      if (model != null) {
        String modelId = sanitizePlain(model.getId());
        if (!modelId.isEmpty()) {
          modelToShapeId.putIfAbsent(modelId, shapeId);
        }
        if (isActivity && model instanceof IActivityPartition) {
          IModelElement[] contained = ((IActivityPartition) model).toContainedElementArray();
          if (contained != null) {
            for (IModelElement child : contained) {
              if (child != null) {
                String childId = sanitizePlain(child.getId());
                if (!childId.isEmpty()) {
                  partitionShapeByContainedId.putIfAbsent(childId, shapeId);
                }
              }
            }
          }
        }
      }
    }

    SnapshotActivationParentResolver activationResolver =
        SnapshotActivationParentResolver.forDiagram(
            diagram, orderedShapes, seenNodeIds, modelToShapeId, this::sanitizePlain);

    Set<String> referencedElementIds = new LinkedHashSet<>();
    Map<String, String> parentNodeByNodeId = new HashMap<>();
    List<SnapshotDiagramNodeDto> nodes = new ArrayList<>(orderedShapes.size());
    for (IShapeUIModel shape : orderedShapes) {
      String nodeId = sanitizePlain(shape.getId());
      if (nodeId.isEmpty()) {
        continue;
      }
      IModelElement model = shape.getModelElement();
      String rawElementId = model != null ? normalizeNonEmpty(sanitizePlain(model.getId())) : null;
      if (rawElementId != null) {
        referencedElementIds.add(rawElementId);
      }
      boolean excludedModel =
          model != null
              && SnapshotNoiseFilter.isExcluded(
                  model, sanitizePlain(model.getModelType()), attachedBehaviorIds);
      String elementId = excludedModel ? null : rawElementId;
      String shapeType = sanitizePlain(shape.getShapeType());
      String parentNodeId =
          resolveParentNodeId(
              shape,
              nodeId,
              shapeType,
              model,
              rawElementId,
              inferredParents.get(nodeId),
              modelToShapeId,
              partitionShapeByContainedId,
              activationResolver,
              isActivity);
      if (parentNodeId != null) {
        parentNodeByNodeId.put(nodeId, parentNodeId);
      }
      Boolean blackBox = extractBlackBox(shape, model).orElse(null);
      Boolean collapsed = extractCollapsed(shape).orElse(null);
      nodes.add(
          new SnapshotDiagramNodeDto(
              nodeId, elementId, shapeType, parentNodeId, blackBox, collapsed));
    }
    nodes.sort(NODE_COMPARATOR);

    Set<String> referencedRelationshipIds = new LinkedHashSet<>();
    List<IRelationship> referencedRelationships = new ArrayList<>();
    List<SnapshotDiagramEdgeDto> edges =
        extractEdges(
            diagram,
            isInteraction,
            shapeById,
            parentNodeByNodeId,
            referencedRelationshipIds,
            referencedRelationships);

    SnapshotDiagramDto dto =
        new SnapshotDiagramDto(id, diagramType, name, documentation, null, nodes, edges);
    return new ExtractedDiagram(
        dto, referencedElementIds, referencedRelationshipIds, referencedRelationships);
  }

  private List<IShapeUIModel> collectShapes(IDiagramUIModel diagram) {
    IShapeUIModel[] topShapes = diagram.toShapeUIModelArray();
    if (topShapes == null || topShapes.length == 0) {
      return List.of();
    }
    List<IShapeUIModel> ordered = new ArrayList<>(topShapes.length);
    Set<IShapeUIModel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> seenIds = new HashSet<>();
    for (IShapeUIModel shape : topShapes) {
      collectShapeRecursive(shape, ordered, visited, seenIds);
    }
    return ordered;
  }

  private void collectShapeRecursive(
      IShapeUIModel shape,
      List<IShapeUIModel> ordered,
      Set<IShapeUIModel> visited,
      Set<String> seenIds) {
    if (shape == null || !visited.add(shape)) {
      return;
    }
    String id = sanitizePlain(shape.getId());
    if (!id.isEmpty() && !seenIds.add(id)) {
      return;
    }
    ordered.add(shape);
    IShapeUIModel[] children = shape.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        collectShapeRecursive(child, ordered, visited, seenIds);
      }
    }
  }

  private Map<String, String> buildInferredParents(IDiagramUIModel diagram) {
    Map<String, String> parents = new HashMap<>();
    IShapeUIModel[] topShapes = diagram.toShapeUIModelArray();
    if (topShapes == null) {
      return parents;
    }
    Set<IShapeUIModel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    for (IShapeUIModel shape : topShapes) {
      recordChildParents(shape, parents, visited);
    }
    return parents;
  }

  private void recordChildParents(
      IShapeUIModel shape, Map<String, String> parents, Set<IShapeUIModel> visited) {
    if (shape == null || !visited.add(shape)) {
      return;
    }
    String parentId = normalizeNonEmpty(sanitizePlain(shape.getId()));
    IShapeUIModel[] children = shape.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        if (child != null) {
          String childId = normalizeNonEmpty(sanitizePlain(child.getId()));
          if (parentId != null && childId != null && !childId.equals(parentId)) {
            parents.putIfAbsent(childId, parentId);
          }
          recordChildParents(child, parents, visited);
        }
      }
    }
  }

  private String resolveParentNodeId(
      IShapeUIModel shape,
      String nodeId,
      String shapeType,
      IModelElement model,
      String elementId,
      String inferredParentId,
      Map<String, String> modelToShapeId,
      Map<String, String> partitionShapeByContainedId,
      SnapshotActivationParentResolver activationResolver,
      boolean isActivity) {
    IDiagramElement parent = shape.getParent();
    if (parent == null) {
      parent = shape.getGroupParent();
    }
    String parentId = parent != null ? normalizeNonEmpty(sanitizePlain(parent.getId())) : null;
    if (parentId == null) {
      parentId = inferredParentId;
    }
    if (parentId == null && model != null) {
      IModelElement modelParent = model.getParent();
      if (modelParent != null) {
        String candidate = modelToShapeId.get(sanitizePlain(modelParent.getId()));
        if (candidate != null && !candidate.equals(nodeId)) {
          parentId = candidate;
        }
      }
    }
    if (parentId == null && isActivity && elementId != null) {
      String candidate = partitionShapeByContainedId.get(elementId);
      if (candidate != null && !candidate.equals(nodeId)) {
        parentId = candidate;
      }
    }
    return activationResolver.resolveParentNodeId(parentId, nodeId, shapeType, model, elementId);
  }

  private Optional<Boolean> extractBlackBox(IShapeUIModel shape, IModelElement model) {
    if (!(shape instanceof IBPPoolUIModel)) {
      return Optional.empty();
    }
    int blackBox = ((IBPPoolUIModel) shape).getBlackBox();
    if (blackBox == IBPPoolUIModel.BLACK_BOX_YES) {
      return Optional.of(Boolean.TRUE);
    }
    if (blackBox == IBPPoolUIModel.BLACK_BOX_NO) {
      return Optional.of(Boolean.FALSE);
    }
    if (model instanceof IBPPool) {
      try {
        return Optional.of(((IBPPool) model).isBlackBox());
      } catch (RuntimeException ignored) {
        return Optional.empty();
      }
    }
    return Optional.empty();
  }

  private Optional<Boolean> extractCollapsed(IShapeUIModel shape) {
    if (shape instanceof IBPSubProcessUIModel) {
      return Optional.of(!((IBPSubProcessUIModel) shape).isExpanded());
    }
    if (shape instanceof IBPCallActivityUIModel) {
      return Optional.of(!((IBPCallActivityUIModel) shape).isExpanded());
    }
    return Optional.empty();
  }

  private List<SnapshotDiagramEdgeDto> extractEdges(
      IDiagramUIModel diagram,
      boolean isInteraction,
      Map<String, IShapeUIModel> shapeById,
      Map<String, String> parentNodeByNodeId,
      Set<String> referencedRelationshipIds,
      List<IRelationship> referencedRelationships) {
    IConnectorUIModel[] connectors = diagram.toConnectorUIModelArray();
    if (connectors == null || connectors.length == 0) {
      return List.of();
    }
    List<SnapshotSequenceEdgeSorter.SortableEdge> sortable = new ArrayList<>(connectors.length);
    for (IConnectorUIModel connector : connectors) {
      if (connector == null) {
        continue;
      }
      String edgeId = sanitizePlain(connector.getId());
      if (edgeId.isEmpty()) {
        continue;
      }
      IModelElement model = connector.getModelElement();
      String relId =
          model instanceof IRelationship ? normalizeNonEmpty(sanitizePlain(model.getId())) : null;
      if (relId != null) {
        referencedRelationshipIds.add(relId);
        referencedRelationships.add((IRelationship) model);
      }
      String modelType = model != null ? sanitizePlain(model.getModelType()) : "";
      String name = model != null ? sanitizePlain(model.getName()) : "";
      List<String> stereotypes = extractSortedStereotypes(model);

      boolean inverted = VpRelationshipDirection.hasInvertedVpEndpoints(connector);
      String rawFromNodeId =
          resolveEndpointId(connector.getFromShape(), connector.getFromConnector());
      String rawToNodeId = resolveEndpointId(connector.getToShape(), connector.getToConnector());
      String sourceNodeId = inverted ? rawToNodeId : rawFromNodeId;
      String targetNodeId = inverted ? rawFromNodeId : rawToNodeId;

      Point firstPoint = extractFirstPoint(connector);
      int sortY = firstPoint != null ? firstPoint.y : Integer.MAX_VALUE;
      int sortX = firstPoint != null ? firstPoint.x : Integer.MAX_VALUE;

      boolean isMessage =
          isInteraction && (model instanceof IMessage || "Message".equals(modelType));
      String messageKind = "";
      String operationName = "";
      String guard = "";
      if (isMessage && model != null) {
        Optional<MessageDetailsDto> msgDetails =
            semanticDetailExtractor.extractMessageDetails(model);
        if (msgDetails.isPresent()) {
          messageKind = msgDetails.get().getMessageKind().orElse("");
          operationName = msgDetails.get().getOperationName().orElse("");
          guard = msgDetails.get().getGuard().orElse("");
        }
      }

      SnapshotSequenceEdgeSorter.EndpointSemantic srcSemantic =
          sequenceEdgeSorter.resolveEndpointSemantic(
              sourceNodeId, shapeById, parentNodeByNodeId, model, true);
      SnapshotSequenceEdgeSorter.EndpointSemantic tgtSemantic =
          sequenceEdgeSorter.resolveEndpointSemantic(
              targetNodeId, shapeById, parentNodeByNodeId, model, false);

      sortable.add(
          new SnapshotSequenceEdgeSorter.SortableEdge(
              edgeId,
              relId,
              modelType,
              sourceNodeId,
              targetNodeId,
              name,
              stereotypes,
              isMessage,
              sortY,
              sortX,
              srcSemantic.shapeType,
              srcSemantic.name,
              tgtSemantic.shapeType,
              tgtSemantic.name,
              messageKind,
              operationName,
              guard));
    }

    if (isInteraction) {
      return sequenceEdgeSorter.sortAndIndexInteractionEdges(sortable);
    }

    List<SnapshotDiagramEdgeDto> edges = new ArrayList<>(sortable.size());
    for (SnapshotSequenceEdgeSorter.SortableEdge e : sortable) {
      edges.add(
          new SnapshotDiagramEdgeDto(
              e.edgeId,
              e.relationshipId,
              e.modelType,
              e.sourceNodeId,
              e.targetNodeId,
              e.name,
              e.stereotypes,
              null));
    }
    edges.sort(STANDARD_EDGE_COMPARATOR);
    return List.copyOf(edges);
  }

  List<String> extractSortedStereotypes(IModelElement model) {
    if (model == null) {
      return List.of();
    }
    IStereotype[] raw = model.toStereotypeModelArray();
    if (raw == null || raw.length == 0) {
      return List.of();
    }
    Set<String> names = new TreeSet<>();
    for (IStereotype st : raw) {
      if (st == null) {
        continue;
      }
      String s = sanitizePlain(st.getName());
      if (!s.isEmpty()) {
        names.add(s);
      }
    }
    return List.copyOf(names);
  }

  private String resolveEndpointId(IShapeUIModel shape, IConnectorUIModel connector) {
    IBaseDiagramElement endpoint = shape != null ? shape : connector;
    return endpoint != null ? normalizeNonEmpty(sanitizePlain(endpoint.getId())) : null;
  }

  private static Point extractFirstPoint(IConnectorUIModel connector) {
    Point[] points = connector.getPoints();
    return (points != null && points.length > 0) ? points[0] : null;
  }

  private String extractDiagramDocumentation(IDiagramUIModel diagram) {
    String plain = sanitizePlain(diagram.getDocumentation());
    if (!plain.isBlank()) {
      return plain;
    }
    String html = textSanitizer.sanitize(diagram.getHtmlDocumentation(), true);
    return html.isEmpty() ? null : html;
  }

  private String sanitizePlain(String value) {
    return textSanitizer.sanitize(value, false);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  static final class ExtractedDiagram {
    final SnapshotDiagramDto diagram;
    final Set<String> referencedElementIds;
    final Set<String> referencedRelationshipIds;
    final List<IRelationship> referencedRelationships;

    ExtractedDiagram(
        SnapshotDiagramDto diagram,
        Set<String> referencedElementIds,
        Set<String> referencedRelationshipIds,
        List<IRelationship> referencedRelationships) {
      this.diagram = diagram;
      this.referencedElementIds = referencedElementIds;
      this.referencedRelationshipIds = referencedRelationshipIds;
      this.referencedRelationships = referencedRelationships;
    }
  }
}
