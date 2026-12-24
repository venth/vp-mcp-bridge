package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BatchMutateResultDto {

  @SerializedName("dry_run")
  private final boolean dryRun;

  @SerializedName("validated")
  private final boolean validated;

  @SerializedName("operation_count")
  private final int operationCount;

  @SerializedName("executed_count")
  private final int executedCount;

  @SerializedName("aliases")
  private final Map<String, String> aliases;

  @SerializedName("results")
  private final List<BatchOperationResultDto> results;

  public BatchMutateResultDto(
      boolean dryRun,
      boolean validated,
      int operationCount,
      int executedCount,
      Map<String, String> aliases,
      List<BatchOperationResultDto> results) {
    this.dryRun = dryRun;
    this.validated = validated;
    this.operationCount = operationCount;
    this.executedCount = executedCount;
    this.aliases =
        aliases != null
            ? Collections.unmodifiableMap(new LinkedHashMap<>(aliases))
            : Collections.emptyMap();
    this.results = results != null ? List.copyOf(results) : List.of();
  }

  public boolean isDryRun() {
    return dryRun;
  }

  public boolean isValidated() {
    return validated;
  }

  public int getOperationCount() {
    return operationCount;
  }

  public int getExecutedCount() {
    return executedCount;
  }

  public Map<String, String> getAliases() {
    return aliases;
  }

  public List<BatchOperationResultDto> getResults() {
    return results;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BatchMutateResultDto)) {
      return false;
    }
    BatchMutateResultDto that = (BatchMutateResultDto) o;
    return dryRun == that.dryRun
        && validated == that.validated
        && operationCount == that.operationCount
        && executedCount == that.executedCount
        && aliases.equals(that.aliases)
        && results.equals(that.results);
  }

  @Override
  public int hashCode() {
    return Objects.hash(dryRun, validated, operationCount, executedCount, aliases, results);
  }
}
