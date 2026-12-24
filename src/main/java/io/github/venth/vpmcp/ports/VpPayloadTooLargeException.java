package io.github.venth.vpmcp.ports;

public final class VpPayloadTooLargeException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public VpPayloadTooLargeException(String message) {
    super(message);
  }

  public VpPayloadTooLargeException(String message, Throwable cause) {
    super(message, cause);
  }
}
