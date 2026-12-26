package io.github.venth.vpmcp.adapter.batch;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Resolves and validates {@code $ref:<alias>} references across batch mutation steps. */
public final class BatchRefResolver {

  private final VpWriteSupport support;

  public BatchRefResolver(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public ResolvedRef resolveAndCheckRef(
      String rawValue,
      String fieldName,
      Set<BatchAliasKind> allowedKinds,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    if (rawValue == null || rawValue.isBlank()) {
      throw BatchModels.phase1Error(
          "validation_error", "Field '" + fieldName + "' is required", stepIndex, op, dryRun);
    }
    String trimmed = rawValue.trim();
    if (trimmed.startsWith(BatchMutateRequest.REF_PREFIX)) {
      String aliasName = trimmed.substring(BatchMutateRequest.REF_PREFIX.length());
      if (!BatchMutateRequest.ALIAS_PATTERN.matcher(aliasName).matches()) {
        throw BatchModels.phase1Error(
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
          throw BatchModels.phase1Error(
              "invalid_ref",
              "Self-reference '" + trimmed + "' in '" + fieldName + "' is not allowed",
              stepIndex,
              op,
              dryRun);
        }
        if (futureStep != null && futureStep > stepIndex) {
          throw BatchModels.phase1Error(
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
        throw BatchModels.phase1Error(
            "invalid_ref",
            "Unknown alias reference '" + trimmed + "' in '" + fieldName + "'",
            stepIndex,
            op,
            dryRun);
      }
      if (!allowedKinds.contains(meta.kind())) {
        throw BatchModels.phase1Error(
            "ref_kind_mismatch",
            "Reference '"
                + trimmed
                + "' in '"
                + fieldName
                + "' has kind '"
                + meta.kind().getWireName()
                + "', which is incompatible with expected kind(s) "
                + BatchModels.formatKinds(allowedKinds),
            stepIndex,
            op,
            dryRun);
      }
      return ResolvedRef.alias(aliasName, meta);
    }

    if (!IdValidator.isValid(trimmed)) {
      throw BatchModels.phase1Error(
          "validation_error", "Invalid " + fieldName, stepIndex, op, dryRun);
    }
    return ResolvedRef.literal(trimmed);
  }

  public ResolvedRef validateDiagramElementRef(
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
      if (shapeRef.aliasMeta().diagramKey() != null
          && !shapeRef.aliasMeta().diagramKey().equals(canonicalDiagKey)) {
        throw BatchModels.phase1Error(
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
      throw BatchModels.phase1Error(
          "not_found",
          "Literal "
              + fieldName
              + " '"
              + shapeRef.literalId()
              + "' cannot exist on a newly created diagram",
          stepIndex,
          op,
          dryRun);
    }
    IDiagramElement elem = support.findDiagramElementById(literalDiagram, shapeRef.literalId());
    if (elem == null) {
      throw BatchModels.phase1Error(
          "not_found",
          "Diagram element not found for " + fieldName + ": " + shapeRef.literalId(),
          stepIndex,
          op,
          dryRun);
    }
    if (requireShape && !(elem instanceof IShapeUIModel)) {
      throw BatchModels.phase1Error(
          "validation_error",
          fieldName + " must reference a shape diagram element, got: " + elem.getShapeType(),
          stepIndex,
          op,
          dryRun);
    }
    return shapeRef;
  }

  public static String substituteRef(String rawValue, Map<String, String> aliases) {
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

  public static AttributeSpec resolveAttributeSpecRefs(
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

  public static OperationSpec resolveOperationSpecRefs(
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

  public static BpmnElementSpec resolveBpmnSpecRefs(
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

  public static ActivityElementSpec resolveActivitySpecRefs(
      ActivityElementSpec spec, Map<String, String> aliases) {
    if (spec == null) {
      return null;
    }
    return new ActivityElementSpec(spec.getGuard(), substituteRef(spec.getRepresentsId(), aliases));
  }

  public static ComponentElementSpec resolveComponentSpecRefs(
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
}
