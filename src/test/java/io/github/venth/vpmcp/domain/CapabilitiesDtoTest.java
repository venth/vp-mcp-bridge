package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class CapabilitiesDtoTest {

  @Test
  void shouldSortDeterministicallyAndSerializeInSnakeCase() {
    CapabilitiesDto dto =
        new CapabilitiesDto(
            "enterprise",
            List.of("UseCaseDiagram", "ClassDiagram", "BusinessProcessDiagram", "ClassDiagram"),
            List.of("svg", "png", "bpmn_xml", "png"),
            "product_info");

    assertThat(dto.getEditionTier()).isEqualTo("enterprise");
    assertThat(dto.getDiagramTypes())
        .containsExactly("BusinessProcessDiagram", "ClassDiagram", "UseCaseDiagram");
    assertThat(dto.getExportFormats()).containsExactly("bpmn_xml", "png", "svg");
    assertThat(dto.getResolutionSource()).isEqualTo("product_info");

    JsonObject json = JsonParser.parseString(new Gson().toJson(dto)).getAsJsonObject();
    assertThat(json.keySet())
        .containsExactlyInAnyOrder(
            "edition_tier", "diagram_types", "export_formats", "resolution_source");
    assertThat(json.get("edition_tier").getAsString()).isEqualTo("enterprise");
    assertThat(json.get("resolution_source").getAsString()).isEqualTo("product_info");

    JsonArray diagrams = json.getAsJsonArray("diagram_types");
    assertThat(diagrams).hasSize(3);
    assertThat(diagrams.get(0).getAsString()).isEqualTo("BusinessProcessDiagram");
    assertThat(diagrams.get(1).getAsString()).isEqualTo("ClassDiagram");
    assertThat(diagrams.get(2).getAsString()).isEqualTo("UseCaseDiagram");

    JsonArray exports = json.getAsJsonArray("export_formats");
    assertThat(exports).hasSize(3);
    assertThat(exports.get(0).getAsString()).isEqualTo("bpmn_xml");
    assertThat(exports.get(1).getAsString()).isEqualTo("png");
    assertThat(exports.get(2).getAsString()).isEqualTo("svg");
  }

  @Test
  void shouldReturnUnmodifiableListsAndValidateRequiredFields() {
    CapabilitiesDto dto =
        new CapabilitiesDto("community", List.of("ClassDiagram"), List.of("png"), "product_info");

    assertThatThrownBy(() -> dto.getDiagramTypes().add("ActivityDiagram"))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> dto.getExportFormats().add("svg"))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(
            () ->
                new CapabilitiesDto(null, List.of("ClassDiagram"), List.of("png"), "product_info"))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(
            () ->
                new CapabilitiesDto("  ", List.of("ClassDiagram"), List.of("png"), "product_info"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> new CapabilitiesDto("community", List.of("ClassDiagram"), List.of("png"), " "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldImplementValueEquality() {
    CapabilitiesDto first =
        new CapabilitiesDto(
            "standard", List.of("ClassDiagram"), List.of("png", "svg"), "product_info");
    CapabilitiesDto second =
        new CapabilitiesDto(
            "standard", List.of("ClassDiagram"), List.of("svg", "png"), "product_info");
    CapabilitiesDto other =
        new CapabilitiesDto(
            "community", List.of("ClassDiagram"), List.of("png", "svg"), "product_info");

    assertThat(first).isEqualTo(second);
    assertThat(first.hashCode()).isEqualTo(second.hashCode());
    assertThat(first).isNotEqualTo(other);
  }
}
