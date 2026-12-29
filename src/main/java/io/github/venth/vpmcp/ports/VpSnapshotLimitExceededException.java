package io.github.venth.vpmcp.ports;

public final class VpSnapshotLimitExceededException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public VpSnapshotLimitExceededException(String message) {
    super(message);
  }
}
