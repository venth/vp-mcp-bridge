package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class ElementDeletionDto {

  private final String id;
  private final String name;
  private final String modelType;
  private final boolean deleted;
  private final int removedChildCount;
  private final int affectedDiagramCount;
  private final int removedDiagramViewCount;

  public ElementDeletionDto(
      String id,
      String name,
      String modelType,
      boolean deleted,
      int removedChildCount,
      int affectedDiagramCount,
      int removedDiagramViewCount) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.deleted = deleted;
    this.removedChildCount = removedChildCount;
    this.affectedDiagramCount = affectedDiagramCount;
    this.removedDiagramViewCount = removedDiagramViewCount;
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getModelType() {
    return modelType;
  }

  public boolean isDeleted() {
    return deleted;
  }

  public int getRemovedChildCount() {
    return removedChildCount;
  }

  public int getAffectedDiagramCount() {
    return affectedDiagramCount;
  }

  public int getRemovedDiagramViewCount() {
    return removedDiagramViewCount;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ElementDeletionDto)) {
      return false;
    }
    ElementDeletionDto that = (ElementDeletionDto) o;
    return deleted == that.deleted
        && removedChildCount == that.removedChildCount
        && affectedDiagramCount == that.affectedDiagramCount
        && removedDiagramViewCount == that.removedDiagramViewCount
        && id.equals(that.id)
        && name.equals(that.name)
        && modelType.equals(that.modelType);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        id,
        name,
        modelType,
        deleted,
        removedChildCount,
        affectedDiagramCount,
        removedDiagramViewCount);
  }

  @Override
  public String toString() {
    return "ElementDeletionDto{id='"
        + id
        + "', name='"
        + name
        + "', modelType='"
        + modelType
        + "', deleted="
        + deleted
        + ", removedChildCount="
        + removedChildCount
        + ", affectedDiagramCount="
        + affectedDiagramCount
        + ", removedDiagramViewCount="
        + removedDiagramViewCount
        + "}";
  }
}
