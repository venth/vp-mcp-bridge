package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class BatchOperationResultDto {

  @SerializedName("step_index")
  private final int stepIndex;

  @SerializedName("op")
  private final String op;

  @SerializedName("alias")
  private final String alias;

  @SerializedName("id")
  private final String id;

  @SerializedName("result")
  private final Map<String, Object> result;

  public BatchOperationResultDto(
      int stepIndex, String op, String alias, String id, Map<String, Object> result) {
    this.stepIndex = stepIndex;
    this.op = Objects.requireNonNull(op, "op must not be null");
    this.alias = alias;
    this.id = id;
    this.result =
        result != null
            ? Collections.unmodifiableMap(new LinkedHashMap<>(result))
            : Collections.emptyMap();
  }

  public int getStepIndex() {
    return stepIndex;
  }

  public String getOp() {
    return op;
  }

  public String getAlias() {
    return alias;
  }

  public String getId() {
    return id;
  }

  public Map<String, Object> getResult() {
    return result;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BatchOperationResultDto)) {
      return false;
    }
    BatchOperationResultDto that = (BatchOperationResultDto) o;
    return stepIndex == that.stepIndex
        && op.equals(that.op)
        && Objects.equals(alias, that.alias)
        && Objects.equals(id, that.id)
        && result.equals(that.result);
  }

  @Override
  public int hashCode() {
    return Objects.hash(stepIndex, op, alias, id, result);
  }
}
