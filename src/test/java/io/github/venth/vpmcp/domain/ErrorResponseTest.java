package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ErrorResponseTest {

  @Test
  void shouldCreateValidErrorResponse() {
    ErrorResponse error = new ErrorResponse(503, "Service Unavailable", "Swing EDT timed out");

    assertThat(error.getStatus()).isEqualTo(503);
    assertThat(error.getError()).isEqualTo("Service Unavailable");
    assertThat(error.getMessage()).isEqualTo("Swing EDT timed out");
  }

  @Test
  void shouldRejectNullErrorOrMessage() {
    assertThatThrownBy(() -> new ErrorResponse(400, null, "msg"))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new ErrorResponse(400, "Bad Request", null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void shouldRejectInvalidHttpStatus() {
    assertThatThrownBy(() -> new ErrorResponse(200, "OK", "not an error"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ErrorResponse(600, "Invalid", "out of range"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldImplementValueEquality() {
    ErrorResponse first = new ErrorResponse(403, "Forbidden", "Origin header is not allowed");
    ErrorResponse second = new ErrorResponse(403, "Forbidden", "Origin header is not allowed");
    ErrorResponse other = new ErrorResponse(404, "Not Found", "Unknown endpoint");

    assertThat(first).isEqualTo(second);
    assertThat(first.hashCode()).isEqualTo(second.hashCode());
    assertThat(first).isNotEqualTo(other);
    assertThat(first.toString()).contains("403", "Forbidden");
  }
}
