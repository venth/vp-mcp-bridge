package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class ModelRelationshipDto {

  private final String id;
  private final String modelType;
  private final String name;
  private final String direction;
  private final String otherEndId;
  private final String otherEndName;
  private final String otherEndModelType;
  private final List<String> stereotypes;

  public ModelRelationshipDto(
      String id,
      String modelType,
      String name,
      String direction,
      String otherEndId,
      String otherEndName,
      String otherEndModelType,
      List<String> stereotypes) {
    this.id = normalizeEmptyToNull(id);
    this.modelType = normalizeEmptyToNull(modelType);
    this.name = normalizeEmptyToNull(name);
    this.direction = Objects.requireNonNull(direction, "direction must not be null");
    this.otherEndId = normalizeEmptyToNull(otherEndId);
    this.otherEndName = normalizeEmptyToNull(otherEndName);
    this.otherEndModelType = normalizeEmptyToNull(otherEndModelType);
    List<String> copiedStereotypes =
        stereotypes == null || stereotypes.isEmpty() ? null : List.copyOf(stereotypes);
    this.stereotypes = copiedStereotypes;
  }

  private static String normalizeEmptyToNull(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public String getId() {
    return id != null ? id : "";
  }

  public String getModelType() {
    return modelType != null ? modelType : "";
  }

  public String getName() {
    return name != null ? name : "";
  }

  public String getDirection() {
    return direction;
  }

  public String getOtherEndId() {
    return otherEndId != null ? otherEndId : "";
  }

  public String getOtherEndName() {
    return otherEndName != null ? otherEndName : "";
  }

  public String getOtherEndModelType() {
    return otherEndModelType != null ? otherEndModelType : "";
  }

  public List<String> getStereotypes() {
    return stereotypes != null ? stereotypes : List.of();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ModelRelationshipDto)) {
      return false;
    }
    ModelRelationshipDto that = (ModelRelationshipDto) o;
    return Objects.equals(id, that.id)
        && Objects.equals(modelType, that.modelType)
        && Objects.equals(name, that.name)
        && direction.equals(that.direction)
        && Objects.equals(otherEndId, that.otherEndId)
        && Objects.equals(otherEndName, that.otherEndName)
        && Objects.equals(otherEndModelType, that.otherEndModelType)
        && Objects.equals(stereotypes, that.stereotypes);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        id, modelType, name, direction, otherEndId, otherEndName, otherEndModelType, stereotypes);
  }

  @Override
  public String toString() {
    return "ModelRelationshipDto{id='"
        + getId()
        + "', modelType='"
        + getModelType()
        + "', name='"
        + getName()
        + "', direction='"
        + direction
        + "', otherEndId='"
        + getOtherEndId()
        + "', otherEndName='"
        + getOtherEndName()
        + "', otherEndModelType='"
        + getOtherEndModelType()
        + "', stereotypes="
        + getStereotypes()
        + "}";
  }
}
