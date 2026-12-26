package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.ITransition2;
import io.github.venth.vpmcp.adapter.DeploymentDetailExtractor;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Objects;
import java.util.function.Supplier;

/** Create write operations for Visual Paradigm relationships and diagram connectors. */
public final class RelationshipWriteDelegate {

  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final Supplier<VpModelElementFactory> factorySupplier;
  private final VpWriteSupport support;
  private final VpWriteDtoAssembler dtoAssembler;
  private final BpmnWriteValidator bpmnWriteValidator;

  public RelationshipWriteDelegate(
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      Supplier<VpModelElementFactory> factorySupplier,
      VpWriteSupport support,
      VpWriteDtoAssembler dtoAssembler,
      BpmnWriteValidator bpmnWriteValidator) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
    this.factorySupplier =
        Objects.requireNonNull(factorySupplier, "factorySupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.dtoAssembler = Objects.requireNonNull(dtoAssembler, "dtoAssembler must not be null");
    this.bpmnWriteValidator =
        Objects.requireNonNull(bpmnWriteValidator, "bpmnWriteValidator must not be null");
  }

  public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
    if (request == null) {
      throw new VpValidationException("Create relationship request must not be null");
    }
    String relType =
        CreateRelationshipRequest.normalizeRelationshipType(request.getRelationshipType());
    if (relType == null || !VpElementInstantiator.ALLOWED_RELATIONSHIP_TYPES.contains(relType)) {
      throw new VpValidationException(
          "Unsupported relationshipType: " + request.getRelationshipType());
    }
    VpWriteSupport.requireValidId(request.getFromId(), "fromId");
    VpWriteSupport.requireValidId(request.getToId(), "toId");
    VpWriteSupport.validateOptionalName(request.getName());
    VpWriteSupport.validateOptionalDocumentation(request.getDocumentation());
    VpWriteSupport.validateNonBlankList(request.getStereotypes(), "stereotypes");

    String diagramId = VpWriteSupport.normalizeOptionalId(request.getDiagramId(), "diagramId");
    String fromShapeId =
        VpWriteSupport.normalizeOptionalId(request.getFromShapeId(), "fromShapeId");
    String toShapeId = VpWriteSupport.normalizeOptionalId(request.getToShapeId(), "toShapeId");
    if ((fromShapeId != null || toShapeId != null) && diagramId == null) {
      throw new VpValidationException("fromShapeId and toShapeId require diagramId");
    }

    String messageKind = request.getMessageKind();
    String operationId = request.getOperationId();
    String guard = request.getGuard();
    boolean hasMessageOnlyOptions = messageKind != null || operationId != null;
    boolean hasMessageOptions =
        hasMessageOnlyOptions || (guard != null && "Message".equals(relType));
    if (hasMessageOnlyOptions && !"Message".equals(relType)) {
      throw new VpValidationException(
          "messageKind and operationId are only valid when relationshipType is Message");
    }
    if (guard != null
        && !"Message".equals(relType)
        && !"ControlFlow".equals(relType)
        && !"ObjectFlow".equals(relType)
        && !"Transition2".equals(relType)) {
      throw new VpValidationException(
          "guard is only valid for Message, ControlFlow, ObjectFlow, and Transition2, got: "
              + relType);
    }
    if (messageKind != null && !CreateRelationshipRequest.isSupportedMessageKind(messageKind)) {
      throw new VpValidationException("Unsupported messageKind: " + messageKind);
    }
    String effectiveMessageKind = messageKind != null ? messageKind : "synch";
    if (operationId != null) {
      VpWriteSupport.requireValidId(operationId, "operationId");
      if (!"synch".equals(effectiveMessageKind) && !"asynch".equals(effectiveMessageKind)) {
        throw new VpValidationException(
            "operationId is only supported for 'synch' and 'asynch' messageKind, got: "
                + effectiveMessageKind);
      }
    }

