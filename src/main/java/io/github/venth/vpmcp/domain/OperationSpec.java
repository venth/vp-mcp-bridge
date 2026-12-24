package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class OperationSpec {

  private final String visibility;
  private final String returnType;
  private final String returnTypeId;
  private final Boolean isStatic;
  private final Boolean isAbstract;
  private final List<ParameterSpec> parameters;

  public OperationSpec(
      String visibility,
      String returnType,
      String returnTypeId,
      Boolean isStatic,
      Boolean isAbstract,
      List<ParameterSpec> parameters) {
    this.visibility = visibility;
    this.returnType = returnType;
    this.returnTypeId = returnTypeId;
    this.isStatic = isStatic;
    this.isAbstract = isAbstract;
    this.parameters = parameters != null ? List.copyOf(parameters) : null;
  }

  public String getVisibility() {
    return visibility;
  }

  public String getReturnType() {
    return returnType;
  }

  public String getReturnTypeId() {
    return returnTypeId;
  }

  public Boolean getIsStatic() {
    return isStatic;
  }

  public Boolean getIsAbstract() {
    return isAbstract;
  }

  /**
   * Returns {@code null} when parameters were omitted (unchanged on update), or an immutable list
   * (possibly empty to clear all parameters) when provided.
   */
  public List<ParameterSpec> getParameters() {
    return parameters;
  }

  public boolean hasParameters() {
    return parameters != null;
  }

  public boolean hasAnyField() {
    return visibility != null
        || returnType != null
        || returnTypeId != null
        || isStatic != null
        || isAbstract != null
        || parameters != null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof OperationSpec)) {
      return false;
    }
    OperationSpec that = (OperationSpec) o;
    return Objects.equals(visibility, that.visibility)
        && Objects.equals(returnType, that.returnType)
        && Objects.equals(returnTypeId, that.returnTypeId)
        && Objects.equals(isStatic, that.isStatic)
        && Objects.equals(isAbstract, that.isAbstract)
        && Objects.equals(parameters, that.parameters);
  }

  @Override
  public int hashCode() {
    return Objects.hash(visibility, returnType, returnTypeId, isStatic, isAbstract, parameters);
  }

  @Override
  public String toString() {
    return "OperationSpec{visibility='"
        + visibility
        + "', returnType='"
        + returnType
        + "', returnTypeId='"
        + returnTypeId
        + "', isStatic="
        + isStatic
        + ", isAbstract="
        + isAbstract
        + ", parameters="
        + parameters
        + "}";
  }
}
