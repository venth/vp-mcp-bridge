package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenBaseModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import com.vp.plugin.model.ITransition2;
import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BatchErrorResponse;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.BatchOperationResultDto;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandDto;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterDto;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseNodeSummaryDto;
import io.github.venth.vpmcp.domain.TestCaseStepDto;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

final class BatchMutationExecutor {

  private static final String REF_PLACEHOLDER_ID = "ref-placeholder";
  private static final Set<String> TYPE_CAPABLE_MODEL_TYPES =
      Set.of("Class", "Interface", "DataType", "Component", "Actor");
  private static final Set<String> BOUNDARY_HOST_MODEL_TYPES =
      Set.of("BPTask", "BPSubProcess", "BPCallActivity");
  private static final Set<String> BPMN_FLOW_NODE_MODEL_TYPES =
      Set.of(
          "BPTask",
          "BPSubProcess",
          "BPCallActivity",
          "BPStartEvent",
          "BPIntermediateEvent",
          "BPEndEvent",
          "BPGateway");
  private static final Set<String> BPMN_MESSAGE_ENDPOINT_MODEL_TYPES =
      Set.of(
          "BPPool",
          "BPTask",
          "BPSubProcess",
          "BPCallActivity",
          "BPStartEvent",
          "BPIntermediateEvent",
          "BPEndEvent");
  private static final Set<String> NO_CHILDREN_MODEL_TYPES =
      Set.of(
          "Attribute",
          "Operation",
          "NOTE",
          "BPStartEvent",
          "BPIntermediateEvent",
          "BPEndEvent",
          "BPGateway",
          "InitialNode",
          "ActivityFinalNode",
          "FlowFinalNode",
          "DecisionNode",
          "MergeNode",
          "ForkNode",
          "JoinNode",
          "ObjectNode",
          "InitialPseudoState",
          "Choice",
          "Junction",
          "ShallowHistory",
          "DeepHistory",
          "Terminate",
          "Fork",
          "Join");

  private final VpWriteApiGateway gateway;

  BatchMutationExecutor(VpWriteApiGateway gateway) {
    this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
  }

  BatchMutateResultDto execute(BatchMutateRequest request) {
    if (request == null) {
      throw phase1Error("invalid_batch", "Batch request must not be null", null, null, false);
    }
    boolean dryRun = request.isDryRun();
    List<BatchOperationRequest> operations = request.getOperations();
    if (operations == null || operations.isEmpty()) {
      throw phase1Error(
          "invalid_batch", "operations must contain between 1 and 100 entries", null, null, dryRun);
    }
    if (operations.size() > BatchMutateRequest.MAX_OPERATIONS) {
      throw phase1Error(
          "invalid_batch",
          "operations exceeds maximum batch size of "
              + BatchMutateRequest.MAX_OPERATIONS
              + " (got "
              + operations.size()
              + ")",
          null,
          null,
          dryRun);
    }

    // Pre-scan declared aliases across all steps to produce clear forward/self reference messages.
    Map<String, Integer> allDeclaredAliasSteps = new LinkedHashMap<>();
    for (int i = 0; i < operations.size(); i++) {
      BatchOperationRequest step = operations.get(i);
      if (step != null && step.getAlias() != null && !step.getAlias().isEmpty()) {
        allDeclaredAliasSteps.putIfAbsent(step.getAlias(), i);
      }
    }

    return gateway.supplyOnEdt(
        () -> {
          IProject project = gateway.requireActiveProject();

          // Phase 1: Full read-only validation against live VP project (zero mutations).
          validateAllSteps(project, operations, allDeclaredAliasSteps, dryRun);

          if (dryRun) {
            return new BatchMutateResultDto(
                true, true, operations.size(), 0, Collections.emptyMap(), List.of());
          }

          // Phase 2: Sequential single-EDT execution with reverse compensation journal.
          return executeAllSteps(project, operations);
        });
  }

  private void validateAllSteps(
      IProject project,
      List<BatchOperationRequest> operations,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    Map<String, AliasMeta> declared = new LinkedHashMap<>();

    for (int i = 0; i < operations.size(); i++) {
      BatchOperationRequest step = operations.get(i);
      if (step == null) {
        throw phase1Error("invalid_batch", "Step must not be null", i, null, dryRun);
      }
      String op = step.getOp();
      if (op == null || op.isBlank()) {
        throw phase1Error("invalid_batch", "Step 'op' is required", i, op, dryRun);
      }
      if (BatchMutateRequest.EXPLICITLY_DISALLOWED_OPS.contains(op)) {
        throw phase1Error(
            "disallowed_operation",
            "Operation '"
                + op
                + "' is explicitly disallowed inside vp_batch_mutate; invoke its standalone tool"
                + " instead",
            i,
            op,
            dryRun);
      }
      if (!BatchMutateRequest.ALLOWED_OPS.contains(op)) {
        throw phase1Error(
            "disallowed_operation", "Unsupported batch operation: " + op, i, op, dryRun);
      }
      Map<String, Object> params = step.getParams();
      if (params == null) {
        throw phase1Error(
            "validation_error", "Field 'params' is required and must be an object", i, op, dryRun);
      }

      String alias = step.getAlias();
      if (alias != null) {
        if (!BatchMutateRequest.ALIAS_PATTERN.matcher(alias).matches()) {
          throw phase1Error(
              "invalid_alias",
              "Alias '" + alias + "' must match ^[A-Za-z][A-Za-z0-9_-]{0,63}$",
              i,
              op,
              dryRun);
        }
        if (declared.containsKey(alias)) {
          throw phase1Error("invalid_alias", "Duplicate alias: " + alias, i, op, dryRun);
        }
      }

      AliasMeta produced =
          validateStep(project, i, op, alias, params, declared, allDeclaredAliasSteps, dryRun);

      if (alias != null) {
        if (produced == null) {
          throw phase1Error(
              "invalid_alias",
              "Alias '" + alias + "' is not allowed on operation '" + op + "'",
              i,
              op,
              dryRun);
        }
        declared.put(alias, produced);
      }
    }
  }

