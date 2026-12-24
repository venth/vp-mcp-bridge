package io.github.venth.vpmcp.ports;

public final class VpNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public VpNotFoundException(String message) {
    super(message);
  }

  public VpNotFoundException(String message, Throwable cause) {
    super(message, cause);
  }
}
