package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class DiagramDeletionDto {

  private final String id;
  private final String name;
  private final String diagramType;
  private final boolean deleted;
  private final int removedShapeCount;
  private final int removedConnectorCount;

  public DiagramDeletionDto(
      String id,
      String name,
      String diagramType,
      boolean deleted,
      int removedShapeCount,
      int removedConnectorCount) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.diagramType = Objects.requireNonNull(diagramType, "diagramType must not be null");
    this.deleted = deleted;
    this.removedShapeCount = removedShapeCount;
    this.removedConnectorCount = removedConnectorCount;
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getDiagramType() {
    return diagramType;
  }

  public boolean isDeleted() {
    return deleted;
  }

  public int getRemovedShapeCount() {
    return removedShapeCount;
  }

  public int getRemovedConnectorCount() {
    return removedConnectorCount;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramDeletionDto)) {
      return false;
    }
    DiagramDeletionDto that = (DiagramDeletionDto) o;
    return deleted == that.deleted
        && removedShapeCount == that.removedShapeCount
        && removedConnectorCount == that.removedConnectorCount
        && id.equals(that.id)
        && name.equals(that.name)
        && diagramType.equals(that.diagramType);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, diagramType, deleted, removedShapeCount, removedConnectorCount);
  }

  @Override
  public String toString() {
    return "DiagramDeletionDto{id='"
        + id
        + "', name='"
        + name
        + "', diagramType='"
        + diagramType
        + "', deleted="
        + deleted
        + ", removedShapeCount="
        + removedShapeCount
        + ", removedConnectorCount="
        + removedConnectorCount
        + "}";
  }
}
