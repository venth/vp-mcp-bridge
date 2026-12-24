package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IdValidatorTest {

  @ParameterizedTest
  @ValueSource(
      strings = {
        "a",
        "Diagram_01",
        "elem-123.abc:xyz",
        "A1._:-9",
        "1234567890123456789012345678901234567890123456789012345678901234"
            + "1234567890123456789012345678901234567890123456789012345678901234"
      })
  void shouldAcceptValidIds(String validId) {
    assertThat(IdValidator.isValid(validId)).isTrue();
    assertThat(IdValidator.requireValid(validId)).isEqualTo(validId);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        " ",
        "../etc/passwd",
        "id/with/slash",
        "id with space",
        "id?query=1",
        "id#hash",
        "café",
        "1234567890123456789012345678901234567890123456789012345678901234"
            + "12345678901234567890123456789012345678901234567890123456789012345"
      })
  void shouldRejectInvalidIds(String invalidId) {
    assertThat(IdValidator.isValid(invalidId)).isFalse();
    assertThatThrownBy(() -> IdValidator.requireValid(invalidId))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRejectNullId() {
    assertThat(IdValidator.isValid(null)).isFalse();
    assertThatThrownBy(() -> IdValidator.requireValid(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
