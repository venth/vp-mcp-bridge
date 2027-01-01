package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.ITransition2;
import io.github.venth.vpmcp.adapter.DeploymentDetailExtractor;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.adapter.VpRelationshipDirection;
import io.github.venth.vpmcp.adapter.write.SequenceGeometrySupport.MessageRoutingPlan;
import io.github.venth.vpmcp.adapter.write.SequenceGeometrySupport.ShapeBoundsSnapshot;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    Integer messageY = request.getMessageY();
    boolean hasMessageOnlyOptions = messageKind != null || operationId != null;
    boolean hasMessageOptions =
        hasMessageOnlyOptions || (guard != null && "Message".equals(relType));
    if (hasMessageOnlyOptions && !"Message".equals(relType)) {
      throw new VpValidationException(
          "messageKind and operationId are only valid when relationshipType is Message");
    }
    if (messageY != null) {
      if (!"Message".equals(relType)) {
        throw new VpValidationException(
            "messageY (message_y) is only valid when relationshipType is Message, got: "
                + relType
                + ". Suggested action: omit message_y for non-Message relationships or set"
                + " relationship_type to Message.");
      }
      if (messageY < 0) {
        throw new VpValidationException(
            "messageY (message_y) must be >= 0, got: "
                + messageY
                + ". Suggested action: pass a non-negative Y coordinate or omit message_y for"
                + " automatic vertical stacking.");
      }
      if (diagramId == null) {
        throw new VpValidationException(
            "messageY (message_y) requires diagramId referencing an InteractionDiagram. Suggested"
                + " action: pass diagram_id for an InteractionDiagram or omit message_y.");
      }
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
          if ("Generalization".equals(relType)) {
            guardAgainstGeneralizationCycle(
                fromElement, toElement, request.getFromId(), request.getToId());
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
            if (messageY != null && !SequenceGeometrySupport.isInteractionDiagram(diagram)) {
              throw new VpValidationException(
                  "messageY (message_y) is only supported on InteractionDiagram, got: "
                      + support.sanitizePlain(diagram.getType())
                      + ". Suggested action: omit message_y for non-sequence diagrams or target an"
                      + " InteractionDiagram.");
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
                  boolean routeSequenceMessage =
                      "Message".equals(relType)
                          && SequenceGeometrySupport.isInteractionDiagram(resolvedDiagram);
                  MessageRoutingPlan routingPlan =
                      routeSequenceMessage
                          ? SequenceGeometrySupport.planMessageRouting(
                              resolvedDiagram, resolvedFromShape, resolvedToShape, messageY)
                          : null;
                  List<ShapeBoundsSnapshot> extendedLifelines =
                      routingPlan != null
                          ? SequenceGeometrySupport.extendLifelinesToBottom(
                              resolvedDiagram,
                              resolvedFromShape,
                              resolvedToShape,
                              routingPlan.bottomMessageY)
                          : List.of();
                  IDiagramElement connector;
                  try {
                    java.awt.Point[] connectorPoints =
                        routingPlan != null
                            ? routingPlan.points
                            : (BpmnConnectorGeometrySupport.isBpmnDiagram(resolvedDiagram)
                                ? BpmnConnectorGeometrySupport.planDirectWaypoints(
                                    resolvedFromShape, resolvedToShape)
                                : null);
                    connector =
                        VpRelationshipDirection.createConnector(
                            resolvedDiagramManager,
                            resolvedDiagram,
                            rel,
                            resolvedFromShape,
                            resolvedToShape,
                            connectorPoints);
                  } catch (RuntimeException ex) {
                    SequenceGeometrySupport.restoreShapeBounds(extendedLifelines);
                    VpWriteSupport.deleteOrphanRelationship(rel, ex);
                    throw ex;
                  }
                  if (connector == null) {
                    SequenceGeometrySupport.restoreShapeBounds(extendedLifelines);
                    VpConflictException conflict =
                        new VpConflictException(
                            "Unable to create connector on diagram " + diagramId);
                    VpWriteSupport.deleteOrphanRelationship(rel, conflict);
                    throw conflict;
                  }
                  if (routingPlan != null) {
                    SequenceGeometrySupport.extendLifelinesAfterConnectorIfNeeded(
                        resolvedDiagram,
                        resolvedFromShape,
                        resolvedToShape,
                        connector,
                        routingPlan.bottomMessageY);
                  }
                  CaptionResetHelper.resetCaption(connector);
                  connectorId = support.sanitizePlain(connector.getId());
                }

                return dtoAssembler.buildCreatedRelationshipDto(
                    project, rel, relType, fromElement, toElement, diagramId, connectorId);
              });
        });
  }

  private void guardAgainstGeneralizationCycle(
      IModelElement fromElement, IModelElement toElement, String fromId, String toId) {
    String canonicalFromId = resolveElementId(fromElement, fromId);
    String canonicalToId = resolveElementId(toElement, toId);
    String fromLabel = formatElementLabel(fromElement, canonicalFromId);
    String toLabel = formatElementLabel(toElement, canonicalToId);

    if (isSameElement(fromElement, canonicalFromId, toElement, canonicalToId)) {
      String cyclePath = fromLabel + " -> " + fromLabel;
      throw buildGeneralizationCycleConflict(fromLabel, toLabel, cyclePath);
    }

    Deque<IModelElement> queue = new ArrayDeque<>();
    Set<IModelElement> visitedInstances = Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> visitedIds = new HashSet<>();
    Map<IModelElement, IModelElement> parentByNode = new IdentityHashMap<>();

    visitedInstances.add(toElement);
    if (!canonicalToId.isEmpty()) {
      visitedIds.add(canonicalToId);
    }
    queue.add(toElement);

    while (!queue.isEmpty()) {
      IModelElement current = queue.poll();
      ISimpleRelationship[] outgoing = VpRelationshipDirection.outgoingGeneralizations(current);
      if (outgoing == null) {
        continue;
      }
      for (ISimpleRelationship rel : outgoing) {
        if (!(rel instanceof IGeneralization)) {
          continue;
        }
        IModelElement next = VpRelationshipDirection.generalizationTarget((IGeneralization) rel);
        if (next == null) {
          continue;
        }
        String nextId = resolveElementId(next, "");
        if (isSameElement(next, nextId, fromElement, canonicalFromId)) {
          String cyclePath =
              reconstructGeneralizationCyclePath(
                  fromElement, canonicalFromId, toElement, current, parentByNode);
          throw buildGeneralizationCycleConflict(fromLabel, toLabel, cyclePath);
        }
        boolean alreadyVisited =
            !visitedInstances.add(next) || (!nextId.isEmpty() && !visitedIds.add(nextId));
        if (!alreadyVisited) {
          parentByNode.put(next, current);
          queue.add(next);
        }
      }
    }
  }

  private String reconstructGeneralizationCyclePath(
      IModelElement fromElement,
      String canonicalFromId,
      IModelElement toElement,
      IModelElement lastBeforeFrom,
      Map<IModelElement, IModelElement> parentByNode) {
    List<String> chainFromTo = new ArrayList<>();
    IModelElement cursor = lastBeforeFrom;
    Set<IModelElement> guard = Collections.newSetFromMap(new IdentityHashMap<>());
    while (cursor != null && guard.add(cursor)) {
      chainFromTo.add(formatElementLabel(cursor, resolveElementId(cursor, "")));
      if (cursor == toElement) {
        break;
      }
      cursor = parentByNode.get(cursor);
    }
    Collections.reverse(chainFromTo);
    String fromLabel = formatElementLabel(fromElement, canonicalFromId);
    List<String> fullPath = new ArrayList<>(chainFromTo.size() + 2);
    fullPath.add(fromLabel);
    fullPath.addAll(chainFromTo);
    fullPath.add(fromLabel);
    return String.join(" -> ", fullPath);
  }

  public static String buildGeneralizationCycleConflictMessage(
      String fromLabel, String toLabel, String cyclePath) {
    return "Cyclic Generalization rejected: adding "
        + fromLabel
        + " -> "
        + toLabel
        + " would create inheritance cycle "
        + cyclePath
        + ". Cyclic inheritance violates UML acyclic generalization semantics and triggers an"
        + " unrecoverable StackOverflowError and zombie Generalization relationships in Visual"
        + " Paradigm 18.1. Suggested action: inspect existing Generalization links via"
        + " vp_get_element, remove or reverse the conflicting Generalization, or model the"
        + " relationship via Association or Dependency (composition/delegation) instead.";
  }

  private VpConflictException buildGeneralizationCycleConflict(
      String fromLabel, String toLabel, String cyclePath) {
    return new VpConflictException(
        buildGeneralizationCycleConflictMessage(fromLabel, toLabel, cyclePath));
  }

  private boolean isSameElement(
      IModelElement first, String firstId, IModelElement second, String secondId) {
    if (first == second) {
      return true;
    }
    return !firstId.isEmpty() && firstId.equals(secondId);
  }

  private String resolveElementId(IModelElement element, String fallbackId) {
    String id = element != null ? support.sanitizePlain(element.getId()) : "";
    if (!id.isEmpty()) {
      return id;
    }
    return fallbackId != null ? support.sanitizePlain(fallbackId) : "";
  }

  private String formatElementLabel(IModelElement element, String canonicalId) {
    String name = element != null ? support.sanitizePlain(element.getName()) : "";
    if (!name.isEmpty() && !canonicalId.isEmpty()) {
      return name + " (" + canonicalId + ")";
    }
    if (!name.isEmpty()) {
      return name;
    }
    return !canonicalId.isEmpty() ? canonicalId : "<unnamed>";
  }
}
