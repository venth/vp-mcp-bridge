package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class ErrorResponse {

  private final int status;
  private final String error;
  private final String message;

  public ErrorResponse(int status, String error, String message) {
    if (status < 400 || status > 599) {
      throw new IllegalArgumentException("HTTP error status must be between 400 and 599");
    }
    this.status = status;
    this.error = Objects.requireNonNull(error, "error must not be null");
    this.message = Objects.requireNonNull(message, "message must not be null");
  }

  public int getStatus() {
    return status;
  }

  public String getError() {
    return error;
  }

  public String getMessage() {
    return message;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ErrorResponse)) {
      return false;
    }
    ErrorResponse that = (ErrorResponse) o;
    return status == that.status && error.equals(that.error) && message.equals(that.message);
  }

  @Override
  public int hashCode() {
    return Objects.hash(status, error, message);
  }

  @Override
  public String toString() {
    return "ErrorResponse{status=" + status + ", error='" + error + "', message='" + message + "'}";
  }
}
