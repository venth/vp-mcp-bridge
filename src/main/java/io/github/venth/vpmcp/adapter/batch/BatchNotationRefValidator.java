package io.github.venth.vpmcp.adapter.batch;

import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.ComponentDeploymentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RichUmlWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Cross-step {@code $ref:} compatibility checks for notation-specific specs in batch mutations. */
public final class BatchNotationRefValidator {

  private static final String REF_PLACEHOLDER_ID = "ref-placeholder";
  private static final Set<String> TYPE_CAPABLE_MODEL_TYPES =
      Set.of("Class", "Interface", "DataType", "Component", "Actor");
  private static final Set<String> BOUNDARY_HOST_MODEL_TYPES =
      Set.of("BPTask", "BPSubProcess", "BPCallActivity");

  private final VpWriteSupport support;
  private final BatchRefResolver refResolver;
  private final BpmnWriteValidator bpmnWriteValidator;
  private final ActivityStateWriteDelegate activityStateWriteDelegate;
  private final ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate;

  public BatchNotationRefValidator(
      VpWriteSupport support,
      BatchRefResolver refResolver,
      BpmnWriteValidator bpmnWriteValidator,
      ActivityStateWriteDelegate activityStateWriteDelegate,
      ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate) {
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.refResolver = Objects.requireNonNull(refResolver, "refResolver must not be null");
    this.bpmnWriteValidator =
        Objects.requireNonNull(bpmnWriteValidator, "bpmnWriteValidator must not be null");
    this.activityStateWriteDelegate =
        Objects.requireNonNull(
            activityStateWriteDelegate, "activityStateWriteDelegate must not be null");
    this.componentDeploymentWriteDelegate =
        Objects.requireNonNull(
            componentDeploymentWriteDelegate, "componentDeploymentWriteDelegate must not be null");
  }

  public void validateAttributeSpecWithRefs(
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
    RichUmlWriteDelegate.validateAttributeSpec(probe);
  }

  public void validateOperationSpecWithRefs(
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
    RichUmlWriteDelegate.validateOperationSpec(probe);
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
        refResolver.resolveAndCheckRef(
            rawTypeId,
            fieldName,
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (ref.isAliasRef()) {
      if (!TYPE_CAPABLE_MODEL_TYPES.contains(ref.aliasMeta().modelOrDiagramType())) {
        throw new VpValidationException(
            fieldName
                + " must reference a Class, Interface, DataType, Component, or Actor, got: "
                + ref.aliasMeta().modelOrDiagramType());
      }
      return REF_PLACEHOLDER_ID;
    }
    IModelElement elem = support.findModelElementById(project, ref.literalId());
    if (elem == null) {
      throw new VpNotFoundException(
          "Type element not found for " + fieldName + ": " + ref.literalId());
    }
    if (!RichUmlWriteDelegate.isSupportedTypeElement(elem)) {
      throw new VpValidationException(
          fieldName
              + " must reference a Class, Interface, DataType, Component, or Actor, got: "
              + support.sanitizePlain(elem.getModelType()));
    }
    return ref.literalId();
  }

  public void validateBaseClassifierRef(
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
      RichUmlWriteDelegate.validateBaseClassifierId("", allowEmptyDetach);
      return;
    }
    ResolvedRef ref =
        refResolver.resolveAndCheckRef(
            rawBaseClassifierId,
            "base_classifier_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (ref.isAliasRef()) {
      if (!TYPE_CAPABLE_MODEL_TYPES.contains(ref.aliasMeta().modelOrDiagramType())) {
        throw new VpValidationException(
            "base_classifier_id must reference a Class, Interface, DataType, Component, or Actor,"
                + " got: "
                + ref.aliasMeta().modelOrDiagramType());
      }
      return;
    }
    IModelElement elem = support.findModelElementById(project, ref.literalId());
    if (elem == null) {
      throw new VpNotFoundException("Base classifier not found: " + ref.literalId());
    }
    if (!RichUmlWriteDelegate.isSupportedTypeElement(elem)) {
      throw new VpValidationException(
          "base_classifier_id must reference a Class, Interface, DataType, Component, or Actor,"
              + " got: "
              + support.sanitizePlain(elem.getModelType()));
    }
  }

