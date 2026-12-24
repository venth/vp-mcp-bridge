package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class HealthStatusTest {

  @Test
  void shouldCreateValidHealthStatus() {
    HealthStatus health = new HealthStatus("ok", true, "ArchitectureModel");

    assertThat(health.getStatus()).isEqualTo("ok");
    assertThat(health.isProjectLoaded()).isTrue();
    assertThat(health.getProjectName()).isEqualTo("ArchitectureModel");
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
}
