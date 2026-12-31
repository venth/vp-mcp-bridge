package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalActivitySpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalAttributeSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBpmnSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalComponentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalDeploymentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalInteger;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalOperationSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalRequirementSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStateMachineSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalString;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringList;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringMap;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalTestCaseSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readRequiredString;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveActivitySpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveAttributeSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveBpmnSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveComponentSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveOperationSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.substituteRef;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.createdRelationshipToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.elementDetailsToSnakeMap;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.TraceabilityService;
import io.github.venth.vpmcp.adapter.batch.BatchModels.CompensationAction;
import io.github.venth.vpmcp.adapter.batch.BatchModels.StepOutcome;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ElementSnapshot;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ShapeSnapshot;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.DiagramWriteDelegate;
import io.github.venth.vpmcp.adapter.write.SequenceGeometrySupport;
import io.github.venth.vpmcp.adapter.write.TraceabilityWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Phase 2 step dispatcher, execution, and rollback compensation for batch mutation steps. */
public final class BatchStepExecutor {

  private final VpWriteGateway gateway;
  private final VpWriteSupport support;
  private final TraceabilityWriteDelegate traceabilityWriteDelegate;
  private final BatchSnapshotManager snapshotManager;
  private final BatchDiagramStepExecutor diagramStepExecutor;

  public BatchStepExecutor(
      VpWriteGateway gateway,
      VpWriteSupport support,
      TraceabilityWriteDelegate traceabilityWriteDelegate,
      BatchSnapshotManager snapshotManager,
      BatchDiagramStepExecutor diagramStepExecutor) {
    this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.traceabilityWriteDelegate =
        Objects.requireNonNull(
            traceabilityWriteDelegate, "traceabilityWriteDelegate must not be null");
    this.snapshotManager =
        Objects.requireNonNull(snapshotManager, "snapshotManager must not be null");
    this.diagramStepExecutor =
        Objects.requireNonNull(diagramStepExecutor, "diagramStepExecutor must not be null");
  }

  public StepOutcome executeSingleStep(
      IProject project,
      int stepIndex,
      String op,
      Map<String, Object> params,
      Map<String, String> aliases) {
    switch (op) {
      case "create_diagram":
        return diagramStepExecutor.executeCreateDiagram(project, params);
      case "create_element":
        return executeCreateElement(project, params, aliases);
      case "update_element":
        return executeUpdateElement(project, stepIndex, params, aliases);
      case "add_node_to_diagram":
        return diagramStepExecutor.executeAddNodeToDiagram(project, params, aliases);
      case "update_diagram_element":
        return diagramStepExecutor.executeUpdateDiagramElement(project, params, aliases);
      case "create_relationship":
        return executeCreateRelationship(project, params, aliases);
      case "create_combined_fragment":
        return diagramStepExecutor.executeCreateCombinedFragment(project, params, aliases);
      case "link_subdiagram":
        return diagramStepExecutor.executeLinkSubdiagram(project, params, aliases);
      case "create_traceability_link":
        return executeCreateTraceabilityLink(project, params, aliases);
      case "layout_diagram":
        return diagramStepExecutor.executeLayoutDiagram(stepIndex, params, aliases);
      default:
        throw new VpValidationException("Unsupported batch operation: " + op);
    }
  }

