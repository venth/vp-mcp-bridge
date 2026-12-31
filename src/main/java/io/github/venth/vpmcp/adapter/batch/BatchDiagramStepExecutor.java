package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readCoveredLifelineIds;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBoolean;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalInteger;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalOperands;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalString;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readRequiredString;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.substituteRef;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.createdCombinedFragmentToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.nodeDtoToSnakeMap;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.batch.BatchModels.CompensationAction;
import io.github.venth.vpmcp.adapter.batch.BatchModels.StepOutcome;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ShapeSnapshot;
import io.github.venth.vpmcp.adapter.write.DiagramWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpParentAttachmentSupport;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Phase 2 execution and rollback compensation for diagram-focused batch mutation steps. */
public final class BatchDiagramStepExecutor {

  private final VpWriteGateway gateway;
  private final VpWriteSupport support;
  private final BatchSnapshotManager snapshotManager;

  public BatchDiagramStepExecutor(
      VpWriteGateway gateway, VpWriteSupport support, BatchSnapshotManager snapshotManager) {
    this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.snapshotManager =
        Objects.requireNonNull(snapshotManager, "snapshotManager must not be null");
  }

  public StepOutcome executeCreateDiagram(IProject project, Map<String, Object> params) {
    DiagramSummary created =
        gateway.createDiagram(
            new CreateDiagramRequest(
                readOptionalString(params, "diagram_type"),
                readOptionalString(params, "name"),
                readOptionalString(params, "documentation")));
    String diagramId = created.getId();
    IDiagramUIModel createdDiagram = project.getDiagramById(diagramId);

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("id", created.getId());
    payload.put("name", created.getName());
    payload.put("type", created.getType());

    CompensationAction comp =
        warnings -> {
          IDiagramUIModel target =
              createdDiagram != null ? createdDiagram : project.getDiagramById(diagramId);
          if (target != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  target.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(diagramId, payload, comp);
  }

  public StepOutcome executeAddNodeToDiagram(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    String modelElementId = substituteRef(readRequiredString(params, "model_element_id"), aliases);
    Integer x = readOptionalInteger(params, "x");
    Integer y = readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    String parentDiagramElementId =
        substituteRef(readOptionalString(params, "parent_diagram_element_id"), aliases);
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    IDiagramUIModel diagramBefore = project.getDiagramById(diagramId);
    IModelElement modelElementBefore = support.findModelElementById(project, modelElementId);
    boolean attachedUnparentedToInteractionRootFrame =
        (parentDiagramElementId == null || parentDiagramElementId.isBlank())
            && diagramBefore instanceof IInteractionDiagramUIModel
            && (modelElementBefore instanceof IInteractionLifeLine
                || modelElementBefore instanceof IInteractionActor)
            && modelElementBefore.getParent() == null;

    NodeDto created =
        gateway.addDiagramNode(
            diagramId,
            new AddDiagramNodeRequest(
                modelElementId, x, y, width, height, parentDiagramElementId, collapsed, blackBox));
    String shapeId = created.getId();

    CompensationAction comp =
        warnings -> {
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            return;
          }
          IDiagramElement shape = support.findDiagramElementById(diagram, shapeId);
          if (shape == null && !attachedUnparentedToInteractionRootFrame) {
            return;
          }
          VpWriteSupport.inTransaction(
              project,
              () -> {
                if (attachedUnparentedToInteractionRootFrame
                    && diagram instanceof IInteractionDiagramUIModel) {
                  IModelElement targetElem =
                      shape != null && shape.getModelElement() != null
                          ? shape.getModelElement()
                          : support.findModelElementById(project, modelElementId);
                  detachFromInteractionRootFrame((IInteractionDiagramUIModel) diagram, targetElem);
                }
                if (shape != null) {
                  IDiagramElement parentShape =
                      shape instanceof IShapeUIModel ? ((IShapeUIModel) shape).getParent() : null;
                  if (parentShape != null) {
                    VpParentAttachmentSupport.syncDiagramContainment(
                        parentShape, null, shape.getModelElement());
                  }
                  DiagramWriteDelegate.removeDiagramElementView(diagram, shape);
                }
                return null;
              });
        };
    return new StepOutcome(shapeId, nodeDtoToSnakeMap(created), comp);
  }

  private static void detachFromInteractionRootFrame(
      IInteractionDiagramUIModel diagram, IModelElement element) {
    if (element == null) {
      return;
    }
    IFrame rootFrame = diagram.getRootFrame(false);
    if (rootFrame == null) {
      return;
    }
    IModelElement currentParent = element.getParent();
    if (currentParent == null) {
      return;
    }
    boolean sameParent =
        currentParent == rootFrame
            || (currentParent.getId() != null && currentParent.getId().equals(rootFrame.getId()));
    if (!sameParent) {
      return;
    }
    if (element instanceof IInteractionLifeLine) {
      rootFrame.removeInteractionLifeLine((IInteractionLifeLine) element);
    } else if (element instanceof IInteractionActor) {
      rootFrame.removeInteractionActor((IInteractionActor) element);
    }
  }

  public StepOutcome executeUpdateDiagramElement(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    String diagramElementId =
        substituteRef(readRequiredString(params, "diagram_element_id"), aliases);
    Integer x = readOptionalInteger(params, "x");
    Integer y = readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    boolean parentChangeRequested = params.containsKey("parent_diagram_element_id");
    String parentDiagramElementId =
        parentChangeRequested
            ? substituteRef(readOptionalString(params, "parent_diagram_element_id"), aliases)
            : null;
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    IDiagramUIModel diagramBefore = project.getDiagramById(diagramId);
    IDiagramElement rawBefore =
        diagramBefore != null
            ? support.findDiagramElementById(diagramBefore, diagramElementId)
            : null;
    ShapeSnapshot snapshot =
        rawBefore instanceof IShapeUIModel
            ? snapshotManager.captureShapeSnapshot(
                (IShapeUIModel) rawBefore,
                x != null || y != null || width != null || height != null,
                parentChangeRequested,
                collapsed != null,
                blackBox != null)
            : null;

    NodeDto updated =
        gateway.updateDiagramElement(
            diagramId,
            diagramElementId,
            new UpdateDiagramElementRequest(
                x,
                y,
                width,
                height,
                parentChangeRequested,
                parentDiagramElementId,
                collapsed,
                blackBox));

    CompensationAction comp =
        warnings -> {
          if (snapshot == null) {
            return;
          }
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            return;
          }
          IDiagramElement raw = support.findDiagramElementById(diagram, diagramElementId);
          if (!(raw instanceof IShapeUIModel)) {
            return;
          }
          snapshotManager.restoreShapeSnapshot(project, (IShapeUIModel) raw, snapshot);
        };
    return new StepOutcome(null, nodeDtoToSnakeMap(updated), comp);
  }

