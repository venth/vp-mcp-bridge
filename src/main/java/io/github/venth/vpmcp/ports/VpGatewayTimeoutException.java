package io.github.venth.vpmcp.ports;

public final class VpGatewayTimeoutException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public VpGatewayTimeoutException(String message) {
    super(message);
  }

  public VpGatewayTimeoutException(String message, Throwable cause) {
    super(message, cause);
  }
}
