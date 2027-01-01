package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.LayoutOption$DirectedTree;
import com.vp.plugin.diagram.LayoutOption$Hierarchical;
import com.vp.plugin.diagram.LayoutOption$Orientation;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.DiagramDeletionDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/** Diagram creation, subdiagram linking, layout, and bottom-up view removal operations. */
public final class DiagramWriteDelegate {

  private static final Map<String, String> DIAGRAM_TYPE_MAP =
      Map.ofEntries(
          Map.entry("ClassDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM),
          Map.entry("InteractionDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM),
          Map.entry("UseCaseDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_USE_CASE_DIAGRAM),
          Map.entry("ComponentDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_COMPONENT_DIAGRAM),
          Map.entry("ActivityDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM),
          Map.entry("StateDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_STATE_DIAGRAM),
          Map.entry("DeploymentDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_DEPLOYMENT_DIAGRAM),
          Map.entry("PackageDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_PACKAGE_DIAGRAM),
          Map.entry(
              "CompositeStructureDiagram",
              IDiagramTypeConstants.DIAGRAM_TYPE_COMPOSITE_STRUCTURE_DIAGRAM),
          Map.entry(
              "CommunicationDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_COMMUNICATION_DIAGRAM),
          Map.entry("TimingDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_TIMING_DIAGRAM),
          Map.entry(
              "BusinessProcessDiagram",
              IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM),
          Map.entry("ERDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_ER_DIAGRAM),
          Map.entry("RequirementDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM));

  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final VpWriteSupport support;

  public DiagramWriteDelegate(
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      VpWriteSupport support) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public DiagramSummary createDiagram(CreateDiagramRequest request) {
    if (request == null) {
      throw new VpValidationException("Create diagram request must not be null");
    }
    String normalizedType = CreateDiagramRequest.normalizeDiagramType(request.getDiagramType());
    if (!CreateDiagramRequest.isSupportedDiagramType(normalizedType)) {
      throw new VpValidationException("Unsupported diagramType: " + request.getDiagramType());
    }
    String name = request.getName();
    if (name == null || name.isBlank()) {
      throw new VpValidationException("name is required");
    }
    VpWriteSupport.validateOptionalName(name);
    VpWriteSupport.validateOptionalDocumentation(request.getDocumentation());

    String vpDiagramType = DIAGRAM_TYPE_MAP.get(normalizedType);
    String trimmedName = name.trim();

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          DiagramManager diagramManager = diagramManagerSupplier.get();
          return VpWriteSupport.inTransaction(
              project,
              () -> {
                IDiagramUIModel diagram;
                try {
                  diagram = diagramManager.createDiagram(vpDiagramType);
                } catch (UnsupportedOperationException e) {
                  String message =
                      e.getMessage() != null && !e.getMessage().isBlank()
                          ? e.getMessage()
                          : normalizedType + " is not supported by this Visual Paradigm edition";
                  throw new VpUnsupportedFeatureException(message, e);
                }
                if (diagram == null) {
                  throw new VpConflictException(
                      "Visual Paradigm could not create diagram of type: " + normalizedType);
                }
                diagram.setName(trimmedName);
                if (request.getDocumentation() != null) {
                  diagram.setDocumentation(request.getDocumentation());
                  diagram.setHtmlDocumentation("");
                }
                return new DiagramSummary(
                    support.sanitizePlain(diagram.getId()),
                    support.sanitizePlain(diagram.getName()),
                    support.sanitizePlain(diagram.getType()));
              });
        });
  }

  public SubdiagramLinkDto linkSubdiagram(String elementId, LinkSubdiagramRequest request) {
    VpWriteSupport.requireValidId(elementId, "elementId");
    if (request == null) {
      throw new VpValidationException("Link subdiagram request must not be null");
    }
    VpWriteSupport.requireValidId(request.getDiagramId(), "diagramId");

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IModelElement element = support.findModelElementById(project, elementId);
          if (element == null) {
            throw new VpNotFoundException("Element not found: " + elementId);
          }
          IDiagramUIModel diagram = project.getDiagramById(request.getDiagramId());
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + request.getDiagramId());
          }
          if (support.isSubdiagramLinked(element, diagram, request.getDiagramId())) {
            return new SubdiagramLinkDto(
                support.sanitizePlain(element.getId()),
                support.sanitizePlain(diagram.getId()),
                support.sanitizePlain(diagram.getName()),
                support.sanitizePlain(diagram.getType()),
                true);
          }
          return VpWriteSupport.inTransaction(
              project,
              () -> {
                element.addSubDiagram(diagram);
                return new SubdiagramLinkDto(
                    support.sanitizePlain(element.getId()),
                    support.sanitizePlain(diagram.getId()),
                    support.sanitizePlain(diagram.getName()),
                    support.sanitizePlain(diagram.getType()),
                    false);
              });
        });
  }

  public DiagramLayoutResultDto layoutDiagram(String diagramId, LayoutDiagramRequest request) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    LayoutDiagramRequest effective =
        request != null ? request : new LayoutDiagramRequest(null, null);
    String layoutType = effective.getLayoutType();
    if (!LayoutDiagramRequest.isSupportedLayoutType(layoutType)) {
      throw new VpValidationException("Unsupported layoutType: " + layoutType);
    }
    String orientation = effective.getOrientation();
    if (orientation != null && !LayoutDiagramRequest.isSupportedOrientation(orientation)) {
      throw new VpValidationException("Unsupported orientation: " + orientation);
    }
    if (orientation != null
        && !("hierarchical".equals(layoutType) || "directed_tree".equals(layoutType))) {
      throw new VpValidationException(
          "orientation is only supported for 'hierarchical' and 'directed_tree' layout types");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          DiagramManager diagramManager = diagramManagerSupplier.get();
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }
          SequenceGeometrySupport.rejectInteractionDiagramLayout(diagram);

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                if (orientation != null) {
                  LayoutOption$Orientation vpOrientation = mapLayoutOrientation(orientation);
                  if ("hierarchical".equals(layoutType)) {
                    LayoutOption$Hierarchical opt = diagramManager.createHierarchicalLayoutOption();
                    if (opt == null) {
                      throw new VpConflictException(
                          "Visual Paradigm could not create hierarchical layout option");
                    }
                    opt.setOrientation(vpOrientation);
                    diagramManager.openAndLayoutDiagram(diagram, opt);
                  } else {
                    LayoutOption$DirectedTree opt = diagramManager.createDirectedTreeLayoutOption();
                    if (opt == null) {
                      throw new VpConflictException(
                          "Visual Paradigm could not create directed tree layout option");
                    }
                    opt.setOrientation(vpOrientation);
                    diagramManager.openAndLayoutDiagram(diagram, opt);
                  }
                } else if ("auto".equals(layoutType)) {
                  diagramManager.autoLayout(diagram);
                } else {
                  diagramManager.layout(diagram, mapLayoutConstant(layoutType));
                }

                CaptionResetHelper.resetCaptionsOnDiagram(diagram);
                BpmnConnectorGeometrySupport.ensureConnectorWaypoints(diagram);
                IDiagramElement[] elements = diagram.toDiagramElementArray();
                int elementCount = elements != null ? elements.length : 0;
                return new DiagramLayoutResultDto(
                    support.sanitizePlain(diagram.getId()), layoutType, orientation, elementCount);
              });
        });
  }

  public DiagramElementRemovalDto removeDiagramElement(String diagramId, String diagramElementId) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    VpWriteSupport.requireValidId(diagramElementId, "diagramElementId");

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }
          IDiagramElement diagramElement = diagram.getDiagramElementById(diagramElementId);
          if (diagramElement == null) {
            throw new VpNotFoundException(
                "Diagram element not found: " + diagramElementId + " on diagram " + diagramId);
          }

          String resolvedDiagramId = support.sanitizePlain(diagram.getId());
          String resolvedElementId = support.sanitizePlain(diagramElement.getId());
          String shapeType = support.sanitizePlain(diagramElement.getShapeType());
          IModelElement model = diagramElement.getModelElement();
          String modelElementId = model != null ? support.sanitizePlain(model.getId()) : "";

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                removeDiagramElementView(diagram, diagramElement);
                return new DiagramElementRemovalDto(
                    resolvedDiagramId, resolvedElementId, shapeType, modelElementId, true, true);
              });
        });
  }

  public DiagramDeletionDto deleteDiagram(String diagramId, boolean confirm) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }

          String id = support.sanitizePlain(diagram.getId());
          String name = support.sanitizePlain(diagram.getName());
          String diagramType = support.sanitizePlain(diagram.getType());

          int shapeCount = countDiagramShapes(diagram);
          int connectorCount = countDiagramConnectors(diagram);

          if (!confirm) {
            throw new VpValidationException(
                "Deletion requires confirm=true. Impact: diagram '"
                    + name
                    + "' ("
                    + diagramType
                    + ") has "
                    + shapeCount
                    + " shape(s) and "
                    + connectorCount
                    + " connector(s).");
          }

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                detachSubDiagramReferences(project, diagram, id);
                diagram.delete();
                return new DiagramDeletionDto(
                    id, name, diagramType, true, shapeCount, connectorCount);
              });
        });
  }

  private int countDiagramShapes(IDiagramUIModel diagram) {
    IShapeUIModel[] topShapes = diagram.toShapeUIModelArray();
    if (topShapes == null || topShapes.length == 0) {
      return 0;
    }
    Set<IShapeUIModel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> seenIds = new HashSet<>();
    int count = 0;
    for (IShapeUIModel shape : topShapes) {
      count += countShapesRecursively(shape, visited, seenIds);
    }
    return count;
  }

  private int countShapesRecursively(
      IShapeUIModel shape, Set<IShapeUIModel> visited, Set<String> seenIds) {
    if (shape == null || !visited.add(shape)) {
      return 0;
    }
    String shapeId = support.sanitizePlain(shape.getId());
    int count = (shapeId.isEmpty() || seenIds.add(shapeId)) ? 1 : 0;
    IShapeUIModel[] children = shape.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        count += countShapesRecursively(child, visited, seenIds);
      }
    }
    return count;
  }

  private int countDiagramConnectors(IDiagramUIModel diagram) {
    IConnectorUIModel[] connectors = diagram.toConnectorUIModelArray();
    if (connectors == null || connectors.length == 0) {
      return 0;
    }
    Set<IConnectorUIModel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> seenIds = new HashSet<>();
    int count = 0;
    for (IConnectorUIModel connector : connectors) {
      if (connector == null || !visited.add(connector)) {
        continue;
      }
      String connectorId = support.sanitizePlain(connector.getId());
      if (connectorId.isEmpty() || seenIds.add(connectorId)) {
        count++;
      }
    }
    return count;
  }

  private void detachSubDiagramReferences(
      IProject project, IDiagramUIModel diagram, String diagramId) {
    Iterator<?> iterator = project.allLevelModelElementIterator();
    if (iterator == null) {
      return;
    }
    Set<IModelElement> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    while (iterator.hasNext()) {
      Object candidate = iterator.next();
      if (candidate instanceof IModelElement) {
        detachSubDiagramReferencesInSubtree((IModelElement) candidate, diagram, diagramId, visited);
      }
    }
  }

  private void detachSubDiagramReferencesInSubtree(
      IModelElement current,
      IDiagramUIModel diagram,
      String diagramId,
      Set<IModelElement> visited) {
    if (current == null || !visited.add(current)) {
      return;
    }
    IDiagramUIModel[] subDiagrams = current.toSubDiagramArray();
    if (subDiagrams != null) {
      for (IDiagramUIModel sub : subDiagrams) {
        if (sub == null) {
          continue;
        }
        if (sub == diagram
            || (!diagramId.isEmpty() && diagramId.equals(support.sanitizePlain(sub.getId())))) {
          current.removeSubDiagram(sub);
        }
      }
    }
    IModelElement[] children = current.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        detachSubDiagramReferencesInSubtree(child, diagram, diagramId, visited);
      }
    }
  }

  public static boolean isInteractionDiagram(IDiagramUIModel diagram) {
    return SequenceGeometrySupport.isInteractionDiagram(diagram);
  }

  public static boolean isInteractionParticipantShape(IDiagramElement element) {
    return SequenceGeometrySupport.isInteractionParticipantShape(element);
  }

  public static String interactionLayoutUnsupportedMessage() {
    return SequenceGeometrySupport.INTERACTION_LAYOUT_UNSUPPORTED_MESSAGE;
  }

  public static void removeDiagramElementView(IDiagramUIModel diagram, IDiagramElement target) {
    List<IDiagramElement> elementsBottomUp = new ArrayList<>();
    Set<IDiagramElement> visitedElements = Collections.newSetFromMap(new IdentityHashMap<>());
    if (!(target instanceof IConnectorUIModel)) {
      collectDiagramElementsBottomUp(target, elementsBottomUp, visitedElements);
    }

    List<IConnectorUIModel> connectorsToRemove = new ArrayList<>();
    Set<IDiagramElement> removedSet = Collections.newSetFromMap(new IdentityHashMap<>());
    removedSet.addAll(elementsBottomUp);

    Deque<IDiagramElement> queue = new ArrayDeque<>(elementsBottomUp);
    if (target instanceof IConnectorUIModel) {
      IConnectorUIModel targetConnector = (IConnectorUIModel) target;
      if (removedSet.add(targetConnector)) {
        connectorsToRemove.add(targetConnector);
        queue.add(targetConnector);
      }
    }

    IConnectorUIModel[] allDiagramConnectors = diagram.toConnectorUIModelArray();
    while (!queue.isEmpty()) {
      IDiagramElement current = queue.poll();
      enqueueAttachedConnectors(
          current.toFromConnectorArray(), removedSet, connectorsToRemove, queue);
      enqueueAttachedConnectors(
          current.toToConnectorArray(), removedSet, connectorsToRemove, queue);
      if (allDiagramConnectors != null) {
        for (IConnectorUIModel conn : allDiagramConnectors) {
          if (conn == null || removedSet.contains(conn)) {
            continue;
          }
          if (conn.getFromShape() == current
              || conn.getToShape() == current
              || conn.getFromConnector() == current
              || conn.getToConnector() == current) {
            if (removedSet.add(conn)) {
              connectorsToRemove.add(conn);
              queue.add(conn);
            }
          }
        }
      }
    }

    List<IDiagramElement> connectorChildrenBottomUp = new ArrayList<>();
    for (int i = connectorsToRemove.size() - 1; i >= 0; i--) {
      IShapeUIModel[] connChildren = connectorsToRemove.get(i).toChildArray();
      if (connChildren != null) {
        for (IShapeUIModel child : connChildren) {
          collectDiagramElementsBottomUp(child, connectorChildrenBottomUp, visitedElements);
        }
      }
    }

    for (IDiagramElement child : connectorChildrenBottomUp) {
      child.deleteViewOnly();
    }

    for (int i = connectorsToRemove.size() - 1; i >= 0; i--) {
      connectorsToRemove.get(i).deleteViewOnly();
    }

    for (IDiagramElement element : elementsBottomUp) {
      element.deleteViewOnly();
    }
  }

  private static void collectDiagramElementsBottomUp(
      IDiagramElement current, List<IDiagramElement> outBottomUp, Set<IDiagramElement> visited) {
    if (current == null || !visited.add(current)) {
      return;
    }
    IShapeUIModel[] children = current.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        collectDiagramElementsBottomUp(child, outBottomUp, visited);
      }
    }
    outBottomUp.add(current);
  }

  private static void enqueueAttachedConnectors(
      IConnectorUIModel[] connectors,
      Set<IDiagramElement> removedSet,
      List<IConnectorUIModel> connectorsToRemove,
      Deque<IDiagramElement> queue) {
    if (connectors == null) {
      return;
    }
    for (IConnectorUIModel connector : connectors) {
      if (connector != null && removedSet.add(connector)) {
        connectorsToRemove.add(connector);
        queue.add(connector);
      }
    }
  }

  private static LayoutOption$Orientation mapLayoutOrientation(String orientation) {
    switch (orientation) {
      case "top_to_bottom":
        return LayoutOption$Orientation.TopToBottom;
      case "left_to_right":
        return LayoutOption$Orientation.LeftToRight;
      case "bottom_to_top":
        return LayoutOption$Orientation.BottomToTop;
      case "right_to_left":
        return LayoutOption$Orientation.RightToLeft;
      default:
        throw new VpValidationException("Unsupported orientation: " + orientation);
    }
  }

  private static int mapLayoutConstant(String layoutType) {
    switch (layoutType) {
      case "hierarchical":
        return DiagramManager.LAYOUT_HIERARCHIC;
      case "orthogonal":
        return DiagramManager.LAYOUT_ORTHOGONAL;
      case "organic":
        return DiagramManager.LAYOUT_ORGANIC;
      case "circular":
        return DiagramManager.LAYOUT_CIRCULAR;
      case "tree":
        return DiagramManager.LAYOUT_TREE_STYLE;
      case "compact":
        return DiagramManager.LAYOUT_COMPACT;
      case "balloon_tree":
        return DiagramManager.LAYOUT_BALLOON_TREE;
      case "compact_tree":
        return DiagramManager.LAYOUT_COMPACT_TREE;
      case "directed_tree":
        return DiagramManager.LAYOUT_DIRECTED_TREE;
      case "hv_tree":
        return DiagramManager.LAYOUT_HORIZONTAL_VERTICAL_TREE;
      case "smart_organic":
        return DiagramManager.LAYOUT_SMART_ORGANIC_LAYOUT;
      default:
        throw new VpValidationException("Unsupported layoutType: " + layoutType);
    }
  }
}
