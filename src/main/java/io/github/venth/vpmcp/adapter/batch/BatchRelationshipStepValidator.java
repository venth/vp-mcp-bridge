package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Conflict;
import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Error;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalActivitySpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBpmnSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStateMachineSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalString;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringList;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readRequiredString;

import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.ISimpleRelationship;
import io.github.venth.vpmcp.adapter.TraceabilityService;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.RelationshipWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpElementInstantiator;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Phase 1 upfront validation for {@code create_relationship} and {@code create_traceability_link}
 * batch steps.
 */
public final class BatchRelationshipStepValidator {

  private final VpWriteSupport support;
  private final BatchRefResolver refResolver;
  private final BatchHierarchyValidator hierarchyValidator;
  private final BpmnWriteValidator bpmnWriteValidator;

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
      guardAgainstGeneralizationCycleInBatch(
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
      if (!diagRef.isAliasRef()) {
        literalDiagram = project.getDiagramById(diagRef.literalId());
        if (literalDiagram == null) {
          throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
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

  private void guardAgainstGeneralizationCycleInBatch(
      IProject project,
      ResolvedRef fromRef,
      IModelElement literalFrom,
      ResolvedRef toRef,
      IModelElement literalTo,
      Map<String, AliasMeta> declared,
      Map<String, List<String>> pendingGeneralizations,
      int stepIndex,
      String op,
      boolean dryRun) {
    String fromKey = resolveBatchNodeKey(fromRef, literalFrom);
    String toKey = resolveBatchNodeKey(toRef, literalTo);
    Map<String, IModelElement> elementCache = new HashMap<>();
    if (literalFrom != null) {
      elementCache.put(fromKey, literalFrom);
    }
    if (literalTo != null) {
      elementCache.put(toKey, literalTo);
    }

    String fromLabel = formatBatchNodeLabel(project, fromKey, elementCache, declared);
    String toLabel = formatBatchNodeLabel(project, toKey, elementCache, declared);

    if (fromKey.equals(toKey) || (literalFrom != null && literalFrom == literalTo)) {
      String cyclePath = fromLabel + " -> " + fromLabel;
      throw phase1Conflict(
          RelationshipWriteDelegate.buildGeneralizationCycleConflictMessage(
              fromLabel, toLabel, cyclePath),
          stepIndex,
          op,
          dryRun);
    }

    Deque<String> queue = new ArrayDeque<>();
    Set<String> visited = new HashSet<>();
    Map<String, String> parentByKey = new LinkedHashMap<>();
    visited.add(toKey);
    queue.add(toKey);

    while (!queue.isEmpty()) {
      String currentKey = queue.poll();
      List<String> neighbors = new ArrayList<>();

      List<String> pendingTargets = pendingGeneralizations.get(currentKey);
      if (pendingTargets != null) {
        neighbors.addAll(pendingTargets);
      }

      if (currentKey.startsWith("id:")) {
        IModelElement currentElem = resolveCachedElement(project, currentKey, elementCache);
        if (currentElem != null) {
          ISimpleRelationship[] outgoing = currentElem.toFromRelationshipArray();
          if (outgoing != null) {
            for (ISimpleRelationship rel : outgoing) {
              if (!(rel instanceof IGeneralization)) {
                continue;
              }
              IModelElement next = rel.getTo();
              if (next == null) {
                continue;
              }
              String nextId = support.sanitizePlain(next.getId());
              if (!nextId.isEmpty()) {
                String nextKey = "id:" + nextId;
                elementCache.putIfAbsent(nextKey, next);
                neighbors.add(nextKey);
              }
            }
          }
        }
      }

      for (String nextKey : neighbors) {
        if (nextKey.equals(fromKey)) {
          String cyclePath =
              reconstructBatchCyclePath(
                  project, fromKey, toKey, currentKey, parentByKey, elementCache, declared);
          throw phase1Conflict(
              RelationshipWriteDelegate.buildGeneralizationCycleConflictMessage(
                  fromLabel, toLabel, cyclePath),
              stepIndex,
              op,
              dryRun);
        }
        if (visited.add(nextKey)) {
          parentByKey.put(nextKey, currentKey);
          queue.add(nextKey);
        }
      }
    }

    pendingGeneralizations.computeIfAbsent(fromKey, k -> new ArrayList<>()).add(toKey);
  }

  private String resolveBatchNodeKey(ResolvedRef ref, IModelElement literal) {
    if (ref.isAliasRef()) {
      return ref.canonicalKey();
    }
    String id = literal != null ? support.sanitizePlain(literal.getId()) : "";
    return "id:" + (!id.isEmpty() ? id : support.sanitizePlain(ref.literalId()));
  }

  private IModelElement resolveCachedElement(
      IProject project, String key, Map<String, IModelElement> elementCache) {
    if (elementCache.containsKey(key)) {
      return elementCache.get(key);
    }
    IModelElement found = support.findModelElementById(project, key.substring(3));
    elementCache.put(key, found);
    return found;
  }

  private String reconstructBatchCyclePath(
      IProject project,
      String fromKey,
      String toKey,
      String lastBeforeFrom,
      Map<String, String> parentByKey,
      Map<String, IModelElement> elementCache,
      Map<String, AliasMeta> declared) {
    List<String> chainFromTo = new ArrayList<>();
    String cursor = lastBeforeFrom;
    Set<String> guard = new HashSet<>();
    while (cursor != null && guard.add(cursor)) {
      chainFromTo.add(formatBatchNodeLabel(project, cursor, elementCache, declared));
      if (cursor.equals(toKey)) {
        break;
      }
      cursor = parentByKey.get(cursor);
    }
    Collections.reverse(chainFromTo);
    String fromLabel = formatBatchNodeLabel(project, fromKey, elementCache, declared);
    List<String> fullPath = new ArrayList<>(chainFromTo.size() + 2);
    fullPath.add(fromLabel);
    fullPath.addAll(chainFromTo);
    fullPath.add(fromLabel);
    return String.join(" -> ", fullPath);
  }

  private String formatBatchNodeLabel(
      IProject project,
      String key,
      Map<String, IModelElement> elementCache,
      Map<String, AliasMeta> declared) {
    if (key.startsWith("$ref:")) {
      String alias = key.substring(5);
      AliasMeta meta = declared.get(alias);
      String name =
          meta != null && meta.displayName() != null
              ? support.sanitizePlain(meta.displayName())
              : "";
      return !name.isEmpty() ? name + " (" + key + ")" : key;
    }
    if (key.startsWith("id:")) {
      String id = key.substring(3);
      IModelElement el = resolveCachedElement(project, key, elementCache);
      String name = el != null ? support.sanitizePlain(el.getName()) : "";
      if (!name.isEmpty() && !id.isEmpty()) {
        return name + " (" + id + ")";
      }
      if (!name.isEmpty()) {
        return name;
      }
      return !id.isEmpty() ? id : "<unnamed>";
    }
    return key;
  }
}
