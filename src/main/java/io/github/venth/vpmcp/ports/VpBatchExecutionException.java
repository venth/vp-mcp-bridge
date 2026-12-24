package io.github.venth.vpmcp.ports;

import io.github.venth.vpmcp.domain.BatchErrorResponse;
import java.util.Objects;

public final class VpBatchExecutionException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final int httpStatus;
  private final String reasonPhrase;
  private final transient BatchErrorResponse errorResponse;

  public VpBatchExecutionException(
      int httpStatus, String reasonPhrase, BatchErrorResponse errorResponse) {
    this(httpStatus, reasonPhrase, errorResponse, null);
  }

  public VpBatchExecutionException(
      int httpStatus, String reasonPhrase, BatchErrorResponse errorResponse, Throwable cause) {
    super(
        Objects.requireNonNull(errorResponse, "errorResponse must not be null").getMessage(),
        cause);
    this.httpStatus = httpStatus;
    this.reasonPhrase = Objects.requireNonNull(reasonPhrase, "reasonPhrase must not be null");
    this.errorResponse = errorResponse;
  }

  public int getHttpStatus() {
    return httpStatus;
  }

  public String getReasonPhrase() {
    return reasonPhrase;
  }

  public BatchErrorResponse getErrorResponse() {
    return errorResponse;
  }
}
