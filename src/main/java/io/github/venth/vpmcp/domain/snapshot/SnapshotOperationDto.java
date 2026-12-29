package io.github.venth.vpmcp.domain.snapshot;

import io.github.venth.vpmcp.domain.ParameterDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import java.util.List;
import java.util.Objects;

public final class SnapshotOperationDto {

  private final String id;
  private final String name;
  private final String visibility;
  private final String returnType;
  private final String returnTypeElementId;
  private final List<ParameterDto> parameters;
  private final Boolean isAbstract;
  private final Boolean isStatic;
  private final Boolean isLeaf;
  private final Boolean isQuery;
  private final String scope;
  private final List<String> stereotypes;
  private final String documentation;
  private final List<TaggedValueDto> taggedValues;

  public SnapshotOperationDto(
      String id,
      String name,
      String visibility,
      String returnType,
      String returnTypeElementId,
      List<ParameterDto> parameters,
      boolean isAbstract,
      boolean isStatic,
      boolean isLeaf,
      boolean isQuery,
      String scope,
      List<String> stereotypes,
      String documentation,
      List<TaggedValueDto> taggedValues) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = name != null ? name : "";
    this.visibility = normalizeNonEmpty(visibility);
    this.returnType = normalizeNonEmpty(returnType);
    this.returnTypeElementId = normalizeNonEmpty(returnTypeElementId);
    this.parameters = parameters != null ? List.copyOf(parameters) : List.of();
    this.isAbstract = isAbstract ? Boolean.TRUE : null;
    this.isStatic = isStatic ? Boolean.TRUE : null;
    this.isLeaf = isLeaf ? Boolean.TRUE : null;
    this.isQuery = isQuery ? Boolean.TRUE : null;
    this.scope = normalizeNonEmpty(scope);
    this.stereotypes = stereotypes != null ? List.copyOf(stereotypes) : List.of();
    this.documentation = normalizeNonEmpty(documentation);
    this.taggedValues =
        (taggedValues == null || taggedValues.isEmpty()) ? null : List.copyOf(taggedValues);
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getVisibility() {
    return visibility;
  }

  public String getReturnType() {
    return returnType;
  }

  public String getReturnTypeElementId() {
    return returnTypeElementId;
  }

  public List<ParameterDto> getParameters() {
    return parameters;
  }

  public Boolean getIsAbstract() {
    return isAbstract;
  }

  public Boolean getIsStatic() {
    return isStatic;
  }

  public Boolean getIsLeaf() {
    return isLeaf;
  }

  public Boolean getIsQuery() {
    return isQuery;
  }

  public String getScope() {
    return scope;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<TaggedValueDto> getTaggedValues() {
    return taggedValues != null ? taggedValues : List.of();
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
