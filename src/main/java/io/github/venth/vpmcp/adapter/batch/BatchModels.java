package io.github.venth.vpmcp.adapter.batch;

import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.BatchErrorResponse;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shared immutable value types and error builders for batch mutation execution. */
public final class BatchModels {

  private BatchModels() {}

  @FunctionalInterface
  public interface CompensationAction {
    void compensate(List<String> warnings);
  }

  public static final class AliasMeta {
    private final BatchAliasKind kind;
    private final String modelOrDiagramType;
    private final String diagramKey;
    private final String displayName;

    public AliasMeta(BatchAliasKind kind, String modelOrDiagramType, String diagramKey) {
      this(kind, modelOrDiagramType, diagramKey, null);
    }

    public AliasMeta(
        BatchAliasKind kind, String modelOrDiagramType, String diagramKey, String displayName) {
      this.kind = kind;
      this.modelOrDiagramType = modelOrDiagramType;
      this.diagramKey = diagramKey;
      this.displayName = displayName;
    }

    public BatchAliasKind kind() {
      return kind;
    }

    public String modelOrDiagramType() {
      return modelOrDiagramType;
    }

    public String diagramKey() {
      return diagramKey;
    }

    public String displayName() {
      return displayName;
    }
  }

  public static final class ResolvedRef {
    private final String aliasName;
    private final AliasMeta aliasMeta;
    private final String literalId;

    private ResolvedRef(String aliasName, AliasMeta aliasMeta, String literalId) {
      this.aliasName = aliasName;
      this.aliasMeta = aliasMeta;
      this.literalId = literalId;
    }

    public static ResolvedRef alias(String aliasName, AliasMeta meta) {
      return new ResolvedRef(aliasName, meta, null);
    }

    public static ResolvedRef literal(String literalId) {
      return new ResolvedRef(null, null, literalId);
    }

    public String aliasName() {
      return aliasName;
    }

    public AliasMeta aliasMeta() {
      return aliasMeta;
    }

    public String literalId() {
      return literalId;
    }

    public boolean isAliasRef() {
      return aliasName != null;
    }

    public String canonicalKey() {
      return isAliasRef() ? "$ref:" + aliasName : "id:" + literalId;
    }
  }

  public static final class StepOutcome {
    private final String primaryId;
    private final Map<String, Object> resultPayload;
    private final CompensationAction compensation;

    public StepOutcome(
        String primaryId, Map<String, Object> resultPayload, CompensationAction compensation) {
      this.primaryId = primaryId;
      this.resultPayload = resultPayload == null ? null : new LinkedHashMap<>(resultPayload);
      this.compensation = compensation;
    }

    public String primaryId() {
      return primaryId;
    }

    public Map<String, Object> resultPayload() {
      return resultPayload == null ? null : new LinkedHashMap<>(resultPayload);
    }

    public CompensationAction compensation() {
      return compensation;
    }
  }

  public static VpBatchExecutionException phase1Error(
      String code, String message, Integer stepIndex, String op, boolean dryRun) {
    return new VpBatchExecutionException(
        400,
        "Bad Request",
        new BatchErrorResponse(
            400, "Bad Request", code, message, stepIndex, op, dryRun, false, null));
  }

  public static VpBatchExecutionException phase1Conflict(
      String message, Integer stepIndex, String op, boolean dryRun) {
    return new VpBatchExecutionException(
        409,
        "Conflict",
        new BatchErrorResponse(
            409, "Conflict", "conflict", message, stepIndex, op, dryRun, false, null));
  }

  public static VpBatchExecutionException phase1Unprocessable(
      String message, Integer stepIndex, String op, boolean dryRun) {
    return new VpBatchExecutionException(
        422,
        "Unprocessable Entity",
        new BatchErrorResponse(
            422,
            "Unprocessable Entity",
            "unprocessable_entity",
            message,
            stepIndex,
            op,
            dryRun,
            false,
            null));
  }

  public static VpBatchExecutionException phase2Error(
      int stepIndex,
      String op,
      RuntimeException failure,
      boolean rolledBack,
      List<String> rollbackWarnings) {
    int status;
    String reason;
    String code;
    if (failure instanceof VpConflictException) {
      status = 409;
      reason = "Conflict";
      code = "conflict";
    } else if (failure instanceof VpValidationException
        || failure instanceof VpNotFoundException
        || failure instanceof VpUnsupportedFeatureException
        || failure instanceof UnsupportedOperationException) {
      status = 422;
      reason = "Unprocessable Entity";
      code = "unprocessable_entity";
    } else {
      status = 500;
      reason = "Internal Server Error";
      code = "execution_error";
    }
    String message =
        failure.getMessage() != null && !failure.getMessage().isBlank()
            ? failure.getMessage()
            : failure.getClass().getSimpleName();
    return new VpBatchExecutionException(
        status,
        reason,
        new BatchErrorResponse(
            status, message, code, message, stepIndex, op, false, rolledBack, rollbackWarnings),
        failure);
  }

  public static String formatKinds(Set<BatchAliasKind> kinds) {
    List<String> names = new ArrayList<>(kinds.size());
    for (BatchAliasKind kind : kinds) {
      names.add(kind.getWireName());
    }
    return String.join(", ", names);
  }
}