  private StepOutcome executeCreateElement(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    CreateElementRequest req =
        new CreateElementRequest(
            readOptionalString(params, "model_type"),
            readOptionalString(params, "name"),
            substituteRef(readOptionalString(params, "parent_id"), aliases),
            readOptionalString(params, "documentation"),
            readOptionalStringList(params, "stereotypes"),
            resolveAttributeSpecRefs(readOptionalAttributeSpec(params, "attribute"), aliases),
            resolveOperationSpecRefs(readOptionalOperationSpec(params, "operation"), aliases),
            substituteRef(readOptionalString(params, "base_classifier_id"), aliases),
            resolveBpmnSpecRefs(readOptionalBpmnSpec(params, "bpmn"), aliases),
            resolveActivitySpecRefs(readOptionalActivitySpec(params, "activity"), aliases),
            readOptionalStateMachineSpec(params, "state_machine"),
            resolveComponentSpecRefs(readOptionalComponentSpec(params, "component"), aliases),
            readOptionalDeploymentSpec(params, "deployment"),
            readOptionalRequirementSpec(params, "requirement"),
            readOptionalTestCaseSpec(params, "test_case"));

    ElementDetailsDto created = gateway.createElement(req);
    String elementId = created.getId();

    CompensationAction comp =
        warnings -> {
          IModelElement elem = support.findModelElementById(project, elementId);
          if (elem != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  ActivityStateWriteDelegate.deleteBehavioralSubElements(elem);
                  elem.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(elementId, elementDetailsToSnakeMap(created), comp);
  }

  private StepOutcome executeUpdateElement(
      IProject project, int stepIndex, Map<String, Object> params, Map<String, String> aliases) {
    String elementId = substituteRef(readRequiredString(params, "element_id"), aliases);
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");
    List<String> addStereotypes = readOptionalStringList(params, "add_stereotypes");
    List<String> removeStereotypes = readOptionalStringList(params, "remove_stereotypes");
    Map<String, String> setTaggedValues = readOptionalStringMap(params, "set_tagged_values");
    List<String> removeTaggedValues = readOptionalStringList(params, "remove_tagged_values");
    AttributeSpec attr =
        resolveAttributeSpecRefs(readOptionalAttributeSpec(params, "attribute"), aliases);
    OperationSpec opSpec =
        resolveOperationSpecRefs(readOptionalOperationSpec(params, "operation"), aliases);
    String baseClassifierId =
        substituteRef(readOptionalString(params, "base_classifier_id"), aliases);
    BpmnElementSpec bpmn = resolveBpmnSpecRefs(readOptionalBpmnSpec(params, "bpmn"), aliases);
    ActivityElementSpec activity =
        resolveActivitySpecRefs(readOptionalActivitySpec(params, "activity"), aliases);
    StateMachineElementSpec stateMachine = readOptionalStateMachineSpec(params, "state_machine");
    ComponentElementSpec component =
        resolveComponentSpecRefs(readOptionalComponentSpec(params, "component"), aliases);
    DeploymentElementSpec deployment = readOptionalDeploymentSpec(params, "deployment");
    RequirementElementSpec requirement = readOptionalRequirementSpec(params, "requirement");
    TestCaseElementSpec testCase = readOptionalTestCaseSpec(params, "test_case");

    // Capture pre-update state for rollback.
    IModelElement existing = support.findModelElementById(project, elementId);
    ElementSnapshot snapshot =
        existing != null
            ? snapshotManager.captureElementSnapshot(
                existing,
                name != null,
                documentation != null,
                addStereotypes,
                removeStereotypes,
                setTaggedValues,
                removeTaggedValues,
                baseClassifierId != null,
                attr != null || opSpec != null || bpmn != null,
                activity != null,
                stateMachine != null,
                component != null,
                deployment != null,
                requirement != null,
                testCase != null)
            : null;

    ElementDetailsDto updated =
        gateway.updateElement(
            elementId,
            new UpdateElementRequest(
                name,
                documentation,
                addStereotypes,
                removeStereotypes,
                setTaggedValues,
                removeTaggedValues,
                attr,
                opSpec,
                baseClassifierId,
                bpmn,
                activity,
                stateMachine,
                component,
                deployment,
                requirement,
                testCase));

    CompensationAction comp =
        warnings -> {
          if (snapshot == null) {
            warnings.add(
                "Step "
                    + stepIndex
                    + " (update_element): pre-update snapshot unavailable for "
                    + elementId);
            return;
          }
          IModelElement elem = support.findModelElementById(project, elementId);
          if (elem != null) {
            snapshotManager.restoreElementSnapshot(project, elem, snapshot);
          }
          if (snapshot.hasComplexSubObjectUpdate()) {
            warnings.add(
                "Step "
                    + stepIndex
                    + " (update_element): basic element fields restored, but complex"
                    + " attribute/operation/bpmn mutations on "
                    + elementId
                    + " could not be fully reverted");
          }
        };
    return new StepOutcome(null, elementDetailsToSnakeMap(updated), comp);
  }

  private StepOutcome executeCreateRelationship(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String rawRelType = readOptionalString(params, "relationship_type");
    String normalizedRelType = CreateRelationshipRequest.normalizeRelationshipType(rawRelType);
    String diagramId = substituteRef(readOptionalString(params, "diagram_id"), aliases);
    Map<String, ShapeSnapshot> priorLifelineBounds =
        diagramId != null && "Message".equals(normalizedRelType)
            ? captureInteractionLifelineBounds(project, diagramId)
            : Map.of();

    CreateRelationshipRequest req =
        new CreateRelationshipRequest(
            rawRelType,
            substituteRef(readRequiredString(params, "from_id"), aliases),
            substituteRef(readRequiredString(params, "to_id"), aliases),
            readOptionalString(params, "name"),
            readOptionalString(params, "documentation"),
            readOptionalStringList(params, "stereotypes"),
            diagramId,
            substituteRef(readOptionalString(params, "from_shape_id"), aliases),
            substituteRef(readOptionalString(params, "to_shape_id"), aliases),
            readOptionalString(params, "message_kind"),
            substituteRef(readOptionalString(params, "operation_id"), aliases),
            readOptionalString(params, "guard"),
            resolveBpmnSpecRefs(readOptionalBpmnSpec(params, "bpmn"), aliases),
            resolveActivitySpecRefs(readOptionalActivitySpec(params, "activity"), aliases),
            readOptionalStateMachineSpec(params, "state_machine"),
            readOptionalInteger(params, "message_y"));

    CreatedRelationshipDto created = gateway.createRelationship(req);
    String relId = created.getId();
    String connectorId = created.getConnectorId();

    CompensationAction comp =
        warnings -> {
          if (diagramId != null) {
            IDiagramUIModel diagram = project.getDiagramById(diagramId);
            if (diagram != null) {
              if (connectorId != null) {
                IDiagramElement connector = support.findDiagramElementById(diagram, connectorId);
                if (connector != null) {
                  VpWriteSupport.inTransaction(
                      project,
                      () -> {
                        DiagramWriteDelegate.removeDiagramElementView(diagram, connector);
                        return null;
                      });
                }
              }
              if (!priorLifelineBounds.isEmpty()) {
                restoreInteractionLifelineBounds(project, diagram, priorLifelineBounds);
              }
            }
          }
          IModelElement rel = support.findModelElementById(project, relId);
          if (rel != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  if (rel instanceof IBPMessageFlow) {
                    IBPMessageFlow flow = (IBPMessageFlow) rel;
                    IBPMessage msg = flow.getMessage();
                    if (msg != null) {
                      flow.setMessage(null);
                      msg.delete();
                    }
                  }
                  ActivityStateWriteDelegate.deleteBehavioralSubElements(rel);
                  rel.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(relId, createdRelationshipToSnakeMap(created), comp);
  }

  private Map<String, ShapeSnapshot> captureInteractionLifelineBounds(
      IProject project, String diagramId) {
    IDiagramUIModel diagram = project.getDiagramById(diagramId);
    if (!DiagramWriteDelegate.isInteractionDiagram(diagram)) {
      return Map.of();
    }
    List<IShapeUIModel> participants = SequenceGeometrySupport.collectParticipantShapes(diagram);
    if (participants.isEmpty()) {
      return Map.of();
    }
    Map<String, ShapeSnapshot> snapshots = new LinkedHashMap<>();
    for (IShapeUIModel shape : participants) {
      String shapeId = support.sanitizePlain(shape.getId());
      if (shapeId.isEmpty() || snapshots.containsKey(shapeId)) {
        continue;
      }
      snapshots.put(
          shapeId, snapshotManager.captureShapeSnapshot(shape, true, false, false, false));
    }
    return snapshots;
  }

  private void restoreInteractionLifelineBounds(
      IProject project, IDiagramUIModel diagram, Map<String, ShapeSnapshot> priorLifelineBounds) {
    for (Map.Entry<String, ShapeSnapshot> entry : priorLifelineBounds.entrySet()) {
      IDiagramElement raw = support.findDiagramElementById(diagram, entry.getKey());
      if (!(raw instanceof IShapeUIModel)) {
        continue;
      }
      IShapeUIModel shape = (IShapeUIModel) raw;
      ShapeSnapshot snap = entry.getValue();
      if (shape.getX() != snap.oldX
          || shape.getY() != snap.oldY
          || shape.getWidth() != snap.oldWidth
          || shape.getHeight() != snap.oldHeight) {
        snapshotManager.restoreShapeSnapshot(project, shape, snap);
      }
    }
  }

  private StepOutcome executeCreateTraceabilityLink(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String sourceId = substituteRef(readRequiredString(params, "source_id"), aliases);
    String targetId = substituteRef(readRequiredString(params, "target_id"), aliases);
    String kind = readOptionalString(params, "kind");
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");

    CreateTraceabilityLinkResultDto res =
        gateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest(sourceId, targetId, kind, name, documentation));

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("created", res.isCreated());
    payload.put("already_exists", res.isAlreadyExists());
    payload.put("kind", res.getKind());
    payload.put("source_id", res.getSourceId());
    payload.put("target_id", res.getTargetId());
    if (res.getRelationshipId() != null) {
      payload.put("relationship_id", res.getRelationshipId());
    }

    String primaryId =
        TraceabilityService.KIND_TRACE.equals(res.getKind()) ? res.getRelationshipId() : null;

    CompensationAction comp = null;
    if (res.isCreated()) {
      if (TraceabilityService.KIND_TRANSIT.equals(res.getKind())) {
        comp =
            warnings -> {
              IModelElement source = support.findModelElementById(project, sourceId);
              IModelElement target = support.findModelElementById(project, targetId);
              if (source != null && target != null) {
                VpWriteSupport.inTransaction(
                    project,
                    () -> {
                      traceabilityWriteDelegate.removeTransitLink(
                          project, source, target, sourceId, targetId);
                      return null;
                    });
              }
            };
      } else if (res.getRelationshipId() != null) {
        String relId = res.getRelationshipId();
        comp =
            warnings -> {
              IModelElement rel = support.findModelElementById(project, relId);
              if (rel != null) {
                VpWriteSupport.inTransaction(
                    project,
                    () -> {
                      rel.delete();
                      return null;
                    });
              }
            };
      }
    }
    return new StepOutcome(primaryId, payload, comp);
  }
}
