package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalActivitySpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalAttributeSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBpmnSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalComponentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalDeploymentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalOperationSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalRequirementSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStateMachineSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalString;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringList;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringMap;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalTestCaseSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readRequiredString;

import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.ComponentDeploymentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RequirementWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpElementInstantiator;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Phase 1 upfront validation for {@code create_element} and {@code update_element} batch steps. */
public final class BatchElementStepValidator {

  private final VpWriteSupport support;
  private final BatchRefResolver refResolver;
  private final BatchNotationRefValidator notationRefValidator;
  private final BatchHierarchyValidator hierarchyValidator;
  private final ActivityStateWriteDelegate activityStateWriteDelegate;
  private final ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate;
  private final RequirementWriteDelegate requirementWriteDelegate;

  public BatchElementStepValidator(
      VpWriteSupport support,
      BatchRefResolver refResolver,
      BatchNotationRefValidator notationRefValidator,
      BatchHierarchyValidator hierarchyValidator,
      ActivityStateWriteDelegate activityStateWriteDelegate,
      ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate,
      RequirementWriteDelegate requirementWriteDelegate) {
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.refResolver = Objects.requireNonNull(refResolver, "refResolver must not be null");
    this.notationRefValidator =
        Objects.requireNonNull(notationRefValidator, "notationRefValidator must not be null");
    this.hierarchyValidator =
        Objects.requireNonNull(hierarchyValidator, "hierarchyValidator must not be null");
    this.activityStateWriteDelegate =
        Objects.requireNonNull(
            activityStateWriteDelegate, "activityStateWriteDelegate must not be null");
    this.componentDeploymentWriteDelegate =
        Objects.requireNonNull(
            componentDeploymentWriteDelegate, "componentDeploymentWriteDelegate must not be null");
    this.requirementWriteDelegate =
        Objects.requireNonNull(
            requirementWriteDelegate, "requirementWriteDelegate must not be null");
  }

  public AliasMeta validateCreateElement(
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

    return new AliasMeta(BatchAliasKind.ELEMENT, normalizedType, null, name);
  }

  public void validateUpdateElement(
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
}
