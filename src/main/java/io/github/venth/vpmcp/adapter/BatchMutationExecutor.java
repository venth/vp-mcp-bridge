package io.github.venth.vpmcp.adapter;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Error;
import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase2Error;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readCoveredLifelineIds;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalActivitySpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalAttributeSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBoolean;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBpmnSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalComponentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalDeploymentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalInteger;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalOperands;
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
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.createdCombinedFragmentToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.createdRelationshipToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.elementDetailsToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.nodeDtoToSnakeMap;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.batch.BatchHierarchyValidator;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.CompensationAction;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.batch.BatchModels.StepOutcome;
import io.github.venth.vpmcp.adapter.batch.BatchNotationRefValidator;
import io.github.venth.vpmcp.adapter.batch.BatchRefResolver;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshotManager;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ElementSnapshot;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ShapeSnapshot;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.ComponentDeploymentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.DiagramWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RequirementWriteDelegate;
import io.github.venth.vpmcp.adapter.write.TraceabilityWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpElementInstantiator;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactory;
import io.github.venth.vpmcp.adapter.write.VpParentAttachmentSupport;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.BatchOperationResultDto;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

final class BatchMutationExecutor {

  private final VpWriteGateway gateway;
  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final VpWriteSupport support;
  private final BpmnWriteValidator bpmnWriteValidator;
  private final ActivityStateWriteDelegate activityStateWriteDelegate;
  private final ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate;
  private final RequirementWriteDelegate requirementWriteDelegate;
  private final TraceabilityWriteDelegate traceabilityWriteDelegate;
  private final BatchRefResolver refResolver;
  private final BatchNotationRefValidator notationRefValidator;
  private final BatchHierarchyValidator hierarchyValidator;
  private final BatchSnapshotManager snapshotManager;

