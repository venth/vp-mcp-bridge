package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Validation, mutation, and behavioral cleanup helpers for Activity and State Machine elements. */
public final class ActivityStateWriteDelegate {

  private final VpWriteSupport support;

  public ActivityStateWriteDelegate(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public static void validateActivitySpecForModelType(
      ActivityElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    if ("ActivityPartition".equals(normalizedType)) {
      if (spec.hasFlowFields()) {
        throw new VpValidationException("activity.guard is only valid for ControlFlow/ObjectFlow");
      }
      if (spec.getRepresentsId() != null) {
        if (spec.getRepresentsId().isEmpty()) {
          throw new VpValidationException("activity.representsId must not be empty on create");
        }
        VpWriteSupport.requireValidId(spec.getRepresentsId(), "activity.representsId");
      }
      return;
    }
    throw new VpValidationException(
        "activity payload is only valid for ActivityPartition, ControlFlow, and ObjectFlow, got: "
            + normalizedType);
  }

  public static void validateActivitySpecForRelationshipType(
      ActivityElementSpec spec, String relType) {
    if (spec == null) {
      return;
    }
    if ("ControlFlow".equals(relType) || "ObjectFlow".equals(relType)) {
      if (spec.hasPartitionFields()) {
        throw new VpValidationException(
            "activity.representsId is only valid for ActivityPartition");
      }
      return;
    }
    throw new VpValidationException(
        "activity payload is only valid for ControlFlow and ObjectFlow, got: " + relType);
  }

  public void validateActivitySpecForTargetElement(
      ActivityElementSpec spec, IModelElement element, boolean allowEmptyClear) {
    if (element instanceof IActivityPartition) {
      if (spec.hasFlowFields()) {
        throw new VpValidationException("activity.guard is only valid for ControlFlow/ObjectFlow");
      }
      if (spec.getRepresentsId() != null) {
        if (spec.getRepresentsId().isEmpty()) {
          if (!allowEmptyClear) {
            throw new VpValidationException("activity.representsId must not be empty");
          }
        } else {
          VpWriteSupport.requireValidId(spec.getRepresentsId(), "activity.representsId");
        }
      }
      return;
    }
    if (element instanceof IControlFlow
        || element instanceof IObjectFlow
        || element instanceof IActivityObjectFlow) {
      if (spec.hasPartitionFields()) {
        throw new VpValidationException(
            "activity.representsId is only valid for ActivityPartition");
      }
      return;
    }
    throw new VpValidationException(
        "activity payload is only valid for ActivityPartition, ControlFlow, and ObjectFlow, got: "
            + support.sanitizePlain(element.getModelType()));
  }

  public static void validateStateMachineSpecEnums(StateMachineElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getKind() != null
        && !StateMachineElementSpec.isSupportedTransitionKind(spec.getKind())) {
      throw new VpValidationException("Unsupported stateMachine.kind: " + spec.getKind());
    }
  }

  public static void validateStateMachineSpecForModelType(
      StateMachineElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateStateMachineSpecEnums(spec);
    if ("State2".equals(normalizedType)) {
      if (spec.hasTransitionFields()) {
        throw new VpValidationException(
            "Only entry, doActivity, and exit are valid in stateMachine payload for State");
      }
      return;
    }
    throw new VpValidationException(
        "stateMachine payload is only valid for State (State2) elements, got: " + normalizedType);
  }

  public static void validateStateMachineSpecForRelationshipType(
      StateMachineElementSpec spec, String relType) {
    if (spec == null) {
      return;
    }
    validateStateMachineSpecEnums(spec);
    if ("Transition2".equals(relType)) {
      if (spec.hasStateFields()) {
        throw new VpValidationException(
            "Only trigger, guard, effect, and kind are valid in stateMachine payload for"
                + " Transition");
      }
      return;
    }
    throw new VpValidationException(
        "stateMachine payload is only valid for Transition (Transition2), got: " + relType);
  }

  public void validateStateMachineSpecForTargetElement(
      StateMachineElementSpec spec, IModelElement element) {
    validateStateMachineSpecEnums(spec);
    if (element instanceof IState2) {
      if (spec.hasTransitionFields()) {
        throw new VpValidationException(
            "Only entry, doActivity, and exit are valid in stateMachine payload for State");
      }
      return;
    }
    if (element instanceof ITransition2) {
      if (spec.hasStateFields()) {
        throw new VpValidationException(
            "Only trigger, guard, effect, and kind are valid in stateMachine payload for"
                + " Transition");
      }
      return;
    }
    throw new VpValidationException(
        "stateMachine payload is only valid for State (State2) and Transition (Transition2), got: "
            + support.sanitizePlain(element.getModelType()));
  }

