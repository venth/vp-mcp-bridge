package io.github.venth.vpmcp.domain;

/**
 * Thrown when a Visual Paradigm operation is rejected because the active VP product edition or
 * diagram family does not support the requested feature (mapped to HTTP 422 Unprocessable Entity).
 */
public final class VpUnsupportedFeatureException extends UnsupportedOperationException {

  private static final long serialVersionUID = 1L;

  public VpUnsupportedFeatureException(String message) {
    super(message);
  }

  public VpUnsupportedFeatureException(String message, Throwable cause) {
    super(message, cause);
  }
}