  public void validateBpmnSpecWithRefs(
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
          refResolver.resolveAndCheckRef(
              sanitizedAttachedToId,
              "bpmn.attached_to_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (hostRef.isAliasRef()) {
        if (!BOUNDARY_HOST_MODEL_TYPES.contains(hostRef.aliasMeta().modelOrDiagramType())) {
          throw new VpValidationException(
              "bpmn.attached_to_id must reference a BPTask, BPSubProcess, or BPCallActivity, got: "
                  + hostRef.aliasMeta().modelOrDiagramType());
        }
        sanitizedAttachedToId = REF_PLACEHOLDER_ID;
      } else {
        IModelElement host = support.findModelElementById(project, hostRef.literalId());
        if (host == null) {
          throw new VpNotFoundException("Attached host element not found: " + hostRef.literalId());
        }
        if (!BpmnWriteValidator.isBoundaryHost(host)) {
          throw new VpValidationException(
              "bpmn.attached_to_id must reference a BPTask, BPSubProcess, or BPCallActivity, got: "
                  + support.sanitizePlain(host.getModelType()));
        }
        sanitizedAttachedToId = hostRef.literalId();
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

    BpmnWriteValidator.validateBpmnSpecEnums(probe);
    if (literalTarget != null) {
      bpmnWriteValidator.validateBpmnSpecForTargetElement(probe, literalTarget);
    } else if (normalizedModelType != null) {
      if (isUpdate
          && ("BPSequenceFlow".equals(normalizedModelType)
              || "BPMessageFlow".equals(normalizedModelType))) {
        BpmnWriteValidator.validateBpmnSpecForRelationshipType(probe, normalizedModelType);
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
        BpmnWriteValidator.validateBpmnSpecForModelType(createCheckProbe, normalizedModelType);
      } else {
        BpmnWriteValidator.validateBpmnSpecForModelType(probe, normalizedModelType);
      }
    }
  }

  public void validateActivitySpecWithRefs(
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
          refResolver.resolveAndCheckRef(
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
        IModelElement rep = support.findModelElementById(project, repRef.literalId());
        if (rep == null) {
          throw new VpNotFoundException("Represents element not found: " + repRef.literalId());
        }
        sanitizedRepresentsId = repRef.literalId();
      }
    }
    ActivityElementSpec probe = new ActivityElementSpec(spec.getGuard(), sanitizedRepresentsId);
    if (literalTarget != null) {
      activityStateWriteDelegate.validateActivitySpecForTargetElement(
          probe, literalTarget, isUpdate);
    } else if (normalizedModelType != null) {
      if (isUpdate
          && ("ControlFlow".equals(normalizedModelType)
              || "ObjectFlow".equals(normalizedModelType))) {
        ActivityStateWriteDelegate.validateActivitySpecForRelationshipType(
            probe, normalizedModelType);
      } else if (isUpdate
          && "ActivityPartition".equals(normalizedModelType)
          && "".equals(sanitizedRepresentsId)) {
        ActivityStateWriteDelegate.validateActivitySpecForModelType(
            new ActivityElementSpec(probe.getGuard(), null), normalizedModelType);
      } else {
        ActivityStateWriteDelegate.validateActivitySpecForModelType(probe, normalizedModelType);
      }
    }
  }

  public void validateComponentSpecWithRefs(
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
          refResolver.resolveAndCheckRef(
              rawTypeId,
              "component.type_id",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (typeRef.isAliasRef()) {
        String refType = typeRef.aliasMeta().modelOrDiagramType();
        if (!TYPE_CAPABLE_MODEL_TYPES.contains(refType)) {
          throw new VpValidationException(
              "component.type_id must reference a Class, Interface, Component, Actor, or DataType,"
                  + " got: "
                  + refType);
        }
        probeTypeId = REF_PLACEHOLDER_ID;
      } else {
        IModelElement target = support.findModelElementById(project, typeRef.literalId());
        if (target == null) {
          throw new VpNotFoundException(
              "Type element not found for component.type_id: " + typeRef.literalId());
        }
        if (!RichUmlWriteDelegate.isSupportedTypeElement(target)) {
          throw new VpValidationException(
              "component.type_id must reference a Class, Interface, Component, Actor, or DataType,"
                  + " got: "
                  + support.sanitizePlain(target.getModelType()));
        }
        probeTypeId = typeRef.literalId();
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
      componentDeploymentWriteDelegate.validateComponentSpecForTargetElement(probe, literalElement);
    } else {
      ComponentDeploymentWriteDelegate.validateComponentSpecForModelType(
          probe, normalizedModelType);
    }
  }
}
