package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Error;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalActivitySpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBpmnSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalInteger;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStateMachineSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalString;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringList;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readRequiredString;

import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.TraceabilityService;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.DiagramWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpElementInstantiator;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Phase 1 upfront validation for {@code create_relationship} and {@code create_traceability_link}
 * batch steps.
 */
public final class BatchRelationshipStepValidator {

  private final VpWriteSupport support;
  private final BatchRefResolver refResolver;
  private final BatchHierarchyValidator hierarchyValidator;
  private final BpmnWriteValidator bpmnWriteValidator;
  private final BatchGeneralizationCycleGuard generalizationCycleGuard;

  public BatchRelationshipStepValidator(
      VpWriteSupport support,
      BatchRefResolver refResolver,
      BatchHierarchyValidator hierarchyValidator,
      BpmnWriteValidator bpmnWriteValidator) {
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.refResolver = Objects.requireNonNull(refResolver, "refResolver must not be null");
    this.hierarchyValidator =
        Objects.requireNonNull(hierarchyValidator, "hierarchyValidator must not be null");
    this.bpmnWriteValidator =
        Objects.requireNonNull(bpmnWriteValidator, "bpmnWriteValidator must not be null");
    this.generalizationCycleGuard = new BatchGeneralizationCycleGuard(support);
  }

  public AliasMeta validateCreateRelationship(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      Map<String, List<String>> pendingGeneralizations,
      boolean dryRun) {
    String rawRelType = readOptionalString(params, "relationship_type");
    String relType = CreateRelationshipRequest.normalizeRelationshipType(rawRelType);
    if (relType == null || !VpElementInstantiator.ALLOWED_RELATIONSHIP_TYPES.contains(relType)) {
      throw new VpValidationException("Unsupported relationship_type: " + rawRelType);
    }

    String fromId = readRequiredString(params, "from_id");
    String toId = readRequiredString(params, "to_id");
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");
    List<String> stereotypes = readOptionalStringList(params, "stereotypes");
    String diagramId = readOptionalString(params, "diagram_id");
    String fromShapeId = readOptionalString(params, "from_shape_id");
    String toShapeId = readOptionalString(params, "to_shape_id");
    String messageKind = readOptionalString(params, "message_kind");
    String operationId = readOptionalString(params, "operation_id");
    String guard = readOptionalString(params, "guard");
    Integer messageY = readOptionalInteger(params, "message_y");
    BpmnElementSpec bpmnSpec = readOptionalBpmnSpec(params, "bpmn");
    ActivityElementSpec activitySpec = readOptionalActivitySpec(params, "activity");
    StateMachineElementSpec stateMachineSpec =
        readOptionalStateMachineSpec(params, "state_machine");

    VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
    VpWriteSupport.validateNonBlankList(stereotypes, "stereotypes");

    boolean hasDiagramId = diagramId != null && !diagramId.isBlank();
    boolean hasFromShapeId = fromShapeId != null && !fromShapeId.isBlank();
    boolean hasToShapeId = toShapeId != null && !toShapeId.isBlank();
    if ((hasFromShapeId || hasToShapeId) && !hasDiagramId) {
      throw new VpValidationException("from_shape_id and to_shape_id require diagram_id");
    }

    boolean hasMessageOnlyOptions = messageKind != null || operationId != null;
    if (hasMessageOnlyOptions && !"Message".equals(relType)) {
      throw new VpValidationException(
          "message_kind and operation_id are only valid when relationship_type is Message");
    }
    if (messageY != null) {
      if (!"Message".equals(relType)) {
        throw new VpValidationException(
            "message_y is only valid when relationship_type is Message, got: "
                + relType
                + ". Suggested action: omit message_y for non-Message relationships or set"
                + " relationship_type to Message.");
      }
      if (messageY < 0) {
        throw new VpValidationException(
            "message_y must be >= 0, got: "
                + messageY
                + ". Suggested action: pass a non-negative Y coordinate or omit message_y for"
                + " automatic vertical stacking.");
      }
      if (!hasDiagramId) {
        throw new VpValidationException(
            "message_y requires diagram_id referencing an InteractionDiagram. Suggested action:"
                + " pass diagram_id for an InteractionDiagram or omit message_y.");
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
      throw new VpValidationException("Unsupported message_kind: " + messageKind);
    }
    String effectiveMessageKind = messageKind != null ? messageKind : "synch";
    if (operationId != null && !operationId.isBlank()) {
      if (!"synch".equals(effectiveMessageKind) && !"asynch".equals(effectiveMessageKind)) {
        throw new VpValidationException(
            "operation_id is only supported for 'synch' and 'asynch' message_kind, got: "
                + effectiveMessageKind);
      }
      ResolvedRef opRef =
          refResolver.resolveAndCheckRef(
              operationId.trim(),
              "operation_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (opRef.isAliasRef()) {
        if (!"Operation".equals(opRef.aliasMeta().modelOrDiagramType())) {
          throw new VpValidationException(
              "operation_id must reference an Operation, got: "
                  + opRef.aliasMeta().modelOrDiagramType());
        }
      } else {
        IModelElement opElem = support.findModelElementById(project, opRef.literalId());
        if (opElem == null) {
          throw new VpNotFoundException("Operation not found: " + opRef.literalId());
        }
        if (!(opElem instanceof IOperation)) {
          throw new VpValidationException(
              "operation_id must reference an Operation, got: "
                  + support.sanitizePlain(opElem.getModelType()));
        }
      }
    }

    if (bpmnSpec != null) {
      BpmnWriteValidator.validateBpmnSpecForRelationshipType(bpmnSpec, relType);
    }
    if (activitySpec != null) {
      ActivityStateWriteDelegate.validateActivitySpecForRelationshipType(activitySpec, relType);
    }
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
          "Top-level guard conflicts with state_machine.guard; specify one consistent guard value");
    }

