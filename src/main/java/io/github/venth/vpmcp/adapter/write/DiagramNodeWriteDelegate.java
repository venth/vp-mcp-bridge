package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.IUseCase;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Objects;
import java.util.function.Supplier;

/** Diagram node placement, bounds update, reparenting, and auto-placement operations. */
public final class DiagramNodeWriteDelegate {

  private static final int AUTO_PLACE_PADDING = 40;
  private static final int DEFAULT_NODE_WIDTH = 140;
  private static final int DEFAULT_NODE_HEIGHT = 60;
  private static final int DEFAULT_REQUIREMENT_MIN_HEIGHT = 240;

  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final VpWriteSupport support;
  private final VpWriteDtoAssembler dtoAssembler;

  public DiagramNodeWriteDelegate(
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      VpWriteSupport support,
      VpWriteDtoAssembler dtoAssembler) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.dtoAssembler = Objects.requireNonNull(dtoAssembler, "dtoAssembler must not be null");
  }

  public NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    if (request == null) {
      throw new VpValidationException("Add diagram node request must not be null");
    }
    VpWriteSupport.requireValidId(request.getModelElementId(), "modelElementId");
    if (request.getWidth() != null && request.getWidth() <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (request.getHeight() != null && request.getHeight() <= 0) {
      throw new VpValidationException("height must be positive");
    }
    String parentDiagramElementId =
        VpWriteSupport.normalizeOptionalId(
            request.getParentDiagramElementId(), "parentDiagramElementId");

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          DiagramManager diagramManager = diagramManagerSupplier.get();

          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }
          IModelElement modelElement =
              support.findModelElementById(project, request.getModelElementId());
          if (modelElement == null) {
            throw new VpNotFoundException("Element not found: " + request.getModelElementId());
          }
          if (request.getCollapsed() != null && !(modelElement instanceof IBPSubProcess)) {
            throw new VpValidationException(
                "collapsed is only valid for BPSubProcess shapes, got: "
                    + support.sanitizePlain(modelElement.getModelType()));
          }
          if (request.getBlackBox() != null && !(modelElement instanceof IBPPool)) {
            throw new VpValidationException(
                "blackBox is only valid for BPPool shapes, got: "
                    + support.sanitizePlain(modelElement.getModelType()));
          }

          IShapeUIModel parentShape = null;
          if (parentDiagramElementId != null) {
            IDiagramElement rawParent =
                support.findDiagramElementById(diagram, parentDiagramElementId);
            if (rawParent == null) {
              throw new VpNotFoundException(
                  "Parent diagram element not found: " + parentDiagramElementId);
            }
            if (!(rawParent instanceof IShapeUIModel)) {
              throw new VpValidationException(
                  "parentDiagramElementId must reference a container shape diagram element");
            }
            parentShape = (IShapeUIModel) rawParent;
          }

          int autoX =
              computeAutoPlaceX(
                  diagram,
                  SequenceGeometrySupport.resolveAutoPlaceGap(
                      diagram, modelElement, AUTO_PLACE_PADDING));
          int autoY = AUTO_PLACE_PADDING;
          IShapeUIModel resolvedParentShape = parentShape;

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                IDiagramElement shape =
                    VpElementInstantiator.createShapeForModelElement(
                        diagramManager, diagram, modelElement);
                if (shape == null) {
                  throw new VpConflictException(
                      "Unable to place element "
                          + request.getModelElementId()
                          + " on diagram "
                          + diagramId);
                }
                if (request.getCollapsed() != null && !(shape instanceof IBPSubProcessUIModel)) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "collapsed is only valid for BPSubProcess shapes, got: "
                          + support.sanitizePlain(shape.getShapeType()));
                }
                if (request.getBlackBox() != null && !(shape instanceof IBPPoolUIModel)) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "blackBox is only valid for BPPool shapes, got: "
                          + support.sanitizePlain(shape.getShapeType()));
                }
                if (resolvedParentShape != null && !(shape instanceof IShapeUIModel)) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "Only shape diagram elements can be placed inside a container shape");
                }
                if (resolvedParentShape != null
                    && modelElement instanceof IRequirement
                    && resolvedParentShape.getModelElement() instanceof IUseCase) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "Requirement parent cannot be a UseCase; use an RQRefine relationship"
                          + " (UseCase -> Requirement) instead");
                }

                int finalX = request.getX() != null ? request.getX() : autoX;
                int finalY = request.getY() != null ? request.getY() : autoY;
                int finalW =
                    request.getWidth() != null
                        ? request.getWidth()
                        : (shape.getWidth() > 0 ? shape.getWidth() : DEFAULT_NODE_WIDTH);
                int finalH;
                if (request.getHeight() != null) {
                  finalH = request.getHeight();
                } else if (modelElement instanceof IRequirement) {
                  finalH = Math.max(shape.getHeight(), DEFAULT_REQUIREMENT_MIN_HEIGHT);
                } else {
                  finalH =
                      SequenceGeometrySupport.resolveParticipantDefaultHeight(
                          diagram, modelElement, shape, DEFAULT_NODE_HEIGHT);
                }

                if (resolvedParentShape != null) {
                  resolvedParentShape.addChild((IShapeUIModel) shape);
                  VpParentAttachmentSupport.syncDiagramContainment(
                      null, resolvedParentShape, modelElement);
                } else if (diagram instanceof IInteractionDiagramUIModel
                    && modelElement.getParent() == null) {
                  if (modelElement instanceof IInteractionLifeLine) {
                    IFrame rootFrame = ((IInteractionDiagramUIModel) diagram).getRootFrame(true);
                    if (rootFrame != null) {
                      rootFrame.addInteractionLifeLine((IInteractionLifeLine) modelElement);
                    }
                  } else if (modelElement instanceof IInteractionActor) {
                    IFrame rootFrame = ((IInteractionDiagramUIModel) diagram).getRootFrame(true);
                    if (rootFrame != null) {
                      rootFrame.addInteractionActor((IInteractionActor) modelElement);
                    }
                  }
                }
                shape.setBounds(finalX, finalY, finalW, finalH);

                if (request.getCollapsed() != null) {
                  ((IBPSubProcessUIModel) shape).setExpanded(!request.getCollapsed());
                }
                if (request.getBlackBox() != null) {
                  ((IBPPoolUIModel) shape)
                      .setBlackBox(
                          request.getBlackBox()
                              ? IBPPoolUIModel.BLACK_BOX_YES
                              : IBPPoolUIModel.BLACK_BOX_NO);
                }
                CaptionResetHelper.resetCaption(shape);

                String expectedParentId =
                    resolvedParentShape != null
                        ? support.sanitizePlain(resolvedParentShape.getId())
                        : null;
                return dtoAssembler.buildNodeDto(
                    diagram, shape, modelElement, finalX, finalY, finalW, finalH, expectedParentId);
              });
        });
  }

  public NodeDto updateDiagramElement(
      String diagramId, String diagramElementId, UpdateDiagramElementRequest request) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    VpWriteSupport.requireValidId(diagramElementId, "diagramElementId");
    if (request == null || !request.hasAnyMutation()) {
      throw new VpValidationException(
          "At least one field must be provided for diagram element update");
    }
    if (request.getWidth() != null && request.getWidth() <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (request.getHeight() != null && request.getHeight() <= 0) {
      throw new VpValidationException("height must be positive");
    }
    if (request.isParentChangeRequested() && !request.isDetachToRoot()) {
      VpWriteSupport.requireValidId(request.getParentDiagramElementId(), "parentDiagramElementId");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }
          IDiagramElement element = support.findDiagramElementById(diagram, diagramElementId);
          if (element == null) {
            throw new VpNotFoundException("Diagram element not found: " + diagramElementId);
          }
          if (!(element instanceof IShapeUIModel)) {
            throw new VpConflictException(
                "Only shape diagram elements can be updated; got: "
                    + support.sanitizePlain(element.getShapeType()));
          }
          IShapeUIModel shape = (IShapeUIModel) element;
          if (request.getCollapsed() != null && !(shape instanceof IBPSubProcessUIModel)) {
            throw new VpValidationException(
                "collapsed is only valid for BPSubProcess shapes, got: "
                    + support.sanitizePlain(shape.getShapeType()));
          }
          if (request.getBlackBox() != null && !(shape instanceof IBPPoolUIModel)) {
            throw new VpValidationException(
                "blackBox is only valid for BPPool shapes, got: "
                    + support.sanitizePlain(shape.getShapeType()));
          }

          IShapeUIModel targetParent = null;
          if (request.isParentChangeRequested() && !request.isDetachToRoot()) {
            IDiagramElement rawTargetParent =
                support.findDiagramElementById(diagram, request.getParentDiagramElementId());
            if (rawTargetParent == null) {
              throw new VpNotFoundException(
                  "Parent diagram element not found: " + request.getParentDiagramElementId());
            }
            if (!(rawTargetParent instanceof IShapeUIModel)) {
              throw new VpConflictException("Target parent must be a shape diagram element");
            }
            targetParent = (IShapeUIModel) rawTargetParent;
            if (targetParent == shape
                || diagramElementId.equals(support.sanitizePlain(targetParent.getId()))) {
              throw new VpConflictException("A diagram element cannot be its own parent");
            }
            if (support.wouldCreateReparentCycle(shape, diagramElementId, targetParent)) {
              throw new VpConflictException(
                  "Cannot reparent diagram element into its own descendant");
            }
            if (shape.getModelElement() instanceof IRequirement
                && targetParent.getModelElement() instanceof IUseCase) {
              throw new VpValidationException(
                  "Requirement parent cannot be a UseCase; use an RQRefine relationship"
                      + " (UseCase -> Requirement) instead");
            }
          }

          boolean hasBoundsUpdate =
              request.getX() != null
                  || request.getY() != null
                  || request.getWidth() != null
                  || request.getHeight() != null;
          IShapeUIModel resolvedTargetParent = targetParent;

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                int finalX = request.getX() != null ? request.getX() : shape.getX();
                int finalY = request.getY() != null ? request.getY() : shape.getY();
                int finalW = request.getWidth() != null ? request.getWidth() : shape.getWidth();
                int finalH = request.getHeight() != null ? request.getHeight() : shape.getHeight();

                if (hasBoundsUpdate) {
                  shape.setBounds(finalX, finalY, finalW, finalH);
                }

                if (request.isParentChangeRequested()) {
                  IDiagramElement currentParent = shape.getParent();
                  if (request.isDetachToRoot()) {
                    if (currentParent != null) {
                      currentParent.removeChild(shape);
                    }
                    VpParentAttachmentSupport.syncDiagramContainment(
                        currentParent, null, shape.getModelElement());
                  } else if (resolvedTargetParent != null) {
                    if (currentParent != null && currentParent != resolvedTargetParent) {
                      currentParent.removeChild(shape);
                    }
                    if (currentParent != resolvedTargetParent) {
                      resolvedTargetParent.addChild(shape);
                    }
                    VpParentAttachmentSupport.syncDiagramContainment(
                        currentParent, resolvedTargetParent, shape.getModelElement());
                  }
                }

                if (hasBoundsUpdate && request.isParentChangeRequested()) {
                  shape.setBounds(finalX, finalY, finalW, finalH);
                }
                if (request.getCollapsed() != null) {
                  ((IBPSubProcessUIModel) shape).setExpanded(!request.getCollapsed());
                }
                if (request.getBlackBox() != null) {
                  ((IBPPoolUIModel) shape)
                      .setBlackBox(
                          request.getBlackBox()
                              ? IBPPoolUIModel.BLACK_BOX_YES
                              : IBPPoolUIModel.BLACK_BOX_NO);
                }
                CaptionResetHelper.resetCaption(shape);

                String expectedParentId = null;
                if (request.isParentChangeRequested()) {
                  expectedParentId =
                      request.isDetachToRoot()
                          ? ""
                          : support.sanitizePlain(resolvedTargetParent.getId());
                }
                return dtoAssembler.buildUpdatedNodeDto(
                    diagram, shape, finalX, finalY, finalW, finalH, expectedParentId);
              });
        });
  }

  private static int computeAutoPlaceX(IDiagramUIModel diagram, int gap) {
    IShapeUIModel[] shapes = diagram.toShapeUIModelArray();
    if (shapes == null || shapes.length == 0) {
      return AUTO_PLACE_PADDING;
    }
    boolean foundAny = false;
    int maxRight = Integer.MIN_VALUE;
    for (IShapeUIModel shape : shapes) {
      if (shape == null) {
        continue;
      }
      foundAny = true;
      int right = shape.getX() + Math.max(shape.getWidth(), 0);
      if (right > maxRight) {
        maxRight = right;
      }
    }
    return foundAny ? maxRight + gap : AUTO_PLACE_PADDING;
  }
}