  public StepOutcome executeCreateCombinedFragment(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    List<String> rawLifelines = readCoveredLifelineIds(params);
    List<String> resolvedLifelines = new ArrayList<>(rawLifelines.size());
    for (String id : rawLifelines) {
      resolvedLifelines.add(substituteRef(id, aliases));
    }

    CreateCombinedFragmentRequest req =
        new CreateCombinedFragmentRequest(
            diagramId,
            readOptionalString(params, "name"),
            readOptionalString(params, "operator"),
            readOptionalOperands(params, "operands"),
            readOptionalInteger(params, "x"),
            readOptionalInteger(params, "y"),
            readOptionalInteger(params, "width"),
            readOptionalInteger(params, "height"),
            resolvedLifelines,
            readOptionalString(params, "documentation"));

    CreatedCombinedFragmentDto created = gateway.createCombinedFragment(req);
    String elementId = created.getElementId();
    String shapeId = created.getShapeId();

    CompensationAction comp =
        warnings -> {
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram != null && shapeId != null && !shapeId.isEmpty()) {
            IDiagramElement shape = support.findDiagramElementById(diagram, shapeId);
            if (shape != null) {
              VpWriteSupport.inTransaction(
                  project,
                  () -> {
                    DiagramWriteDelegate.removeDiagramElementView(diagram, shape);
                    return null;
                  });
            }
          }
          IModelElement fragment = support.findModelElementById(project, elementId);
          if (fragment != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  fragment.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(elementId, createdCombinedFragmentToSnakeMap(created), comp);
  }

  public StepOutcome executeLinkSubdiagram(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String elementId = substituteRef(readRequiredString(params, "element_id"), aliases);
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);

    SubdiagramLinkDto linked =
        gateway.linkSubdiagram(elementId, new LinkSubdiagramRequest(diagramId));

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("element_id", linked.getElementId());
    payload.put("diagram_id", linked.getDiagramId());
    payload.put("diagram_name", linked.getDiagramName());
    payload.put("diagram_type", linked.getDiagramType());
    payload.put("already_linked", linked.isAlreadyLinked());

    CompensationAction comp =
        linked.isAlreadyLinked()
            ? null
            : warnings -> {
              IModelElement elem = support.findModelElementById(project, elementId);
              IDiagramUIModel diag = project.getDiagramById(diagramId);
              if (elem != null && diag != null) {
                VpWriteSupport.inTransaction(
                    project,
                    () -> {
                      elem.removeSubDiagram(diag);
                      return null;
                    });
              }
            };
    return new StepOutcome(null, payload, comp);
  }

  public StepOutcome executeLayoutDiagram(
      int stepIndex, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    String layoutType = readOptionalString(params, "layout_type");
    String orientation = readOptionalString(params, "orientation");

    DiagramLayoutResultDto res =
        gateway.layoutDiagram(diagramId, new LayoutDiagramRequest(layoutType, orientation));

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("diagram_id", res.getDiagramId());
    payload.put("layout_type", res.getLayoutType());
    if (res.getOrientation() != null) {
      payload.put("orientation", res.getOrientation());
    }
    payload.put("element_count", res.getElementCount());

    CompensationAction comp =
        warnings ->
            warnings.add(
                "Step "
                    + stepIndex
                    + " (layout_diagram): automatic diagram layout on "
                    + diagramId
                    + " could not be reverted");
    return new StepOutcome(null, payload, comp);
  }
}
