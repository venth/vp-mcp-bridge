package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.property.IModelProperty;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModelLabelResolverTest {

  private final ModelLabelResolver resolver = new ModelLabelResolver();

  @Test
  void shouldResolveColonClassifierWhenNameIsEmptyAndBaseClassifierIsModelElement() {
    IModelElement classifier =
        stubElement(IModelElement.class, "cls-bus", "  EventBus  ", Map.of());
    IModelElement lifeline =
        stubElement(IModelElement.class, "   ", Map.of("baseClassifier", classifier));

    ModelLabelResolver.ResolvedLabel resolved = resolver.resolve(lifeline);
    assertThat(resolved.name()).isEqualTo(": EventBus");
    assertThat(resolved.classifierId()).isEqualTo("cls-bus");
  }

  @Test
  void shouldResolveNameColonClassifierWhenBaseClassifierIsString() {
    IModelElement lifeline =
        stubElement(IModelElement.class, "  bus ", Map.of("baseClassifier", " EventBus "));

    ModelLabelResolver.ResolvedLabel resolved = resolver.resolve(lifeline);
    assertThat(resolved.name()).isEqualTo("bus : EventBus");
    assertThat(resolved.classifierId()).isNull();
  }

  @Test
  void shouldResolveReferencedActorOnInteractionActor() {
    IModelElement actorRef = stubElement(IModelElement.class, "act-cust", "Customer", Map.of());
    IInteractionActor interactionActor =
        stubElement(IInteractionActor.class, "", Map.of("referencedActor", actorRef));
    IInteractionActor namedInteractionActor =
        stubElement(IInteractionActor.class, "buyer", Map.of("referencedActor", actorRef));

    ModelLabelResolver.ResolvedLabel unnamedResolved = resolver.resolve(interactionActor);
    assertThat(unnamedResolved.name()).isEqualTo(": Customer");
    assertThat(unnamedResolved.classifierId()).isEqualTo("act-cust");

    ModelLabelResolver.ResolvedLabel namedResolved = resolver.resolve(namedInteractionActor);
    assertThat(namedResolved.name()).isEqualTo("buyer : Customer");
    assertThat(namedResolved.classifierId()).isEqualTo("act-cust");
  }

  @Test
  void shouldResolveTypeOnAttributeAndPort() {
    IModelElement uuidType = stubElement(IModelElement.class, "cls-uuid", "UUID", Map.of());
    IAttribute attribute = stubElement(IAttribute.class, "orderId", Map.of("type", uuidType));
    IPort port = stubElement(IPort.class, "events", Map.of("type", "EventStream"));

    ModelLabelResolver.ResolvedLabel attrResolved = resolver.resolve(attribute);
    assertThat(attrResolved.name()).isEqualTo("orderId : UUID");
    assertThat(attrResolved.classifierId()).isEqualTo("cls-uuid");

    ModelLabelResolver.ResolvedLabel portResolved = resolver.resolve(port);
    assertThat(portResolved.name()).isEqualTo("events : EventStream");
    assertThat(portResolved.classifierId()).isNull();
  }

  @Test
  void shouldFallbackToShapeCustomTextWhenNameAndClassifierAreEmpty() {
    IModelElement unnamed = stubElement(IModelElement.class, "", Map.of());
    IShapeUIModel shape = stubShape("  Custom Note  ");

    assertThat(resolver.resolve(unnamed, shape))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("Custom Note", null));
    assertThat(resolver.resolve(null, shape))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("Custom Note", null));
    assertThat(resolver.resolve(unnamed, null))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("", null));
    assertThat(resolver.resolve(null, null))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("", null));
  }

  @Test
  void shouldNotDuplicateClassifierSuffixWhenNameAlreadyContainsIt() {
    IModelElement classifier = stubElement(IModelElement.class, "cls-bus", "EventBus", Map.of());
    IModelElement alreadySuffixed =
        stubElement(IModelElement.class, "bus : EventBus", Map.of("baseClassifier", classifier));
    IModelElement alreadyColonOnly =
        stubElement(IModelElement.class, ": EventBus", Map.of("baseClassifier", "EventBus"));

    assertThat(resolver.resolve(alreadySuffixed))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("bus : EventBus", "cls-bus"));
    assertThat(resolver.resolve(alreadyColonOnly))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel(": EventBus", null));
  }

  @Test
  void shouldNotDuplicateWhenRawNameEqualsClassifierNameExactlyButKeepDifferentCase() {
    IModelElement operatorClassifier =
        stubElement(IModelElement.class, "cls-operator", "Operator", Map.of());
    IModelElement identicalName =
        stubElement(IModelElement.class, "Operator", Map.of("baseClassifier", operatorClassifier));
    IModelElement differentCaseName =
        stubElement(IModelElement.class, "operator", Map.of("baseClassifier", operatorClassifier));
    IModelElement identicalStringClassifier =
        stubElement(IModelElement.class, "Operator", Map.of("baseClassifier", "Operator"));

    assertThat(resolver.resolve(identicalName))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("Operator", "cls-operator"));
    assertThat(resolver.resolve(differentCaseName))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("operator : Operator", "cls-operator"));
    assertThat(resolver.resolve(identicalStringClassifier))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("Operator", null));
  }

  @Test
  void shouldRespectPropertyOrderAndSkipBlankOrUnsupportedValues() {
    IModelElement blankModel = stubElement(IModelElement.class, "cls-blank", "   ", Map.of());
    Map<String, Object> props = new HashMap<>();
    props.put("baseClassifier", blankModel);
    props.put("referencedActor", 42);
    props.put("classifier", "OrderClassifier");
    props.put("type", "IgnoredType");
    IModelElement element = stubElement(IModelElement.class, "item", props);

    assertThat(resolver.resolve(element))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("item : OrderClassifier", null));
  }

  @Test
  void shouldReturnRawNameWhenNoClassifierPropertyExists() {
    IModelElement element = stubElement(IModelElement.class, "  OrderService  ", Map.of());

    assertThat(resolver.resolve(element))
        .isEqualTo(new ModelLabelResolver.ResolvedLabel("OrderService", null));
  }

  private static <T extends IModelElement> T stubElement(
      Class<T> type, String name, Map<String, Object> properties) {
    return stubElement(type, null, name, properties);
  }

  private static <T extends IModelElement> T stubElement(
      Class<T> type, String id, String name, Map<String, Object> properties) {
    return type.cast(
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelPropertyByName":
                  String propName = (String) args[0];
                  if (!properties.containsKey(propName)) {
                    return null;
                  }
                  return stubProperty(propName, properties.get(propName));
                case "equals":
                  return proxy == args[0];
                case "hashCode":
                  return System.identityHashCode(proxy);
                case "toString":
                  return type.getSimpleName()
                      + "@"
                      + Integer.toHexString(System.identityHashCode(proxy));
                default:
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
              }
            }));
  }

  private static IModelProperty stubProperty(String name, Object value) {
    return new IModelProperty(name, IModelProperty.TYPE_STRING, null) {
      @Override
      public void setValue(Object v) {
        throw new UnsupportedOperationException();
      }

      @Override
      public Object getValue() {
        return value;
      }

      @Override
      public boolean isAllowModify() {
        return false;
      }
    };
  }

  private static IShapeUIModel stubShape(String customText) {
    return (IShapeUIModel)
        Proxy.newProxyInstance(
            IShapeUIModel.class.getClassLoader(),
            new Class<?>[] {IShapeUIModel.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getCustomText":
                  return customText;
                case "equals":
                  return proxy == args[0];
                case "hashCode":
                  return System.identityHashCode(proxy);
                case "toString":
                  return "ShapeStub@" + Integer.toHexString(System.identityHashCode(proxy));
                default:
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
              }
            });
  }
}