  private AliasMeta validateStep(
      IProject project,
      int stepIndex,
      String op,
      String alias,
      Map<String, Object> params,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    try {
      switch (op) {
        case "create_diagram":
          return validateCreateDiagram(params, stepIndex, op, dryRun);
        case "create_element":
          return validateCreateElement(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "update_element":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'update_element'",
                stepIndex,
                op,
                dryRun);
          }
          validateUpdateElement(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        case "add_node_to_diagram":
          return validateAddNodeToDiagram(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "update_diagram_element":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'update_diagram_element'",
                stepIndex,
                op,
                dryRun);
          }
          validateUpdateDiagramElement(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        case "create_relationship":
          return validateCreateRelationship(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "create_combined_fragment":
          return validateCreateCombinedFragment(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "link_subdiagram":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'link_subdiagram'",
                stepIndex,
                op,
                dryRun);
          }
          validateLinkSubdiagram(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        case "create_traceability_link":
          return validateCreateTraceabilityLink(
              project, params, alias, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "layout_diagram":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'layout_diagram'",
                stepIndex,
                op,
                dryRun);
          }
          validateLayoutDiagram(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        default:
          throw phase1Error(
              "disallowed_operation", "Unsupported batch operation: " + op, stepIndex, op, dryRun);
      }
    } catch (VpBatchExecutionException e) {
      throw e;
    } catch (VpNotFoundException e) {
      throw phase1Error("not_found", e.getMessage(), stepIndex, op, dryRun);
    } catch (VpValidationException | VpConflictException e) {
      throw phase1Error("validation_error", e.getMessage(), stepIndex, op, dryRun);
    }
  }

  private AliasMeta validateCreateDiagram(
      Map<String, Object> params, int stepIndex, String op, boolean dryRun) {
    String diagramType = readOptionalString(params, "diagram_type");
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");

    String normalized = CreateDiagramRequest.normalizeDiagramType(diagramType);
    if (!CreateDiagramRequest.isSupportedDiagramType(normalized)) {
      throw phase1Error(
          "validation_error", "Unsupported diagram_type: " + diagramType, stepIndex, op, dryRun);
    }
    if (name == null || name.isBlank()) {
      throw phase1Error("validation_error", "name is required", stepIndex, op, dryRun);
    }
    VpWriteApiGateway.validateOptionalName(name);
    VpWriteApiGateway.validateOptionalDocumentation(documentation);
    return new AliasMeta(BatchAliasKind.DIAGRAM, normalized, null);
  }

  private AliasMeta validateCreateElement(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String rawModelType = readOptionalString(params, "model_type");
    String normalizedType = VpWriteApiGateway.normalizeElementType(rawModelType);
    String name = readOptionalString(params, "name");
    String parentId = readOptionalString(params, "parent_id");
    String documentation = readOptionalString(params, "documentation");
    List<String> stereotypes = readOptionalStringList(params, "stereotypes");
    AttributeSpec rawAttr = readOptionalAttributeSpec(params, "attribute");
    OperationSpec rawOp = readOptionalOperationSpec(params, "operation");
    String rawBaseClassifierId = readOptionalString(params, "base_classifier_id");
    BpmnElementSpec rawBpmn = readOptionalBpmnSpec(params, "bpmn");
    ActivityElementSpec rawActivity = readOptionalActivitySpec(params, "activity");
    StateMachineElementSpec rawStateMachine = readOptionalStateMachineSpec(params, "state_machine");
    ComponentElementSpec rawComponent = readOptionalComponentSpec(params, "component");
    DeploymentElementSpec rawDeployment = readOptionalDeploymentSpec(params, "deployment");
    RequirementElementSpec rawRequirement = readOptionalRequirementSpec(params, "requirement");
    TestCaseElementSpec rawTestCase = readOptionalTestCaseSpec(params, "test_case");

    VpWriteApiGateway.validateOptionalName(name);
    VpWriteApiGateway.validateOptionalDocumentation(documentation);
    VpWriteApiGateway.validateNonBlankList(stereotypes, "stereotypes");

    if (rawAttr != null && !"Attribute".equals(normalizedType)) {
      throw new VpValidationException(
          "attribute payload is only valid when model_type is Attribute");
    }
    if (rawOp != null && !"Operation".equals(normalizedType)) {
      throw new VpValidationException(
          "operation payload is only valid when model_type is Operation");
    }
    if (rawBaseClassifierId != null && !"InteractionLifeLine".equals(normalizedType)) {
      throw new VpValidationException(
          "base_classifier_id is only valid when model_type is InteractionLifeLine");
    }

    validateAttributeSpecWithRefs(
        project, rawAttr, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    validateOperationSpecWithRefs(
        project, rawOp, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    validateBaseClassifierRef(
        project,
        rawBaseClassifierId,
        false,
        stepIndex,
        op,
        declared,
        allDeclaredAliasSteps,
        dryRun);
    validateBpmnSpecWithRefs(
        project,
        rawBpmn,
        normalizedType,
        null,
        false,
        stepIndex,
        op,
        declared,
        allDeclaredAliasSteps,
        dryRun);
    validateActivitySpecWithRefs(
        project,
        rawActivity,
        normalizedType,
        null,
        false,
        stepIndex,
        op,
        declared,
        allDeclaredAliasSteps,
        dryRun);
    VpWriteApiGateway.validateStateMachineSpecForModelType(rawStateMachine, normalizedType);
    validateComponentSpecWithRefs(
        project,
        rawComponent,
        normalizedType,
        null,
        stepIndex,
        op,
        declared,
        allDeclaredAliasSteps,
        dryRun);
    VpWriteApiGateway.validateDeploymentSpecForModelType(rawDeployment, normalizedType);
    VpWriteApiGateway.validateRequirementSpecForModelType(rawRequirement, normalizedType);
    validateTestCaseSpecWithRefs(
        project,
        rawTestCase,
        normalizedType,
        null,
        false,
        stepIndex,
        op,
        declared,
        allDeclaredAliasSteps,
        dryRun);

    boolean requiresUmlTypedParent =
        "Attribute".equals(normalizedType) || "Operation".equals(normalizedType);
    boolean isBpmnLane = "BPLane".equals(normalizedType);
    boolean isBpmnFlowNode =
        "BPTask".equals(normalizedType)
            || "BPSubProcess".equals(normalizedType)
            || "BPStartEvent".equals(normalizedType)
            || "BPIntermediateEvent".equals(normalizedType)
            || "BPEndEvent".equals(normalizedType)
            || "BPGateway".equals(normalizedType);

    String attachedToId = rawBpmn != null ? rawBpmn.getAttachedToId() : null;
    String normalizedParentId = parentId != null && !parentId.isBlank() ? parentId.trim() : null;
    if ("BPIntermediateEvent".equals(normalizedType)
        && normalizedParentId != null
        && attachedToId != null
        && !attachedToId.isEmpty()
        && !normalizedParentId.equals(attachedToId)) {
      throw new VpValidationException(
          "parent_id and bpmn.attached_to_id must not specify different elements");
    }
    if ((requiresUmlTypedParent || isBpmnLane) && normalizedParentId == null) {
      throw new VpValidationException("parent_id is required for " + normalizedType);
    }

    if (normalizedParentId != null && (attachedToId == null || attachedToId.isEmpty())) {
      ResolvedRef parentRef =
          resolveAndCheckRef(
              normalizedParentId,
              "parent_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (parentRef.isAliasRef()) {
        String parentType = parentRef.aliasMeta.modelOrDiagramType;
        validateParentTypeCompatibility(
            normalizedType, parentType, requiresUmlTypedParent, isBpmnLane, isBpmnFlowNode);
      } else {
        IModelElement parent = gateway.findModelElementById(project, parentRef.literalId);
        if (parent == null) {
          throw new VpNotFoundException("Parent element not found: " + parentRef.literalId);
        }
        validateLiteralParentCompatibility(
            normalizedType, parent, requiresUmlTypedParent, isBpmnLane, isBpmnFlowNode);
      }
    }

    return new AliasMeta(BatchAliasKind.ELEMENT, normalizedType, null);
  }

  private void validateUpdateElement(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String elementId = readRequiredString(params, "element_id");
    ResolvedRef targetRef =
        resolveAndCheckRef(
            elementId,
            "element_id",
            EnumSet.of(BatchAliasKind.ELEMENT, BatchAliasKind.RELATIONSHIP),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);

    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");
    List<String> addStereotypes = readOptionalStringList(params, "add_stereotypes");
    List<String> removeStereotypes = readOptionalStringList(params, "remove_stereotypes");
    Map<String, String> setTaggedValues = readOptionalStringMap(params, "set_tagged_values");
    List<String> removeTaggedValues = readOptionalStringList(params, "remove_tagged_values");
    AttributeSpec rawAttr = readOptionalAttributeSpec(params, "attribute");
    OperationSpec rawOp = readOptionalOperationSpec(params, "operation");
    String rawBaseClassifierId = readOptionalString(params, "base_classifier_id");
    BpmnElementSpec rawBpmn = readOptionalBpmnSpec(params, "bpmn");
    ActivityElementSpec rawActivity = readOptionalActivitySpec(params, "activity");
    StateMachineElementSpec rawStateMachine = readOptionalStateMachineSpec(params, "state_machine");
    ComponentElementSpec rawComponent = readOptionalComponentSpec(params, "component");
    DeploymentElementSpec rawDeployment = readOptionalDeploymentSpec(params, "deployment");
    RequirementElementSpec rawRequirement = readOptionalRequirementSpec(params, "requirement");
    TestCaseElementSpec rawTestCase = readOptionalTestCaseSpec(params, "test_case");

    UpdateElementRequest probe =
        new UpdateElementRequest(
            name,
            documentation,
            addStereotypes,
            removeStereotypes,
            setTaggedValues,
            removeTaggedValues,
            rawAttr,
            rawOp,
            rawBaseClassifierId,
            rawBpmn,
            rawActivity,
            rawStateMachine,
            rawComponent,
            rawDeployment,
            rawRequirement,
            rawTestCase);
    if (!probe.hasAnyMutation()) {
      throw new VpValidationException("At least one field must be provided for update");
    }

    VpWriteApiGateway.validateOptionalName(name);
    VpWriteApiGateway.validateOptionalDocumentation(documentation);
    VpWriteApiGateway.validateNonBlankList(addStereotypes, "add_stereotypes");
    VpWriteApiGateway.validateNonBlankList(removeStereotypes, "remove_stereotypes");
    VpWriteApiGateway.validateTaggedValues(setTaggedValues);
    VpWriteApiGateway.validateNonBlankList(removeTaggedValues, "remove_tagged_values");
    validateAttributeSpecWithRefs(
        project, rawAttr, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    validateOperationSpecWithRefs(
        project, rawOp, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    validateBaseClassifierRef(
        project, rawBaseClassifierId, true, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);

    if (targetRef.isAliasRef()) {
      String targetType = targetRef.aliasMeta.modelOrDiagramType;
      if (rawAttr != null && !"Attribute".equals(targetType)) {
        throw new VpValidationException(
            "attribute payload is only valid for Attribute elements, got: " + targetType);
      }
      if (rawOp != null && !"Operation".equals(targetType)) {
        throw new VpValidationException(
            "operation payload is only valid for Operation elements, got: " + targetType);
      }
      if (rawBaseClassifierId != null && !"InteractionLifeLine".equals(targetType)) {
        throw new VpValidationException(
            "base_classifier_id is only valid for InteractionLifeLine elements, got: "
                + targetType);
      }
      if (rawBpmn != null) {
        validateBpmnSpecWithRefs(
            project,
            rawBpmn,
            targetType,
            null,
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
      if (rawActivity != null) {
        validateActivitySpecWithRefs(
            project,
            rawActivity,
            targetType,
            null,
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
      if (rawStateMachine != null) {
        if ("Transition2".equals(targetType)) {
          VpWriteApiGateway.validateStateMachineSpecForRelationshipType(
              rawStateMachine, targetType);
        } else {
          VpWriteApiGateway.validateStateMachineSpecForModelType(rawStateMachine, targetType);
        }
      }
      if (rawComponent != null) {
        validateComponentSpecWithRefs(
            project,
            rawComponent,
            targetType,
            null,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
      if (rawDeployment != null) {
        VpWriteApiGateway.validateDeploymentSpecForModelType(rawDeployment, targetType);
      }
      if (rawRequirement != null) {
        VpWriteApiGateway.validateRequirementSpecForModelType(rawRequirement, targetType);
      }
      if (rawTestCase != null) {
        validateTestCaseSpecWithRefs(
            project,
            rawTestCase,
            targetType,
            null,
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
    } else {
      IModelElement element = gateway.findModelElementById(project, targetRef.literalId);
      if (element == null) {
        throw new VpNotFoundException("Element not found: " + targetRef.literalId);
      }
      if (rawAttr != null && !(element instanceof IAttribute)) {
        throw new VpValidationException(
            "attribute payload is only valid for Attribute elements, got: "
                + gateway.sanitizePlain(element.getModelType()));
      }
      if (rawOp != null && !(element instanceof IOperation)) {
        throw new VpValidationException(
            "operation payload is only valid for Operation elements, got: "
                + gateway.sanitizePlain(element.getModelType()));
      }
      if (rawBaseClassifierId != null && !(element instanceof IInteractionLifeLine)) {
        throw new VpValidationException(
            "base_classifier_id is only valid for InteractionLifeLine elements, got: "
                + gateway.sanitizePlain(element.getModelType()));
      }
      if (rawBpmn != null) {
        validateBpmnSpecWithRefs(
            project,
            rawBpmn,
            null,
            element,
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
      if (rawActivity != null) {
        validateActivitySpecWithRefs(
            project,
            rawActivity,
            null,
            element,
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
      if (rawStateMachine != null) {
        gateway.validateStateMachineSpecForTargetElement(rawStateMachine, element);
      }
      if (rawComponent != null) {
        validateComponentSpecWithRefs(
            project,
            rawComponent,
            null,
            element,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
      if (rawDeployment != null) {
        gateway.validateDeploymentSpecForTargetElement(rawDeployment, element);
      }
      if (rawRequirement != null) {
        gateway.validateRequirementSpecForTargetElement(rawRequirement, element);
      }
      if (rawTestCase != null) {
        validateTestCaseSpecWithRefs(
            project,
            rawTestCase,
            null,
            element,
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
      }
    }
  }

  private AliasMeta validateAddNodeToDiagram(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String modelElementId = readRequiredString(params, "model_element_id");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    readOptionalInteger(params, "x");
    readOptionalInteger(params, "y");
    String parentDiagramElementId = readOptionalString(params, "parent_diagram_element_id");
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    if (width != null && width <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (height != null && height <= 0) {
      throw new VpValidationException("height must be positive");
    }

    ResolvedRef diagRef =
        resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    IDiagramUIModel literalDiagram = null;
    if (!diagRef.isAliasRef()) {
      literalDiagram = project.getDiagramById(diagRef.literalId);
      if (literalDiagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId);
      }
    }

    ResolvedRef elemRef =
        resolveAndCheckRef(
            modelElementId,
            "model_element_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    String elementModelType;
    if (elemRef.isAliasRef()) {
      elementModelType = elemRef.aliasMeta.modelOrDiagramType;
      if (collapsed != null && !"BPSubProcess".equals(elementModelType)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + elementModelType);
      }
      if (blackBox != null && !"BPPool".equals(elementModelType)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + elementModelType);
      }
    } else {
      IModelElement modelElement = gateway.findModelElementById(project, elemRef.literalId);
      if (modelElement == null) {
        throw new VpNotFoundException("Element not found: " + elemRef.literalId);
      }
      elementModelType = gateway.sanitizePlain(modelElement.getModelType());
      if (collapsed != null && !(modelElement instanceof IBPSubProcess)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + elementModelType);
      }
      if (blackBox != null && !(modelElement instanceof IBPPool)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + elementModelType);
      }
    }

    String canonicalDiagKey = diagRef.canonicalKey();
    if (parentDiagramElementId != null && !parentDiagramElementId.isBlank()) {
      validateDiagramElementRef(
          literalDiagram,
          canonicalDiagKey,
          parentDiagramElementId.trim(),
          "parent_diagram_element_id",
          true,
          stepIndex,
          op,
          declared,
          allDeclaredAliasSteps,
          dryRun);
    }

    return new AliasMeta(BatchAliasKind.DIAGRAM_ELEMENT, elementModelType, canonicalDiagKey);
  }

  private void validateUpdateDiagramElement(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String diagramElementId = readRequiredString(params, "diagram_element_id");
    Integer x = readOptionalInteger(params, "x");
    Integer y = readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    boolean parentChangeRequested = params.containsKey("parent_diagram_element_id");
    String parentDiagramElementId = readOptionalString(params, "parent_diagram_element_id");
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    boolean hasMutation =
        x != null
            || y != null
            || width != null
            || height != null
            || parentChangeRequested
            || collapsed != null
            || blackBox != null;
    if (!hasMutation) {
      throw new VpValidationException(
          "At least one field must be provided for diagram element update");
    }
    if (width != null && width <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (height != null && height <= 0) {
      throw new VpValidationException("height must be positive");
    }

    ResolvedRef diagRef =
        resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    IDiagramUIModel literalDiagram = null;
    if (!diagRef.isAliasRef()) {
      literalDiagram = project.getDiagramById(diagRef.literalId);
      if (literalDiagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId);
      }
    }

    String canonicalDiagKey = diagRef.canonicalKey();
    ResolvedRef shapeRef =
        validateDiagramElementRef(
            literalDiagram,
            canonicalDiagKey,
            diagramElementId,
            "diagram_element_id",
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);

    IShapeUIModel literalShape = null;
    if (shapeRef.isAliasRef()) {
      String modelType = shapeRef.aliasMeta.modelOrDiagramType;
      if (collapsed != null && !"BPSubProcess".equals(modelType)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + modelType);
      }
      if (blackBox != null && !"BPPool".equals(modelType)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + modelType);
      }
    } else if (literalDiagram != null) {
      IDiagramElement elem = gateway.findDiagramElementById(literalDiagram, shapeRef.literalId);
      literalShape = (IShapeUIModel) elem;
      if (collapsed != null && !(literalShape instanceof IBPSubProcessUIModel)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: "
                + gateway.sanitizePlain(literalShape.getShapeType()));
      }
      if (blackBox != null && !(literalShape instanceof IBPPoolUIModel)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: "
                + gateway.sanitizePlain(literalShape.getShapeType()));
      }
    }

    if (parentChangeRequested
        && parentDiagramElementId != null
        && !parentDiagramElementId.isEmpty()) {
      ResolvedRef parentShapeRef =
          validateDiagramElementRef(
              literalDiagram,
              canonicalDiagKey,
              parentDiagramElementId,
              "parent_diagram_element_id",
              true,
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (shapeRef.canonicalKey().equals(parentShapeRef.canonicalKey())) {
        throw new VpValidationException("A diagram element cannot be its own parent");
      }
      if (literalShape != null && !parentShapeRef.isAliasRef() && literalDiagram != null) {
        IDiagramElement rawParent =
            gateway.findDiagramElementById(literalDiagram, parentShapeRef.literalId);
        if (rawParent instanceof IShapeUIModel
            && gateway.wouldCreateReparentCycle(
                literalShape, shapeRef.literalId, (IShapeUIModel) rawParent)) {
          throw new VpValidationException(
              "Cannot reparent diagram element into its own descendant");
        }
      }
    }
  }

  private AliasMeta validateCreateRelationship(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String rawRelType = readOptionalString(params, "relationship_type");
    String relType = CreateRelationshipRequest.normalizeRelationshipType(rawRelType);
    if (relType == null || !VpWriteApiGateway.ALLOWED_RELATIONSHIP_TYPES.contains(relType)) {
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

    VpWriteApiGateway.validateOptionalName(name);
    VpWriteApiGateway.validateOptionalDocumentation(documentation);
    VpWriteApiGateway.validateNonBlankList(stereotypes, "stereotypes");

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
          resolveAndCheckRef(
              operationId.trim(),
              "operation_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (opRef.isAliasRef()) {
        if (!"Operation".equals(opRef.aliasMeta.modelOrDiagramType)) {
          throw new VpValidationException(
              "operation_id must reference an Operation, got: "
                  + opRef.aliasMeta.modelOrDiagramType);
        }
      } else {
        IModelElement opElem = gateway.findModelElementById(project, opRef.literalId);
        if (opElem == null) {
          throw new VpNotFoundException("Operation not found: " + opRef.literalId);
        }
        if (!(opElem instanceof IOperation)) {
          throw new VpValidationException(
              "operation_id must reference an Operation, got: "
                  + gateway.sanitizePlain(opElem.getModelType()));
        }
      }
    }

    if (bpmnSpec != null) {
      VpWriteApiGateway.validateBpmnSpecForRelationshipType(bpmnSpec, relType);
    }
    if (activitySpec != null) {
      VpWriteApiGateway.validateActivitySpecForRelationshipType(activitySpec, relType);
    }
    if (stateMachineSpec != null) {
      VpWriteApiGateway.validateStateMachineSpecForRelationshipType(stateMachineSpec, relType);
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
        resolveAndCheckRef(
            fromId,
            "from_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    ResolvedRef toRef =
        resolveAndCheckRef(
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
      literalFrom = gateway.findModelElementById(project, fromRef.literalId);
      if (literalFrom == null) {
        throw new VpNotFoundException("Source element not found: " + fromRef.literalId);
      }
      if (literalFrom instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Source element cannot participate in relationships: "
                + gateway.sanitizePlain(literalFrom.getModelType()));
      }
    }
    IModelElement literalTo = null;
    if (!toRef.isAliasRef()) {
      literalTo = gateway.findModelElementById(project, toRef.literalId);
      if (literalTo == null) {
        throw new VpNotFoundException("Target element not found: " + toRef.literalId);
      }
      if (literalTo instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Target element cannot participate in relationships: "
                + gateway.sanitizePlain(literalTo.getModelType()));
      }
    }

    if ("BPSequenceFlow".equals(relType)) {
      if (literalFrom != null && literalTo != null) {
        gateway.validateSequenceFlowEndpoints(literalFrom, literalTo);
      } else {
        validateFlowEndpointType("from_id", fromRef, literalFrom, BPMN_FLOW_NODE_MODEL_TYPES);
        validateFlowEndpointType("to_id", toRef, literalTo, BPMN_FLOW_NODE_MODEL_TYPES);
      }
    } else if ("BPMessageFlow".equals(relType)) {
      if (literalFrom != null && literalTo != null) {
        gateway.validateMessageFlowEndpoints(literalFrom, literalTo);
      } else {
        validateFlowEndpointType(
            "from_id", fromRef, literalFrom, BPMN_MESSAGE_ENDPOINT_MODEL_TYPES);
        validateFlowEndpointType("to_id", toRef, literalTo, BPMN_MESSAGE_ENDPOINT_MODEL_TYPES);
      }
    }

    if (hasDiagramId) {
      ResolvedRef diagRef =
          resolveAndCheckRef(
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
        literalDiagram = project.getDiagramById(diagRef.literalId);
        if (literalDiagram == null) {
          throw new VpNotFoundException("Diagram not found: " + diagRef.literalId);
        }
      }
      String canonicalDiagKey = diagRef.canonicalKey();
      if (hasFromShapeId) {
        validateDiagramElementRef(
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
        validateDiagramElementRef(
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

  private AliasMeta validateCreateCombinedFragment(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String name = readOptionalString(params, "name");
    String operator = readOptionalString(params, "operator");
    List<CombinedFragmentOperandSpec> operands = readOptionalOperands(params, "operands");
    readOptionalInteger(params, "x");
    readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    List<String> coveredLifelineIds = readCoveredLifelineIds(params);
    String documentation = readOptionalString(params, "documentation");

    VpWriteApiGateway.validateOptionalName(name);
    VpWriteApiGateway.validateOptionalDocumentation(documentation);
    if (!CreateCombinedFragmentRequest.isSupportedOperator(operator)) {
      throw new VpValidationException("Unsupported operator: " + operator);
    }
    if (operands.isEmpty()) {
      throw new VpValidationException("operands must contain at least one operand");
    }
    for (CombinedFragmentOperandSpec operandSpec : operands) {
      if (operandSpec.getName() != null
          && operandSpec.getName().length() > VpWriteApiGateway.MAX_NAME_LENGTH) {
        throw new VpValidationException(
            "operand name must not exceed " + VpWriteApiGateway.MAX_NAME_LENGTH + " characters");
      }
    }
    if (width != null && width <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (height != null && height <= 0) {
      throw new VpValidationException("height must be positive");
    }

    ResolvedRef diagRef =
        resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (diagRef.isAliasRef()) {
      if (!IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(
          diagRef.aliasMeta.modelOrDiagramType)) {
        throw new VpValidationException(
            "CombinedFragment can only be placed on an InteractionDiagram, got: "
                + diagRef.aliasMeta.modelOrDiagramType);
      }
    } else {
      IDiagramUIModel diagram = project.getDiagramById(diagRef.literalId);
      if (diagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId);
      }
      if (!(diagram instanceof IInteractionDiagramUIModel)
          && !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(diagram.getType())) {
        throw new VpValidationException(
            "CombinedFragment can only be placed on an InteractionDiagram, got: "
                + gateway.sanitizePlain(diagram.getType()));
      }
    }

    for (String lifelineId : coveredLifelineIds) {
      ResolvedRef lifelineRef =
          resolveAndCheckRef(
              lifelineId,
              "covered_lifeline_ids",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (lifelineRef.isAliasRef()) {
        String type = lifelineRef.aliasMeta.modelOrDiagramType;
        if (!"InteractionLifeLine".equals(type) && !"InteractionActor".equals(type)) {
          throw new VpValidationException(
              "covered_lifeline_ids must reference InteractionLifeLine or InteractionActor, got: "
                  + type);
        }
      } else {
        IModelElement lifeline = gateway.findModelElementById(project, lifelineRef.literalId);
        if (lifeline == null) {
          throw new VpNotFoundException("Covered lifeline not found: " + lifelineRef.literalId);
        }
        if (!(lifeline instanceof IInteractionLifeLine)
            && !(lifeline instanceof IInteractionActor)) {
          throw new VpValidationException(
              "covered_lifeline_ids must reference InteractionLifeLine or InteractionActor, got: "
                  + gateway.sanitizePlain(lifeline.getModelType()));
        }
      }
    }

    return new AliasMeta(BatchAliasKind.ELEMENT, "CombinedFragment", null);
  }

  private void validateLinkSubdiagram(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String elementId = readRequiredString(params, "element_id");
    String diagramId = readRequiredString(params, "diagram_id");

    ResolvedRef elemRef =
        resolveAndCheckRef(
            elementId,
            "element_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!elemRef.isAliasRef() && gateway.findModelElementById(project, elemRef.literalId) == null) {
      throw new VpNotFoundException("Element not found: " + elemRef.literalId);
    }

    ResolvedRef diagRef =
        resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!diagRef.isAliasRef() && project.getDiagramById(diagRef.literalId) == null) {
      throw new VpNotFoundException("Diagram not found: " + diagRef.literalId);
    }
  }

  private AliasMeta validateCreateTraceabilityLink(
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
      VpWriteApiGateway.validateOptionalName(name);
      VpWriteApiGateway.validateOptionalDocumentation(documentation);
    }

    ResolvedRef sourceRef =
        resolveAndCheckRef(
            sourceId,
            "source_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    ResolvedRef targetRef =
        resolveAndCheckRef(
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
      IModelElement source = gateway.findModelElementById(project, sourceRef.literalId);
      if (source == null) {
        throw new VpNotFoundException("Source element not found: " + sourceRef.literalId);
      }
      if (TraceabilityService.KIND_TRACE.equals(kind)
          && source instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Source element cannot participate in trace relationships: "
                + gateway.sanitizePlain(source.getModelType()));
      }
    }
    if (!targetRef.isAliasRef()) {
      IModelElement target = gateway.findModelElementById(project, targetRef.literalId);
      if (target == null) {
        throw new VpNotFoundException("Target element not found: " + targetRef.literalId);
      }
      if (TraceabilityService.KIND_TRACE.equals(kind)
          && target instanceof INoChildrenNoRelationshipBaseModelElement) {
        throw new VpValidationException(
            "Target element cannot participate in trace relationships: "
                + gateway.sanitizePlain(target.getModelType()));
      }
    }

    return TraceabilityService.KIND_TRACE.equals(kind)
        ? new AliasMeta(BatchAliasKind.RELATIONSHIP, "Dependency", null)
        : null;
  }

  private void validateLayoutDiagram(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String layoutType = readOptionalString(params, "layout_type");
    String orientation = readOptionalString(params, "orientation");

    LayoutDiagramRequest effective = new LayoutDiagramRequest(layoutType, orientation);
    if (!LayoutDiagramRequest.isSupportedLayoutType(effective.getLayoutType())) {
      throw new VpValidationException("Unsupported layout_type: " + effective.getLayoutType());
    }
    if (effective.getOrientation() != null
        && !LayoutDiagramRequest.isSupportedOrientation(effective.getOrientation())) {
      throw new VpValidationException("Unsupported orientation: " + effective.getOrientation());
    }
    if (effective.getOrientation() != null
        && !("hierarchical".equals(effective.getLayoutType())
            || "directed_tree".equals(effective.getLayoutType()))) {
      throw new VpValidationException(
          "orientation is only supported for 'hierarchical' and 'directed_tree' layout types");
    }

    ResolvedRef diagRef =
        resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!diagRef.isAliasRef() && project.getDiagramById(diagRef.literalId) == null) {
      throw new VpNotFoundException("Diagram not found: " + diagRef.literalId);
    }
  }

  // ---- Phase 2 Execution + Reverse Compensation ----

  private BatchMutateResultDto executeAllSteps(
      IProject project, List<BatchOperationRequest> operations) {
    Map<String, String> resolvedAliases = new LinkedHashMap<>();
    List<CompensationAction> journal = new ArrayList<>();
    List<BatchOperationResultDto> results = new ArrayList<>(operations.size());

    for (int i = 0; i < operations.size(); i++) {
      BatchOperationRequest step = operations.get(i);
      String op = step.getOp();
      String alias = step.getAlias();
      Map<String, Object> params = step.getParams();

      try {
        StepOutcome outcome = executeSingleStep(project, i, op, params, resolvedAliases);
        if (outcome.compensation != null) {
          journal.add(outcome.compensation);
        }
        if (alias != null && outcome.primaryId != null) {
          resolvedAliases.put(alias, outcome.primaryId);
        }
        results.add(
            new BatchOperationResultDto(i, op, alias, outcome.primaryId, outcome.resultPayload));
      } catch (RuntimeException failure) {
        List<String> rollbackWarnings = runCompensations(journal);
        boolean rolledBack = rollbackWarnings.isEmpty();
        throw phase2Error(i, op, failure, rolledBack, rollbackWarnings);
      }
    }

    return new BatchMutateResultDto(
        false, true, operations.size(), results.size(), resolvedAliases, results);
  }

  private StepOutcome executeSingleStep(
      IProject project,
      int stepIndex,
      String op,
      Map<String, Object> params,
      Map<String, String> aliases) {
    switch (op) {
      case "create_diagram":
        return executeCreateDiagram(project, params);
      case "create_element":
        return executeCreateElement(project, params, aliases);
      case "update_element":
        return executeUpdateElement(project, stepIndex, params, aliases);
      case "add_node_to_diagram":
        return executeAddNodeToDiagram(project, params, aliases);
      case "update_diagram_element":
        return executeUpdateDiagramElement(project, params, aliases);
      case "create_relationship":
        return executeCreateRelationship(project, params, aliases);
      case "create_combined_fragment":
        return executeCreateCombinedFragment(project, params, aliases);
      case "link_subdiagram":
        return executeLinkSubdiagram(project, params, aliases);
      case "create_traceability_link":
        return executeCreateTraceabilityLink(project, params, aliases);
      case "layout_diagram":
        return executeLayoutDiagram(stepIndex, params, aliases);
      default:
        throw new VpValidationException("Unsupported batch operation: " + op);
    }
  }

  private StepOutcome executeCreateDiagram(IProject project, Map<String, Object> params) {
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
            VpWriteApiGateway.inTransaction(
                project,
                () -> {
                  target.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(diagramId, payload, comp);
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
            resolveTestCaseSpecRefs(readOptionalTestCaseSpec(params, "test_case"), aliases));

    ElementDetailsDto created = gateway.createElement(req);
    String elementId = created.getId();

    CompensationAction comp =
        warnings -> {
          IModelElement elem = gateway.findModelElementById(project, elementId);
          if (elem != null) {
            VpWriteApiGateway.inTransaction(
                project,
                () -> {
                  VpWriteApiGateway.deleteBehavioralSubElements(elem);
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
    TestCaseElementSpec testCase =
        resolveTestCaseSpecRefs(readOptionalTestCaseSpec(params, "test_case"), aliases);

    // Capture pre-update state for rollback.
    IModelElement existing = gateway.findModelElementById(project, elementId);
    ElementSnapshot snapshot =
        existing != null
            ? captureElementSnapshot(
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
          IModelElement elem = gateway.findModelElementById(project, elementId);
          if (elem != null) {
            restoreElementSnapshot(project, elem, snapshot);
          }
          if (snapshot.hasComplexSubObjectUpdate) {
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

  private StepOutcome executeAddNodeToDiagram(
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
          IDiagramElement shape = gateway.findDiagramElementById(diagram, shapeId);
          if (shape != null) {
            VpWriteApiGateway.inTransaction(
                project,
                () -> {
                  IDiagramElement parentShape =
                      shape instanceof IShapeUIModel ? ((IShapeUIModel) shape).getParent() : null;
                  if (parentShape != null) {
                    VpWriteApiGateway.syncActivityPartitionContainment(
                        parentShape, null, shape.getModelElement());
                    VpWriteApiGateway.syncStructuralContainment(
                        parentShape, null, shape.getModelElement());
                    VpWriteApiGateway.syncRequirementContainment(
                        parentShape, null, shape.getModelElement());
                  }
                  VpWriteApiGateway.removeDiagramElementView(diagram, shape);
                  return null;
                });
          }
        };
    return new StepOutcome(shapeId, nodeDtoToSnakeMap(created), comp);
  }

  private StepOutcome executeUpdateDiagramElement(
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
            ? gateway.findDiagramElementById(diagramBefore, diagramElementId)
            : null;
    ShapeSnapshot snapshot =
        rawBefore instanceof IShapeUIModel
            ? captureShapeSnapshot(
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
          IDiagramElement raw = gateway.findDiagramElementById(diagram, diagramElementId);
          if (!(raw instanceof IShapeUIModel)) {
            return;
          }
          IShapeUIModel shape = (IShapeUIModel) raw;
          VpWriteApiGateway.inTransaction(
              project,
              () -> {
                if (snapshot.parentChangeRequested) {
                  IDiagramElement currentParent = shape.getParent();
                  if (currentParent != null && currentParent != snapshot.oldParent) {
                    currentParent.removeChild(shape);
                  }
                  if (snapshot.oldParent != null && currentParent != snapshot.oldParent) {
                    snapshot.oldParent.addChild(shape);
                  }
                  VpWriteApiGateway.syncActivityPartitionContainment(
                      currentParent, snapshot.oldParent, shape.getModelElement());
                  VpWriteApiGateway.syncStructuralContainment(
                      currentParent, snapshot.oldParent, shape.getModelElement());
                  VpWriteApiGateway.syncRequirementContainment(
                      currentParent, snapshot.oldParent, shape.getModelElement());
                }
                if (snapshot.boundsChanged) {
                  shape.setBounds(
                      snapshot.oldX, snapshot.oldY, snapshot.oldWidth, snapshot.oldHeight);
                }
                if (snapshot.collapsedChanged && shape instanceof IBPSubProcessUIModel) {
                  ((IBPSubProcessUIModel) shape).setExpanded(snapshot.oldExpanded);
                }
                if (snapshot.blackBoxChanged && shape instanceof IBPPoolUIModel) {
                  ((IBPPoolUIModel) shape).setBlackBox(snapshot.oldBlackBox);
                }
                return null;
              });
        };
    return new StepOutcome(null, nodeDtoToSnakeMap(updated), comp);
  }

  private StepOutcome executeCreateRelationship(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readOptionalString(params, "diagram_id"), aliases);
    CreateRelationshipRequest req =
        new CreateRelationshipRequest(
            readOptionalString(params, "relationship_type"),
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
            readOptionalStateMachineSpec(params, "state_machine"));

    CreatedRelationshipDto created = gateway.createRelationship(req);
    String relId = created.getId();
    String connectorId = created.getConnectorId();

    CompensationAction comp =
        warnings -> {
          if (diagramId != null && connectorId != null) {
            IDiagramUIModel diagram = project.getDiagramById(diagramId);
            if (diagram != null) {
              IDiagramElement connector = gateway.findDiagramElementById(diagram, connectorId);
              if (connector != null) {
                VpWriteApiGateway.inTransaction(
                    project,
                    () -> {
                      VpWriteApiGateway.removeDiagramElementView(diagram, connector);
                      return null;
                    });
              }
            }
          }
          IModelElement rel = gateway.findModelElementById(project, relId);
          if (rel != null) {
            VpWriteApiGateway.inTransaction(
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
                  VpWriteApiGateway.deleteBehavioralSubElements(rel);
                  rel.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(relId, createdRelationshipToSnakeMap(created), comp);
  }

  private StepOutcome executeCreateCombinedFragment(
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
            IDiagramElement shape = gateway.findDiagramElementById(diagram, shapeId);
            if (shape != null) {
              VpWriteApiGateway.inTransaction(
                  project,
                  () -> {
                    VpWriteApiGateway.removeDiagramElementView(diagram, shape);
                    return null;
                  });
            }
          }
          IModelElement fragment = gateway.findModelElementById(project, elementId);
          if (fragment != null) {
            VpWriteApiGateway.inTransaction(
                project,
                () -> {
                  fragment.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(elementId, createdCombinedFragmentToSnakeMap(created), comp);
  }

  private StepOutcome executeLinkSubdiagram(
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
              IModelElement elem = gateway.findModelElementById(project, elementId);
              IDiagramUIModel diag = project.getDiagramById(diagramId);
              if (elem != null && diag != null) {
                VpWriteApiGateway.inTransaction(
                    project,
                    () -> {
                      elem.removeSubDiagram(diag);
                      return null;
                    });
              }
            };
    return new StepOutcome(null, payload, comp);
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
              IModelElement source = gateway.findModelElementById(project, sourceId);
              IModelElement target = gateway.findModelElementById(project, targetId);
              if (source != null && target != null) {
                VpWriteApiGateway.inTransaction(
                    project,
                    () -> {
                      gateway.removeTransitLink(project, source, target, sourceId, targetId);
                      return null;
                    });
              }
            };
      } else if (res.getRelationshipId() != null) {
        String relId = res.getRelationshipId();
        comp =
            warnings -> {
              IModelElement rel = gateway.findModelElementById(project, relId);
              if (rel != null) {
                VpWriteApiGateway.inTransaction(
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

  private StepOutcome executeLayoutDiagram(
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

  private List<String> runCompensations(List<CompensationAction> journal) {
    List<String> warnings = new ArrayList<>();
    for (int i = journal.size() - 1; i >= 0; i--) {
      try {
        journal.get(i).compensate(warnings);
      } catch (RuntimeException ex) {
        String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
        warnings.add("Compensation failed for journal entry " + i + ": " + msg);
      }
    }
    return warnings;
  }

  // ---- Validation Helpers ----

  private ResolvedRef resolveAndCheckRef(
      String rawValue,
      String fieldName,
      Set<BatchAliasKind> allowedKinds,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (rawValue == null || rawValue.isBlank()) {
      throw phase1Error(
          "validation_error", "Field '" + fieldName + "' is required", stepIndex, op, dryRun);
    }
    String trimmed = rawValue.trim();
    if (trimmed.startsWith(BatchMutateRequest.REF_PREFIX)) {
      String aliasName = trimmed.substring(BatchMutateRequest.REF_PREFIX.length());
      if (!BatchMutateRequest.ALIAS_PATTERN.matcher(aliasName).matches()) {
        throw phase1Error(
            "invalid_ref",
            "Invalid $ref syntax in '" + fieldName + "': " + trimmed,
            stepIndex,
            op,
            dryRun);
      }
      AliasMeta meta = declared.get(aliasName);
      if (meta == null) {
        Integer futureStep = allDeclaredAliasSteps.get(aliasName);
        if (futureStep != null && futureStep == stepIndex) {
          throw phase1Error(
              "invalid_ref",
              "Self-reference '" + trimmed + "' in '" + fieldName + "' is not allowed",
              stepIndex,
              op,
              dryRun);
        }
        if (futureStep != null && futureStep > stepIndex) {
          throw phase1Error(
              "invalid_ref",
              "Forward reference '"
                  + trimmed
                  + "' in '"
                  + fieldName
                  + "' references alias declared at step "
                  + futureStep,
              stepIndex,
              op,
              dryRun);
        }
        throw phase1Error(
            "invalid_ref",
            "Unknown alias reference '" + trimmed + "' in '" + fieldName + "'",
            stepIndex,
            op,
            dryRun);
      }
      if (!allowedKinds.contains(meta.kind)) {
        throw phase1Error(
            "ref_kind_mismatch",
            "Reference '"
                + trimmed
                + "' in '"
                + fieldName
                + "' has kind '"
                + meta.kind.getWireName()
                + "', which is incompatible with expected kind(s) "
                + formatKinds(allowedKinds),
            stepIndex,
            op,
            dryRun);
      }
      return ResolvedRef.alias(aliasName, meta);
    }

    if (!IdValidator.isValid(trimmed)) {
      throw phase1Error("validation_error", "Invalid " + fieldName, stepIndex, op, dryRun);
    }
    return ResolvedRef.literal(trimmed);
  }

  private ResolvedRef validateDiagramElementRef(
      IDiagramUIModel literalDiagram,
      String canonicalDiagKey,
      String rawShapeId,
      String fieldName,
      boolean requireShape,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    ResolvedRef shapeRef =
        resolveAndCheckRef(
            rawShapeId,
            fieldName,
            EnumSet.of(BatchAliasKind.DIAGRAM_ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (shapeRef.isAliasRef()) {
      if (shapeRef.aliasMeta.diagramKey != null
          && !shapeRef.aliasMeta.diagramKey.equals(canonicalDiagKey)) {
        throw phase1Error(
            "validation_error",
            "Field '"
                + fieldName
                + "' references diagram element '"
                + rawShapeId
                + "' created on a different diagram",
            stepIndex,
            op,
            dryRun);
      }
      return shapeRef;
    }

    if (literalDiagram == null) {
      throw phase1Error(
          "not_found",
          "Literal "
              + fieldName
              + " '"
              + shapeRef.literalId
              + "' cannot exist on a newly created diagram",
          stepIndex,
          op,
          dryRun);
    }
    IDiagramElement elem = gateway.findDiagramElementById(literalDiagram, shapeRef.literalId);
    if (elem == null) {
      throw phase1Error(
          "not_found",
          "Diagram element not found for " + fieldName + ": " + shapeRef.literalId,
          stepIndex,
          op,
          dryRun);
    }
    if (requireShape && !(elem instanceof IShapeUIModel)) {
      throw phase1Error(
          "validation_error",
          fieldName + " must reference a shape diagram element, got: " + elem.getShapeType(),
          stepIndex,
          op,
          dryRun);
    }
    return shapeRef;
  }

  private void validateAttributeSpecWithRefs(
      IProject project,
      AttributeSpec spec,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (spec == null) {
      return;
    }
    String sanitizedTypeId =
        validateOptionalTypeRef(
            project,
            spec.getTypeId(),
            "attribute.type_id",
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    AttributeSpec probe =
        new AttributeSpec(
            spec.getVisibility(),
            spec.getType(),
            sanitizedTypeId,
            spec.getMultiplicity(),
            spec.getInitialValue(),
            spec.getIsStatic());
    VpWriteApiGateway.validateAttributeSpec(probe);
  }

  private void validateOperationSpecWithRefs(
      IProject project,
      OperationSpec spec,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (spec == null) {
      return;
    }
    String sanitizedReturnTypeId =
        validateOptionalTypeRef(
            project,
            spec.getReturnTypeId(),
            "operation.return_type_id",
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    List<ParameterSpec> sanitizedParams = null;
    if (spec.hasParameters()) {
      sanitizedParams = new ArrayList<>(spec.getParameters().size());
      for (ParameterSpec p : spec.getParameters()) {
        if (p == null) {
          sanitizedParams.add(null);
          continue;
        }
        String sanitizedParamTypeId =
            validateOptionalTypeRef(
                project,
                p.getTypeId(),
                "operation.parameters[].type_id",
                false,
                stepIndex,
                op,
                declared,
                allDeclaredAliasSteps,
                dryRun);
        sanitizedParams.add(
            new ParameterSpec(
                p.getName(),
                p.getType(),
                sanitizedParamTypeId,
                p.getDirection(),
                p.getMultiplicity(),
                p.getDefaultValue()));
      }
    }
    OperationSpec probe =
        new OperationSpec(
            spec.getVisibility(),
            spec.getReturnType(),
            sanitizedReturnTypeId,
            spec.getIsStatic(),
            spec.getIsAbstract(),
            sanitizedParams);
    VpWriteApiGateway.validateOperationSpec(probe);
  }

  private String validateOptionalTypeRef(
      IProject project,
      String rawTypeId,
      String fieldName,
      boolean allowEmptyClear,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (rawTypeId == null) {
      return null;
    }
    if (rawTypeId.isEmpty()) {
      if (allowEmptyClear) {
        return "";
      }
      throw new VpValidationException(fieldName + " must not be empty");
    }
    ResolvedRef ref =
        resolveAndCheckRef(
            rawTypeId,
            fieldName,
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (ref.isAliasRef()) {
      if (!TYPE_CAPABLE_MODEL_TYPES.contains(ref.aliasMeta.modelOrDiagramType)) {
        throw new VpValidationException(
            fieldName
                + " must reference a Class, Interface, DataType, Component, or Actor, got: "
                + ref.aliasMeta.modelOrDiagramType);
      }
      return REF_PLACEHOLDER_ID;
    }
    IModelElement elem = gateway.findModelElementById(project, ref.literalId);
    if (elem == null) {
      throw new VpNotFoundException(
          "Type element not found for " + fieldName + ": " + ref.literalId);
    }
    if (!VpWriteApiGateway.isSupportedTypeElement(elem)) {
      throw new VpValidationException(
          fieldName
              + " must reference a Class, Interface, DataType, Component, or Actor, got: "
              + gateway.sanitizePlain(elem.getModelType()));
    }
    return ref.literalId;
  }

  private void validateBaseClassifierRef(
      IProject project,
      String rawBaseClassifierId,
      boolean allowEmptyDetach,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (rawBaseClassifierId == null) {
      return;
    }
    if (rawBaseClassifierId.isEmpty()) {
      VpWriteApiGateway.validateBaseClassifierId("", allowEmptyDetach);
      return;
    }
    ResolvedRef ref =
        resolveAndCheckRef(
            rawBaseClassifierId,
            "base_classifier_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (ref.isAliasRef()) {
      if (!TYPE_CAPABLE_MODEL_TYPES.contains(ref.aliasMeta.modelOrDiagramType)) {
        throw new VpValidationException(
            "base_classifier_id must reference a Class, Interface, DataType, Component, or Actor,"
                + " got: "
                + ref.aliasMeta.modelOrDiagramType);
      }
      return;
    }
    IModelElement elem = gateway.findModelElementById(project, ref.literalId);
    if (elem == null) {
      throw new VpNotFoundException("Base classifier not found: " + ref.literalId);
    }
    if (!VpWriteApiGateway.isSupportedTypeElement(elem)) {
      throw new VpValidationException(
          "base_classifier_id must reference a Class, Interface, DataType, Component, or Actor,"
              + " got: "
              + gateway.sanitizePlain(elem.getModelType()));
    }
  }

  private void validateBpmnSpecWithRefs(
      IProject project,
      BpmnElementSpec spec,
      String normalizedModelType,
      IModelElement literalTarget,
      boolean isUpdate,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (spec == null) {
      return;
    }
    String sanitizedAttachedToId = spec.getAttachedToId();
    if (sanitizedAttachedToId != null && !sanitizedAttachedToId.isEmpty()) {
      ResolvedRef hostRef =
          resolveAndCheckRef(
              sanitizedAttachedToId,
              "bpmn.attached_to_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (hostRef.isAliasRef()) {
        if (!BOUNDARY_HOST_MODEL_TYPES.contains(hostRef.aliasMeta.modelOrDiagramType)) {
          throw new VpValidationException(
              "bpmn.attached_to_id must reference a BPTask, BPSubProcess, or BPCallActivity, got: "
                  + hostRef.aliasMeta.modelOrDiagramType);
        }
        sanitizedAttachedToId = REF_PLACEHOLDER_ID;
      } else {
        IModelElement host = gateway.findModelElementById(project, hostRef.literalId);
        if (host == null) {
          throw new VpNotFoundException("Attached host element not found: " + hostRef.literalId);
        }
        if (!VpWriteApiGateway.isBoundaryHost(host)) {
          throw new VpValidationException(
              "bpmn.attached_to_id must reference a BPTask, BPSubProcess, or BPCallActivity, got: "
                  + gateway.sanitizePlain(host.getModelType()));
        }
        sanitizedAttachedToId = hostRef.literalId;
      }
    }

    BpmnElementSpec probe =
        new BpmnElementSpec(
            spec.getTaskType(),
            spec.getSubProcessType(),
            spec.getLoopType(),
            spec.getAdHoc(),
            spec.getTriggeredByEvent(),
            spec.getIsTransaction(),
            spec.getIsForCompensation(),
            spec.getEventTrigger(),
            spec.getInterrupting(),
            spec.getThrowing(),
            sanitizedAttachedToId,
            spec.getGatewayType(),
            spec.getGatewayDirection(),
            spec.getConditionType(),
            spec.getConditionExpression(),
            spec.getIsDefault(),
            spec.getMessageName());

    VpWriteApiGateway.validateBpmnSpecEnums(probe);
    if (literalTarget != null) {
      gateway.validateBpmnSpecForTargetElement(probe, literalTarget);
    } else if (normalizedModelType != null) {
      if (isUpdate
          && ("BPSequenceFlow".equals(normalizedModelType)
              || "BPMessageFlow".equals(normalizedModelType))) {
        VpWriteApiGateway.validateBpmnSpecForRelationshipType(probe, normalizedModelType);
      } else if (isUpdate && "BPIntermediateEvent".equals(normalizedModelType)) {
        // Allow empty attached_to_id detach on update of an earlier-created BPIntermediateEvent.
        BpmnElementSpec createCheckProbe =
            "".equals(sanitizedAttachedToId)
                ? new BpmnElementSpec(
                    probe.getTaskType(),
                    probe.getSubProcessType(),
                    probe.getLoopType(),
                    probe.getAdHoc(),
                    probe.getTriggeredByEvent(),
                    probe.getIsTransaction(),
                    probe.getIsForCompensation(),
                    probe.getEventTrigger(),
                    probe.getInterrupting(),
                    probe.getThrowing(),
                    null,
                    probe.getGatewayType(),
                    probe.getGatewayDirection(),
                    probe.getConditionType(),
                    probe.getConditionExpression(),
                    probe.getIsDefault(),
                    probe.getMessageName())
                : probe;
        VpWriteApiGateway.validateBpmnSpecForModelType(createCheckProbe, normalizedModelType);
      } else {
        VpWriteApiGateway.validateBpmnSpecForModelType(probe, normalizedModelType);
      }
    }
  }

  private void validateActivitySpecWithRefs(
      IProject project,
      ActivityElementSpec spec,
      String normalizedModelType,
      IModelElement literalTarget,
      boolean isUpdate,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (spec == null) {
      return;
    }
    String sanitizedRepresentsId = spec.getRepresentsId();
    if (sanitizedRepresentsId != null && !sanitizedRepresentsId.isEmpty()) {
      ResolvedRef repRef =
          resolveAndCheckRef(
              sanitizedRepresentsId,
              "activity.represents_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (repRef.isAliasRef()) {
        sanitizedRepresentsId = REF_PLACEHOLDER_ID;
      } else {
        IModelElement rep = gateway.findModelElementById(project, repRef.literalId);
        if (rep == null) {
          throw new VpNotFoundException("Represents element not found: " + repRef.literalId);
        }
        sanitizedRepresentsId = repRef.literalId;
      }
    }
    ActivityElementSpec probe = new ActivityElementSpec(spec.getGuard(), sanitizedRepresentsId);
    if (literalTarget != null) {
      gateway.validateActivitySpecForTargetElement(probe, literalTarget, isUpdate);
    } else if (normalizedModelType != null) {
      if (isUpdate
          && ("ControlFlow".equals(normalizedModelType)
              || "ObjectFlow".equals(normalizedModelType))) {
        VpWriteApiGateway.validateActivitySpecForRelationshipType(probe, normalizedModelType);
      } else if (isUpdate
          && "ActivityPartition".equals(normalizedModelType)
          && "".equals(sanitizedRepresentsId)) {
        VpWriteApiGateway.validateActivitySpecForModelType(
            new ActivityElementSpec(probe.getGuard(), null), normalizedModelType);
      } else {
        VpWriteApiGateway.validateActivitySpecForModelType(probe, normalizedModelType);
      }
    }
  }

  private void validateParentTypeCompatibility(
      String childType,
      String parentType,
      boolean requiresUmlTypedParent,
      boolean isBpmnLane,
      boolean isBpmnFlowNode) {
    if (requiresUmlTypedParent) {
      if (!"Class".equals(parentType)
          && !"Component".equals(parentType)
          && !"Actor".equals(parentType)) {
        throw new VpValidationException(
            childType + " parent must be a Class, Component, or Actor, got: " + parentType);
      }
    } else if (isBpmnLane) {
      if (!"BPPool".equals(parentType) && !"BPLane".equals(parentType)) {
        throw new VpValidationException(
            "BPLane parent must be a BPPool or BPLane, got: " + parentType);
      }
    } else if (isBpmnFlowNode) {
      if (!"BPPool".equals(parentType)
          && !"BPLane".equals(parentType)
          && !"BPSubProcess".equals(parentType)
          && !"Package".equals(parentType)) {
        throw new VpValidationException(
            childType
                + " parent must be a BPPool, BPLane, BPSubProcess, or Package, got: "
                + parentType);
      }
    } else if ("Port".equals(childType)) {
      if (!"Component".equals(parentType)
          && !"Class".equals(parentType)
          && !"Node".equals(parentType)
          && !"Port".equals(parentType)) {
        throw new VpValidationException(
            "Port parent must be a Component, Class, Node, or Port, got: " + parentType);
      }
    } else if ("ActivityPartition".equals(parentType)) {
      if (!VpWriteApiGateway.ACTIVITY_PARTITION_CONTAINABLE_TYPES.contains(childType)) {
        throw new VpValidationException("ActivityPartition cannot contain " + childType);
      }
    } else if (NO_CHILDREN_MODEL_TYPES.contains(parentType)) {
      throw new VpValidationException("Parent element cannot contain children: " + parentType);
    }
  }

  private void validateLiteralParentCompatibility(
      String childType,
      IModelElement parent,
      boolean requiresUmlTypedParent,
      boolean isBpmnLane,
      boolean isBpmnFlowNode) {
    if (requiresUmlTypedParent) {
      if (!(parent instanceof IClass)
          && !(parent instanceof IComponent)
          && !(parent instanceof IActor)) {
        throw new VpValidationException(
            childType
                + " parent must be a Class, Component, or Actor, got: "
                + gateway.sanitizePlain(parent.getModelType()));
      }
    } else if (isBpmnLane) {
      if (!(parent instanceof IBPPool) && !(parent instanceof IBPLane)) {
        throw new VpValidationException(
            "BPLane parent must be a BPPool or BPLane, got: "
                + gateway.sanitizePlain(parent.getModelType()));
      }
    } else if (isBpmnFlowNode) {
      if (!(parent instanceof IBPPool)
          && !(parent instanceof IBPLane)
          && !(parent instanceof IBPSubProcess)
          && !(parent instanceof IPackage)) {
        throw new VpValidationException(
            childType
                + " parent must be a BPPool, BPLane, BPSubProcess, or Package, got: "
                + gateway.sanitizePlain(parent.getModelType()));
      }
    } else if ("Port".equals(childType)) {
      if (!(parent instanceof IComponent)
          && !(parent instanceof IClass)
          && !(parent instanceof INode)
          && !(parent instanceof IPort)) {
        throw new VpValidationException(
            "Port parent must be a Component, Class, Node, or Port, got: "
                + gateway.sanitizePlain(parent.getModelType()));
      }
    } else if (parent instanceof IActivityPartition) {
      if (!VpWriteApiGateway.ACTIVITY_PARTITION_CONTAINABLE_TYPES.contains(childType)) {
        throw new VpValidationException("ActivityPartition cannot contain " + childType);
      }
    } else if (parent instanceof INoChildrenBaseModelElement) {
      throw new VpValidationException(
          "Parent element cannot contain children: "
              + gateway.sanitizePlain(parent.getModelType()));
    }
  }

  private void validateFlowEndpointType(
      String fieldName, ResolvedRef ref, IModelElement literal, Set<String> allowedTypes) {
    String actualType =
        ref.isAliasRef()
            ? ref.aliasMeta.modelOrDiagramType
            : (literal != null ? gateway.sanitizePlain(literal.getModelType()) : "");
    if (!allowedTypes.contains(actualType)) {
      throw new VpValidationException(
          fieldName + " references incompatible BPMN endpoint type: " + actualType);
    }
  }

  // ---- Snapshot Capture & Restore for Rollback ----

  private ElementSnapshot captureElementSnapshot(
      IModelElement element,
      boolean nameChanging,
      boolean docChanging,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues,
      boolean baseClassifierChanging,
      boolean hasComplexSubObjectUpdate,
      boolean activityChanging,
      boolean stateMachineChanging,
      boolean componentChanging,
      boolean deploymentChanging,
      boolean requirementChanging,
      boolean testCaseChanging) {
    String oldName = nameChanging ? element.getName() : null;
    String oldDoc = docChanging ? element.getDocumentation() : null;
    String oldHtmlDoc = docChanging ? element.getHTMLDocumentation() : null;

    List<String> stereotypesToRemoveOnRollback = new ArrayList<>();
    for (String st : addStereotypes) {
      if (!element.hasStereotype(st)) {
        stereotypesToRemoveOnRollback.add(st);
      }
    }
    List<String> stereotypesToReAddOnRollback = new ArrayList<>();
    for (String st : removeStereotypes) {
      if (element.hasStereotype(st)) {
        stereotypesToReAddOnRollback.add(st);
      }
    }

    Map<String, String> prevTagValues = new LinkedHashMap<>();
    List<String> tagsToRemoveOnRollback = new ArrayList<>();
    ITaggedValueContainer container = element.getTaggedValues();
    for (String key : setTaggedValues.keySet()) {
      ITaggedValue existing = container != null ? container.getTaggedValueByName(key) : null;
      if (existing != null) {
        Object val = existing.getValueAsText();
        prevTagValues.put(key, val != null ? val.toString() : "");
      } else {
        tagsToRemoveOnRollback.add(key);
      }
    }
    for (String key : removeTaggedValues) {
      if (prevTagValues.containsKey(key) || tagsToRemoveOnRollback.contains(key)) {
        continue;
      }
      ITaggedValue existing = container != null ? container.getTaggedValueByName(key) : null;
      if (existing != null) {
        Object val = existing.getValueAsText();
        prevTagValues.put(key, val != null ? val.toString() : "");
      }
    }

    IModelElement oldBaseClassifierElem = null;
    String oldBaseClassifierStr = null;
    if (baseClassifierChanging && element instanceof IInteractionLifeLine) {
      IInteractionLifeLine lifeline = (IInteractionLifeLine) element;
      oldBaseClassifierElem = lifeline.getBaseClassifierAsModel();
      oldBaseClassifierStr = lifeline.getBaseClassifierAsString();
    }

    String oldActivityGuard = null;
    IModelElement oldPartitionRepresents = null;
    if (activityChanging) {
      if (element instanceof IControlFlow) {
        String g = ((IControlFlow) element).getGuard();
        oldActivityGuard = g != null ? g : "";
      } else if (element instanceof IActivityObjectFlow) {
        String g = ((IActivityObjectFlow) element).getGuard();
        oldActivityGuard = g != null ? g : "";
      } else if (element instanceof IObjectFlow) {
        com.vp.plugin.model.IGuard g = ((IObjectFlow) element).getGuard();
        oldActivityGuard = g != null && g.getExpression() != null ? g.getExpression() : "";
      } else if (element instanceof IActivityPartition) {
        oldPartitionRepresents = ((IActivityPartition) element).getRepresents();
      }
    }

    StateMachineElementSpec oldStateMachineSpec = null;
    if (stateMachineChanging) {
      StateMachineDetailExtractor extractor = new StateMachineDetailExtractor();
      if (element instanceof IState2) {
        IState2 st = (IState2) element;
        String entry = extractor.extractBehaviorText(st.getEntry());
        String doAct = extractor.extractBehaviorText(st.getDoActivity());
        String exit = extractor.extractBehaviorText(st.getExit());
        oldStateMachineSpec =
            new StateMachineElementSpec(
                entry != null ? entry : "", doAct != null ? doAct : "", exit != null ? exit : "");
      } else if (element instanceof ITransition2) {
        ITransition2 tr = (ITransition2) element;
        String trigger = extractor.extractTransitionTrigger(tr);
        String guard = extractor.extractTransitionGuard(tr);
        String effect = extractor.extractBehaviorText(tr.getEffect());
        String kind = StateMachineDetailExtractor.resolveTransitionKind(tr.getKind());
        oldStateMachineSpec =
            new StateMachineElementSpec(
                null,
                null,
                null,
                trigger != null ? trigger : "",
                guard != null ? guard : "",
                effect != null ? effect : "",
                kind);
      }
    }

    boolean oldPortIsService = false;
    boolean oldPortIsBehavior = false;
    boolean oldPortIsConjugated = false;
    IModelElement oldPortTypeModel = null;
    String oldPortTypeStr = null;
    String oldPortMultiplicity = null;
    String oldPortVisibility = null;
    boolean oldCompIndirectlyInstantiated = false;
    if (componentChanging) {
      if (element instanceof IPort) {
        IPort port = (IPort) element;
        oldPortIsService = port.isService();
        oldPortIsBehavior = port.isBehavior();
        oldPortIsConjugated = port.isConjugated();
        oldPortTypeModel = port.getTypeAsModel();
        oldPortTypeStr = port.getTypeAsString();
        oldPortMultiplicity = port.getMultiplicity();
        oldPortVisibility = port.getVisibility();
      } else if (element instanceof IComponent) {
        oldCompIndirectlyInstantiated = ((IComponent) element).isIndirectlyInstantiated();
      }
    }

    boolean oldNodeIsActive = false;
    String oldFileName = null;
    String oldDeploymentLocation = null;
    String oldExecutionLocation = null;
    if (deploymentChanging) {
      if (element instanceof INode) {
        oldNodeIsActive = ((INode) element).isActive();
      } else if (element instanceof IArtifact) {
        oldFileName = ((IArtifact) element).getFileName();
      } else if (element instanceof IDeploymentSpecification) {
        IDeploymentSpecification depSpec = (IDeploymentSpecification) element;
        oldFileName = depSpec.getFileName();
        oldDeploymentLocation = depSpec.getDeploymentLocation();
        oldExecutionLocation = depSpec.getExecutionLocation();
      }
    }

    RequirementElementSpec oldRequirementSpec = null;
    if (requirementChanging && element instanceof IRequirement) {
      IRequirement req = (IRequirement) element;
      oldRequirementSpec =
          new RequirementElementSpec(
              req.getRequirementId() != null ? req.getRequirementId() : "",
              req.getText() != null ? req.getText() : "",
              req.getSource() != null ? req.getSource() : "",
              req.getKind() != null ? req.getKind() : "",
              req.getVerifyMethod() != null ? req.getVerifyMethod() : "",
              req.getRisk() != null ? req.getRisk() : "");
    }

    IModelElement oldTestCaseModel = null;
    List<TestCaseStepSpec> oldTestCaseSteps = null;
    if (testCaseChanging && element instanceof ITestCase) {
      ITestCase tc = (ITestCase) element;
      oldTestCaseModel = tc.getModel();
      oldTestCaseSteps =
          snapshotTestCaseSteps(
              tc.toStepArray(), Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
    }

    return new ElementSnapshot(
        nameChanging,
        oldName,
        docChanging,
        oldDoc,
        oldHtmlDoc,
        stereotypesToRemoveOnRollback,
        stereotypesToReAddOnRollback,
        prevTagValues,
        tagsToRemoveOnRollback,
        baseClassifierChanging,
        oldBaseClassifierElem,
        oldBaseClassifierStr,
        hasComplexSubObjectUpdate,
        activityChanging,
        oldActivityGuard,
        oldPartitionRepresents,
        stateMachineChanging,
        oldStateMachineSpec,
        componentChanging,
        oldPortIsService,
        oldPortIsBehavior,
        oldPortIsConjugated,
        oldPortTypeModel,
        oldPortTypeStr,
        oldPortMultiplicity,
        oldPortVisibility,
        oldCompIndirectlyInstantiated,
        deploymentChanging,
        oldNodeIsActive,
        oldFileName,
        oldDeploymentLocation,
        oldExecutionLocation,
        requirementChanging,
        oldRequirementSpec,
        testCaseChanging,
        oldTestCaseModel,
        oldTestCaseSteps);
  }

  private static List<TestCaseStepSpec> snapshotTestCaseSteps(
      ITestCaseStep[] rawSteps, Set<ITestCaseStep> visited) {
    if (rawSteps == null || rawSteps.length == 0) {
      return List.of();
    }
    List<TestCaseStepSpec> result = new ArrayList<>(rawSteps.length);
    for (ITestCaseStep step : rawSteps) {
      if (step == null || !visited.add(step)) {
        continue;
      }
      result.add(
          new TestCaseStepSpec(
              step.getName() != null ? step.getName() : "",
              step.getProcedure() != null ? step.getProcedure() : "",
              step.getExpectedResults() != null ? step.getExpectedResults() : "",
              snapshotTestCaseSteps(step.toStepArray(), visited)));
    }
    return List.copyOf(result);
  }

  private void restoreElementSnapshot(
      IProject project, IModelElement element, ElementSnapshot snap) {
    VpWriteApiGateway.inTransaction(
        project,
        () -> {
          if (snap.nameChanging) {
            element.setName(snap.oldName != null ? snap.oldName : "");
          }
          if (snap.docChanging) {
            element.setDocumentation(snap.oldDoc != null ? snap.oldDoc : "");
            element.setHTMLDocumentation(snap.oldHtmlDoc != null ? snap.oldHtmlDoc : "");
          }
          for (String st : snap.stereotypesToRemoveOnRollback) {
            if (element.hasStereotype(st)) {
              element.removeStereotype(st);
            }
          }
          for (String st : snap.stereotypesToReAddOnRollback) {
            if (!element.hasStereotype(st)) {
              element.addStereotype(st);
            }
          }
          if (!snap.tagsToRemoveOnRollback.isEmpty() || !snap.prevTagValues.isEmpty()) {
            ITaggedValueContainer container = element.getTaggedValues();
            if (container != null) {
              for (String key : snap.tagsToRemoveOnRollback) {
                ITaggedValue tv = container.getTaggedValueByName(key);
                if (tv != null) {
                  container.removeTaggedValue(tv);
                }
              }
            }
            if (!snap.prevTagValues.isEmpty()) {
              if (container == null) {
                container = gateway.requireModelElementFactory().createTaggedValueContainer();
                element.setTaggedValues(container);
              }
              for (Map.Entry<String, String> entry : snap.prevTagValues.entrySet()) {
                ITaggedValue tv = container.getTaggedValueByName(entry.getKey());
                if (tv == null) {
                  tv = container.createTaggedValue();
                  tv.setName(entry.getKey());
                }
                tv.setType(ITaggedValue.TYPE_STRING);
                tv.setValue(entry.getValue());
              }
            }
          }
          if (snap.baseClassifierChanging && element instanceof IInteractionLifeLine) {
            IInteractionLifeLine lifeline = (IInteractionLifeLine) element;
            if (snap.oldBaseClassifierElem != null) {
              lifeline.setBaseClassifier(snap.oldBaseClassifierElem);
            } else {
              lifeline.setBaseClassifier((IModelElement) null);
              lifeline.setBaseClassifier(
                  snap.oldBaseClassifierStr != null ? snap.oldBaseClassifierStr : "");
            }
          }
          if (snap.activityChanging) {
            if (element instanceof IActivityPartition) {
              ((IActivityPartition) element).setRepresents(snap.oldPartitionRepresents);
            } else if (snap.oldActivityGuard != null) {
              VpWriteApiGateway.applyActivityFlowGuard(
                  element, snap.oldActivityGuard, gateway.requireModelElementFactory());
            }
          }
          if (snap.stateMachineChanging && snap.oldStateMachineSpec != null) {
            VpWriteApiGateway.applyStateMachineSpec(
                element, snap.oldStateMachineSpec, gateway.requireModelElementFactory());
          }
          if (snap.componentChanging) {
            if (element instanceof IPort) {
              IPort port = (IPort) element;
              port.setService(snap.oldPortIsService);
              port.setBehavior(snap.oldPortIsBehavior);
              port.setConjugated(snap.oldPortIsConjugated);
              if (snap.oldPortTypeModel != null) {
                port.setType(snap.oldPortTypeModel);
              } else {
                port.setType((IModelElement) null);
                port.setType(snap.oldPortTypeStr != null ? snap.oldPortTypeStr : "");
              }
              port.setMultiplicity(
                  snap.oldPortMultiplicity != null
                      ? snap.oldPortMultiplicity
                      : IPort.MULTIPLICITY_UNSPECIFIED);
              port.setVisibility(
                  snap.oldPortVisibility != null
                      ? snap.oldPortVisibility
                      : IPort.VISIBILITY_UNSPECIFIED);
            } else if (element instanceof IComponent) {
              ((IComponent) element).setIndirectlyInstantiated(snap.oldCompIndirectlyInstantiated);
            }
          }
          if (snap.deploymentChanging) {
            if (element instanceof INode) {
              ((INode) element).setActive(snap.oldNodeIsActive);
            } else if (element instanceof IArtifact) {
              ((IArtifact) element).setFileName(snap.oldFileName != null ? snap.oldFileName : "");
            } else if (element instanceof IDeploymentSpecification) {
              IDeploymentSpecification depSpec = (IDeploymentSpecification) element;
              depSpec.setFileName(snap.oldFileName != null ? snap.oldFileName : "");
              depSpec.setDeploymentLocation(
                  snap.oldDeploymentLocation != null ? snap.oldDeploymentLocation : "");
              depSpec.setExecutionLocation(
                  snap.oldExecutionLocation != null ? snap.oldExecutionLocation : "");
            }
          }
          if (snap.requirementChanging
              && snap.oldRequirementSpec != null
              && element instanceof IRequirement) {
            VpWriteApiGateway.applyRequirementSpec((IRequirement) element, snap.oldRequirementSpec);
          }
          if (snap.testCaseChanging && element instanceof ITestCase) {
            ITestCase tc = (ITestCase) element;
            tc.setModel(snap.oldTestCaseModel);
            if (snap.oldTestCaseSteps != null) {
              VpWriteApiGateway.applyTestCaseSpec(
                  tc,
                  new TestCaseElementSpec(null, snap.oldTestCaseSteps),
                  null,
                  gateway.requireModelElementFactory());
            }
          }
          return null;
        });
  }

  private ShapeSnapshot captureShapeSnapshot(
      IShapeUIModel shape,
      boolean boundsChanged,
      boolean parentChangeRequested,
      boolean collapsedChanged,
      boolean blackBoxChanged) {
    boolean oldExpanded =
        collapsedChanged
            && shape instanceof IBPSubProcessUIModel
            && ((IBPSubProcessUIModel) shape).isExpanded();
    int oldBlackBox =
        blackBoxChanged && shape instanceof IBPPoolUIModel
            ? ((IBPPoolUIModel) shape).getBlackBox()
            : IBPPoolUIModel.BLACK_BOX_FOLLOW_MODEL_ELEMENT;
    return new ShapeSnapshot(
        boundsChanged,
        shape.getX(),
        shape.getY(),
        shape.getWidth(),
        shape.getHeight(),
        parentChangeRequested,
        shape.getParent(),
        collapsedChanged,
        oldExpanded,
        blackBoxChanged,
        oldBlackBox);
  }

  // ---- $ref Substitution Helpers ----

  private static String substituteRef(String rawValue, Map<String, String> aliases) {
    if (rawValue == null) {
      return null;
    }
    String trimmed = rawValue.trim();
    if (trimmed.startsWith(BatchMutateRequest.REF_PREFIX)) {
      String aliasName = trimmed.substring(BatchMutateRequest.REF_PREFIX.length());
      String resolved = aliases.get(aliasName);
      if (resolved == null) {
        throw new VpValidationException("Unresolved alias reference: " + trimmed);
      }
      return resolved;
    }
    return rawValue;
  }

  private static AttributeSpec resolveAttributeSpecRefs(
      AttributeSpec spec, Map<String, String> aliases) {
    if (spec == null) {
      return null;
    }
    return new AttributeSpec(
        spec.getVisibility(),
        spec.getType(),
        substituteRef(spec.getTypeId(), aliases),
        spec.getMultiplicity(),
        spec.getInitialValue(),
        spec.getIsStatic());
  }

  private static OperationSpec resolveOperationSpecRefs(
      OperationSpec spec, Map<String, String> aliases) {
    if (spec == null) {
      return null;
    }
    List<ParameterSpec> resolvedParams = null;
    if (spec.hasParameters()) {
      resolvedParams = new ArrayList<>(spec.getParameters().size());
      for (ParameterSpec p : spec.getParameters()) {
        resolvedParams.add(
            new ParameterSpec(
                p.getName(),
                p.getType(),
                substituteRef(p.getTypeId(), aliases),
                p.getDirection(),
                p.getMultiplicity(),
                p.getDefaultValue()));
      }
    }
    return new OperationSpec(
        spec.getVisibility(),
        spec.getReturnType(),
        substituteRef(spec.getReturnTypeId(), aliases),
        spec.getIsStatic(),
        spec.getIsAbstract(),
        resolvedParams);
  }

  private static BpmnElementSpec resolveBpmnSpecRefs(
      BpmnElementSpec spec, Map<String, String> aliases) {
    if (spec == null) {
      return null;
    }
    return new BpmnElementSpec(
        spec.getTaskType(),
        spec.getSubProcessType(),
        spec.getLoopType(),
        spec.getAdHoc(),
        spec.getTriggeredByEvent(),
        spec.getIsTransaction(),
        spec.getIsForCompensation(),
        spec.getEventTrigger(),
        spec.getInterrupting(),
        spec.getThrowing(),
        substituteRef(spec.getAttachedToId(), aliases),
        spec.getGatewayType(),
        spec.getGatewayDirection(),
        spec.getConditionType(),
        spec.getConditionExpression(),
        spec.getIsDefault(),
        spec.getMessageName());
  }

  private static ActivityElementSpec resolveActivitySpecRefs(
      ActivityElementSpec spec, Map<String, String> aliases) {
    if (spec == null) {
      return null;
    }
    return new ActivityElementSpec(spec.getGuard(), substituteRef(spec.getRepresentsId(), aliases));
  }

  private static TestCaseElementSpec resolveTestCaseSpecRefs(
      TestCaseElementSpec spec, Map<String, String> aliases) {
    if (spec == null) {
      return null;
    }
    return new TestCaseElementSpec(substituteRef(spec.getModelId(), aliases), spec.getSteps());
  }

  private void validateTestCaseSpecWithRefs(
      IProject project,
      TestCaseElementSpec rawSpec,
      String normalizedModelType,
      IModelElement literalElement,
      boolean allowClearModelId,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (rawSpec == null) {
      return;
    }
    String rawModelId = rawSpec.getModelId();
    String probeModelId = rawModelId;
    if (rawModelId != null && !rawModelId.isEmpty()) {
      ResolvedRef modelRef =
          resolveAndCheckRef(
              rawModelId,
              "test_case.model_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (modelRef.isAliasRef()) {
        probeModelId = REF_PLACEHOLDER_ID;
      } else {
        IModelElement target = gateway.findModelElementById(project, modelRef.literalId);
        if (target == null) {
          throw new VpNotFoundException("Target model element not found: " + modelRef.literalId);
        }
        probeModelId = modelRef.literalId;
      }
    }
    TestCaseElementSpec probe = new TestCaseElementSpec(probeModelId, rawSpec.getSteps());
    if (literalElement != null) {
      gateway.validateTestCaseSpecForTargetElement(probe, literalElement);
    } else if (allowClearModelId) {
      VpWriteApiGateway.validateTestCaseSpecBasic(probe, true);
      if (!"TestCase".equals(normalizedModelType)) {
        throw new VpValidationException(
            "test_case payload is only valid for TestCase elements, got: " + normalizedModelType);
      }
    } else {
      VpWriteApiGateway.validateTestCaseSpecForModelType(probe, normalizedModelType);
    }
  }

  private static ComponentElementSpec resolveComponentSpecRefs(
      ComponentElementSpec spec, Map<String, String> aliases) {
    if (spec == null) {
      return null;
    }
    return new ComponentElementSpec(
        substituteRef(spec.getTypeId(), aliases),
        spec.getType(),
        spec.getIsService(),
        spec.getIsBehavior(),
        spec.getIsConjugated(),
        spec.getMultiplicity(),
        spec.getVisibility(),
        spec.getIndirectlyInstantiated());
  }

  private void validateComponentSpecWithRefs(
      IProject project,
      ComponentElementSpec rawSpec,
      String normalizedModelType,
      IModelElement literalElement,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (rawSpec == null) {
      return;
    }
    String rawTypeId = rawSpec.getTypeId();
    String probeTypeId = rawTypeId;
    if (rawTypeId != null && !rawTypeId.isEmpty()) {
      ResolvedRef typeRef =
          resolveAndCheckRef(
              rawTypeId,
              "component.type_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (typeRef.isAliasRef()) {
        String refType = typeRef.aliasMeta.modelOrDiagramType;
        if (!TYPE_CAPABLE_MODEL_TYPES.contains(refType)) {
          throw new VpValidationException(
              "component.type_id must reference a Class, Interface, Component, Actor, or DataType,"
                  + " got: "
                  + refType);
        }
        probeTypeId = REF_PLACEHOLDER_ID;
      } else {
        IModelElement target = gateway.findModelElementById(project, typeRef.literalId);
        if (target == null) {
          throw new VpNotFoundException(
              "Type element not found for component.type_id: " + typeRef.literalId);
        }
        if (!VpWriteApiGateway.isSupportedTypeElement(target)) {
          throw new VpValidationException(
              "component.type_id must reference a Class, Interface, Component, Actor, or DataType,"
                  + " got: "
                  + gateway.sanitizePlain(target.getModelType()));
        }
        probeTypeId = typeRef.literalId;
      }
    }
    ComponentElementSpec probe =
        new ComponentElementSpec(
            probeTypeId,
            rawSpec.getType(),
            rawSpec.getIsService(),
            rawSpec.getIsBehavior(),
            rawSpec.getIsConjugated(),
            rawSpec.getMultiplicity(),
            rawSpec.getVisibility(),
            rawSpec.getIndirectlyInstantiated());
    if (literalElement != null) {
      gateway.validateComponentSpecForTargetElement(probe, literalElement);
    } else {
      VpWriteApiGateway.validateComponentSpecForModelType(probe, normalizedModelType);
    }
  }

  // ---- Snake-Case Param Parsers ----

  private static String readRequiredString(Map<String, Object> map, String field) {
    String val = readOptionalString(map, field);
    if (val == null || val.isBlank()) {
      throw new VpValidationException("Field '" + field + "' is required");
    }
    return val;
  }

  private static String readOptionalString(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return null;
    }
    Object raw = map.get(field);
    if (!(raw instanceof String)) {
      throw new VpValidationException("Field '" + field + "' must be a string");
    }
    return (String) raw;
  }

  private static Integer readOptionalInteger(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return null;
    }
    Object raw = map.get(field);
    if (raw instanceof Integer) {
      return (Integer) raw;
    }
    if (raw instanceof Number) {
      try {
        return new BigDecimal(raw.toString()).intValueExact();
      } catch (ArithmeticException | NumberFormatException e) {
        throw new VpValidationException("Field '" + field + "' must be an integer", e);
      }
    }
    throw new VpValidationException("Field '" + field + "' must be an integer");
  }

  private static Optional<Boolean> readOptionalBoolean(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return Optional.empty();
    }
    Object raw = map.get(field);
    if (!(raw instanceof Boolean)) {
      throw new VpValidationException("Field '" + field + "' must be a boolean");
    }
    return Optional.of((Boolean) raw);
  }

  private static List<String> readOptionalStringList(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return List.of();
    }
    Object raw = map.get(field);
    if (!(raw instanceof List)) {
      throw new VpValidationException("Field '" + field + "' must be an array of strings");
    }
    List<?> list = (List<?>) raw;
    List<String> out = new ArrayList<>(list.size());
    for (Object item : list) {
      if (!(item instanceof String)) {
        throw new VpValidationException("Field '" + field + "' must contain only strings");
      }
      out.add((String) item);
    }
    return List.copyOf(out);
  }

  private static List<String> readCoveredLifelineIds(Map<String, Object> params) {
    if (params.containsKey("covered_lifeline_ids") && params.get("covered_lifeline_ids") != null) {
      return readOptionalStringList(params, "covered_lifeline_ids");
    }
    if (params.containsKey("lifeline_ids") && params.get("lifeline_ids") != null) {
      return readOptionalStringList(params, "lifeline_ids");
    }
    return List.of();
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> readOptionalMap(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return null;
    }
    Object raw = map.get(field);
    if (!(raw instanceof Map)) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    return (Map<String, Object>) raw;
  }

  private static Map<String, String> readOptionalStringMap(Map<String, Object> map, String field) {
    Map<String, Object> raw = readOptionalMap(map, field);
    if (raw == null) {
      return Map.of();
    }
    Map<String, String> out = new LinkedHashMap<>();
    for (Map.Entry<String, Object> entry : raw.entrySet()) {
      if (!(entry.getValue() instanceof String)) {
        throw new VpValidationException(
            "Field '" + field + "." + entry.getKey() + "' must be a string");
      }
      out.put(entry.getKey(), (String) entry.getValue());
    }
    return out;
  }

  private static AttributeSpec readOptionalAttributeSpec(Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new AttributeSpec(
        readOptionalString(obj, "visibility"),
        readOptionalString(obj, "type"),
        readOptionalString(obj, "type_id"),
        readOptionalString(obj, "multiplicity"),
        readOptionalString(obj, "initial_value"),
        readOptionalBoolean(obj, "is_static").orElse(null));
  }

  @SuppressWarnings("unchecked")
  private static OperationSpec readOptionalOperationSpec(Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    List<ParameterSpec> parameters = null;
    if (obj.containsKey("parameters") && obj.get("parameters") != null) {
      Object rawParams = obj.get("parameters");
      if (!(rawParams instanceof List)) {
        throw new VpValidationException("Field 'operation.parameters' must be an array");
      }
      List<?> rawList = (List<?>) rawParams;
      List<ParameterSpec> parsed = new ArrayList<>(rawList.size());
      for (Object item : rawList) {
        if (!(item instanceof Map)) {
          throw new VpValidationException(
              "Field 'operation.parameters' must contain only JSON objects");
        }
        Map<String, Object> pObj = (Map<String, Object>) item;
        parsed.add(
            new ParameterSpec(
                readOptionalString(pObj, "name"),
                readOptionalString(pObj, "type"),
                readOptionalString(pObj, "type_id"),
                readOptionalString(pObj, "direction"),
                readOptionalString(pObj, "multiplicity"),
                readOptionalString(pObj, "default_value")));
      }
      parameters = List.copyOf(parsed);
    }
    return new OperationSpec(
        readOptionalString(obj, "visibility"),
        readOptionalString(obj, "return_type"),
        readOptionalString(obj, "return_type_id"),
        readOptionalBoolean(obj, "is_static").orElse(null),
        readOptionalBoolean(obj, "is_abstract").orElse(null),
        parameters);
  }

  private static BpmnElementSpec readOptionalBpmnSpec(Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new BpmnElementSpec(
        readOptionalString(obj, "task_type"),
        readOptionalString(obj, "sub_process_type"),
        readOptionalString(obj, "loop_type"),
        readOptionalBoolean(obj, "ad_hoc").orElse(null),
        readOptionalBoolean(obj, "triggered_by_event").orElse(null),
        readOptionalBoolean(obj, "is_transaction").orElse(null),
        readOptionalBoolean(obj, "is_for_compensation").orElse(null),
        readOptionalString(obj, "event_trigger"),
        readOptionalBoolean(obj, "interrupting").orElse(null),
        readOptionalBoolean(obj, "throwing").orElse(null),
        readOptionalString(obj, "attached_to_id"),
        readOptionalString(obj, "gateway_type"),
        readOptionalString(obj, "gateway_direction"),
        readOptionalString(obj, "condition_type"),
        readOptionalString(obj, "condition_expression"),
        readOptionalBoolean(obj, "is_default").orElse(null),
        readOptionalString(obj, "message_name"));
  }

  private static ActivityElementSpec readOptionalActivitySpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new ActivityElementSpec(
        readOptionalString(obj, "guard"), readOptionalString(obj, "represents_id"));
  }

  private static StateMachineElementSpec readOptionalStateMachineSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new StateMachineElementSpec(
        readOptionalString(obj, "entry"),
        readOptionalString(obj, "do_activity"),
        readOptionalString(obj, "exit"),
        readOptionalString(obj, "trigger"),
        readOptionalString(obj, "guard"),
        readOptionalString(obj, "effect"),
        readOptionalString(obj, "kind"));
  }

  private static ComponentElementSpec readOptionalComponentSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new ComponentElementSpec(
        readOptionalString(obj, "type_id"),
        readOptionalString(obj, "type"),
        readOptionalBoolean(obj, "is_service").orElse(null),
        readOptionalBoolean(obj, "is_behavior").orElse(null),
        readOptionalBoolean(obj, "is_conjugated").orElse(null),
        readOptionalString(obj, "multiplicity"),
        readOptionalString(obj, "visibility"),
        readOptionalBoolean(obj, "indirectly_instantiated").orElse(null));
  }

  private static DeploymentElementSpec readOptionalDeploymentSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new DeploymentElementSpec(
        readOptionalBoolean(obj, "is_active").orElse(null),
        readOptionalString(obj, "file_name"),
        readOptionalString(obj, "deployment_location"),
        readOptionalString(obj, "execution_location"));
  }

  private static RequirementElementSpec readOptionalRequirementSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new RequirementElementSpec(
        readOptionalString(obj, "requirement_id"),
        readOptionalString(obj, "text"),
        readOptionalString(obj, "source"),
        readOptionalString(obj, "kind"),
        readOptionalString(obj, "verify_method"),
        readOptionalString(obj, "risk"));
  }

  private static TestCaseElementSpec readOptionalTestCaseSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    String modelId = readOptionalString(obj, "model_id");
    List<TestCaseStepSpec> steps = null;
    if (obj.containsKey("steps") && obj.get("steps") != null) {
      steps = readTestCaseStepList(obj.get("steps"), "test_case.steps", 1);
    }
    return new TestCaseElementSpec(modelId, steps);
  }

  @SuppressWarnings("unchecked")
  private static List<TestCaseStepSpec> readTestCaseStepList(
      Object raw, String fieldPath, int depth) {
    if (depth > 10) {
      throw new VpValidationException("Field '" + fieldPath + "' exceeds maximum nesting depth");
    }
    if (!(raw instanceof List)) {
      throw new VpValidationException("Field '" + fieldPath + "' must be an array");
    }
    List<?> list = (List<?>) raw;
    List<TestCaseStepSpec> out = new ArrayList<>(list.size());
    for (Object item : list) {
      if (!(item instanceof Map)) {
        throw new VpValidationException("Field '" + fieldPath + "' must contain only JSON objects");
      }
      Map<String, Object> stepObj = (Map<String, Object>) item;
      List<TestCaseStepSpec> subSteps = List.of();
      if (stepObj.containsKey("steps") && stepObj.get("steps") != null) {
        subSteps = readTestCaseStepList(stepObj.get("steps"), fieldPath + "[].steps", depth + 1);
      }
      out.add(
          new TestCaseStepSpec(
              readOptionalString(stepObj, "name"),
              readOptionalString(stepObj, "procedure"),
              readOptionalString(stepObj, "expected_results"),
              subSteps));
    }
    return List.copyOf(out);
  }

  @SuppressWarnings("unchecked")
  private static List<CombinedFragmentOperandSpec> readOptionalOperands(
      Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return List.of();
    }
    Object raw = map.get(field);
    if (!(raw instanceof List)) {
      throw new VpValidationException("Field '" + field + "' must be an array");
    }
    List<?> list = (List<?>) raw;
    List<CombinedFragmentOperandSpec> out = new ArrayList<>(list.size());
    for (Object item : list) {
      if (!(item instanceof Map)) {
        throw new VpValidationException("Field '" + field + "' must contain only JSON objects");
      }
      Map<String, Object> obj = (Map<String, Object>) item;
      out.add(
          new CombinedFragmentOperandSpec(
              readOptionalString(obj, "name"), readOptionalString(obj, "guard")));
    }
    return List.copyOf(out);
  }

  // ---- Snake-Case Step Result Mappers ----

  private static Map<String, Object> elementDetailsToSnakeMap(ElementDetailsDto dto) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", dto.getId());
    out.put("name", dto.getName());
    out.put("model_type", dto.getModelType());
    out.put("parent_id", dto.getParentId());
    out.put("child_ids", dto.getChildIds());
    out.put("stereotypes", dto.getStereotypes());
    if (dto.getDocumentation() != null && !dto.getDocumentation().isEmpty()) {
      out.put("documentation", dto.getDocumentation());
    }
    dto.getClassifierId().ifPresent(v -> out.put("classifier_id", v));
    dto.getAttribute().ifPresent(a -> out.put("attribute", attributeDetailsToSnakeMap(a)));
    dto.getOperation().ifPresent(o -> out.put("operation", operationDetailsToSnakeMap(o)));
    dto.getBpmn().ifPresent(b -> out.put("bpmn", bpmnDetailsToSnakeMap(b)));
    dto.getActivity().ifPresent(a -> out.put("activity", activityDetailsToSnakeMap(a)));
    dto.getStateMachine()
        .ifPresent(s -> out.put("state_machine", stateMachineDetailsToSnakeMap(s)));
    dto.getComponent().ifPresent(c -> out.put("component", componentDetailsToSnakeMap(c)));
    dto.getDeployment().ifPresent(d -> out.put("deployment", deploymentDetailsToSnakeMap(d)));
    dto.getRequirement().ifPresent(r -> out.put("requirement", requirementDetailsToSnakeMap(r)));
    dto.getTestCase().ifPresent(t -> out.put("test_case", testCaseDetailsToSnakeMap(t)));
    return out;
  }

  private static Map<String, Object> requirementDetailsToSnakeMap(RequirementDetailsDto r) {
    Map<String, Object> out = new LinkedHashMap<>();
    r.getRequirementId().ifPresent(v -> out.put("requirement_id", v));
    r.getText().ifPresent(v -> out.put("text", v));
    r.getSource().ifPresent(v -> out.put("source", v));
    r.getKind().ifPresent(v -> out.put("kind", v));
    r.getVerifyMethod().ifPresent(v -> out.put("verify_method", v));
    r.getRisk().ifPresent(v -> out.put("risk", v));
    r.getParentRequirementId().ifPresent(v -> out.put("parent_requirement_id", v));
    return out;
  }

  private static Map<String, Object> testCaseDetailsToSnakeMap(TestCaseDetailsDto t) {
    Map<String, Object> out = new LinkedHashMap<>();
    t.getModelId().ifPresent(v -> out.put("model_id", v));
    t.getModelName().ifPresent(v -> out.put("model_name", v));
    if (!t.getSteps().isEmpty()) {
      List<Map<String, Object>> steps = new ArrayList<>(t.getSteps().size());
      for (TestCaseStepDto step : t.getSteps()) {
        steps.add(testCaseStepToSnakeMap(step));
      }
      out.put("steps", steps);
    }
    return out;
  }

  private static Map<String, Object> testCaseStepToSnakeMap(TestCaseStepDto s) {
    Map<String, Object> out = new LinkedHashMap<>();
    s.getName().ifPresent(v -> out.put("name", v));
    s.getProcedure().ifPresent(v -> out.put("procedure", v));
    s.getExpectedResults().ifPresent(v -> out.put("expected_results", v));
    if (!s.getSteps().isEmpty()) {
      List<Map<String, Object>> subSteps = new ArrayList<>(s.getSteps().size());
      for (TestCaseStepDto sub : s.getSteps()) {
        subSteps.add(testCaseStepToSnakeMap(sub));
      }
      out.put("steps", subSteps);
    }
    return out;
  }

  private static Map<String, Object> requirementNodeSummaryToSnakeMap(RequirementNodeSummaryDto r) {
    Map<String, Object> out = new LinkedHashMap<>();
    r.getParentId().ifPresent(v -> out.put("parent_id", v));
    r.getRequirementId().ifPresent(v -> out.put("requirement_id", v));
    r.getText().ifPresent(v -> out.put("text", v));
    r.getKind().ifPresent(v -> out.put("kind", v));
    r.getVerifyMethod().ifPresent(v -> out.put("verify_method", v));
    r.getRisk().ifPresent(v -> out.put("risk", v));
    return out;
  }

  private static Map<String, Object> testCaseNodeSummaryToSnakeMap(TestCaseNodeSummaryDto t) {
    Map<String, Object> out = new LinkedHashMap<>();
    t.getModelId().ifPresent(v -> out.put("model_id", v));
    t.getStepCount().ifPresent(v -> out.put("step_count", v));
    return out;
  }

  private static Map<String, Object> componentDetailsToSnakeMap(ComponentDetailsDto c) {
    Map<String, Object> out = new LinkedHashMap<>();
    c.getIsService().ifPresent(v -> out.put("is_service", v));
    c.getIsBehavior().ifPresent(v -> out.put("is_behavior", v));
    c.getIsConjugated().ifPresent(v -> out.put("is_conjugated", v));
    c.getTypeId().ifPresent(v -> out.put("type_id", v));
    c.getTypeName().ifPresent(v -> out.put("type_name", v));
    c.getOwnerId().ifPresent(v -> out.put("owner_id", v));
    c.getMultiplicity().ifPresent(v -> out.put("multiplicity", v));
    c.getVisibility().ifPresent(v -> out.put("visibility", v));
    c.getIndirectlyInstantiated().ifPresent(v -> out.put("indirectly_instantiated", v));
    return out;
  }

  private static Map<String, Object> componentNodeSummaryToSnakeMap(ComponentNodeSummaryDto c) {
    Map<String, Object> out = new LinkedHashMap<>();
    c.getParentId().ifPresent(v -> out.put("parent_id", v));
    c.getIsService().ifPresent(v -> out.put("is_service", v));
    c.getIsBehavior().ifPresent(v -> out.put("is_behavior", v));
    c.getIsConjugated().ifPresent(v -> out.put("is_conjugated", v));
    c.getTypeName().ifPresent(v -> out.put("type_name", v));
    c.getMultiplicity().ifPresent(v -> out.put("multiplicity", v));
    c.getIndirectlyInstantiated().ifPresent(v -> out.put("indirectly_instantiated", v));
    return out;
  }

  private static Map<String, Object> deploymentDetailsToSnakeMap(DeploymentDetailsDto d) {
    Map<String, Object> out = new LinkedHashMap<>();
    d.getFileName().ifPresent(v -> out.put("file_name", v));
    d.getDeploymentLocation().ifPresent(v -> out.put("deployment_location", v));
    d.getExecutionLocation().ifPresent(v -> out.put("execution_location", v));
    d.getIsActive().ifPresent(v -> out.put("is_active", v));
    d.getIsManifestation().ifPresent(v -> out.put("is_manifestation", v));
    return out;
  }

  private static Map<String, Object> deploymentNodeSummaryToSnakeMap(DeploymentNodeSummaryDto d) {
    Map<String, Object> out = new LinkedHashMap<>();
    d.getParentId().ifPresent(v -> out.put("parent_id", v));
    d.getFileName().ifPresent(v -> out.put("file_name", v));
    d.getDeploymentLocation().ifPresent(v -> out.put("deployment_location", v));
    d.getExecutionLocation().ifPresent(v -> out.put("execution_location", v));
    d.getIsActive().ifPresent(v -> out.put("is_active", v));
    return out;
  }

  private static Map<String, Object> activityDetailsToSnakeMap(ActivityDetailsDto a) {
    Map<String, Object> out = new LinkedHashMap<>();
    a.getPartitionId().ifPresent(v -> out.put("partition_id", v));
    a.getRepresentsId().ifPresent(v -> out.put("represents_id", v));
    if (!a.getContainedElementIds().isEmpty()) {
      out.put("contained_element_ids", a.getContainedElementIds());
    }
    a.getGuard().ifPresent(v -> out.put("guard", v));
    return out;
  }

  private static Map<String, Object> activityNodeSummaryToSnakeMap(ActivityNodeSummaryDto a) {
    Map<String, Object> out = new LinkedHashMap<>();
    a.getNodeKind().ifPresent(v -> out.put("node_kind", v));
    return out;
  }

  private static Map<String, Object> stateMachineDetailsToSnakeMap(StateMachineDetailsDto s) {
    Map<String, Object> out = new LinkedHashMap<>();
    s.getEntry().ifPresent(v -> out.put("entry", v));
    s.getDoActivity().ifPresent(v -> out.put("do_activity", v));
    s.getExit().ifPresent(v -> out.put("exit", v));
    s.getPseudoStateKind().ifPresent(v -> out.put("pseudo_state_kind", v));
    s.getIsComposite().ifPresent(v -> out.put("is_composite", v));
    s.getTrigger().ifPresent(v -> out.put("trigger", v));
    s.getGuard().ifPresent(v -> out.put("guard", v));
    s.getEffect().ifPresent(v -> out.put("effect", v));
    s.getKind().ifPresent(v -> out.put("kind", v));
    return out;
  }

  private static Map<String, Object> stateMachineNodeSummaryToSnakeMap(
      StateMachineNodeSummaryDto s) {
    Map<String, Object> out = new LinkedHashMap<>();
    s.getEntry().ifPresent(v -> out.put("entry", v));
    s.getDoActivity().ifPresent(v -> out.put("do_activity", v));
    s.getExit().ifPresent(v -> out.put("exit", v));
    s.getIsComposite().ifPresent(v -> out.put("is_composite", v));
    s.getPseudoStateKind().ifPresent(v -> out.put("pseudo_state_kind", v));
    return out;
  }

  private static Map<String, Object> attributeDetailsToSnakeMap(AttributeDetailsDto a) {
    Map<String, Object> out = new LinkedHashMap<>();
    a.getVisibility().ifPresent(v -> out.put("visibility", v));
    a.getType().ifPresent(v -> out.put("type", v));
    a.getTypeElementId().ifPresent(v -> out.put("type_element_id", v));
    a.getMultiplicity().ifPresent(v -> out.put("multiplicity", v));
    a.getInitialValue().ifPresent(v -> out.put("initial_value", v));
    if (a.isStatic()) {
      out.put("is_static", true);
    }
    return out;
  }

  private static Map<String, Object> operationDetailsToSnakeMap(OperationDetailsDto o) {
    Map<String, Object> out = new LinkedHashMap<>();
    o.getVisibility().ifPresent(v -> out.put("visibility", v));
    o.getReturnType().ifPresent(v -> out.put("return_type", v));
    o.getReturnTypeElementId().ifPresent(v -> out.put("return_type_element_id", v));
    if (o.isStatic()) {
      out.put("is_static", true);
    }
    if (o.isAbstract()) {
      out.put("is_abstract", true);
    }
    if (o.getParameters() != null && !o.getParameters().isEmpty()) {
      List<Map<String, Object>> params = new ArrayList<>(o.getParameters().size());
      for (ParameterDto p : o.getParameters()) {
        Map<String, Object> pm = new LinkedHashMap<>();
        pm.put("name", p.getName());
        if (p.getType() != null && !p.getType().isEmpty()) {
          pm.put("type", p.getType());
        }
        p.getTypeElementId().ifPresent(v -> pm.put("type_element_id", v));
        p.getDirection().ifPresent(v -> pm.put("direction", v));
        p.getMultiplicity().ifPresent(v -> pm.put("multiplicity", v));
        p.getDefaultValue().ifPresent(v -> pm.put("default_value", v));
        params.add(pm);
      }
      out.put("parameters", params);
    }
    return out;
  }

  private static Map<String, Object> nodeDtoToSnakeMap(NodeDto n) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", n.getId());
    out.put("model_element_id", n.getModelElementId());
    out.put("name", n.getName());
    out.put("shape_type", n.getShapeType());
    out.put("model_type", n.getModelType());
    out.put("parent_id", n.getParentId());
    out.put("stereotypes", n.getStereotypes());
    n.getBounds().ifPresent(b -> out.put("bounds", boundsToMap(b)));
    n.getBpmn().ifPresent(b -> out.put("bpmn", bpmnNodeSummaryToSnakeMap(b)));
    n.getActivity().ifPresent(a -> out.put("activity", activityNodeSummaryToSnakeMap(a)));
    n.getStateMachine()
        .ifPresent(s -> out.put("state_machine", stateMachineNodeSummaryToSnakeMap(s)));
    n.getComponent().ifPresent(c -> out.put("component", componentNodeSummaryToSnakeMap(c)));
    n.getDeployment().ifPresent(d -> out.put("deployment", deploymentNodeSummaryToSnakeMap(d)));
    n.getRequirement().ifPresent(r -> out.put("requirement", requirementNodeSummaryToSnakeMap(r)));
    n.getTestCase().ifPresent(t -> out.put("test_case", testCaseNodeSummaryToSnakeMap(t)));
    return out;
  }

  private static Map<String, Object> boundsToMap(BoundsDto b) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("x", b.getX());
    out.put("y", b.getY());
    out.put("width", b.getWidth());
    out.put("height", b.getHeight());
    return out;
  }

  private static Map<String, Object> bpmnNodeSummaryToSnakeMap(BpmnNodeSummaryDto b) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("element_kind", b.getElementKind());
    if (b.getBlackBox() != null) {
      out.put("black_box", b.getBlackBox());
    }
    if (b.getTaskType() != null) {
      out.put("task_type", b.getTaskType());
    }
    if (b.getSubProcessType() != null) {
      out.put("sub_process_type", b.getSubProcessType());
    }
    if (b.getLoopType() != null) {
      out.put("loop_type", b.getLoopType());
    }
    if (b.getCollapsed() != null) {
      out.put("collapsed", b.getCollapsed());
    }
    if (b.getEventTrigger() != null) {
      out.put("event_trigger", b.getEventTrigger());
    }
    if (b.getAttachedToId() != null) {
      out.put("attached_to_id", b.getAttachedToId());
    }
    if (b.getGatewayType() != null) {
      out.put("gateway_type", b.getGatewayType());
    }
    return out;
  }

  private static Map<String, Object> bpmnDetailsToSnakeMap(BpmnDetailsDto b) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("element_kind", b.getElementKind());
    if (b.getTaskType() != null) {
      out.put("task_type", b.getTaskType());
    }
    if (b.getSubProcessType() != null) {
      out.put("sub_process_type", b.getSubProcessType());
    }
    if (b.getLoopType() != null) {
      out.put("loop_type", b.getLoopType());
    }
    if (b.getAdHoc() != null) {
      out.put("ad_hoc", b.getAdHoc());
    }
    if (b.getEventTrigger() != null) {
      out.put("event_trigger", b.getEventTrigger());
    }
    if (b.getInterrupting() != null) {
      out.put("interrupting", b.getInterrupting());
    }
    if (b.getThrowing() != null) {
      out.put("throwing", b.getThrowing());
    }
    if (b.getAttachedToId() != null) {
      out.put("attached_to_id", b.getAttachedToId());
    }
    if (b.getGatewayType() != null) {
      out.put("gateway_type", b.getGatewayType());
    }
    if (b.getGatewayDirection() != null) {
      out.put("gateway_direction", b.getGatewayDirection());
    }
    if (b.getConditionType() != null) {
      out.put("condition_type", b.getConditionType());
    }
    if (b.getConditionExpression() != null) {
      out.put("condition_expression", b.getConditionExpression());
    }
    if (b.getIsDefault() != null) {
      out.put("is_default", b.getIsDefault());
    }
    if (b.getMessageName() != null) {
      out.put("message_name", b.getMessageName());
    }
    return out;
  }

  private static Map<String, Object> createdRelationshipToSnakeMap(CreatedRelationshipDto rel) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", rel.getId());
    out.put("model_type", rel.getModelType());
    out.put("name", rel.getName());
    out.put("from_id", rel.getFromId());
    out.put("to_id", rel.getToId());
    out.put("stereotypes", rel.getStereotypes());
    if (rel.getDocumentation() != null && !rel.getDocumentation().isEmpty()) {
      out.put("documentation", rel.getDocumentation());
    }
    if (rel.getDiagramId() != null && !rel.getDiagramId().isEmpty()) {
      out.put("diagram_id", rel.getDiagramId());
    }
    if (rel.getConnectorId() != null && !rel.getConnectorId().isEmpty()) {
      out.put("connector_id", rel.getConnectorId());
    }
    rel.getMessage().ifPresent(m -> out.put("message", messageDetailsToSnakeMap(m)));
    rel.getBpmn().ifPresent(b -> out.put("bpmn", bpmnDetailsToSnakeMap(b)));
    rel.getActivity().ifPresent(a -> out.put("activity", activityDetailsToSnakeMap(a)));
    rel.getStateMachine()
        .ifPresent(s -> out.put("state_machine", stateMachineDetailsToSnakeMap(s)));
    rel.getDeployment().ifPresent(d -> out.put("deployment", deploymentDetailsToSnakeMap(d)));
    return out;
  }

  private static Map<String, Object> messageDetailsToSnakeMap(MessageDetailsDto m) {
    Map<String, Object> out = new LinkedHashMap<>();
    m.getMessageKind().ifPresent(v -> out.put("message_kind", v));
    m.getGuard().ifPresent(v -> out.put("guard", v));
    m.getOperationId().ifPresent(v -> out.put("operation_id", v));
    m.getOperationName().ifPresent(v -> out.put("operation_name", v));
    return out;
  }

  private static Map<String, Object> createdCombinedFragmentToSnakeMap(
      CreatedCombinedFragmentDto cf) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("diagram_id", cf.getDiagramId());
    out.put("element_id", cf.getElementId());
    out.put("diagram_element_id", cf.getShapeId());
    out.put("name", cf.getName());
    out.put("operator", cf.getOperator());
    List<Map<String, Object>> operands = new ArrayList<>(cf.getOperands().size());
    for (CombinedFragmentOperandDto opDto : cf.getOperands()) {
      Map<String, Object> om = new LinkedHashMap<>();
      om.put("id", opDto.getId());
      if (opDto.getName() != null && !opDto.getName().isEmpty()) {
        om.put("name", opDto.getName());
      }
      opDto.getGuard().ifPresent(g -> om.put("guard", g));
      operands.add(om);
    }
    out.put("operands", operands);
    if (cf.getCoveredLifelineIds() != null && !cf.getCoveredLifelineIds().isEmpty()) {
      out.put("covered_lifeline_ids", cf.getCoveredLifelineIds());
    }
    return out;
  }

  // ---- Error Builders ----

  private static VpBatchExecutionException phase1Error(
      String code, String message, Integer stepIndex, String op, boolean dryRun) {
    return new VpBatchExecutionException(
        400,
        "Bad Request",
        new BatchErrorResponse(
            400, "Bad Request", code, message, stepIndex, op, dryRun, false, null));
  }

  private static VpBatchExecutionException phase2Error(
      int stepIndex,
      String op,
      RuntimeException failure,
      boolean rolledBack,
      List<String> rollbackWarnings) {
    int status;
    String reason;
    String code;
    if (failure instanceof VpConflictException) {
      status = 409;
      reason = "Conflict";
      code = "conflict";
    } else if (failure instanceof VpValidationException
        || failure instanceof VpNotFoundException
        || failure instanceof UnsupportedOperationException) {
      status = 422;
      reason = "Unprocessable Entity";
      code = "unprocessable_entity";
    } else {
      status = 500;
      reason = "Internal Server Error";
      code = "execution_error";
    }
    String message =
        failure.getMessage() != null && !failure.getMessage().isBlank()
            ? failure.getMessage()
            : failure.getClass().getSimpleName();
    return new VpBatchExecutionException(
        status,
        reason,
        new BatchErrorResponse(
            status, message, code, message, stepIndex, op, false, rolledBack, rollbackWarnings),
        failure);
  }

  private static String formatKinds(Set<BatchAliasKind> kinds) {
    List<String> names = new ArrayList<>(kinds.size());
    for (BatchAliasKind kind : kinds) {
      names.add(kind.getWireName());
    }
    return String.join(", ", names);
  }

  // ---- Internal Value Types ----

  @FunctionalInterface
  private interface CompensationAction {
    void compensate(List<String> warnings);
  }

  private static final class AliasMeta {
    final BatchAliasKind kind;
    final String modelOrDiagramType;
    final String diagramKey;

    AliasMeta(BatchAliasKind kind, String modelOrDiagramType, String diagramKey) {
      this.kind = kind;
      this.modelOrDiagramType = modelOrDiagramType;
      this.diagramKey = diagramKey;
    }
  }

  private static final class ResolvedRef {
    final String aliasName;
    final AliasMeta aliasMeta;
    final String literalId;

    private ResolvedRef(String aliasName, AliasMeta aliasMeta, String literalId) {
      this.aliasName = aliasName;
      this.aliasMeta = aliasMeta;
      this.literalId = literalId;
    }

    static ResolvedRef alias(String aliasName, AliasMeta meta) {
      return new ResolvedRef(aliasName, meta, null);
    }

    static ResolvedRef literal(String literalId) {
      return new ResolvedRef(null, null, literalId);
    }

    boolean isAliasRef() {
      return aliasName != null;
    }

    String canonicalKey() {
      return isAliasRef() ? "$ref:" + aliasName : "id:" + literalId;
    }
  }

  private static final class StepOutcome {
    final String primaryId;
    final Map<String, Object> resultPayload;
    final CompensationAction compensation;

    StepOutcome(
        String primaryId, Map<String, Object> resultPayload, CompensationAction compensation) {
      this.primaryId = primaryId;
      this.resultPayload = resultPayload;
      this.compensation = compensation;
    }
  }

  private static final class ElementSnapshot {
    final boolean nameChanging;
    final String oldName;
    final boolean docChanging;
    final String oldDoc;
    final String oldHtmlDoc;
    final List<String> stereotypesToRemoveOnRollback;
    final List<String> stereotypesToReAddOnRollback;
    final Map<String, String> prevTagValues;
    final List<String> tagsToRemoveOnRollback;
    final boolean baseClassifierChanging;
    final IModelElement oldBaseClassifierElem;
    final String oldBaseClassifierStr;
    final boolean hasComplexSubObjectUpdate;
    final boolean activityChanging;
    final String oldActivityGuard;
    final IModelElement oldPartitionRepresents;
    final boolean stateMachineChanging;
    final StateMachineElementSpec oldStateMachineSpec;
    final boolean componentChanging;
    final boolean oldPortIsService;
    final boolean oldPortIsBehavior;
    final boolean oldPortIsConjugated;
    final IModelElement oldPortTypeModel;
    final String oldPortTypeStr;
    final String oldPortMultiplicity;
    final String oldPortVisibility;
    final boolean oldCompIndirectlyInstantiated;
    final boolean deploymentChanging;
    final boolean oldNodeIsActive;
    final String oldFileName;
    final String oldDeploymentLocation;
    final String oldExecutionLocation;
    final boolean requirementChanging;
    final RequirementElementSpec oldRequirementSpec;
    final boolean testCaseChanging;
    final IModelElement oldTestCaseModel;
    final List<TestCaseStepSpec> oldTestCaseSteps;

    ElementSnapshot(
        boolean nameChanging,
        String oldName,
        boolean docChanging,
        String oldDoc,
        String oldHtmlDoc,
        List<String> stereotypesToRemoveOnRollback,
        List<String> stereotypesToReAddOnRollback,
        Map<String, String> prevTagValues,
        List<String> tagsToRemoveOnRollback,
        boolean baseClassifierChanging,
        IModelElement oldBaseClassifierElem,
        String oldBaseClassifierStr,
        boolean hasComplexSubObjectUpdate,
        boolean activityChanging,
        String oldActivityGuard,
        IModelElement oldPartitionRepresents,
        boolean stateMachineChanging,
        StateMachineElementSpec oldStateMachineSpec,
        boolean componentChanging,
        boolean oldPortIsService,
        boolean oldPortIsBehavior,
        boolean oldPortIsConjugated,
        IModelElement oldPortTypeModel,
        String oldPortTypeStr,
        String oldPortMultiplicity,
        String oldPortVisibility,
        boolean oldCompIndirectlyInstantiated,
        boolean deploymentChanging,
        boolean oldNodeIsActive,
        String oldFileName,
        String oldDeploymentLocation,
        String oldExecutionLocation,
        boolean requirementChanging,
        RequirementElementSpec oldRequirementSpec,
        boolean testCaseChanging,
        IModelElement oldTestCaseModel,
        List<TestCaseStepSpec> oldTestCaseSteps) {
      this.nameChanging = nameChanging;
      this.oldName = oldName;
      this.docChanging = docChanging;
      this.oldDoc = oldDoc;
      this.oldHtmlDoc = oldHtmlDoc;
      this.stereotypesToRemoveOnRollback = stereotypesToRemoveOnRollback;
      this.stereotypesToReAddOnRollback = stereotypesToReAddOnRollback;
      this.prevTagValues = prevTagValues;
      this.tagsToRemoveOnRollback = tagsToRemoveOnRollback;
      this.baseClassifierChanging = baseClassifierChanging;
      this.oldBaseClassifierElem = oldBaseClassifierElem;
      this.oldBaseClassifierStr = oldBaseClassifierStr;
      this.hasComplexSubObjectUpdate = hasComplexSubObjectUpdate;
      this.activityChanging = activityChanging;
      this.oldActivityGuard = oldActivityGuard;
      this.oldPartitionRepresents = oldPartitionRepresents;
      this.stateMachineChanging = stateMachineChanging;
      this.oldStateMachineSpec = oldStateMachineSpec;
      this.componentChanging = componentChanging;
      this.oldPortIsService = oldPortIsService;
      this.oldPortIsBehavior = oldPortIsBehavior;
      this.oldPortIsConjugated = oldPortIsConjugated;
      this.oldPortTypeModel = oldPortTypeModel;
      this.oldPortTypeStr = oldPortTypeStr;
      this.oldPortMultiplicity = oldPortMultiplicity;
      this.oldPortVisibility = oldPortVisibility;
      this.oldCompIndirectlyInstantiated = oldCompIndirectlyInstantiated;
      this.deploymentChanging = deploymentChanging;
      this.oldNodeIsActive = oldNodeIsActive;
      this.oldFileName = oldFileName;
      this.oldDeploymentLocation = oldDeploymentLocation;
      this.oldExecutionLocation = oldExecutionLocation;
      this.requirementChanging = requirementChanging;
      this.oldRequirementSpec = oldRequirementSpec;
      this.testCaseChanging = testCaseChanging;
      this.oldTestCaseModel = oldTestCaseModel;
      this.oldTestCaseSteps = oldTestCaseSteps;
    }
  }

  private static final class ShapeSnapshot {
    final boolean boundsChanged;
    final int oldX;
    final int oldY;
    final int oldWidth;
    final int oldHeight;
    final boolean parentChangeRequested;
    final IDiagramElement oldParent;
    final boolean collapsedChanged;
    final boolean oldExpanded;
    final boolean blackBoxChanged;
    final int oldBlackBox;

    ShapeSnapshot(
        boolean boundsChanged,
        int oldX,
        int oldY,
        int oldWidth,
        int oldHeight,
        boolean parentChangeRequested,
        IDiagramElement oldParent,
        boolean collapsedChanged,
        boolean oldExpanded,
        boolean blackBoxChanged,
        int oldBlackBox) {
      this.boundsChanged = boundsChanged;
      this.oldX = oldX;
      this.oldY = oldY;
      this.oldWidth = oldWidth;
      this.oldHeight = oldHeight;
      this.parentChangeRequested = parentChangeRequested;
      this.oldParent = oldParent;
      this.collapsedChanged = collapsedChanged;
      this.oldExpanded = oldExpanded;
      this.blackBoxChanged = blackBoxChanged;
      this.oldBlackBox = oldBlackBox;
    }
  }
}