  public IModelElement resolveOptionalRepresentsElement(
      IProject project, ActivityElementSpec spec) {
    if (spec == null || spec.getRepresentsId() == null || spec.getRepresentsId().isEmpty()) {
      return null;
    }
    IModelElement elem = support.findModelElementById(project, spec.getRepresentsId());
    if (elem == null) {
      throw new VpNotFoundException("Represents element not found: " + spec.getRepresentsId());
    }
    return elem;
  }

  public static void syncActivityPartitionContainment(
      IDiagramElement oldParentShape, IDiagramElement newParentShape, IModelElement childModel) {
    if (childModel == null) {
      return;
    }
    IModelElement oldParentModel = oldParentShape != null ? oldParentShape.getModelElement() : null;
    IModelElement newParentModel = newParentShape != null ? newParentShape.getModelElement() : null;
    if (oldParentModel instanceof IActivityPartition && oldParentModel != newParentModel) {
      ((IActivityPartition) oldParentModel).removeContainedElement(childModel);
    }
    if (newParentModel instanceof IActivityPartition && oldParentModel != newParentModel) {
      ((IActivityPartition) newParentModel).addContainedElement(childModel);
    }
  }

  public static StateMachineElementSpec mergeTransitionGuard(
      StateMachineElementSpec spec, String topLevelGuard) {
    if (spec == null) {
      return new StateMachineElementSpec(null, null, null, null, topLevelGuard, null, null);
    }
    if (spec.getGuard() != null || topLevelGuard == null) {
      return spec;
    }
    return new StateMachineElementSpec(
        spec.getEntry(),
        spec.getDoActivity(),
        spec.getExit(),
        spec.getTrigger(),
        topLevelGuard,
        spec.getEffect(),
        spec.getKind());
  }

  public static void applyActivitySpec(
      IModelElement element,
      ActivityElementSpec spec,
      IModelElement resolvedRepresents,
      VpModelElementFactory factory) {
    if (element instanceof IActivityPartition && spec.getRepresentsId() != null) {
      IActivityPartition partition = (IActivityPartition) element;
      partition.setRepresents(spec.getRepresentsId().isEmpty() ? null : resolvedRepresents);
    }
    if (spec.getGuard() != null) {
      applyActivityFlowGuard(element, spec.getGuard(), factory);
    }
  }

  public static void applyActivityFlowGuard(
      IModelElement flow, String guardValue, VpModelElementFactory factory) {
    if (guardValue == null) {
      return;
    }
    if (flow instanceof IControlFlow) {
      ((IControlFlow) flow).setGuard(guardValue);
      return;
    }
    if (flow instanceof IActivityObjectFlow) {
      ((IActivityObjectFlow) flow).setGuard(guardValue);
      return;
    }
    if (flow instanceof IObjectFlow) {
      IObjectFlow objectFlow = (IObjectFlow) flow;
      IGuard oldGuard = objectFlow.getGuard();
      if (oldGuard != null) {
        objectFlow.setGuard(null);
        oldGuard.delete();
      }
      if (!guardValue.isEmpty()) {
        IGuard newGuard = factory.createGuard();
        newGuard.setExpression(guardValue);
        objectFlow.setGuard(newGuard);
      }
    }
  }

  public static void applyStateMachineSpec(
      IModelElement element, StateMachineElementSpec spec, VpModelElementFactory factory) {
    if (element instanceof IState2) {
      applyStateMachineStateSpec((IState2) element, spec, factory);
    } else if (element instanceof ITransition2) {
      applyStateMachineTransitionSpec((ITransition2) element, spec, factory);
    }
  }

  public static void applyStateMachineStateSpec(
      IState2 state, StateMachineElementSpec spec, VpModelElementFactory factory) {
    if (spec.getEntry() != null) {
      replaceStateActivity(state::getEntry, state::setEntry, spec.getEntry(), factory);
    }
    if (spec.getDoActivity() != null) {
      replaceStateActivity(
          state::getDoActivity, state::setDoActivity, spec.getDoActivity(), factory);
    }
    if (spec.getExit() != null) {
      replaceStateActivity(state::getExit, state::setExit, spec.getExit(), factory);
    }
  }

