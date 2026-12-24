package io.github.venth.vpmcp.ports;

public final class VpValidationException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public VpValidationException(String message) {
    super(message);
  }

  public VpValidationException(String message, Throwable cause) {
    super(message, cause);
  }
}
