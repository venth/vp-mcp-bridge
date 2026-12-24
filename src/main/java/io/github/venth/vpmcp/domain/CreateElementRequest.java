package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class CreateElementRequest {

  private final String modelType;
  private final String name;
  private final String parentId;
  private final String documentation;
  private final List<String> stereotypes;

  public CreateElementRequest(
      String modelType,
      String name,
      String parentId,
      String documentation,
      List<String> stereotypes) {
    this.modelType = modelType;
    this.name = name;
    this.parentId = parentId;
    this.documentation = documentation;
    this.stereotypes = stereotypes != null ? List.copyOf(stereotypes) : List.of();
  }

  public String getModelType() {
    return modelType;
  }

  public String getName() {
    return name;
  }

  public String getParentId() {
    return parentId;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreateElementRequest)) {
      return false;
    }
    CreateElementRequest that = (CreateElementRequest) o;
    return Objects.equals(modelType, that.modelType)
        && Objects.equals(name, that.name)
        && Objects.equals(parentId, that.parentId)
        && Objects.equals(documentation, that.documentation)
        && stereotypes.equals(that.stereotypes);
  }

  @Override
  public int hashCode() {
    return Objects.hash(modelType, name, parentId, documentation, stereotypes);
  }

  @Override
  public String toString() {
    return "CreateElementRequest{modelType='"
        + modelType
        + "', name='"
        + name
        + "', parentId='"
        + parentId
        + "', documentation='"
        + documentation
        + "', stereotypes="
        + stereotypes
        + "}";
  }
}