  private static void replaceStateActivity(
      Supplier<IActivity> getter,
      Consumer<IActivity> setter,
      String value,
      VpModelElementFactory factory) {
    IActivity old = getter.get();
    if (old != null) {
      setter.accept(null);
      old.delete();
    }
    if (!value.isEmpty()) {
      IActivity created = factory.createActivity();
      created.setName(value);
      setter.accept(created);
    }
  }

  public static void applyStateMachineTransitionSpec(
      ITransition2 transition, StateMachineElementSpec spec, VpModelElementFactory factory) {
    if (spec.getTrigger() != null) {
      clearTransitionTriggers(transition);
      if (!spec.getTrigger().isEmpty()) {
        ITrigger trigger = factory.createTrigger();
        trigger.setName(spec.getTrigger());
        transition.addTriggers2(trigger);
      }
    }
    if (spec.getGuard() != null) {
      clearTransitionGuard(transition);
      if (!spec.getGuard().isEmpty()) {
        IConstraintElement constraint = factory.createConstraintElement();
        constraint.setName(spec.getGuard());
        ICompositeValueSpecification valueSpec = factory.createCompositeValueSpecification();
        valueSpec.setValue(spec.getGuard());
        constraint.setSpecification(valueSpec);
        transition.setGuard(constraint);
      }
    }
    if (spec.getEffect() != null) {
      clearTransitionEffect(transition);
      if (!spec.getEffect().isEmpty()) {
        IActivity effect = factory.createActivity();
        effect.setName(spec.getEffect());
        effect.setBody(spec.getEffect());
        transition.setEffect(effect);
      }
    }
    if (spec.getKind() != null) {
      transition.setKind(mapTransitionKind(spec.getKind()));
    }
  }

  private static int mapTransitionKind(String kind) {
    switch (kind) {
      case "internal":
        return ITransition2.KIND_INTERNAL;
      case "local":
        return ITransition2.KIND_LOCAL;
      case "external":
      default:
        return ITransition2.KIND_EXTERNAL;
    }
  }

  private static void clearTransitionTriggers(ITransition2 transition) {
    ITrigger[] triggers2 = transition.toTriggers2Array();
    if (triggers2 != null) {
      for (ITrigger old : triggers2) {
        if (old != null) {
          transition.removeTriggers2(old);
          old.delete();
        }
      }
    }
    IModelElement[] triggers = transition.toTriggerArray();
    if (triggers != null) {
      for (IModelElement old : triggers) {
        if (old != null) {
          transition.removeTrigger(old);
          old.delete();
        }
      }
    }
  }

  private static void clearTransitionGuard(ITransition2 transition) {
    IConstraintElement old = transition.getGuard();
    if (old != null) {
      transition.setGuard(null);
      ICompositeValueSpecification oldSpec = old.getSpecification();
      if (oldSpec != null) {
        old.setSpecification(null);
        oldSpec.delete();
      }
      old.delete();
    }
  }

  private static void clearTransitionEffect(ITransition2 transition) {
    IModelElement old = transition.getEffect();
    if (old != null) {
      transition.setEffect(null);
      old.delete();
    }
  }

  public static void deleteBehavioralSubElements(IModelElement element) {
    if (element == null) {
      return;
    }
    deleteBehavioralSubElementsRecursive(
        element, Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  private static void deleteBehavioralSubElementsRecursive(
      IModelElement element, Set<IModelElement> visited) {
    if (element == null || !visited.add(element)) {
      return;
    }
    if (element instanceof IState2) {
      IState2 state = (IState2) element;
      IActivity entry = state.getEntry();
      if (entry != null) {
        state.setEntry(null);
        entry.delete();
      }
      IActivity doActivity = state.getDoActivity();
      if (doActivity != null) {
        state.setDoActivity(null);
        doActivity.delete();
      }
      IActivity exit = state.getExit();
      if (exit != null) {
        state.setExit(null);
        exit.delete();
      }
    } else if (element instanceof ITransition2) {
      ITransition2 transition = (ITransition2) element;
      clearTransitionTriggers(transition);
      clearTransitionGuard(transition);
      clearTransitionEffect(transition);
    } else if (element instanceof IObjectFlow) {
      IObjectFlow flow = (IObjectFlow) element;
      IGuard guard = flow.getGuard();
      if (guard != null) {
        flow.setGuard(null);
        guard.delete();
      }
    } else if (element instanceof ITestCase) {
      RequirementWriteDelegate.clearTestCaseSteps((ITestCase) element);
    }
    IModelElement[] children = element.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        deleteBehavioralSubElementsRecursive(child, visited);
      }
    }
  }
}