    ResolvedRef fromRef =
        refResolver.resolveAndCheckRef(
            fromId,
            "from_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    ResolvedRef toRef =
        refResolver.resolveAndCheckRef(
            toId,
            "to_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);

    IModelElement literalFrom = null;
    if (!fromRef.isAliasRef()) {
      literalFrom = support.findModelElementById(project, fromRef.literalId());
      if (literalFrom == null) {
        throw new VpNotFoundException("Source element not found: " + fromRef.literalId());
      }
      if (literalFrom instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Source element cannot participate in relationships: "
                + support.sanitizePlain(literalFrom.getModelType()));
      }
    }
    IModelElement literalTo = null;
    if (!toRef.isAliasRef()) {
      literalTo = support.findModelElementById(project, toRef.literalId());
      if (literalTo == null) {
        throw new VpNotFoundException("Target element not found: " + toRef.literalId());
      }
      if (literalTo instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Target element cannot participate in relationships: "
                + support.sanitizePlain(literalTo.getModelType()));
      }
    }

    if ("BPSequenceFlow".equals(relType)) {
      if (literalFrom != null && literalTo != null) {
        bpmnWriteValidator.validateSequenceFlowEndpoints(literalFrom, literalTo);
      } else {
        hierarchyValidator.validateFlowEndpointType(
            "from_id", fromRef, literalFrom, BatchHierarchyValidator.BPMN_FLOW_NODE_MODEL_TYPES);
        hierarchyValidator.validateFlowEndpointType(
            "to_id", toRef, literalTo, BatchHierarchyValidator.BPMN_FLOW_NODE_MODEL_TYPES);
      }
    } else if ("BPMessageFlow".equals(relType)) {
      if (literalFrom != null && literalTo != null) {
        bpmnWriteValidator.validateMessageFlowEndpoints(literalFrom, literalTo);
      } else {
        hierarchyValidator.validateFlowEndpointType(
            "from_id",
            fromRef,
            literalFrom,
            BatchHierarchyValidator.BPMN_MESSAGE_ENDPOINT_MODEL_TYPES);
        hierarchyValidator.validateFlowEndpointType(
            "to_id", toRef, literalTo, BatchHierarchyValidator.BPMN_MESSAGE_ENDPOINT_MODEL_TYPES);
      }
    }

    if ("Generalization".equals(relType)) {
      generalizationCycleGuard.guardAgainstCycle(
          project,
          fromRef,
          literalFrom,
          toRef,
          literalTo,
          declared,
          pendingGeneralizations,
          stepIndex,
          op,
          dryRun);
    }

