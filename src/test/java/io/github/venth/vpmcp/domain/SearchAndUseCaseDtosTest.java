package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SearchAndUseCaseDtosTest {

  private final Gson gson = new Gson();

  @Test
  void shouldConstructImmutableElementSummaryDtoAndOmitEmptyClassifierInJson() {
    List<String> mutableStereotypes = new ArrayList<>();
    mutableStereotypes.add("service");

    ElementSummaryDto withClassifier =
        new ElementSummaryDto(
            "el-1",
            "orderSvc : OrderService",
            "InteractionLifeLine",
            "pkg-1",
            mutableStereotypes,
            Optional.of("cls-1"));
    mutableStereotypes.add("mutated");

    assertThat(withClassifier.getStereotypes()).containsExactly("service");
    assertThat(withClassifier.getClassifierId()).contains("cls-1");
    assertThatThrownBy(() -> withClassifier.getStereotypes().add("x"))
        .isInstanceOf(UnsupportedOperationException.class);

    JsonObject jsonWithClassifier =
        JsonParser.parseString(gson.toJson(withClassifier)).getAsJsonObject();
    assertThat(jsonWithClassifier.get("classifierId").getAsString()).isEqualTo("cls-1");

    ElementSummaryDto withoutClassifier =
        new ElementSummaryDto("el-2", "Order", "Class", "", List.of(), Optional.of(""));
    assertThat(withoutClassifier.getClassifierId()).isEmpty();
    JsonObject jsonWithoutClassifier =
        JsonParser.parseString(gson.toJson(withoutClassifier)).getAsJsonObject();
    assertThat(jsonWithoutClassifier.has("classifierId")).isFalse();

    assertThat(withClassifier)
        .isEqualTo(
            new ElementSummaryDto(
                "el-1",
                "orderSvc : OrderService",
                "InteractionLifeLine",
                "pkg-1",
                List.of("service"),
                Optional.of("cls-1")));
    assertThat(withClassifier.hashCode())
        .isEqualTo(
            new ElementSummaryDto(
                    "el-1",
                    "orderSvc : OrderService",
                    "InteractionLifeLine",
                    "pkg-1",
                    List.of("service"),
                    Optional.of("cls-1"))
                .hashCode());
    assertThat(withClassifier.toString()).contains("el-1").contains("cls-1");
  }

  @Test
  void shouldValidateAndSerializeElementSearchResultDto() {
    ElementSummaryDto item =
        new ElementSummaryDto("el-1", "Order", "Class", "pkg-1", List.of("entity"));
    ElementSearchResultDto result = new ElementSearchResultDto(List.of(item), 3, 0, 1, true);

    assertThat(result.getItems()).containsExactly(item);
    assertThat(result.getTotal()).isEqualTo(3);
    assertThat(result.getOffset()).isEqualTo(0);
    assertThat(result.getLimit()).isEqualTo(1);
    assertThat(result.isHasMore()).isTrue();
    assertThatThrownBy(() -> result.getItems().add(item))
        .isInstanceOf(UnsupportedOperationException.class);

    JsonObject json = JsonParser.parseString(gson.toJson(result)).getAsJsonObject();
    assertThat(json.get("total").getAsInt()).isEqualTo(3);
    assertThat(json.get("offset").getAsInt()).isEqualTo(0);
    assertThat(json.get("limit").getAsInt()).isEqualTo(1);
    assertThat(json.get("hasMore").getAsBoolean()).isTrue();
    assertThat(json.getAsJsonArray("items")).hasSize(1);

    assertThatThrownBy(() -> new ElementSearchResultDto(List.of(), -1, 0, 10, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ElementSearchResultDto(List.of(), 0, -1, 10, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ElementSearchResultDto(List.of(), 0, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldSerializeUseCaseDtosAndOmitEmptyOptionalsAndFalseTruncatedFlag() {
    UseCaseStepDto subStep =
        new UseCaseStepDto("st-1-1", "Retry payment", "NORMAL", List.of(), List.of());
    UseCaseExtensionDto extWithPoint =
        new UseCaseExtensionDto(
            "ext-1", "Card declined", "JUMP", Optional.of("uc-fraud"), List.of(subStep));
    UseCaseExtensionDto extWithoutPoint =
        new UseCaseExtensionDto("ext-2", "Timeout", "NORMAL", Optional.empty(), List.of());
    UseCaseStepDto mainStep =
        new UseCaseStepDto(
            "st-1", "Submit card", "NORMAL", List.of(), List.of(extWithPoint, extWithoutPoint));
    UseCaseScenarioDto scenario =
        new UseCaseScenarioDto(
            "sc-1",
            "Main Flow",
            List.of(mainStep),
            List.of(),
            Optional.of("act-1"),
            Optional.empty());
    UseCaseFlowItemDto flowItem = new UseCaseFlowItemDto(1, "INPUT", "User clicks Pay");
    UseCaseFlowDto flow =
        new UseCaseFlowDto("Basic Flow", Optional.of("Actor"), Optional.empty(), List.of(flowItem));
    UseCaseExtensionPointDto extPoint = new UseCaseExtensionPointDto("ep-1", "Fraud Check", 1);

    UseCaseDetailsDto notTruncated =
        new UseCaseDetailsDto(
            Optional.of("Cart is not empty"),
            Optional.empty(),
            List.of(scenario),
            List.of(flow),
            List.of(extPoint),
            false);

    assertThat(notTruncated.getPreConditions()).contains("Cart is not empty");
    assertThat(notTruncated.getPostConditions()).isEmpty();
    assertThat(notTruncated.isScenariosTruncated()).isFalse();

    JsonObject json = JsonParser.parseString(gson.toJson(notTruncated)).getAsJsonObject();
    assertThat(json.get("preConditions").getAsString()).isEqualTo("Cart is not empty");
    assertThat(json.has("postConditions")).isFalse();
    assertThat(json.has("scenariosTruncated")).isFalse();

    JsonObject scenarioJson = json.getAsJsonArray("scenarios").get(0).getAsJsonObject();
    assertThat(scenarioJson.get("activityDiagramId").getAsString()).isEqualTo("act-1");
    assertThat(scenarioJson.has("sequenceDiagramId")).isFalse();

    JsonObject flowJson = json.getAsJsonArray("flows").get(0).getAsJsonObject();
    assertThat(flowJson.get("inputHeader").getAsString()).isEqualTo("Actor");
    assertThat(flowJson.has("responseHeader")).isFalse();

    UseCaseDetailsDto truncated =
        new UseCaseDetailsDto(
            Optional.empty(),
            Optional.of("Order confirmed"),
            List.of(),
            List.of(),
            List.of(),
            true);
    assertThat(truncated.isScenariosTruncated()).isTrue();
    JsonObject truncatedJson = JsonParser.parseString(gson.toJson(truncated)).getAsJsonObject();
    assertThat(truncatedJson.get("scenariosTruncated").getAsBoolean()).isTrue();
    assertThat(truncatedJson.has("preConditions")).isFalse();
    assertThat(truncatedJson.get("postConditions").getAsString()).isEqualTo("Order confirmed");
  }
}
