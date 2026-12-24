package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Objects;

public final class BatchErrorResponse {

  @SerializedName("status")
  private final int status;

  @SerializedName("error")
  private final String error;

  @SerializedName("code")
  private final String code;

  @SerializedName("message")
  private final String message;

  @SerializedName("failed_step_index")
  private final Integer failedStepIndex;

  @SerializedName("op")
  private final String op;

  @SerializedName("dry_run")
  private final boolean dryRun;

  @SerializedName("rolled_back")
  private final boolean rolledBack;

  @SerializedName("rollback_warnings")
  private final List<String> rollbackWarnings;

  public BatchErrorResponse(
      int status,
      String error,
      String code,
      String message,
      Integer failedStepIndex,
      String op,
      boolean dryRun,
      boolean rolledBack,
      List<String> rollbackWarnings) {
    if (status < 400 || status > 599) {
      throw new IllegalArgumentException("HTTP error status must be between 400 and 599");
    }
    this.status = status;
    this.error = Objects.requireNonNull(error, "error must not be null");
    this.code = Objects.requireNonNull(code, "code must not be null");
    this.message = Objects.requireNonNull(message, "message must not be null");
    this.failedStepIndex = failedStepIndex;
    this.op = op;
    this.dryRun = dryRun;
    this.rolledBack = rolledBack;
    this.rollbackWarnings =
        rollbackWarnings != null && !rollbackWarnings.isEmpty()
            ? List.copyOf(rollbackWarnings)
            : null;
  }

  public int getStatus() {
    return status;
  }

  public String getError() {
    return error;
  }

  public String getCode() {
    return code;
  }

  public String getMessage() {
    return message;
  }

  public Integer getFailedStepIndex() {
    return failedStepIndex;
  }

  public String getOp() {
    return op;
  }

  public boolean isDryRun() {
    return dryRun;
  }

  public boolean isRolledBack() {
    return rolledBack;
  }

  public List<String> getRollbackWarnings() {
    return rollbackWarnings;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BatchErrorResponse)) {
      return false;
    }
    BatchErrorResponse that = (BatchErrorResponse) o;
    return status == that.status
        && dryRun == that.dryRun
        && rolledBack == that.rolledBack
        && error.equals(that.error)
        && code.equals(that.code)
        && message.equals(that.message)
        && Objects.equals(failedStepIndex, that.failedStepIndex)
        && Objects.equals(op, that.op)
        && Objects.equals(rollbackWarnings, that.rollbackWarnings);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        status, error, code, message, failedStepIndex, op, dryRun, rolledBack, rollbackWarnings);
  }
}
