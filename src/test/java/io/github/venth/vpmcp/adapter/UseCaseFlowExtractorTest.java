package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class UseCaseFlowExtractorTest {

  private final UseCaseFlowExtractor extractor = new UseCaseFlowExtractor(new TextSanitizer());

  @Test
  void shouldReturnEmptyForNonUseCaseModelElements() {
    IModelElement plain =
        (IModelElement)
            Proxy.newProxyInstance(
                IModelElement.class.getClassLoader(),
                new Class<?>[] {IModelElement.class},
                (proxy, method, args) -> defaultReturn(method.getReturnType()));

    assertThat(extractor.extract((IModelElement) null)).isEmpty();
    assertThat(extractor.extract(plain)).isEmpty();
  }

  @Test
  void shouldExtractConditionsScenariosStepsExtensionsFlowsAndSortedExtensionPoints() {
    IUseCase fraudUseCase = new UseCaseStubBuilder().id("uc-fraud").name("Fraud Check").build();

    IStep extSubStep =
        new StepStubBuilder()
            .id("st-ext-1")
            .stepWithRef(null)
            .name("Log declined\u0000 attempt")
            .type(IStep.TYPE_SYSTEM_RESPONSE)
            .build();
    IExtension stepExtension =
        new ExtensionStubBuilder()
            .id("ext-1")
            .stepWithRef("Card declined -> [Fraud Check]")
            .type(IExtension.TYPE_JUMP)
            .extensionPoint(fraudUseCase)
            .subSteps(extSubStep)
            .build();
    IStep nestedStep =
        new StepStubBuilder().id("st-1-1").stepWithRef("Validate CVV").type(IStep.TYPE_IF).build();
    IStep mainStep =
        new StepStubBuilder()
            .id("st-1")
            .stepWithRef("User enters card details")
            .type(IStep.TYPE_NORMAL)
            .steps(nestedStep)
            .extensions(stepExtension)
            .build();

    IExtension containerExtension =
        new ExtensionStubBuilder()
            .id("ext-global")
            .stepWithRef("")
            .name("Session expired")
            .type(IExtension.TYPE_NORMAL)
            .build();

    IStepContainer scenario =
        new StepContainerStubBuilder()
            .id("sc-1")
            .name("Primary Scenario")
            .steps(mainStep, null)
            .extensions(containerExtension)
            .activityDiagramId("act-1")
            .sequenceDiagramId("seq-1")
            .build();

    IFlowOfEventItem item2 =
        stubFlowItem(2, IFlowOfEventItem.EVENT_TYPE_RESPONSE, "System confirms order");
    IFlowOfEventItem item1 =
        stubFlowItem(1, IFlowOfEventItem.EVENT_TYPE_INPUT, "Customer submits\u0000 order");
    IFlowOfEventItemContainer mainFlow =
        stubFlowContainer("Basic Flow", "Actor", "System", item2, null, item1);
    IUseCaseDescriptionItemContainer mainDesc = stubDescriptionContainer(mainFlow);

    IFlowOfEventItem altItem =
        stubFlowItem(1, IFlowOfEventItem.EVENT_TYPE_RESPONSE, "Display error");
    IFlowOfEventItemContainer altFlow = stubFlowContainer("Alt Flow", "", "System", altItem);
    IUseCaseDescriptionItemContainer altDesc = stubDescriptionContainer(altFlow);

    IExtensionPoint epLate = stubExtensionPoint("ep-2", "After Payment", 2);
    IExtensionPoint epEarlyB = stubExtensionPoint("ep-1b", "Before Payment B", 1);
    IExtensionPoint epEarlyA = stubExtensionPoint("ep-1a", "Before Payment A", 1);
    IModelElement nonExtChild =
        (IModelElement)
            Proxy.newProxyInstance(
                IModelElement.class.getClassLoader(),
                new Class<?>[] {IModelElement.class},
                (proxy, method, args) -> defaultReturn(method.getReturnType()));

    IUseCase useCase =
        new UseCaseStubBuilder()
            .id("uc-checkout")
            .name("Checkout")
            .preConditions("Cart has items\u0000")
            .postConditions("Order is saved")
            .stepContainers(scenario)
            .useCaseDescription(mainDesc)
            .alternativeDescriptions(altDesc)
            .children(epLate, nonExtChild, epEarlyB, epEarlyA)
            .build();

    Optional<UseCaseDetailsDto> resultOpt = extractor.extract((IModelElement) useCase);
    assertThat(resultOpt).isPresent();
    UseCaseDetailsDto details = resultOpt.get();

    assertThat(details.getPreConditions()).contains("Cart has items");
    assertThat(details.getPostConditions()).contains("Order is saved");
    assertThat(details.isScenariosTruncated()).isFalse();

    assertThat(details.getScenarios())
        .containsExactly(
            new UseCaseScenarioDto(
                "sc-1",
                "Primary Scenario",
                List.of(
                    new UseCaseStepDto(
                        "st-1",
                        "User enters card details",
                        "NORMAL",
                        List.of(
                            new UseCaseStepDto(
                                "st-1-1", "Validate CVV", "IF", List.of(), List.of())),
                        List.of(
                            new UseCaseExtensionDto(
                                "ext-1",
                                "Card declined -> [Fraud Check]",
                                "JUMP",
                                Optional.of("uc-fraud"),
                                List.of(
                                    new UseCaseStepDto(
                                        "st-ext-1",
                                        "Log declined attempt",
                                        "SYSTEM_RESPONSE",
                                        List.of(),
                                        List.of())))))),
                List.of(
                    new UseCaseExtensionDto(
                        "ext-global", "Session expired", "NORMAL", Optional.empty(), List.of())),
                Optional.of("act-1"),
                Optional.of("seq-1")));

    assertThat(details.getFlows())
        .containsExactly(
            new UseCaseFlowDto(
                "Basic Flow",
                Optional.of("Actor"),
                Optional.of("System"),
                List.of(
                    new UseCaseFlowItemDto(1, "INPUT", "Customer submits order"),
                    new UseCaseFlowItemDto(2, "RESPONSE", "System confirms order"))),
            new UseCaseFlowDto(
                "Alt Flow",
                Optional.empty(),
                Optional.of("System"),
                List.of(new UseCaseFlowItemDto(1, "RESPONSE", "Display error"))));

    assertThat(details.getExtensionPoints())
        .containsExactly(
            new UseCaseExtensionPointDto("ep-1a", "Before Payment A", 1),
            new UseCaseExtensionPointDto("ep-1b", "Before Payment B", 1),
            new UseCaseExtensionPointDto("ep-2", "After Payment", 2));
  }

  @Test
  void shouldTruncateWhenScenarioLimitOrStepDepthLimitExceededAndGuardAgainstCycles() {
    UseCaseFlowExtractor cappedExtractor = new UseCaseFlowExtractor(new TextSanitizer(), 2, 2);

    IStepContainer sc1 = new StepContainerStubBuilder().id("sc-1").name("S1").build();
    IStepContainer sc2 = new StepContainerStubBuilder().id("sc-2").name("S2").build();
    IStepContainer sc3 = new StepContainerStubBuilder().id("sc-3").name("S3").build();

    IUseCase manyScenariosUc =
        new UseCaseStubBuilder().id("uc-many").stepContainers(sc1, sc2, sc3).build();

    UseCaseDetailsDto manyResult = cappedExtractor.extract(manyScenariosUc);
    assertThat(manyResult.getScenarios()).hasSize(2);
    assertThat(manyResult.isScenariosTruncated()).isTrue();

    // Depth limit = 2: depth 0 -> depth 1 -> depth 2 (truncated!)
    IStep deepLeaf = new StepStubBuilder().id("st-d2").stepWithRef("Depth 2").build();
    IStep midStep =
        new StepStubBuilder().id("st-d1").stepWithRef("Depth 1").steps(deepLeaf).build();
    IStep rootStep =
        new StepStubBuilder().id("st-d0").stepWithRef("Depth 0").steps(midStep).build();
    IStepContainer deepScenario =
        new StepContainerStubBuilder().id("sc-deep").name("Deep").steps(rootStep).build();

    UseCaseDetailsDto deepResult =
        cappedExtractor.extract(
            new UseCaseStubBuilder().id("uc-deep").stepContainers(deepScenario).build());
    assertThat(deepResult.isScenariosTruncated()).isTrue();
    UseCaseStepDto extractedRoot = deepResult.getScenarios().get(0).getSteps().get(0);
    assertThat(extractedRoot.getSubSteps()).hasSize(1);
    assertThat(extractedRoot.getSubSteps().get(0).getSubSteps()).isEmpty();

    // Cyclic step graph: self-referencing step must not StackOverflow
    StepStubBuilder cyclicBuilder = new StepStubBuilder().id("st-cycle").stepWithRef("Loop");
    IStep cyclicStep = cyclicBuilder.build();
    cyclicBuilder.steps(cyclicStep);
    IStepContainer cyclicScenario =
        new StepContainerStubBuilder().id("sc-cyc").name("Cycle").steps(cyclicStep).build();

    UseCaseDetailsDto cyclicResult =
        extractor.extract(
            new UseCaseStubBuilder().id("uc-cyc").stepContainers(cyclicScenario).build());
    assertThat(cyclicResult.getScenarios()).hasSize(1);
    assertThat(cyclicResult.getScenarios().get(0).getSteps().get(0).getSubSteps()).isEmpty();
  }

  private static IExtensionPoint stubExtensionPoint(String id, String name, int sequenceNumber) {
    return (IExtensionPoint)
        Proxy.newProxyInstance(
            IExtensionPoint.class.getClassLoader(),
            new Class<?>[] {IExtensionPoint.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getSequenceNumber":
                  return sequenceNumber;
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static IFlowOfEventItem stubFlowItem(int seq, int eventType, String value) {
    return (IFlowOfEventItem)
        Proxy.newProxyInstance(
            IFlowOfEventItem.class.getClassLoader(),
            new Class<?>[] {IFlowOfEventItem.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getSequenceNumber":
                  return seq;
                case "getEventType":
                  return eventType;
                case "getValue":
                  return value;
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static IFlowOfEventItemContainer stubFlowContainer(
      String name, String inputHeader, String responseHeader, IFlowOfEventItem... items) {
    return (IFlowOfEventItemContainer)
        Proxy.newProxyInstance(
            IFlowOfEventItemContainer.class.getClassLoader(),
            new Class<?>[] {IFlowOfEventItemContainer.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getName":
                  return name;
                case "getInputHeader":
                  return inputHeader;
                case "getResponseHeader":
                  return responseHeader;
                case "toFlowOfEventItemArray":
                  return items;
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static IUseCaseDescriptionItemContainer stubDescriptionContainer(
      IFlowOfEventItemContainer... flows) {
    return (IUseCaseDescriptionItemContainer)
        Proxy.newProxyInstance(
            IUseCaseDescriptionItemContainer.class.getClassLoader(),
            new Class<?>[] {IUseCaseDescriptionItemContainer.class},
            (proxy, method, args) -> {
              if ("toFlowOfEventItemContainerArray".equals(method.getName())) {
                return flows;
              }
              return defaultReturn(method.getReturnType());
            });
  }

  private static Object defaultReturn(Class<?> returnType) {
    if (returnType == boolean.class) {
      return false;
    }
    if (returnType == int.class) {
      return 0;
    }
    if (returnType == long.class) {
      return 0L;
    }
    return null;
  }

  private static final class UseCaseStubBuilder {
    private String id = "";
    private String name = "";
    private String preConditions;
    private String postConditions;
    private IStepContainer[] stepContainers = new IStepContainer[0];
    private IUseCaseDescriptionItemContainer useCaseDescription;
    private IUseCaseDescriptionItemContainer[] alternativeDescriptions =
        new IUseCaseDescriptionItemContainer[0];
    private IModelElement[] children = new IModelElement[0];

    UseCaseStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    UseCaseStubBuilder name(String name) {
      this.name = name;
      return this;
    }

    UseCaseStubBuilder preConditions(String preConditions) {
      this.preConditions = preConditions;
      return this;
    }

    UseCaseStubBuilder postConditions(String postConditions) {
      this.postConditions = postConditions;
      return this;
    }

    UseCaseStubBuilder stepContainers(IStepContainer... stepContainers) {
      this.stepContainers = stepContainers;
      return this;
    }

    UseCaseStubBuilder useCaseDescription(IUseCaseDescriptionItemContainer desc) {
      this.useCaseDescription = desc;
      return this;
    }

    UseCaseStubBuilder alternativeDescriptions(IUseCaseDescriptionItemContainer... descs) {
      this.alternativeDescriptions = descs;
      return this;
    }

    UseCaseStubBuilder children(IModelElement... children) {
      this.children = children;
      return this;
    }

    IUseCase build() {
      return (IUseCase)
          Proxy.newProxyInstance(
              IUseCase.class.getClassLoader(),
              new Class<?>[] {IUseCase.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getId":
                    return id;
                  case "getName":
                    return name;
                  case "getPreConditions":
                    return preConditions;
                  case "getPostConditions":
                    return postConditions;
                  case "toStepContainerArray":
                    return stepContainers;
                  case "getUseCaseDescription":
                    return useCaseDescription;
                  case "toAlternativeUseCaseDescriptionArray":
                    return alternativeDescriptions;
                  case "toChildArray":
                    return children;
                  default:
                    return defaultReturn(method.getReturnType());
                }
              });
    }
  }

  private static final class StepContainerStubBuilder {
    private String id = "";
    private String name = "";
    private IStep[] steps = new IStep[0];
    private IExtension[] extensions = new IExtension[0];
    private String activityDiagramId;
    private String sequenceDiagramId;

    StepContainerStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    StepContainerStubBuilder name(String name) {
      this.name = name;
      return this;
    }

    StepContainerStubBuilder steps(IStep... steps) {
      this.steps = steps;
      return this;
    }

    StepContainerStubBuilder extensions(IExtension... extensions) {
      this.extensions = extensions;
      return this;
    }

    StepContainerStubBuilder activityDiagramId(String id) {
      this.activityDiagramId = id;
      return this;
    }

    StepContainerStubBuilder sequenceDiagramId(String id) {
      this.sequenceDiagramId = id;
      return this;
    }

    IStepContainer build() {
      return (IStepContainer)
          Proxy.newProxyInstance(
              IStepContainer.class.getClassLoader(),
              new Class<?>[] {IStepContainer.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getId":
                    return id;
                  case "getName":
                    return name;
                  case "toStepArray":
                    return steps;
                  case "toExtensionArray":
                    return extensions;
                  case "getActivityDiagramId":
                    return activityDiagramId;
                  case "getSequenceDiagramId":
                    return sequenceDiagramId;
                  default:
                    return defaultReturn(method.getReturnType());
                }
              });
    }
  }

  private static final class StepStubBuilder {
    private String id = "";
    private String name = "";
    private String stepWithRef = "";
    private int type = IStep.TYPE_NORMAL;
    private IStep[] steps = new IStep[0];
    private IExtension[] extensions = new IExtension[0];

    StepStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    StepStubBuilder name(String name) {
      this.name = name;
      return this;
    }

    StepStubBuilder stepWithRef(String text) {
      this.stepWithRef = text;
      return this;
    }

    StepStubBuilder type(int type) {
      this.type = type;
      return this;
    }

    StepStubBuilder steps(IStep... steps) {
      this.steps = steps;
      return this;
    }

    StepStubBuilder extensions(IExtension... extensions) {
      this.extensions = extensions;
      return this;
    }

    IStep build() {
      return (IStep)
          Proxy.newProxyInstance(
              IStep.class.getClassLoader(),
              new Class<?>[] {IStep.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getId":
                    return id;
                  case "getName":
                    return name;
                  case "getStepWithReferencedModels":
                    return stepWithRef;
                  case "getType":
                    return type;
                  case "toStepArray":
                    return steps;
                  case "toExtensionArray":
                    return extensions;
                  default:
                    return defaultReturn(method.getReturnType());
                }
              });
    }
  }

  private static final class ExtensionStubBuilder {
    private String id = "";
    private String name = "";
    private String stepWithRef = "";
    private int type = IExtension.TYPE_NORMAL;
    private IUseCase extensionPoint;
    private IStep[] subSteps = new IStep[0];

    ExtensionStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    ExtensionStubBuilder name(String name) {
      this.name = name;
      return this;
    }

    ExtensionStubBuilder stepWithRef(String text) {
      this.stepWithRef = text;
      return this;
    }

    ExtensionStubBuilder type(int type) {
      this.type = type;
      return this;
    }

    ExtensionStubBuilder extensionPoint(IUseCase ep) {
      this.extensionPoint = ep;
      return this;
    }

    ExtensionStubBuilder subSteps(IStep... subSteps) {
      this.subSteps = subSteps;
      return this;
    }

    IExtension build() {
      return (IExtension)
          Proxy.newProxyInstance(
              IExtension.class.getClassLoader(),
              new Class<?>[] {IExtension.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getId":
                    return id;
                  case "getName":
                    return name;
                  case "getStepWithReferencedModels":
                    return stepWithRef;
                  case "getType":
                    return type;
                  case "getExtensionPoint":
                    return extensionPoint;
                  case "toSubStepArray":
                    return subSteps;
                  default:
                    return defaultReturn(method.getReturnType());
                }
              });
    }
  }
}
