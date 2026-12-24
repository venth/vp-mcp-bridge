package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class OperationDetailsDto {

  private final String visibility;
  private final String returnType;
  private final String returnTypeElementId;
  private final List<ParameterDto> parameters;
  private final Boolean isAbstract;
  private final Boolean isStatic;
  private final Boolean isLeaf;
  private final Boolean isQuery;
  private final String scope;

  public OperationDetailsDto(
      Optional<String> visibility,
      Optional<String> returnType,
      Optional<String> returnTypeElementId,
      List<ParameterDto> parameters,
      boolean isAbstract,
      boolean isStatic,
      boolean isLeaf,
      boolean isQuery,
      Optional<String> scope) {
    this.visibility = normalizeOptional(visibility, "visibility");
    this.returnType = normalizeOptional(returnType, "returnType");
    this.returnTypeElementId = normalizeOptional(returnTypeElementId, "returnTypeElementId");
    this.parameters =
        List.copyOf(Objects.requireNonNull(parameters, "parameters must not be null"));
    this.isAbstract = isAbstract ? Boolean.TRUE : null;
    this.isStatic = isStatic ? Boolean.TRUE : null;
    this.isLeaf = isLeaf ? Boolean.TRUE : null;
    this.isQuery = isQuery ? Boolean.TRUE : null;
    this.scope = normalizeOptional(scope, "scope");
  }

  public Optional<String> getVisibility() {
    return Optional.ofNullable(visibility);
  }

  public Optional<String> getReturnType() {
    return Optional.ofNullable(returnType);
  }

  public Optional<String> getReturnTypeElementId() {
    return Optional.ofNullable(returnTypeElementId);
  }

  public List<ParameterDto> getParameters() {
    return parameters;
  }

  public boolean isAbstract() {
    return Boolean.TRUE.equals(isAbstract);
  }

  public boolean isStatic() {
    return Boolean.TRUE.equals(isStatic);
  }

  public boolean isLeaf() {
    return Boolean.TRUE.equals(isLeaf);
  }

  public boolean isQuery() {
    return Boolean.TRUE.equals(isQuery);
  }

  public Optional<String> getScope() {
    return Optional.ofNullable(scope);
  }

  private static String normalizeOptional(Optional<String> optional, String fieldName) {
    String raw = Objects.requireNonNull(optional, fieldName + " must not be null").orElse(null);
    return (raw == null || raw.isEmpty()) ? null : raw;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof OperationDetailsDto)) {
      return false;
    }
    OperationDetailsDto that = (OperationDetailsDto) o;
    return Objects.equals(visibility, that.visibility)
        && Objects.equals(returnType, that.returnType)
        && Objects.equals(returnTypeElementId, that.returnTypeElementId)
        && parameters.equals(that.parameters)
        && Objects.equals(isAbstract, that.isAbstract)
        && Objects.equals(isStatic, that.isStatic)
        && Objects.equals(isLeaf, that.isLeaf)
        && Objects.equals(isQuery, that.isQuery)
        && Objects.equals(scope, that.scope);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        visibility,
        returnType,
        returnTypeElementId,
        parameters,
        isAbstract,
        isStatic,
        isLeaf,
        isQuery,
        scope);
  }

  @Override
  public String toString() {
    return "OperationDetailsDto{visibility="
        + Optional.ofNullable(visibility)
        + ", returnType="
        + Optional.ofNullable(returnType)
        + ", returnTypeElementId="
        + Optional.ofNullable(returnTypeElementId)
        + ", parameters="
        + parameters
        + ", isAbstract="
        + isAbstract()
        + ", isStatic="
        + isStatic()
        + ", isLeaf="
        + isLeaf()
        + ", isQuery="
        + isQuery()
        + ", scope="
        + Optional.ofNullable(scope)
        + "}";
  }
}