    BpmnElementSpec bpmnSpec = request.getBpmn();
    if (bpmnSpec != null) {
      BpmnWriteValidator.validateBpmnSpecForRelationshipType(bpmnSpec, relType);
    }
    ActivityElementSpec activitySpec = request.getActivity();
    if (activitySpec != null) {
      ActivityStateWriteDelegate.validateActivitySpecForRelationshipType(activitySpec, relType);
    }
    StateMachineElementSpec stateMachineSpec = request.getStateMachine();
    if (stateMachineSpec != null) {
      ActivityStateWriteDelegate.validateStateMachineSpecForRelationshipType(
          stateMachineSpec, relType);
    }
    if (guard != null
        && activitySpec != null
        && activitySpec.getGuard() != null
        && !guard.equals(activitySpec.getGuard())) {
      throw new VpValidationException(
          "Top-level guard conflicts with activity.guard; specify one consistent guard value");
    }
    if (guard != null
        && stateMachineSpec != null
        && stateMachineSpec.getGuard() != null
        && !guard.equals(stateMachineSpec.getGuard())) {
      throw new VpValidationException(
          "Top-level guard conflicts with stateMachine.guard; specify one consistent guard value");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IModelElement fromElement = support.findModelElementById(project, request.getFromId());
          if (fromElement == null) {
            throw new VpNotFoundException("Source element not found: " + request.getFromId());
          }
          IModelElement toElement = support.findModelElementById(project, request.getToId());
          if (toElement == null) {
            throw new VpNotFoundException("Target element not found: " + request.getToId());
          }
          if ("BPSequenceFlow".equals(relType)) {
            bpmnWriteValidator.validateSequenceFlowEndpoints(fromElement, toElement);
          } else if ("BPMessageFlow".equals(relType)) {
            bpmnWriteValidator.validateMessageFlowEndpoints(fromElement, toElement);
          }
          if (fromElement instanceof INoChildrenNoRelationshipBaseModelElement) {
            throw new VpConflictException(
                "Source element cannot participate in relationships: "
                    + support.sanitizePlain(fromElement.getModelType()));
          }
          if (toElement instanceof INoChildrenNoRelationshipBaseModelElement) {
            throw new VpConflictException(
                "Target element cannot participate in relationships: "
                    + support.sanitizePlain(toElement.getModelType()));
          }

          IOperation resolvedOperation = null;
          if (operationId != null) {
            IModelElement opCandidate = support.findModelElementById(project, operationId);
            if (opCandidate == null) {
              throw new VpNotFoundException("Operation not found: " + operationId);
            }
            if (!(opCandidate instanceof IOperation)) {
              throw new VpValidationException(
                  "operationId must reference an Operation, got: "
                      + support.sanitizePlain(opCandidate.getModelType()));
            }
            resolvedOperation = (IOperation) opCandidate;
          }

          IDiagramUIModel diagram = null;
          IDiagramElement fromShape = null;
          IDiagramElement toShape = null;
          DiagramManager diagramManager = null;

          if (diagramId != null) {
            diagramManager = diagramManagerSupplier.get();
            diagram = project.getDiagramById(diagramId);
            if (diagram == null) {
              throw new VpNotFoundException("Diagram not found: " + diagramId);
            }
            fromShape =
                support.resolveEndpointShape(diagram, request.getFromId(), fromShapeId, "from");
            toShape = support.resolveEndpointShape(diagram, request.getToId(), toShapeId, "to");
          }

          VpModelElementFactory factory = factorySupplier.get();
          IDiagramUIModel resolvedDiagram = diagram;
          IDiagramElement resolvedFromShape = fromShape;
          IDiagramElement resolvedToShape = toShape;
          DiagramManager resolvedDiagramManager = diagramManager;
          IOperation finalOperation = resolvedOperation;

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                IRelationship rel = VpElementInstantiator.instantiateRelationship(factory, relType);
                support.attachRelationshipEndpoints(
                    rel, relType, fromElement, toElement, request.getFromId(), request.getToId());
                if (request.getName() != null) {
                  rel.setName(request.getName());
                }
                if (request.getDocumentation() != null) {
                  rel.setDocumentation(request.getDocumentation());
                  rel.setHTMLDocumentation("");
                }
                for (String stereotype : request.getStereotypes()) {
                  if (!rel.hasStereotype(stereotype)) {
                    rel.addStereotype(stereotype);
                  }
                }
                if ("Manifestation".equals(relType)
                    && !rel.hasStereotype(DeploymentDetailExtractor.MANIFEST_STEREOTYPE)) {
                  rel.addStereotype(DeploymentDetailExtractor.MANIFEST_STEREOTYPE);
                }
                if (hasMessageOptions && rel instanceof IMessage) {
                  RichUmlWriteDelegate.applyMessageOptions(
                      (IMessage) rel, effectiveMessageKind, finalOperation, guard, factory);
                }
                if (bpmnSpec != null && rel instanceof IBPSequenceFlow) {
                  BpmnWriteApplier.applyBpmnSequenceFlowSpec((IBPSequenceFlow) rel, bpmnSpec);
                } else if (bpmnSpec != null && rel instanceof IBPMessageFlow) {
                  BpmnWriteApplier.applyBpmnMessageFlowSpec(
                      (IBPMessageFlow) rel, bpmnSpec, factory);
                }
                String effectiveActivityGuard =
                    activitySpec != null && activitySpec.getGuard() != null
                        ? activitySpec.getGuard()
                        : (("ControlFlow".equals(relType) || "ObjectFlow".equals(relType))
                            ? guard
                            : null);
                if (effectiveActivityGuard != null) {
                  ActivityStateWriteDelegate.applyActivityFlowGuard(
                      rel, effectiveActivityGuard, factory);
                }
                if (rel instanceof ITransition2 && (stateMachineSpec != null || guard != null)) {
                  StateMachineElementSpec effectiveSmSpec =
                      ActivityStateWriteDelegate.mergeTransitionGuard(stateMachineSpec, guard);
                  ActivityStateWriteDelegate.applyStateMachineTransitionSpec(
                      (ITransition2) rel, effectiveSmSpec, factory);
                }

                String connectorId = null;
                if (resolvedDiagram != null) {
                  IDiagramElement connector =
                      resolvedDiagramManager.createConnector(
                          resolvedDiagram, rel, resolvedFromShape, resolvedToShape, null);
                  if (connector == null) {
                    throw new VpConflictException(
                        "Unable to create connector on diagram " + diagramId);
                  }
                  CaptionResetHelper.resetCaption(connector);
                  connectorId = support.sanitizePlain(connector.getId());
                }

                return dtoAssembler.buildCreatedRelationshipDto(
                    project, rel, relType, fromElement, toElement, diagramId, connectorId);
              });
        });
  }
}
