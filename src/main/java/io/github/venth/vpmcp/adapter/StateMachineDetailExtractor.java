package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IChoice;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IDeepHistory;
import com.vp.plugin.model.IFinalState2;
import com.vp.plugin.model.IFork;
import com.vp.plugin.model.IInitialPseudoState;
import com.vp.plugin.model.IJoin;
import com.vp.plugin.model.IJunction;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOpaqueBehavior;
import com.vp.plugin.model.IRegion;
import com.vp.plugin.model.IShallowHistory;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITerminate;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineEdgeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class StateMachineDetailExtractor {

  private final TextSanitizer textSanitizer;

  public StateMachineDetailExtractor() {
    this(new TextSanitizer());
  }

  public StateMachineDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public Optional<StateMachineDetailsDto> extractDetails(IModelElement element) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IState2) {
      IState2 state = (IState2) element;
      return Optional.of(
          StateMachineDetailsDto.state(
              extractBehaviorText(state.getEntry()),
              extractBehaviorText(state.getDoActivity()),
              extractBehaviorText(state.getExit()),
              isCompositeState(state, null)));
    }
    String pseudoKind = resolvePseudoStateKind(element);
    if (pseudoKind != null) {
      return Optional.of(StateMachineDetailsDto.pseudoState(pseudoKind));
    }
    if (element instanceof ITransition2) {
      ITransition2 transition = (ITransition2) element;
      return Optional.of(
          StateMachineDetailsDto.transition(
              extractTransitionTrigger(transition),
              extractTransitionGuard(transition),
              extractBehaviorText(transition.getEffect()),
              resolveTransitionKind(transition.getKind())));
    }
    return Optional.empty();
  }

  public Optional<StateMachineNodeSummaryDto> extractNodeSummary(
      IModelElement element, IShapeUIModel shape) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IState2) {
      IState2 state = (IState2) element;
      return Optional.of(
          StateMachineNodeSummaryDto.state(
              extractBehaviorText(state.getEntry()),
              extractBehaviorText(state.getDoActivity()),
              extractBehaviorText(state.getExit()),
              isCompositeState(state, shape)));
    }
    String pseudoKind = resolvePseudoStateKind(element);
    if (pseudoKind != null) {
      return Optional.of(StateMachineNodeSummaryDto.pseudoState(pseudoKind));
    }
    return Optional.empty();
  }

  public Optional<StateMachineEdgeSummaryDto> extractEdgeSummary(IModelElement element) {
    if (!(element instanceof ITransition2)) {
      return Optional.empty();
    }
    ITransition2 transition = (ITransition2) element;
    String trigger = extractTransitionTrigger(transition);
    String guard = extractTransitionGuard(transition);
    String effect = extractBehaviorText(transition.getEffect());
    String kind = resolveTransitionKind(transition.getKind());
    String nonDefaultKind = "external".equals(kind) ? null : kind;
    StateMachineEdgeSummaryDto summary =
        new StateMachineEdgeSummaryDto(trigger, guard, effect, nonDefaultKind);
    return summary.isEmpty() ? Optional.empty() : Optional.of(summary);
  }

  static String resolvePseudoStateKind(IModelElement element) {
    if (element instanceof IInitialPseudoState) {
      return "initial";
    }
    if (element instanceof IFinalState2) {
      return "final";
    }
    if (element instanceof IChoice) {
      return "choice";
    }
    if (element instanceof IJunction) {
      return "junction";
    }
    if (element instanceof IShallowHistory) {
      return "shallow_history";
    }
    if (element instanceof IDeepHistory) {
      return "deep_history";
    }
    if (element instanceof ITerminate) {
      return "terminate";
    }
    if (element instanceof IFork) {
      return "fork";
    }
    if (element instanceof IJoin) {
      return "join";
    }
    return null;
  }

  public static String resolveTransitionKind(int kind) {
    switch (kind) {
      case ITransition2.KIND_INTERNAL:
        return "internal";
      case ITransition2.KIND_LOCAL:
        return "local";
      case ITransition2.KIND_EXTERNAL:
      default:
        return "external";
    }
  }

  private boolean isCompositeState(IState2 state, IShapeUIModel shape) {
    IRegion[] regions = state.toRegionArray();
    if (regions != null && regions.length > 0) {
      return true;
    }
    IModelElement[] children = state.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        if (child instanceof IState2
            || child instanceof IRegion
            || resolvePseudoStateKind(child) != null) {
          return true;
        }
      }
    }
    if (shape != null) {
      IShapeUIModel[] childShapes = shape.toChildArray();
      if (childShapes != null && childShapes.length > 0) {
        return true;
      }
    } else {
      IDiagramElement[] views = state.getDiagramElements();
      if (views != null) {
        for (IDiagramElement view : views) {
          if (view != null) {
            IShapeUIModel[] childShapes = view.toChildArray();
            if (childShapes != null && childShapes.length > 0) {
              return true;
            }
          }
        }
      }
    }
    return false;
  }

  public String extractBehaviorText(IModelElement behavior) {
    if (behavior == null) {
      return null;
    }
    String name = sanitizePlain(behavior.getName());
    if (!name.isEmpty()) {
      return name;
    }
    if (behavior instanceof IActivity) {
      String body = sanitizePlain(((IActivity) behavior).getBody());
      if (!body.isEmpty()) {
        return body;
      }
    } else if (behavior instanceof IOpaqueBehavior) {
      String body = sanitizePlain(((IOpaqueBehavior) behavior).getBody());
      if (!body.isEmpty()) {
        return body;
      }
    }
    return null;
  }

  public String extractTransitionTrigger(ITransition2 transition) {
    List<String> names = new ArrayList<>();
    ITrigger[] triggers2 = transition.toTriggers2Array();
    if (triggers2 != null && triggers2.length > 0) {
      for (ITrigger t : triggers2) {
        if (t == null) {
          continue;
        }
        String text = sanitizePlain(t.getName());
        if (text.isEmpty() && t.getEvent() != null) {
          text = sanitizePlain(t.getEvent().getName());
        }
        if (!text.isEmpty()) {
          names.add(text);
        }
      }
    }
    if (names.isEmpty()) {
      IModelElement[] triggers = transition.toTriggerArray();
      if (triggers != null && triggers.length > 0) {
        for (IModelElement t : triggers) {
          if (t == null) {
            continue;
          }
          String text = sanitizePlain(t.getName());
          if (!text.isEmpty()) {
            names.add(text);
          }
        }
      }
    }
    return names.isEmpty() ? null : String.join(", ", names);
  }

  public String extractTransitionGuard(ITransition2 transition) {
    IConstraintElement guard = transition.getGuard();
    if (guard == null) {
      return null;
    }
    ICompositeValueSpecification spec = guard.getSpecification();
    if (spec != null) {
      String val = sanitizePlain(spec.getValueAsString());
      if (!val.isEmpty()) {
        return val;
      }
      String text = sanitizePlain(spec.getValueAsText());
      if (!text.isEmpty()) {
        return text;
      }
    }
    String name = sanitizePlain(guard.getName());
    return name.isEmpty() ? null : name;
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }
}
