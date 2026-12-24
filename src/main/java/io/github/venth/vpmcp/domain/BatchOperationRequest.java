package io.github.venth.vpmcp.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class BatchOperationRequest {

  private final String op;
  private final String alias;
  private final Map<String, Object> params;

  public BatchOperationRequest(String op, String alias, Map<String, Object> params) {
    this.op = op;
    this.alias = alias;
    this.params = params != null ? Collections.unmodifiableMap(new LinkedHashMap<>(params)) : null;
  }

  public String getOp() {
    return op;
  }

  public String getAlias() {
    return alias;
  }

  public Map<String, Object> getParams() {
    return params;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BatchOperationRequest)) {
      return false;
    }
    BatchOperationRequest that = (BatchOperationRequest) o;
    return Objects.equals(op, that.op)
        && Objects.equals(alias, that.alias)
        && Objects.equals(params, that.params);
  }

  @Override
  public int hashCode() {
    return Objects.hash(op, alias, params);
  }

  @Override
  public String toString() {
    return "BatchOperationRequest{op='" + op + "', alias='" + alias + "', params=" + params + "}";
  }
}
