package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeCreate;
import com.vp.plugin.model.IActionTypeDestroy;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActionTypeTerminate;
import com.vp.plugin.model.IActionTypeUninterpreted;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.ParameterDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SemanticDetailExtractorTest {

  private final SemanticDetailExtractor extractor =
      new SemanticDetailExtractor(new TextSanitizer());

  @Test
  void shouldExtractTaggedValuesSkipEmptySanitizeHtmlAndEnforce50ItemLimit() {
    IModelElement refClass = stubModelElement("cls-pay", "PaymentService");
    IStereotype stereo = stubStereotype("archimate\u0000");

    ITaggedValue stringTv =
        new TaggedValueStubBuilder()
            .name("owner\u0000")
            .type(ITaggedValue.TYPE_STRING)
            .valueAsText("billing\u0000-team")
            .stereotype(stereo)
            .build();
    ITaggedValue htmlTv =
        new TaggedValueStubBuilder()
            .name("notes")
            .type(ITaggedValue.TYPE_HTML)
            .htmlValue("<html><body><p>Line <b>1</b> &amp; 2</p></body></html>")
            .build();
    ITaggedValue modelRefTv =
        new TaggedValueStubBuilder()
            .name("delegate")
            .type(ITaggedValue.TYPE_MODEL_ELEMENT)
            .valueAsElement(refClass)
            .build();
    ITaggedValue modelRefUnnamedTv =
        new TaggedValueStubBuilder()
            .name("targetRef")
            .type(ITaggedValue.TYPE_MODEL_ELEMENT)
            .valueAsModel(stubModelElement("cls-anon", ""))
            .build();
    ITaggedValue boolTv =
        new TaggedValueStubBuilder()
            .name("critical")
            .type(ITaggedValue.TYPE_BOOLEAN)
            .valueAsString("true")
            .build();
    ITaggedValue emptyNameTv =
        new TaggedValueStubBuilder()
            .name("")
            .type(ITaggedValue.TYPE_STRING)
            .valueAsText("ignored")
            .build();
    ITaggedValue emptyValueTv =
        new TaggedValueStubBuilder()
            .name("blankTag")
            .type(ITaggedValue.TYPE_STRING)
            .valueAsText("\u0000")
            .build();

    IModelElement element =
        stubElementWithTaggedValues(
            stringTv,
            null,
            emptyNameTv,
            emptyValueTv,
            htmlTv,
            modelRefTv,
            modelRefUnnamedTv,
            boolTv);

    SemanticDetailExtractor.TaggedValuesResult result = extractor.extractTaggedValues(element);

    assertThat(result.truncated()).isFalse();
    assertThat(result.items())
        .containsExactly(
            new TaggedValueDto(
                "owner", "billing-team", "string", Optional.empty(), Optional.of("archimate")),
            new TaggedValueDto("notes", "Line 1 & 2", "html"),
            new TaggedValueDto(
                "delegate",
                "PaymentService",
                "modelElement",
                Optional.of("cls-pay"),
                Optional.empty()),
            new TaggedValueDto(
                "targetRef", "", "modelElement", Optional.of("cls-anon"), Optional.empty()),
            new TaggedValueDto("critical", "true", "boolean"));

    ITaggedValue[] many = new ITaggedValue[55];
    for (int i = 0; i < 55; i++) {
      many[i] =
          new TaggedValueStubBuilder()
              .name("tag_" + i)
              .type(ITaggedValue.TYPE_INTEGER)
              .valueAsString(String.valueOf(i))
              .build();
    }
    SemanticDetailExtractor.TaggedValuesResult capped =
        extractor.extractTaggedValues(stubElementWithTaggedValues(many));
    assertThat(capped.items()).hasSize(50);
    assertThat(capped.truncated()).isTrue();
    assertThat(capped.items().get(0)).isEqualTo(new TaggedValueDto("tag_0", "0", "integer"));

    assertThat(extractor.extractTaggedValues(null).items()).isEmpty();
    assertThat(extractor.extractTaggedValues(stubModelElement("m-empty", "Empty")).items())
        .isEmpty();
  }

  @Test
  void shouldExtractOperationDetailsAndParametersWithModifiersAndFlags() {
    IModelElement orderClass = stubModelElement("cls-order", "Order");
    IModelElement itemClass = stubModelElement("cls-item", "OrderItem");

    IParameter p1 =
        new ParameterStubBuilder()
            .name("items\u0000")
            .typeAsElement(itemClass)
            .typeModifier("[]")
            .direction(IParameter.DIRECTION_IN)
            .multiplicity("1..*")
            .defaultValueAsText("emptyList()")
            .build();
    IParameter p2 =
        new ParameterStubBuilder()
            .name("dryRun")
            .typeAsString("boolean")
            .direction(IParameter.DIRECTION_IN)
            .defaultValueAsString("false")
            .build();

    IOperation op =
        new OperationStubBuilder()
            .visibility(IOperation.VISIBILITY_PUBLIC)
            .returnTypeAsElement(orderClass)
            .typeModifier("[]")
            .parameters(p1, null, p2)
            .isAbstract(true)
            .isStatic(true)
            .isLeaf(true)
            .isQuery(true)
            .scope(IOperation.SCOPE_CLASSIFIER)
            .build();

    Optional<OperationDetailsDto> resultOpt = extractor.extractOperationDetails(op);

    assertThat(resultOpt).isPresent();
    OperationDetailsDto details = resultOpt.get();
    assertThat(details.getVisibility()).contains(IOperation.VISIBILITY_PUBLIC);
    assertThat(details.getReturnType()).contains("Order[]");
    assertThat(details.getReturnTypeElementId()).contains("cls-order");
    assertThat(details.isAbstract()).isTrue();
    assertThat(details.isStatic()).isTrue();
    assertThat(details.isLeaf()).isTrue();
    assertThat(details.isQuery()).isTrue();
    assertThat(details.getScope()).contains(IOperation.SCOPE_CLASSIFIER);
    assertThat(details.getParameters())
        .containsExactly(
            new ParameterDto(
                "items",
                "OrderItem[]",
                Optional.of("cls-item"),
                Optional.of(IParameter.DIRECTION_IN),
                Optional.of("1..*"),
                Optional.of("emptyList()")),
            new ParameterDto(
                "dryRun",
                "boolean",
                Optional.empty(),
                Optional.of(IParameter.DIRECTION_IN),
                Optional.empty(),
                Optional.of("false")));

    assertThat(extractor.extractOperationDetails(stubModelElement("m-1", "NotAnOp"))).isEmpty();
    assertThat(extractor.extractOperationDetails(null)).isEmpty();
  }

  @Test
  void shouldExtractAttributeDetailsDerivingStaticFromClassifierScope() {
    IModelElement moneyClass = stubModelElement("cls-money", "Money");

    IAttribute staticAttr =
        new AttributeStubBuilder()
            .visibility(IAttribute.VISIBILITY_PRIVATE)
            .typeAsElement(moneyClass)
            .typeModifier("[]")
            .multiplicity("0..*")
            .initialValueAsText("ZERO\u0000")
            .scope(IAttribute.SCOPE_CLASSIFIER)
            .readOnly(true)
            .derived(true)
            .build();

    Optional<AttributeDetailsDto> staticOpt = extractor.extractAttributeDetails(staticAttr);
    assertThat(staticOpt).isPresent();
    AttributeDetailsDto dto = staticOpt.get();
    assertThat(dto.getVisibility()).contains(IAttribute.VISIBILITY_PRIVATE);
    assertThat(dto.getType()).contains("Money[]");
    assertThat(dto.getTypeElementId()).contains("cls-money");
    assertThat(dto.getMultiplicity()).contains("0..*");
    assertThat(dto.getInitialValue()).contains("ZERO");
    assertThat(dto.getScope()).contains(IAttribute.SCOPE_CLASSIFIER);
    assertThat(dto.isStatic()).isTrue();
    assertThat(dto.isReadOnly()).isTrue();
    assertThat(dto.isDerived()).isTrue();

    IAttribute instanceAttr =
        new AttributeStubBuilder()
            .visibility(IAttribute.VISIBILITY_UNSPECIFIED)
            .typeAsString("int")
            .scope(IAttribute.SCOPE_INSTANCE)
            .initialValue("42")
            .build();

    AttributeDetailsDto instanceDto = extractor.extractAttributeDetails(instanceAttr).orElseThrow();
    assertThat(instanceDto.getVisibility()).isEmpty();
    assertThat(instanceDto.getType()).contains("int");
    assertThat(instanceDto.getTypeElementId()).isEmpty();
    assertThat(instanceDto.getInitialValue()).contains("42");
    assertThat(instanceDto.getScope()).contains(IAttribute.SCOPE_INSTANCE);
    assertThat(instanceDto.isStatic()).isFalse();
    assertThat(instanceDto.isReadOnly()).isFalse();
    assertThat(instanceDto.isDerived()).isFalse();

    assertThat(extractor.extractAttributeDetails(stubModelElement("m-1", "NotAnAttr"))).isEmpty();
    assertThat(extractor.extractAttributeDetails(null)).isEmpty();
  }

  @Test
  void shouldExtractMessageDetailsForCallReplyCreateDestroySendAndGuards() {
    IModelElement op = stubModelElement("op-charge", "charge\u0000Card");
    IActionTypeCall callAction = stubActionTypeCall(op, null, "amount > 0\u0000");
    IMessage synchCall = stubMessage(IMessage.TYPE_MESSAGE, false, "1.1", callAction);

    MessageDetailsDto synchDto = extractor.extractMessageDetails(synchCall).orElseThrow();
    assertThat(synchDto.getMessageKind()).contains("synch");
    assertThat(synchDto.getSequenceNumber()).contains("1.1");
    assertThat(synchDto.getGuard()).contains("amount > 0");
    assertThat(synchDto.getOperationId()).contains("op-charge");
    assertThat(synchDto.getOperationName()).contains("chargeCard");

    IOperation refOp = new OperationStubBuilder().id("op-notify").name("notifyCustomer").build();
    IActionTypeCall fallbackRefCall = stubActionTypeCall(null, refOp, "");
    IMessage asynchCall = stubMessage(IMessage.TYPE_MESSAGE, true, "1.2", fallbackRefCall);

    MessageDetailsDto asynchDto = extractor.extractMessageDetails(asynchCall).orElseThrow();
    assertThat(asynchDto.getMessageKind()).contains("asynch");
    assertThat(asynchDto.getOperationId()).contains("op-notify");
    assertThat(asynchDto.getOperationName()).contains("notifyCustomer");
    assertThat(asynchDto.getGuard()).isEmpty();

    IMessage replyMsg =
        stubMessage(
            IMessage.TYPE_MESSAGE,
            false,
            "1.3",
            stubActionType(IActionTypeReturn.class, "ok == true"));
    MessageDetailsDto replyDto = extractor.extractMessageDetails(replyMsg).orElseThrow();
    assertThat(replyDto.getMessageKind()).contains("reply");
    assertThat(replyDto.getGuard()).contains("ok == true");

    IMessage createByAction =
        stubMessage(
            IMessage.TYPE_MESSAGE, false, "2", stubActionType(IActionTypeCreate.class, "isNew"));
    assertThat(extractor.extractMessageDetails(createByAction).orElseThrow().getMessageKind())
        .contains("create");
    assertThat(extractor.extractMessageDetails(createByAction).orElseThrow().getGuard())
        .contains("isNew");

    IMessage createByType = stubMessage(IMessage.TYPE_CREATE_MESSAGE, false, "2.1", null);
    assertThat(extractor.extractMessageDetails(createByType).orElseThrow().getMessageKind())
        .contains("create");

    IMessage destroyMsg =
        stubMessage(
            IMessage.TYPE_MESSAGE, false, "3", stubActionType(IActionTypeDestroy.class, "expired"));
    assertThat(extractor.extractMessageDetails(destroyMsg).orElseThrow().getMessageKind())
        .contains("destroy");
    assertThat(extractor.extractMessageDetails(destroyMsg).orElseThrow().getGuard())
        .contains("expired");

    IMessage sendSyncFlagFalse =
        stubMessage(
            IMessage.TYPE_MESSAGE, false, "4", stubActionType(IActionTypeSend.class, "queueReady"));
    assertThat(extractor.extractMessageDetails(sendSyncFlagFalse).orElseThrow().getMessageKind())
        .contains("send");
    assertThat(extractor.extractMessageDetails(sendSyncFlagFalse).orElseThrow().getGuard())
        .contains("queueReady");

    IMessage sendAsyncFlagTrue =
        stubMessage(IMessage.TYPE_MESSAGE, true, "4.1", stubActionType(IActionTypeSend.class, ""));
    assertThat(extractor.extractMessageDetails(sendAsyncFlagTrue).orElseThrow().getMessageKind())
        .contains("asynch");

    IMessage terminateMsg =
        stubMessage(
            IMessage.TYPE_MESSAGE,
            false,
            "5",
            stubActionType(IActionTypeTerminate.class, "fatalError"));
    assertThat(extractor.extractMessageDetails(terminateMsg).orElseThrow().getGuard())
        .contains("fatalError");

    IMessage uninterpretedMsg =
        stubMessage(
            IMessage.TYPE_MESSAGE,
            false,
            "6",
            stubActionType(IActionTypeUninterpreted.class, "customCond"));
    assertThat(extractor.extractMessageDetails(uninterpretedMsg).orElseThrow().getGuard())
        .contains("customCond");

    assertThat(extractor.extractMessageDetails(stubModelElement("m-1", "NotAMsg"))).isEmpty();
    assertThat(extractor.extractMessageDetails(null)).isEmpty();
  }

  private static IModelElement stubModelElement(String id, String name) {
    Map<String, Object> values = new HashMap<>();
    values.put("getId", id);
    values.put("getName", name);
    return proxy(IModelElement.class, values);
  }

  private static IModelElement stubElementWithTaggedValues(ITaggedValue... taggedValues) {
    Map<String, Object> containerValues = new HashMap<>();
    containerValues.put("toTaggedValueArray", taggedValues);
    ITaggedValueContainer container = proxy(ITaggedValueContainer.class, containerValues);

    Map<String, Object> elementValues = new HashMap<>();
    elementValues.put("getId", "el-tv");
    elementValues.put("getName", "TaggedElement");
    elementValues.put("getTaggedValues", container);
    return proxy(IModelElement.class, elementValues);
  }

  private static IStereotype stubStereotype(String name) {
    return proxy(IStereotype.class, Map.of("getName", name));
  }

  private static IMessage stubMessage(
      int type, boolean asynchronous, String sequenceNumber, IModelElement actionType) {
    Map<String, Object> values = new HashMap<>();
    values.put("getType", type);
    values.put("isAsynchronous", asynchronous);
    values.put("getSequenceNumber", sequenceNumber);
    values.put("getActionType", actionType);
    return proxy(IMessage.class, values);
  }

  private static IActionTypeCall stubActionTypeCall(
      IModelElement operation, IOperation textReferenceEl, String recurrenceCondition) {
    Map<String, Object> values = new HashMap<>();
    values.put("getOperation", operation);
    values.put("getTextReferenceAsElement", textReferenceEl);
    values.put("getRecurrenceCondition", recurrenceCondition);
    return proxy(IActionTypeCall.class, values);
  }

  private static <T extends IModelElement> T stubActionType(
      Class<T> iface, String recurrenceCondition) {
    Map<String, Object> values = new HashMap<>();
    values.put("getRecurrenceCondition", recurrenceCondition);
    return proxy(iface, values);
  }

  private static final class TaggedValueStubBuilder {
    private final Map<String, Object> values = new HashMap<>();

    TaggedValueStubBuilder name(String name) {
      values.put("getName", name);
      return this;
    }

    TaggedValueStubBuilder type(int type) {
      values.put("getType", type);
      return this;
    }

    TaggedValueStubBuilder valueAsText(String value) {
      values.put("getValueAsText", value);
      return this;
    }

    TaggedValueStubBuilder valueAsString(String value) {
      values.put("getValueAsString", value);
      return this;
    }

    TaggedValueStubBuilder htmlValue(String html) {
      values.put("getHtmlValue", html);
      return this;
    }

    TaggedValueStubBuilder valueAsElement(IModelElement element) {
      values.put("getValueAsElement", element);
      return this;
    }

    TaggedValueStubBuilder valueAsModel(IModelElement element) {
      values.put("getValueAsModel", element);
      return this;
    }

    TaggedValueStubBuilder stereotype(IStereotype stereotype) {
      values.put("getTagDefinitionStereotype", stereotype);
      return this;
    }

    ITaggedValue build() {
      return proxy(ITaggedValue.class, values);
    }
  }

  private static final class ParameterStubBuilder {
    private final Map<String, Object> values = new HashMap<>();

    ParameterStubBuilder name(String name) {
      values.put("getName", name);
      return this;
    }

    ParameterStubBuilder typeAsString(String type) {
      values.put("getTypeAsString", type);
      return this;
    }

    ParameterStubBuilder typeAsElement(IModelElement type) {
      values.put("getTypeAsElement", type);
      return this;
    }

    ParameterStubBuilder typeModifier(String modifier) {
      values.put("getTypeModifier", modifier);
      return this;
    }

    ParameterStubBuilder direction(String direction) {
      values.put("getDirection", direction);
      return this;
    }

    ParameterStubBuilder multiplicity(String multiplicity) {
      values.put("getMultiplicity", multiplicity);
      return this;
    }

    ParameterStubBuilder defaultValueAsText(String defaultValue) {
      values.put("getDefaultValueAsText", defaultValue);
      return this;
    }

    ParameterStubBuilder defaultValueAsString(String defaultValue) {
      values.put("getDefaultValueAsString", defaultValue);
      return this;
    }

    IParameter build() {
      return proxy(IParameter.class, values);
    }
  }

  private static final class OperationStubBuilder {
    private final Map<String, Object> values = new HashMap<>();

    OperationStubBuilder id(String id) {
      values.put("getId", id);
      return this;
    }

    OperationStubBuilder name(String name) {
      values.put("getName", name);
      return this;
    }

    OperationStubBuilder visibility(String visibility) {
      values.put("getVisibility", visibility);
      return this;
    }

    OperationStubBuilder returnTypeAsElement(IModelElement type) {
      values.put("getReturnTypeAsElement", type);
      return this;
    }

    OperationStubBuilder typeModifier(String modifier) {
      values.put("getTypeModifier", modifier);
      return this;
    }

    OperationStubBuilder parameters(IParameter... params) {
      values.put("toParameterArray", params);
      return this;
    }

    OperationStubBuilder isAbstract(boolean value) {
      values.put("isAbstract", value);
      return this;
    }

    OperationStubBuilder isStatic(boolean value) {
      values.put("isStatic", value);
      return this;
    }

    OperationStubBuilder isLeaf(boolean value) {
      values.put("isLeaf", value);
      return this;
    }

    OperationStubBuilder isQuery(boolean value) {
      values.put("isQuery", value);
      return this;
    }

    OperationStubBuilder scope(String scope) {
      values.put("getScope", scope);
      return this;
    }

    IOperation build() {
      return proxy(IOperation.class, values);
    }
  }

  private static final class AttributeStubBuilder {
    private final Map<String, Object> values = new HashMap<>();

    AttributeStubBuilder visibility(String visibility) {
      values.put("getVisibility", visibility);
      return this;
    }

    AttributeStubBuilder typeAsElement(IModelElement type) {
      values.put("getTypeAsElement", type);
      return this;
    }

    AttributeStubBuilder typeAsString(String type) {
      values.put("getTypeAsString", type);
      return this;
    }

    AttributeStubBuilder typeModifier(String modifier) {
      values.put("getTypeModifier", modifier);
      return this;
    }

    AttributeStubBuilder multiplicity(String multiplicity) {
      values.put("getMultiplicity", multiplicity);
      return this;
    }

    AttributeStubBuilder initialValueAsText(String initialValue) {
      values.put("getInitialValueAsText", initialValue);
      return this;
    }

    AttributeStubBuilder initialValue(String initialValue) {
      values.put("getInitialValue", initialValue);
      return this;
    }

    AttributeStubBuilder scope(String scope) {
      values.put("getScope", scope);
      return this;
    }

    AttributeStubBuilder readOnly(boolean readOnly) {
      values.put("isReadOnly", readOnly);
      return this;
    }

    AttributeStubBuilder derived(boolean derived) {
      values.put("isDerived", derived);
      return this;
    }

    IAttribute build() {
      return proxy(IAttribute.class, values);
    }
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> iface, Map<String, Object> methodResults) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              if (method.getDeclaringClass() == Object.class) {
                if ("toString".equals(method.getName())) {
                  return iface.getSimpleName() + "Stub";
                }
                if ("hashCode".equals(method.getName())) {
                  return System.identityHashCode(proxy);
                }
                if ("equals".equals(method.getName())) {
                  return proxy == args[0];
                }
              }
              if (methodResults.containsKey(method.getName())) {
                return methodResults.get(method.getName());
              }
              Class<?> returnType = method.getReturnType();
              if (returnType == boolean.class) {
                return false;
              }
              if (returnType == int.class) {
                return 0;
              }
              if (returnType == long.class) {
                return 0L;
              }
              if (returnType == double.class) {
                return 0.0;
              }
              if (returnType == float.class) {
                return 0.0f;
              }
              return null;
            });
  }
}
