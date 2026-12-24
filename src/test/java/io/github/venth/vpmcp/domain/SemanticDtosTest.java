package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SemanticDtosTest {

  private final Gson gson = new Gson();

  @Test
  void allSemanticDtoClassesShouldBeFinal() {
    assertThat(Modifier.isFinal(TaggedValueDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(ParameterDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(OperationDetailsDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(AttributeDetailsDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(MessageDetailsDto.class.getModifiers())).isTrue();
  }

  @Test
  void taggedValueDtoShouldOmitOptionalFieldsWhenEmptyAndSerializeWhenPresent() {
    TaggedValueDto minimal = new TaggedValueDto("owner", "platform-team", "string");
    assertThat(minimal.getName()).isEqualTo("owner");
    assertThat(minimal.getValue()).isEqualTo("platform-team");
    assertThat(minimal.getType()).isEqualTo("string");
    assertThat(minimal.getValueElementId()).isEmpty();
    assertThat(minimal.getStereotype()).isEmpty();
    assertThat(minimal)
        .isEqualTo(
            new TaggedValueDto(
                "owner", "platform-team", "string", Optional.of(""), Optional.of("")));
    assertThat(minimal.hashCode())
        .isEqualTo(new TaggedValueDto("owner", "platform-team", "string").hashCode());

    JsonObject minJson = JsonParser.parseString(gson.toJson(minimal)).getAsJsonObject();
    assertThat(minJson.get("name").getAsString()).isEqualTo("owner");
    assertThat(minJson.get("value").getAsString()).isEqualTo("platform-team");
    assertThat(minJson.get("type").getAsString()).isEqualTo("string");
    assertThat(minJson.has("valueElementId")).isFalse();
    assertThat(minJson.has("stereotype")).isFalse();

    TaggedValueDto full =
        new TaggedValueDto(
            "targetService",
            "OrderService",
            "modelElement",
            Optional.of("cls-order"),
            Optional.of("microservice"));
    assertThat(full.getValueElementId()).contains("cls-order");
    assertThat(full.getStereotype()).contains("microservice");

    JsonObject fullJson = JsonParser.parseString(gson.toJson(full)).getAsJsonObject();
    assertThat(fullJson.get("valueElementId").getAsString()).isEqualTo("cls-order");
    assertThat(fullJson.get("stereotype").getAsString()).isEqualTo("microservice");

    assertThatThrownBy(() -> new TaggedValueDto(null, "v", "string"))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new TaggedValueDto("k", null, "string"))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new TaggedValueDto("k", "v", null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new TaggedValueDto("k", "v", "string", null, Optional.empty()))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new TaggedValueDto("k", "v", "string", Optional.empty(), null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void parameterDtoShouldOmitEmptyOptionalFieldsAndRejectNulls() {
    ParameterDto minimal = new ParameterDto("amount", "BigDecimal");
    assertThat(minimal.getName()).isEqualTo("amount");
    assertThat(minimal.getType()).isEqualTo("BigDecimal");
    assertThat(minimal.getTypeElementId()).isEmpty();
    assertThat(minimal.getDirection()).isEmpty();
    assertThat(minimal.getMultiplicity()).isEmpty();
    assertThat(minimal.getDefaultValue()).isEmpty();

    JsonObject minJson = JsonParser.parseString(gson.toJson(minimal)).getAsJsonObject();
    assertThat(minJson.get("name").getAsString()).isEqualTo("amount");
    assertThat(minJson.get("type").getAsString()).isEqualTo("BigDecimal");
    assertThat(minJson.has("typeElementId")).isFalse();
    assertThat(minJson.has("direction")).isFalse();
    assertThat(minJson.has("multiplicity")).isFalse();
    assertThat(minJson.has("defaultValue")).isFalse();

    ParameterDto full =
        new ParameterDto(
            "items",
            "OrderItem[]",
            Optional.of("cls-item"),
            Optional.of("in"),
            Optional.of("1..*"),
            Optional.of("empty"));
    assertThat(full.getTypeElementId()).contains("cls-item");
    assertThat(full.getDirection()).contains("in");
    assertThat(full.getMultiplicity()).contains("1..*");
    assertThat(full.getDefaultValue()).contains("empty");
    assertThat(full)
        .isEqualTo(
            new ParameterDto(
                "items",
                "OrderItem[]",
                Optional.of("cls-item"),
                Optional.of("in"),
                Optional.of("1..*"),
                Optional.of("empty")));

    JsonObject fullJson = JsonParser.parseString(gson.toJson(full)).getAsJsonObject();
    assertThat(fullJson.get("typeElementId").getAsString()).isEqualTo("cls-item");
    assertThat(fullJson.get("direction").getAsString()).isEqualTo("in");
    assertThat(fullJson.get("multiplicity").getAsString()).isEqualTo("1..*");
    assertThat(fullJson.get("defaultValue").getAsString()).isEqualTo("empty");

    assertThatThrownBy(() -> new ParameterDto(null, "int"))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new ParameterDto("x", null)).isInstanceOf(NullPointerException.class);
  }

  @Test
  void operationDetailsDtoShouldDefensivelyCopyParametersAndOmitFalseFlagsInJson() {
    ParameterDto param = new ParameterDto("id", "UUID");
    List<ParameterDto> mutableParams = new ArrayList<>(List.of(param));

    OperationDetailsDto minimal =
        new OperationDetailsDto(
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            mutableParams,
            false,
            false,
            false,
            false,
            Optional.empty());
    mutableParams.clear();

    assertThat(minimal.getParameters()).containsExactly(param);
    assertThatThrownBy(() -> minimal.getParameters().add(param))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(minimal.isAbstract()).isFalse();
    assertThat(minimal.isStatic()).isFalse();
    assertThat(minimal.isLeaf()).isFalse();
    assertThat(minimal.isQuery()).isFalse();

    JsonObject minJson = JsonParser.parseString(gson.toJson(minimal)).getAsJsonObject();
    assertThat(minJson.getAsJsonArray("parameters")).hasSize(1);
    assertThat(minJson.has("visibility")).isFalse();
    assertThat(minJson.has("returnType")).isFalse();
    assertThat(minJson.has("returnTypeElementId")).isFalse();
    assertThat(minJson.has("isAbstract")).isFalse();
    assertThat(minJson.has("isStatic")).isFalse();
    assertThat(minJson.has("isLeaf")).isFalse();
    assertThat(minJson.has("isQuery")).isFalse();
    assertThat(minJson.has("scope")).isFalse();

    OperationDetailsDto full =
        new OperationDetailsDto(
            Optional.of("public"),
            Optional.of("Order"),
            Optional.of("cls-order"),
            List.of(param),
            true,
            true,
            true,
            true,
            Optional.of("classifier"));
    assertThat(full.getVisibility()).contains("public");
    assertThat(full.getReturnType()).contains("Order");
    assertThat(full.getReturnTypeElementId()).contains("cls-order");
    assertThat(full.isAbstract()).isTrue();
    assertThat(full.isStatic()).isTrue();
    assertThat(full.isLeaf()).isTrue();
    assertThat(full.isQuery()).isTrue();
    assertThat(full.getScope()).contains("classifier");

    JsonObject fullJson = JsonParser.parseString(gson.toJson(full)).getAsJsonObject();
    assertThat(fullJson.get("visibility").getAsString()).isEqualTo("public");
    assertThat(fullJson.get("returnType").getAsString()).isEqualTo("Order");
    assertThat(fullJson.get("returnTypeElementId").getAsString()).isEqualTo("cls-order");
    assertThat(fullJson.get("isAbstract").getAsBoolean()).isTrue();
    assertThat(fullJson.get("isStatic").getAsBoolean()).isTrue();
    assertThat(fullJson.get("isLeaf").getAsBoolean()).isTrue();
    assertThat(fullJson.get("isQuery").getAsBoolean()).isTrue();
    assertThat(fullJson.get("scope").getAsString()).isEqualTo("classifier");

    assertThatThrownBy(
            () ->
                new OperationDetailsDto(
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Arrays.asList(param, null),
                    false,
                    false,
                    false,
                    false,
                    Optional.empty()))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void attributeDetailsDtoShouldOmitAbsentFieldsAndFalseFlagsInJson() {
    AttributeDetailsDto minimal =
        new AttributeDetailsDto(
            Optional.of(""),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            false,
            false,
            false);
    assertThat(minimal.getVisibility()).isEmpty();
    assertThat(minimal.isStatic()).isFalse();
    assertThat(minimal.isReadOnly()).isFalse();
    assertThat(minimal.isDerived()).isFalse();

    JsonObject minJson = JsonParser.parseString(gson.toJson(minimal)).getAsJsonObject();
    assertThat(minJson.entrySet()).isEmpty();

    AttributeDetailsDto full =
        new AttributeDetailsDto(
            Optional.of("private"),
            Optional.of("String[]"),
            Optional.of("cls-str"),
            Optional.of("0..*"),
            Optional.of("DEFAULT"),
            Optional.of("classifier"),
            true,
            true,
            true);
    assertThat(full.getVisibility()).contains("private");
    assertThat(full.getType()).contains("String[]");
    assertThat(full.getTypeElementId()).contains("cls-str");
    assertThat(full.getMultiplicity()).contains("0..*");
    assertThat(full.getInitialValue()).contains("DEFAULT");
    assertThat(full.getScope()).contains("classifier");
    assertThat(full.isStatic()).isTrue();
    assertThat(full.isReadOnly()).isTrue();
    assertThat(full.isDerived()).isTrue();

    JsonObject fullJson = JsonParser.parseString(gson.toJson(full)).getAsJsonObject();
    assertThat(fullJson.get("visibility").getAsString()).isEqualTo("private");
    assertThat(fullJson.get("type").getAsString()).isEqualTo("String[]");
    assertThat(fullJson.get("typeElementId").getAsString()).isEqualTo("cls-str");
    assertThat(fullJson.get("multiplicity").getAsString()).isEqualTo("0..*");
    assertThat(fullJson.get("initialValue").getAsString()).isEqualTo("DEFAULT");
    assertThat(fullJson.get("scope").getAsString()).isEqualTo("classifier");
    assertThat(fullJson.get("isStatic").getAsBoolean()).isTrue();
    assertThat(fullJson.get("isReadOnly").getAsBoolean()).isTrue();
    assertThat(fullJson.get("isDerived").getAsBoolean()).isTrue();
  }

  @Test
  void messageDetailsDtoShouldOmitAbsentFieldsAndSerializePresentOnes() {
    MessageDetailsDto minimal =
        new MessageDetailsDto(
            Optional.of("synch"),
            Optional.of(""),
            Optional.empty(),
            Optional.empty(),
            Optional.empty());
    assertThat(minimal.getMessageKind()).contains("synch");
    assertThat(minimal.getSequenceNumber()).isEmpty();
    assertThat(minimal.getGuard()).isEmpty();
    assertThat(minimal.getOperationId()).isEmpty();
    assertThat(minimal.getOperationName()).isEmpty();

    JsonObject minJson = JsonParser.parseString(gson.toJson(minimal)).getAsJsonObject();
    assertThat(minJson.get("messageKind").getAsString()).isEqualTo("synch");
    assertThat(minJson.has("sequenceNumber")).isFalse();
    assertThat(minJson.has("guard")).isFalse();
    assertThat(minJson.has("operationId")).isFalse();
    assertThat(minJson.has("operationName")).isFalse();

    MessageDetailsDto full =
        new MessageDetailsDto(
            Optional.of("asynch"),
            Optional.of("1.2"),
            Optional.of("retryCount < 3"),
            Optional.of("op-1"),
            Optional.of("publishEvent"));
    assertThat(full)
        .isEqualTo(
            new MessageDetailsDto(
                Optional.of("asynch"),
                Optional.of("1.2"),
                Optional.of("retryCount < 3"),
                Optional.of("op-1"),
                Optional.of("publishEvent")));
    assertThat(full.hashCode())
        .isEqualTo(
            new MessageDetailsDto(
                    Optional.of("asynch"),
                    Optional.of("1.2"),
                    Optional.of("retryCount < 3"),
                    Optional.of("op-1"),
                    Optional.of("publishEvent"))
                .hashCode());

    JsonObject fullJson = JsonParser.parseString(gson.toJson(full)).getAsJsonObject();
    assertThat(fullJson.get("messageKind").getAsString()).isEqualTo("asynch");
    assertThat(fullJson.get("sequenceNumber").getAsString()).isEqualTo("1.2");
    assertThat(fullJson.get("guard").getAsString()).isEqualTo("retryCount < 3");
    assertThat(fullJson.get("operationId").getAsString()).isEqualTo("op-1");
    assertThat(fullJson.get("operationName").getAsString()).isEqualTo("publishEvent");
  }
}
