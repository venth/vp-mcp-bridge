package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.model.IActivation;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import io.github.venth.vpmcp.adapter.RepositoryNavigationService;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Filters Visual Paradigm internal metadata, lookup containers, and already-inlined sub-models from
 * snapshot {@code elements[]}, while keeping semantic containers such as {@code Package}, {@code
 * Model}, {@code Subsystem}, {@code DataType}, {@code PrimitiveType}, and {@code Comment}.
 */
final class SnapshotNoiseFilter {

  private static final Set<String> RETAINED_TYPES_FROM_ORPHAN_EXCLUSION =
      Set.of("Package", "Model", "Subsystem", "DataType", "PrimitiveType", "Comment");

  private static final Set<String> INLINED_INTERNAL_TYPES =
      Set.of(
          "Activation",
          "ConstraintElement",
          "CompositeValueSpecification",
          "Trigger",
          "Guard",
          "Step",
          "DTBRuleConditionValue",
          "DTBRuleActionValue",
          "DTBCondition",
          "DTBAction",
          "DTBRule");

  private SnapshotNoiseFilter() {}

  static boolean isExcluded(
      IModelElement element, String modelType, Set<String> attachedBehaviorIds) {
    if (element == null) {
      return true;
    }
    if (element instanceof IRelationship
        || element instanceof IRelationshipEnd
        || element instanceof IActivation) {
      return true;
    }
    String id = element.getId();
    if (id != null && attachedBehaviorIds.contains(id.trim())) {
      return true;
    }
    String type = modelType != null ? modelType.trim() : "";
    if (isExcludedType(type)) {
      return true;
    }
    Set<IModelElement> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    IModelElement ancestor = element.getParent();
    while (ancestor != null && seen.add(ancestor)) {
      String ancestorType = ancestor.getModelType();
      if (ancestorType != null && isVpInternalMetadataType(ancestorType.trim())) {
        return true;
      }
      ancestor = ancestor.getParent();
    }
    return false;
  }

  static String resolveEffectiveParentId(IModelElement element, Set<String> attachedBehaviorIds) {
    if (element == null) {
      return null;
    }
    Set<IModelElement> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    IModelElement current = element.getParent();
    while (current != null && seen.add(current)) {
      String parentType = current.getModelType();
      String normalizedType = parentType != null ? parentType.trim() : "";
      if (!isExcluded(current, normalizedType, attachedBehaviorIds)) {
        String id = current.getId();
        return (id != null && !id.trim().isEmpty()) ? id.trim() : null;
      }
      if (isVpInternalMetadataType(normalizedType)) {
        return null;
      }
      current = current.getParent();
    }
    return null;
  }

  private static boolean isExcludedType(String modelType) {
    if (modelType.isEmpty()) {
      return false;
    }
    if (RETAINED_TYPES_FROM_ORPHAN_EXCLUSION.contains(modelType)) {
      return false;
    }
    if (RepositoryNavigationService.EXCLUDED_ORPHAN_TYPES.contains(modelType)) {
      return true;
    }
    if (INLINED_INTERNAL_TYPES.contains(modelType)) {
      return true;
    }
    if (isVpInternalMetadataType(modelType)) {
      return true;
    }
    if (modelType.startsWith("BP")
        && (modelType.endsWith("Trigger")
            || modelType.endsWith("Result")
            || modelType.endsWith("Flow"))) {
      return true;
    }
    if (modelType.startsWith("BPLoop")
        || (modelType.startsWith("BPGateway") && !modelType.equals("BPGateway"))
        || modelType.startsWith("ActionType")) {
      return true;
    }
    return false;
  }

  private static boolean isVpInternalMetadataType(String modelType) {
    if (modelType.isEmpty()) {
      return false;
    }
    if (modelType.endsWith("Container")) {
      return true;
    }
    return modelType.equals("ProjectFormat")
        || modelType.startsWith("ProjectDefault")
        || modelType.startsWith("ProjectElement")
        || modelType.startsWith("ProjectFill")
        || modelType.startsWith("ProjectLine")
        || modelType.startsWith("Viewpoint")
        || modelType.startsWith("PMStatus")
        || modelType.startsWith("PMDifficulty")
        || modelType.startsWith("PMDiscipline")
        || modelType.startsWith("PMIteration")
        || modelType.startsWith("PMPhase")
        || modelType.startsWith("PMPriority")
        || modelType.startsWith("PMVersion")
        || modelType.startsWith("PMAuthor")
        || modelType.startsWith("BMMAssessment")
        || modelType.startsWith("BMMAsset")
        || modelType.startsWith("BMMBusinessRule")
        || modelType.startsWith("BMMInfluencer")
        || modelType.startsWith("BRKeyword")
        || modelType.startsWith("BrainstormNoteTag")
        || modelType.startsWith("BusinessRuleType")
        || modelType.startsWith("ChartType")
        || modelType.startsWith("StyleSet")
        || modelType.startsWith("DBLookup")
        || modelType.startsWith("WFScenario")
        || modelType.equals("ApiProfile")
        || modelType.equals("UeXcelerInfo")
        || modelType.equals("GenericModel");
  }
}
