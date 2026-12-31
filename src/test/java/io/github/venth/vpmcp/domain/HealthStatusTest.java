package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class HealthStatusTest {

  @Test
  void shouldCreateValidHealthStatus() {
    HealthStatus health = new HealthStatus("ok", true, "ArchitectureModel");

    assertThat(health.getStatus()).isEqualTo("ok");
    assertThat(health.isProjectLoaded()).isTrue();
    assertThat(health.getProjectName()).isEqualTo("ArchitectureModel");
    assertThat(health.getPluginVersion()).isEqualTo(PluginMetadata.getPluginVersion());
    assertThat(health.getVpVersion()).isNull();
  }

  @Test
  void shouldCreateHealthStatusWithExplicitVersionsAndNormalizeBlanks() {
    HealthStatus health = new HealthStatus("ok", true, "Model", " 0.4.0 ", " 18.1 ");

    assertThat(health.getPluginVersion()).isEqualTo("0.4.0");
    assertThat(health.getVpVersion()).isEqualTo("18.1");

    HealthStatus blankVersions = new HealthStatus("ok", false, "", "  ", "\t");
    assertThat(blankVersions.getPluginVersion()).isNull();
    assertThat(blankVersions.getVpVersion()).isNull();
  }

  @Test
  void shouldSerializeVersionFieldsAndOmitNullVpVersion() {
    Gson gson = new Gson();

    HealthStatus withVp = new HealthStatus("ok", true, "Demo", "0.4.0", "18.1");
    JsonObject withVpJson = JsonParser.parseString(gson.toJson(withVp)).getAsJsonObject();
    assertThat(withVpJson.get("status").getAsString()).isEqualTo("ok");
    assertThat(withVpJson.get("projectLoaded").getAsBoolean()).isTrue();
    assertThat(withVpJson.get("projectName").getAsString()).isEqualTo("Demo");
    assertThat(withVpJson.get("pluginVersion").getAsString()).isEqualTo("0.4.0");
    assertThat(withVpJson.get("vpVersion").getAsString()).isEqualTo("18.1");

    HealthStatus withoutVp = new HealthStatus("ok", false, "", "0.4.0", null);
    JsonObject withoutVpJson = JsonParser.parseString(gson.toJson(withoutVp)).getAsJsonObject();
    assertThat(withoutVpJson.get("pluginVersion").getAsString()).isEqualTo("0.4.0");
    assertThat(withoutVpJson.has("vpVersion")).isFalse();
  }

  @Test
  void shouldAllowEmptyProjectNameWhenNoProjectIsLoaded() {
    HealthStatus health = new HealthStatus("ok", false, "");

    assertThat(health.getStatus()).isEqualTo("ok");
    assertThat(health.isProjectLoaded()).isFalse();
    assertThat(health.getProjectName()).isEmpty();
  }

  @Test
  void shouldRejectNullStatus() {
    assertThatThrownBy(() -> new HealthStatus(null, false, ""))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void shouldRejectBlankStatus() {
    assertThatThrownBy(() -> new HealthStatus("   ", false, ""))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRejectNullProjectName() {
    assertThatThrownBy(() -> new HealthStatus("ok", true, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void shouldImplementValueEquality() {
    HealthStatus first = new HealthStatus("ok", true, "Demo");
    HealthStatus second = new HealthStatus("ok", true, "Demo");
    HealthStatus different = new HealthStatus("ok", false, "");

    assertThat(first).isEqualTo(second);
    assertThat(first.hashCode()).isEqualTo(second.hashCode());
    assertThat(first).isNotEqualTo(different);
    assertThat(first.toString()).contains("ok", "Demo");
  }

  @Test
  void shouldSanitizeProjectFileNameToBasenameOnlyAndSerializeSnakeCaseCapabilities() {
    CapabilitiesDto caps =
        new CapabilitiesDto(
            "enterprise",
            java.util.List.of("ClassDiagram", "BusinessProcessDiagram"),
            java.util.List.of("png", "svg", "bpmn_xml"),
            "product_info");

    HealthStatus loadedUnix =
        new HealthStatus("ok", true, "Demo", "/tmp/workspace/sandbox.vpp", "0.5.0", "18.1", caps);
    assertThat(loadedUnix.getProjectFileName()).isEqualTo("sandbox.vpp");
    assertThat(loadedUnix.getCapabilities()).isEqualTo(caps);

    HealthStatus loadedWin =
        new HealthStatus("ok", true, "Demo", "C:\\work\\models\\arch.vpp", "0.5.0", "18.1", caps);
    assertThat(loadedWin.getProjectFileName()).isEqualTo("arch.vpp");

    HealthStatus unloaded =
        new HealthStatus("ok", false, "", "/tmp/workspace/sandbox.vpp", "0.5.0", "18.1", caps);
    assertThat(unloaded.getProjectFileName()).isNull();

    Gson gson = new Gson();
    JsonObject json = JsonParser.parseString(gson.toJson(loadedUnix)).getAsJsonObject();
    assertThat(json.get("projectFileName").getAsString()).isEqualTo("sandbox.vpp");
    JsonObject capsJson = json.getAsJsonObject("capabilities");
    assertThat(capsJson.get("edition_tier").getAsString()).isEqualTo("enterprise");
    assertThat(capsJson.get("resolution_source").getAsString()).isEqualTo("product_info");
    assertThat(capsJson.getAsJsonArray("diagram_types")).hasSize(2);
    assertThat(capsJson.getAsJsonArray("export_formats")).hasSize(3);

    JsonObject unloadedJson = JsonParser.parseString(gson.toJson(unloaded)).getAsJsonObject();
    assertThat(unloadedJson.has("projectFileName")).isFalse();
    assertThat(unloadedJson.has("capabilities")).isTrue();
    assertThat(unloadedJson.get("sandbox").getAsBoolean()).isFalse();
  }

  @Test
  void shouldSerializeSandboxFlagAndForceFalseWhenProjectIsNotLoaded() {
    Gson gson = new Gson();

    HealthStatus sandboxLoaded =
        new HealthStatus(
            "ok", true, "Sandbox", "/tmp/workspace/sandbox.vpp", true, "0.5.0", "18.1", null);
    assertThat(sandboxLoaded.isSandbox()).isTrue();
    assertThat(sandboxLoaded.getProjectFileName()).isEqualTo("sandbox.vpp");
    JsonObject sandboxJson = JsonParser.parseString(gson.toJson(sandboxLoaded)).getAsJsonObject();
    assertThat(sandboxJson.get("sandbox").getAsBoolean()).isTrue();
    assertThat(sandboxJson.get("projectFileName").getAsString()).isEqualTo("sandbox.vpp");

    HealthStatus regularLoaded =
        new HealthStatus(
            "ok", true, "Prod", "/tmp/workspace/prod.vpp", false, "0.5.0", "18.1", null);
    assertThat(regularLoaded.isSandbox()).isFalse();
    JsonObject regularJson = JsonParser.parseString(gson.toJson(regularLoaded)).getAsJsonObject();
    assertThat(regularJson.get("sandbox").getAsBoolean()).isFalse();

    HealthStatus unloadedEvenIfMarked =
        new HealthStatus(
            "ok", false, "", "/tmp/workspace/sandbox.vpp", true, "0.5.0", "18.1", null);
    assertThat(unloadedEvenIfMarked.isSandbox()).isFalse();
    assertThat(unloadedEvenIfMarked.getProjectFileName()).isNull();
    assertThat(sandboxLoaded).isNotEqualTo(regularLoaded);
  }
}
