package io.github.venth.vpmcp.adapter;

import com.vp.plugin.model.IExtension;
import com.vp.plugin.model.IExtensionPoint;
import com.vp.plugin.model.IFlowOfEventItem;
import com.vp.plugin.model.IFlowOfEventItemContainer;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IStep;
import com.vp.plugin.model.IStepContainer;
import com.vp.plugin.model.IUseCase;
import com.vp.plugin.model.IUseCaseDescriptionItemContainer;
import io.github.venth.vpmcp.domain.UseCaseDetailsDto;
import io.github.venth.vpmcp.domain.UseCaseExtensionDto;
import io.github.venth.vpmcp.domain.UseCaseExtensionPointDto;
import io.github.venth.vpmcp.domain.UseCaseFlowDto;
import io.github.venth.vpmcp.domain.UseCaseFlowItemDto;
import io.github.venth.vpmcp.domain.UseCaseScenarioDto;
import io.github.venth.vpmcp.domain.UseCaseStepDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class UseCaseFlowExtractor {

  public static final int DEFAULT_MAX_SCENARIOS = 50;
  public static final int DEFAULT_MAX_STEP_DEPTH = 10;

  private final TextSanitizer sanitizer;
  private final int maxScenarios;
  private final int maxStepDepth;

  public UseCaseFlowExtractor(TextSanitizer sanitizer) {
    this(sanitizer, DEFAULT_MAX_SCENARIOS, DEFAULT_MAX_STEP_DEPTH);
  }

  public UseCaseFlowExtractor(TextSanitizer sanitizer, int maxScenarios, int maxStepDepth) {
    this.sanitizer = Objects.requireNonNull(sanitizer, "sanitizer must not be null");
    if (maxScenarios < 1) {
      throw new IllegalArgumentException("maxScenarios must be >= 1");
    }
    if (maxStepDepth < 1) {
      throw new IllegalArgumentException("maxStepDepth must be >= 1");
    }
    this.maxScenarios = maxScenarios;
    this.maxStepDepth = maxStepDepth;
  }

  public Optional<UseCaseDetailsDto> extract(IModelElement element) {
    if (!(element instanceof IUseCase)) {
      return Optional.empty();
    }
    return Optional.of(extract((IUseCase) element));
  }

  public UseCaseDetailsDto extract(IUseCase useCase) {
    Objects.requireNonNull(useCase, "useCase must not be null");

    Optional<String> preConditions = sanitizeOptional(useCase.getPreConditions());
    Optional<String> postConditions = sanitizeOptional(useCase.getPostConditions());

    boolean[] truncated = new boolean[] {false};
    List<UseCaseScenarioDto> scenarios = extractScenarios(useCase, truncated);
    List<UseCaseFlowDto> flows = extractFlows(useCase);
    List<UseCaseExtensionPointDto> extensionPoints = extractExtensionPoints(useCase);

    return new UseCaseDetailsDto(
        preConditions, postConditions, scenarios, flows, extensionPoints, truncated[0]);
  }

  private List<UseCaseScenarioDto> extractScenarios(IUseCase useCase, boolean[] truncated) {
    IStepContainer[] containers = useCase.toStepContainerArray();
    if (containers == null || containers.length == 0) {
      return List.of();
    }

    List<UseCaseScenarioDto> scenarios = new ArrayList<>();
    for (IStepContainer container : containers) {
      if (container == null) {
        continue;
      }
      if (scenarios.size() >= maxScenarios) {
        truncated[0] = true;
        break;
      }
      Set<Object> activePath = Collections.newSetFromMap(new IdentityHashMap<>());
      List<UseCaseStepDto> steps = extractSteps(container.toStepArray(), 0, activePath, truncated);
      List<UseCaseExtensionDto> extensions =
          extractExtensions(container.toExtensionArray(), 0, activePath, truncated);
      scenarios.add(
          new UseCaseScenarioDto(
              sanitizeTrim(container.getId()),
              sanitizeTrim(container.getName()),
              steps,
              extensions,
              sanitizeOptional(container.getActivityDiagramId()),
              sanitizeOptional(container.getSequenceDiagramId())));
    }
    return scenarios;
  }

  private List<UseCaseStepDto> extractSteps(
      IStep[] rawSteps, int depth, Set<Object> activePath, boolean[] truncated) {
    if (rawSteps == null || rawSteps.length == 0) {
      return List.of();
    }
    if (depth >= maxStepDepth) {
      for (IStep step : rawSteps) {
        if (step != null) {
          truncated[0] = true;
          break;
        }
      }
      return List.of();
    }

    List<UseCaseStepDto> result = new ArrayList<>(rawSteps.length);
    for (IStep step : rawSteps) {
      if (step == null || !activePath.add(step)) {
        continue;
      }
      try {
        String text = sanitizeTrim(step.getStepWithReferencedModels());
        if (text.isEmpty()) {
          text = sanitizeTrim(step.getName());
        }
        List<UseCaseStepDto> subSteps =
            extractSteps(step.toStepArray(), depth + 1, activePath, truncated);
        List<UseCaseExtensionDto> extensions =
            extractExtensions(step.toExtensionArray(), depth + 1, activePath, truncated);
        result.add(
            new UseCaseStepDto(
                sanitizeTrim(step.getId()),
                text,
                mapStepType(step.getType()),
                subSteps,
                extensions));
      } finally {
        activePath.remove(step);
      }
    }
    return result;
  }

  private List<UseCaseExtensionDto> extractExtensions(
      IExtension[] rawExtensions, int depth, Set<Object> activePath, boolean[] truncated) {
    if (rawExtensions == null || rawExtensions.length == 0) {
      return List.of();
    }
    if (depth >= maxStepDepth) {
      for (IExtension ext : rawExtensions) {
        if (ext != null) {
          truncated[0] = true;
          break;
        }
      }
      return List.of();
    }

    List<UseCaseExtensionDto> result = new ArrayList<>(rawExtensions.length);
    for (IExtension ext : rawExtensions) {
      if (ext == null || !activePath.add(ext)) {
        continue;
      }
      try {
        String text = sanitizeTrim(ext.getStepWithReferencedModels());
        if (text.isEmpty()) {
          text = sanitizeTrim(ext.getName());
        }
        IUseCase extPoint = ext.getExtensionPoint();
        Optional<String> extensionPointUseCaseId =
            extPoint != null ? sanitizeOptional(extPoint.getId()) : Optional.empty();
        List<UseCaseStepDto> subSteps =
            extractSteps(ext.toSubStepArray(), depth + 1, activePath, truncated);
        result.add(
            new UseCaseExtensionDto(
                sanitizeTrim(ext.getId()),
                text,
                mapExtensionType(ext.getType()),
                extensionPointUseCaseId,
                subSteps));
      } finally {
        activePath.remove(ext);
      }
    }
    return result;
  }

  private List<UseCaseFlowDto> extractFlows(IUseCase useCase) {
    List<IUseCaseDescriptionItemContainer> descriptions = new ArrayList<>();
    IUseCaseDescriptionItemContainer mainDescription = useCase.getUseCaseDescription();
    if (mainDescription != null) {
      descriptions.add(mainDescription);
    }
    IUseCaseDescriptionItemContainer[] alternatives =
        useCase.toAlternativeUseCaseDescriptionArray();
    if (alternatives != null) {
      for (IUseCaseDescriptionItemContainer alt : alternatives) {
        if (alt != null) {
          descriptions.add(alt);
        }
      }
    }

    List<UseCaseFlowDto> flows = new ArrayList<>();
    for (IUseCaseDescriptionItemContainer description : descriptions) {
      IFlowOfEventItemContainer[] flowContainers = description.toFlowOfEventItemContainerArray();
      if (flowContainers == null) {
        continue;
      }
      for (IFlowOfEventItemContainer flowContainer : flowContainers) {
        if (flowContainer == null) {
          continue;
        }
        List<UseCaseFlowItemDto> items = extractFlowItems(flowContainer.toFlowOfEventItemArray());
        flows.add(
            new UseCaseFlowDto(
                sanitizeTrim(flowContainer.getName()),
                sanitizeOptional(flowContainer.getInputHeader()),
                sanitizeOptional(flowContainer.getResponseHeader()),
                items));
      }
    }
    return flows;
  }

  private List<UseCaseFlowItemDto> extractFlowItems(IFlowOfEventItem[] rawItems) {
    if (rawItems == null || rawItems.length == 0) {
      return List.of();
    }
    List<UseCaseFlowItemDto> items = new ArrayList<>(rawItems.length);
    for (IFlowOfEventItem item : rawItems) {
      if (item == null) {
        continue;
      }
      items.add(
          new UseCaseFlowItemDto(
              item.getSequenceNumber(),
              mapFlowEventType(item.getEventType()),
              sanitizeTrim(item.getValue())));
    }
    items.sort(Comparator.comparingInt(UseCaseFlowItemDto::getSequenceNumber));
    return items;
  }

  private List<UseCaseExtensionPointDto> extractExtensionPoints(IUseCase useCase) {
    IModelElement[] children = useCase.toChildArray();
    if (children == null || children.length == 0) {
      return List.of();
    }
    List<UseCaseExtensionPointDto> points = new ArrayList<>();
    for (IModelElement child : children) {
      if (child instanceof IExtensionPoint) {
        IExtensionPoint ep = (IExtensionPoint) child;
        points.add(
            new UseCaseExtensionPointDto(
                sanitizeTrim(ep.getId()), sanitizeTrim(ep.getName()), ep.getSequenceNumber()));
      }
    }
    points.sort(
        Comparator.comparingInt(UseCaseExtensionPointDto::getSequenceNumber)
            .thenComparing(UseCaseExtensionPointDto::getId));
    return points;
  }

  private static String mapStepType(int type) {
    switch (type) {
      case IStep.TYPE_NORMAL:
        return "NORMAL";
      case IStep.TYPE_IF:
        return "IF";
      case IStep.TYPE_ELSE_IF:
        return "ELSE_IF";
      case IStep.TYPE_ELSE:
        return "ELSE";
      case IStep.TYPE_WHILE_LOOP:
        return "WHILE_LOOP";
      case IStep.TYPE_FOR_EACH:
        return "FOR_EACH";
      case IStep.TYPE_EXIT_LOOP:
        return "EXIT_LOOP";
      case IStep.TYPE_LOOP_UNTIL:
        return "LOOP_UNTIL";
      case IStep.TYPE_JUMP:
        return "JUMP";
      case IStep.TYPE_EXIT:
        return "EXIT";
      case IStep.TYPE_SYSTEM_RESPONSE:
        return "SYSTEM_RESPONSE";
      default:
        return "UNKNOWN_" + type;
    }
  }

  private static String mapExtensionType(int type) {
    switch (type) {
      case IExtension.TYPE_NORMAL:
        return "NORMAL";
      case IExtension.TYPE_JUMP:
        return "JUMP";
      default:
        return "UNKNOWN_" + type;
    }
  }

  private static String mapFlowEventType(int eventType) {
    switch (eventType) {
      case IFlowOfEventItem.EVENT_TYPE_INPUT:
        return "INPUT";
      case IFlowOfEventItem.EVENT_TYPE_RESPONSE:
        return "RESPONSE";
      default:
        return "UNKNOWN_" + eventType;
    }
  }

  private Optional<String> sanitizeOptional(String value) {
    String cleaned = sanitizeTrim(value);
    return cleaned.isEmpty() ? Optional.empty() : Optional.of(cleaned);
  }

  private String sanitizeTrim(String value) {
    return sanitizer.sanitize(value).trim();
  }
}