    if (hasDiagramId) {
      ResolvedRef diagRef =
          refResolver.resolveAndCheckRef(
              diagramId.trim(),
              "diagram_id",
              EnumSet.of(BatchAliasKind.DIAGRAM),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      IDiagramUIModel literalDiagram = null;
      if (diagRef.isAliasRef()) {
        if (messageY != null
            && !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(
                diagRef.aliasMeta().modelOrDiagramType())) {
          throw new VpValidationException(
              "message_y is only supported on InteractionDiagram, got: "
                  + diagRef.aliasMeta().modelOrDiagramType()
                  + ". Suggested action: omit message_y for non-sequence diagrams or target an"
                  + " InteractionDiagram.");
        }
      } else {
        literalDiagram = project.getDiagramById(diagRef.literalId());
        if (literalDiagram == null) {
          throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
        }
        if (messageY != null && !DiagramWriteDelegate.isInteractionDiagram(literalDiagram)) {
          throw new VpValidationException(
              "message_y is only supported on InteractionDiagram, got: "
                  + support.sanitizePlain(literalDiagram.getType())
                  + ". Suggested action: omit message_y for non-sequence diagrams or target an"
                  + " InteractionDiagram.");
        }
      }
      String canonicalDiagKey = diagRef.canonicalKey();
      if (hasFromShapeId) {
        refResolver.validateDiagramElementRef(
            literalDiagram,
            canonicalDiagKey,
            fromShapeId.trim(),
            "from_shape_id",
            false,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
      if (hasToShapeId) {
        refResolver.validateDiagramElementRef(
            literalDiagram,
            canonicalDiagKey,
            toShapeId.trim(),
            "to_shape_id",
            false,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
    }

    return new AliasMeta(BatchAliasKind.RELATIONSHIP, relType, null);
  }

  public AliasMeta validateCreateTraceabilityLink(
      IProject project,
      Map<String, Object> params,
      String alias,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String sourceId = readRequiredString(params, "source_id");
    String targetId = readRequiredString(params, "target_id");
    String rawKind = readOptionalString(params, "kind");
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");

    String kind = TraceabilityService.normalizeLinkKind(rawKind);
    if (TraceabilityService.KIND_TRANSIT.equals(kind)) {
      if (alias != null) {
        throw phase1Error(
            "invalid_alias",
            "Alias is not allowed on create_traceability_link with kind='transit'",
            stepIndex,
            op,
            dryRun);
      }
      if (name != null && !name.isEmpty()) {
        throw new VpValidationException(
            "name is not supported for 'transit' links (VP Model Transitor does not support link"
                + " names)");
      }
      if (documentation != null && !documentation.isEmpty()) {
        throw new VpValidationException(
            "documentation is not supported for 'transit' links (VP Model Transitor does not"
                + " support link documentation)");
      }
    } else {
      VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
    }

    ResolvedRef sourceRef =
        refResolver.resolveAndCheckRef(
            sourceId,
            "source_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    ResolvedRef targetRef =
        refResolver.resolveAndCheckRef(
            targetId,
            "target_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);

    if (sourceRef.canonicalKey().equals(targetRef.canonicalKey())) {
      throw new VpValidationException(
          "Self-referencing traceability links are not allowed (source_id == target_id)");
    }

    if (!sourceRef.isAliasRef()) {
      IModelElement source = support.findModelElementById(project, sourceRef.literalId());
      if (source == null) {
        throw new VpNotFoundException("Source element not found: " + sourceRef.literalId());
      }
      if (TraceabilityService.KIND_TRACE.equals(kind)
          && source instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Source element cannot participate in trace relationships: "
                + support.sanitizePlain(source.getModelType()));
      }
    }
    if (!targetRef.isAliasRef()) {
      IModelElement target = support.findModelElementById(project, targetRef.literalId());
      if (target == null) {
        throw new VpNotFoundException("Target element not found: " + targetRef.literalId());
      }
      if (TraceabilityService.KIND_TRACE.equals(kind)
          && target instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Target element cannot participate in trace relationships: "
                + support.sanitizePlain(target.getModelType()));
      }
    }

    return TraceabilityService.KIND_TRACE.equals(kind)
        ? new AliasMeta(BatchAliasKind.RELATIONSHIP, "Dependency", null)
        : null;
  }
}
