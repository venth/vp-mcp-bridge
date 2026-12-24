package io.github.venth.vpmcp.ports;

public final class VpConflictException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public VpConflictException(String message) {
    super(message);
  }

  public VpConflictException(String message, Throwable cause) {
    super(message, cause);
  }
}