  BatchMutationExecutor(
      VpWriteGateway gateway,
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<VpModelElementFactory> factorySupplier,
      VpWriteSupport support,
      BpmnWriteValidator bpmnWriteValidator,
      ActivityStateWriteDelegate activityStateWriteDelegate,
      ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate,
      RequirementWriteDelegate requirementWriteDelegate,
      TraceabilityWriteDelegate traceabilityWriteDelegate,
      StateMachineDetailExtractor stateMachineDetailExtractor) {
    this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.bpmnWriteValidator =
        Objects.requireNonNull(bpmnWriteValidator, "bpmnWriteValidator must not be null");
    this.activityStateWriteDelegate =
        Objects.requireNonNull(
            activityStateWriteDelegate, "activityStateWriteDelegate must not be null");
    this.componentDeploymentWriteDelegate =
        Objects.requireNonNull(
            componentDeploymentWriteDelegate, "componentDeploymentWriteDelegate must not be null");
    this.requirementWriteDelegate =
        Objects.requireNonNull(
            requirementWriteDelegate, "requirementWriteDelegate must not be null");
    this.traceabilityWriteDelegate =
        Objects.requireNonNull(
            traceabilityWriteDelegate, "traceabilityWriteDelegate must not be null");
    this.refResolver = new BatchRefResolver(this.support);
    this.notationRefValidator =
        new BatchNotationRefValidator(
            this.support,
            this.refResolver,
            this.bpmnWriteValidator,
            this.activityStateWriteDelegate,
            this.componentDeploymentWriteDelegate);
    this.hierarchyValidator = new BatchHierarchyValidator(this.support);
    this.snapshotManager =
        new BatchSnapshotManager(
            Objects.requireNonNull(factorySupplier, "factorySupplier must not be null"),
            Objects.requireNonNull(
                stateMachineDetailExtractor, "stateMachineDetailExtractor must not be null"));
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

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();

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
    VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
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
    String normalizedType = VpElementInstantiator.normalizeElementType(rawModelType);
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

    VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
    VpWriteSupport.validateNonBlankList(stereotypes, "stereotypes");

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

    notationRefValidator.validateAttributeSpecWithRefs(
        project, rawAttr, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    notationRefValidator.validateOperationSpecWithRefs(
        project, rawOp, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    notationRefValidator.validateBaseClassifierRef(
        project,
        rawBaseClassifierId,
        false,
        stepIndex,
        op,
        declared,
        allDeclaredAliasSteps,
        dryRun);
    notationRefValidator.validateBpmnSpecWithRefs(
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
    notationRefValidator.validateActivitySpecWithRefs(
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
    ActivityStateWriteDelegate.validateStateMachineSpecForModelType(
        rawStateMachine, normalizedType);
    notationRefValidator.validateComponentSpecWithRefs(
        project,
        rawComponent,
        normalizedType,
        null,
        stepIndex,
        op,
        declared,
        allDeclaredAliasSteps,
        dryRun);
    ComponentDeploymentWriteDelegate.validateDeploymentSpecForModelType(
        rawDeployment, normalizedType);
    RequirementWriteDelegate.validateRequirementSpecForModelType(rawRequirement, normalizedType);
    RequirementWriteDelegate.validateTestCaseSpecForModelType(rawTestCase, normalizedType);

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
          refResolver.resolveAndCheckRef(
              normalizedParentId,
              "parent_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (parentRef.isAliasRef()) {
        String parentType = parentRef.aliasMeta().modelOrDiagramType();
        hierarchyValidator.validateParentTypeCompatibility(
            normalizedType, parentType, requiresUmlTypedParent, isBpmnLane, isBpmnFlowNode);
      } else {
        IModelElement parent = support.findModelElementById(project, parentRef.literalId());
        if (parent == null) {
          throw new VpNotFoundException("Parent element not found: " + parentRef.literalId());
        }
        hierarchyValidator.validateLiteralParentCompatibility(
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
        refResolver.resolveAndCheckRef(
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

    VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
    VpWriteSupport.validateNonBlankList(addStereotypes, "add_stereotypes");
    VpWriteSupport.validateNonBlankList(removeStereotypes, "remove_stereotypes");
    VpWriteSupport.validateTaggedValues(setTaggedValues);
    VpWriteSupport.validateNonBlankList(removeTaggedValues, "remove_tagged_values");
    notationRefValidator.validateAttributeSpecWithRefs(
        project, rawAttr, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    notationRefValidator.validateOperationSpecWithRefs(
        project, rawOp, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
    notationRefValidator.validateBaseClassifierRef(
        project, rawBaseClassifierId, true, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);

    if (targetRef.isAliasRef()) {
      String targetType = targetRef.aliasMeta().modelOrDiagramType();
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
        notationRefValidator.validateBpmnSpecWithRefs(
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
        notationRefValidator.validateActivitySpecWithRefs(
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
          ActivityStateWriteDelegate.validateStateMachineSpecForRelationshipType(
              rawStateMachine, targetType);
        } else {
          ActivityStateWriteDelegate.validateStateMachineSpecForModelType(
              rawStateMachine, targetType);
        }
      }
      if (rawComponent != null) {
        notationRefValidator.validateComponentSpecWithRefs(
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
      ComponentDeploymentWriteDelegate.validateDeploymentSpecForModelType(
          rawDeployment, targetType);
      RequirementWriteDelegate.validateRequirementSpecForModelType(rawRequirement, targetType);
      RequirementWriteDelegate.validateTestCaseSpecForModelType(rawTestCase, targetType);
    } else {
      IModelElement element = support.findModelElementById(project, targetRef.literalId());
      if (element == null) {
        throw new VpNotFoundException("Element not found: " + targetRef.literalId());
      }
      if (rawAttr != null && !(element instanceof IAttribute)) {
        throw new VpValidationException(
            "attribute payload is only valid for Attribute elements, got: "
                + support.sanitizePlain(element.getModelType()));
      }
      if (rawOp != null && !(element instanceof IOperation)) {
        throw new VpValidationException(
            "operation payload is only valid for Operation elements, got: "
                + support.sanitizePlain(element.getModelType()));
      }
      if (rawBaseClassifierId != null && !(element instanceof IInteractionLifeLine)) {
        throw new VpValidationException(
            "base_classifier_id is only valid for InteractionLifeLine elements, got: "
                + support.sanitizePlain(element.getModelType()));
      }
      if (rawBpmn != null) {
        notationRefValidator.validateBpmnSpecWithRefs(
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
        notationRefValidator.validateActivitySpecWithRefs(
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
        activityStateWriteDelegate.validateStateMachineSpecForTargetElement(
            rawStateMachine, element);
      }
      if (rawComponent != null) {
        notationRefValidator.validateComponentSpecWithRefs(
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
        componentDeploymentWriteDelegate.validateDeploymentSpecForTargetElement(
            rawDeployment, element);
      }
      if (rawRequirement != null) {
        requirementWriteDelegate.validateRequirementSpecForTargetElement(rawRequirement, element);
      }
      if (rawTestCase != null) {
        requirementWriteDelegate.validateTestCaseSpecForTargetElement(rawTestCase, element);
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
        refResolver.resolveAndCheckRef(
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
      literalDiagram = project.getDiagramById(diagRef.literalId());
      if (literalDiagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
      }
    }

    ResolvedRef elemRef =
        refResolver.resolveAndCheckRef(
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
      elementModelType = elemRef.aliasMeta().modelOrDiagramType();
      if (collapsed != null && !"BPSubProcess".equals(elementModelType)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + elementModelType);
      }
      if (blackBox != null && !"BPPool".equals(elementModelType)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + elementModelType);
      }
    } else {
      IModelElement modelElement = support.findModelElementById(project, elemRef.literalId());
      if (modelElement == null) {
        throw new VpNotFoundException("Element not found: " + elemRef.literalId());
      }
      elementModelType = support.sanitizePlain(modelElement.getModelType());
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
      refResolver.validateDiagramElementRef(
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
        refResolver.resolveAndCheckRef(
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
      literalDiagram = project.getDiagramById(diagRef.literalId());
      if (literalDiagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
      }
    }

    String canonicalDiagKey = diagRef.canonicalKey();
    ResolvedRef shapeRef =
        refResolver.validateDiagramElementRef(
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
      String modelType = shapeRef.aliasMeta().modelOrDiagramType();
      if (collapsed != null && !"BPSubProcess".equals(modelType)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + modelType);
      }
      if (blackBox != null && !"BPPool".equals(modelType)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + modelType);
      }
    } else if (literalDiagram != null) {
      IDiagramElement elem = support.findDiagramElementById(literalDiagram, shapeRef.literalId());
      literalShape = (IShapeUIModel) elem;
      if (collapsed != null && !(literalShape instanceof IBPSubProcessUIModel)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: "
                + support.sanitizePlain(literalShape.getShapeType()));
      }
      if (blackBox != null && !(literalShape instanceof IBPPoolUIModel)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: "
                + support.sanitizePlain(literalShape.getShapeType()));
      }
    }

    if (parentChangeRequested
        && parentDiagramElementId != null
        && !parentDiagramElementId.isEmpty()) {
      ResolvedRef parentShapeRef =
          refResolver.validateDiagramElementRef(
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
            support.findDiagramElementById(literalDiagram, parentShapeRef.literalId());
        if (rawParent instanceof IShapeUIModel
            && support.wouldCreateReparentCycle(
                literalShape, shapeRef.literalId(), (IShapeUIModel) rawParent)) {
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

    VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
    if (!CreateCombinedFragmentRequest.isSupportedOperator(operator)) {
      throw new VpValidationException("Unsupported operator: " + operator);
    }
    if (operands.isEmpty()) {
      throw new VpValidationException("operands must contain at least one operand");
    }
    for (CombinedFragmentOperandSpec operandSpec : operands) {
      if (operandSpec.getName() != null
          && operandSpec.getName().length() > VpWriteSupport.MAX_NAME_LENGTH) {
        throw new VpValidationException(
            "operand name must not exceed " + VpWriteSupport.MAX_NAME_LENGTH + " characters");
      }
    }
    if (width != null && width <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (height != null && height <= 0) {
      throw new VpValidationException("height must be positive");
    }

    ResolvedRef diagRef =
        refResolver.resolveAndCheckRef(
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
          diagRef.aliasMeta().modelOrDiagramType())) {
        throw new VpValidationException(
            "CombinedFragment can only be placed on an InteractionDiagram, got: "
                + diagRef.aliasMeta().modelOrDiagramType());
      }
    } else {
      IDiagramUIModel diagram = project.getDiagramById(diagRef.literalId());
      if (diagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
      }
      if (!(diagram instanceof IInteractionDiagramUIModel)
          && !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(diagram.getType())) {
        throw new VpValidationException(
            "CombinedFragment can only be placed on an InteractionDiagram, got: "
                + support.sanitizePlain(diagram.getType()));
      }
    }

    for (String lifelineId : coveredLifelineIds) {
      ResolvedRef lifelineRef =
          refResolver.resolveAndCheckRef(
              lifelineId,
              "covered_lifeline_ids",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (lifelineRef.isAliasRef()) {
        String type = lifelineRef.aliasMeta().modelOrDiagramType();
        if (!"InteractionLifeLine".equals(type) && !"InteractionActor".equals(type)) {
          throw new VpValidationException(
              "covered_lifeline_ids must reference InteractionLifeLine or InteractionActor, got: "
                  + type);
        }
      } else {
        IModelElement lifeline = support.findModelElementById(project, lifelineRef.literalId());
        if (lifeline == null) {
          throw new VpNotFoundException("Covered lifeline not found: " + lifelineRef.literalId());
        }
        if (!(lifeline instanceof IInteractionLifeLine)
            && !(lifeline instanceof IInteractionActor)) {
          throw new VpValidationException(
              "covered_lifeline_ids must reference InteractionLifeLine or InteractionActor, got: "
                  + support.sanitizePlain(lifeline.getModelType()));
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
        refResolver.resolveAndCheckRef(
            elementId,
            "element_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!elemRef.isAliasRef()
        && support.findModelElementById(project, elemRef.literalId()) == null) {
      throw new VpNotFoundException("Element not found: " + elemRef.literalId());
    }

    ResolvedRef diagRef =
        refResolver.resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!diagRef.isAliasRef() && project.getDiagramById(diagRef.literalId()) == null) {
      throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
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
        refResolver.resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!diagRef.isAliasRef() && project.getDiagramById(diagRef.literalId()) == null) {
      throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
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
        if (outcome.compensation() != null) {
          journal.add(outcome.compensation());
        }
        if (alias != null && outcome.primaryId() != null) {
          resolvedAliases.put(alias, outcome.primaryId());
        }
        results.add(
            new BatchOperationResultDto(
                i, op, alias, outcome.primaryId(), outcome.resultPayload()));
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
          IDiagramElement shape = support.findDiagramElementById(diagram, shapeId);
          if (shape != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  IDiagramElement parentShape =
                      shape instanceof IShapeUIModel ? ((IShapeUIModel) shape).getParent() : null;
                  if (parentShape != null) {
                    VpParentAttachmentSupport.syncDiagramContainment(
                        parentShape, null, shape.getModelElement());
                  }
                  DiagramWriteDelegate.removeDiagramElementView(diagram, shape);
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
}
