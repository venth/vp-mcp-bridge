package io.github.venth.vpmcp.domain;

/**
 * Thrown when a Visual Paradigm operation is rejected because the active VP product edition does
 * not support the requested diagram type or feature.
 */
public final class VpUnsupportedFeatureException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public VpUnsupportedFeatureException(String message) {
    super(message);
  }

  public VpUnsupportedFeatureException(String message, Throwable cause) {
    super(message, cause);
  }
}
