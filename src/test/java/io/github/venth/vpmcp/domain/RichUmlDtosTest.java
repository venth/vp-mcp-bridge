package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RichUmlDtosTest {

  private final Gson gson = new Gson();

  @Test
  void attributeSpecValidatesVisibilityAndTracksPresence() {
    assertThat(AttributeSpec.isSupportedVisibility("public")).isTrue();
    assertThat(AttributeSpec.isSupportedVisibility("private")).isTrue();
    assertThat(AttributeSpec.isSupportedVisibility("protected")).isTrue();
    assertThat(AttributeSpec.isSupportedVisibility("package")).isTrue();
    assertThat(AttributeSpec.isSupportedVisibility("internal")).isFalse();
    assertThat(AttributeSpec.isSupportedVisibility(null)).isFalse();

    AttributeSpec empty = new AttributeSpec(null, null, null, null, null, null);
    assertThat(empty.hasAnyField()).isFalse();

    AttributeSpec populated = new AttributeSpec("private", "String", null, "0..*", "\"\"", false);
    assertThat(populated.hasAnyField()).isTrue();
    assertThat(populated.getVisibility()).isEqualTo("private");
    assertThat(populated.getIsStatic()).isFalse();
  }

  @Test
  void parameterSpecValidatesDirections() {
    assertThat(ParameterSpec.isSupportedDirection("in")).isTrue();
    assertThat(ParameterSpec.isSupportedDirection("out")).isTrue();
    assertThat(ParameterSpec.isSupportedDirection("inout")).isTrue();
    assertThat(ParameterSpec.isSupportedDirection("return")).isTrue();
    assertThat(ParameterSpec.isSupportedDirection("ref")).isFalse();
    assertThat(ParameterSpec.isSupportedDirection(null)).isFalse();
  }

  @Test
  void operationSpecDistinguishesOmittedParametersFromEmptyList() {
    OperationSpec omitted = new OperationSpec("public", "boolean", null, false, false, null);
    assertThat(omitted.hasParameters()).isFalse();
    assertThat(omitted.getParameters()).isNull();
    assertThat(omitted.hasAnyField()).isTrue();

    OperationSpec clearParams = new OperationSpec(null, null, null, null, null, List.of());
    assertThat(clearParams.hasParameters()).isTrue();
    assertThat(clearParams.getParameters()).isEmpty();
    assertThat(clearParams.hasAnyField()).isTrue();

    OperationSpec empty = new OperationSpec(null, null, null, null, null, null);
    assertThat(empty.hasAnyField()).isFalse();
  }

  @Test
  void updateElementRequestDetectsRichUmlMutationsIncludingEmptyDetachString() {
    UpdateElementRequest empty = new UpdateElementRequest(null, null, null, null, null, null);
    assertThat(empty.hasAnyMutation()).isFalse();

    UpdateElementRequest detachClassifier =
        new UpdateElementRequest(null, null, null, null, null, null, null, null, "");
    assertThat(detachClassifier.hasAnyMutation()).isTrue();
    assertThat(detachClassifier.getBaseClassifierId()).isEmpty();

    UpdateElementRequest clearParams =
        new UpdateElementRequest(
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            new OperationSpec(null, null, null, null, null, List.of()),
            null);
    assertThat(clearParams.hasAnyMutation()).isTrue();

    UpdateElementRequest emptySubObjects =
        new UpdateElementRequest(
            null,
            null,
            null,
            null,
            null,
            null,
            new AttributeSpec(null, null, null, null, null, null),
            new OperationSpec(null, null, null, null, null, null),
            null);
    assertThat(emptySubObjects.hasAnyMutation()).isFalse();
  }

  @Test
  void createCombinedFragmentRequestValidatesOperators() {
    for (String op :
        List.of(
            "alt",
            "opt",
            "loop",
            "par",
            "break",
            "critical",
            "neg",
            "assert",
            "ignore",
            "consider",
            "strict",
            "seq")) {
      assertThat(CreateCombinedFragmentRequest.isSupportedOperator(op)).isTrue();
    }
    assertThat(CreateCombinedFragmentRequest.isSupportedOperator("switch")).isFalse();
    assertThat(CreateCombinedFragmentRequest.isSupportedOperator(null)).isFalse();
  }

  @Test
  void createRelationshipRequestValidatesMessageKinds() {
    for (String kind : List.of("synch", "asynch", "reply", "create", "destroy", "send")) {
      assertThat(CreateRelationshipRequest.isSupportedMessageKind(kind)).isTrue();
    }
    assertThat(CreateRelationshipRequest.isSupportedMessageKind("broadcast")).isFalse();
    assertThat(CreateRelationshipRequest.isSupportedMessageKind(null)).isFalse();
  }

  @Test
  void createdCombinedFragmentDtoSerializesCamelCaseAndOmitsEmptyLifelines() {
    CreatedCombinedFragmentDto withLifelines =
        new CreatedCombinedFragmentDto(
            "diag_1",
            "elem_cf_1",
            "shape_cf_1",
            "Check",
            "alt",
            List.of(
                new CombinedFragmentOperandDto("op_1", "Approved", Optional.of("ok == true")),
                new CombinedFragmentOperandDto("op_2", "Denied", Optional.empty())),
            List.of("ll_1"));

    JsonObject json = JsonParser.parseString(gson.toJson(withLifelines)).getAsJsonObject();
    assertThat(json.get("diagramId").getAsString()).isEqualTo("diag_1");
    assertThat(json.get("elementId").getAsString()).isEqualTo("elem_cf_1");
    assertThat(json.get("shapeId").getAsString()).isEqualTo("shape_cf_1");
    assertThat(json.get("operator").getAsString()).isEqualTo("alt");
    assertThat(json.getAsJsonArray("operands")).hasSize(2);
    assertThat(json.getAsJsonArray("operands").get(0).getAsJsonObject().get("guard").getAsString())
        .isEqualTo("ok == true");
    assertThat(json.getAsJsonArray("operands").get(1).getAsJsonObject().has("guard")).isFalse();
    assertThat(json.getAsJsonArray("coveredLifelineIds")).hasSize(1);

    CreatedCombinedFragmentDto withoutLifelines =
        new CreatedCombinedFragmentDto(
            "diag_1", "elem_cf_1", "shape_cf_1", "Check", "opt", List.of(), List.of());
    JsonObject jsonNoLifelines =
        JsonParser.parseString(gson.toJson(withoutLifelines)).getAsJsonObject();
    assertThat(jsonNoLifelines.has("coveredLifelineIds")).isFalse();
  }

  @Test
  void elementDetailsDtoSerializesCombinedFragmentDetails() {
    CombinedFragmentDetailsDto cfDetails =
        new CombinedFragmentDetailsDto(
            Optional.of("alt"),
            List.of(new CombinedFragmentOperandDto("op_1", "Yes", Optional.of("x > 0"))),
            List.of("ll_1", "ll_2"));

    ElementDetailsDto dto =
        new ElementDetailsDto(
            "cf_1",
            "Branch",
            "CombinedFragment",
            "",
            List.of("op_1"),
            List.of(),
            "",
            Optional.empty(),
            false,
            Optional.empty(),
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(cfDetails));

    JsonObject json = JsonParser.parseString(gson.toJson(dto)).getAsJsonObject();
    assertThat(json.has("combinedFragment")).isTrue();
    JsonObject cfJson = json.getAsJsonObject("combinedFragment");
    assertThat(cfJson.get("operator").getAsString()).isEqualTo("alt");
    assertThat(cfJson.getAsJsonArray("operands")).hasSize(1);
    assertThat(cfJson.getAsJsonArray("coveredLifelineIds")).hasSize(2);
  }
}
