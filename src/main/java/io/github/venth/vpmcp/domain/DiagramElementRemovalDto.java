package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class DiagramElementRemovalDto {

  private final String diagramId;
  private final String diagramElementId;
  private final String shapeType;
  private final String modelElementId;
  private final boolean removed;
  private final boolean modelPreserved;

  public DiagramElementRemovalDto(
      String diagramId,
      String diagramElementId,
      String shapeType,
      String modelElementId,
      boolean removed,
      boolean modelPreserved) {
    this.diagramId = Objects.requireNonNull(diagramId, "diagramId must not be null");
    this.diagramElementId =
        Objects.requireNonNull(diagramElementId, "diagramElementId must not be null");
    this.shapeType = Objects.requireNonNull(shapeType, "shapeType must not be null");
    this.modelElementId = Objects.requireNonNull(modelElementId, "modelElementId must not be null");
    this.removed = removed;
    this.modelPreserved = modelPreserved;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getDiagramElementId() {
    return diagramElementId;
  }

  public String getShapeType() {
    return shapeType;
  }

  public String getModelElementId() {
    return modelElementId;
  }

  public boolean isRemoved() {
    return removed;
  }

  public boolean isModelPreserved() {
    return modelPreserved;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramElementRemovalDto)) {
      return false;
    }
    DiagramElementRemovalDto that = (DiagramElementRemovalDto) o;
    return removed == that.removed
        && modelPreserved == that.modelPreserved
        && diagramId.equals(that.diagramId)
        && diagramElementId.equals(that.diagramElementId)
        && shapeType.equals(that.shapeType)
        && modelElementId.equals(that.modelElementId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        diagramId, diagramElementId, shapeType, modelElementId, removed, modelPreserved);
  }

  @Override
  public String toString() {
    return "DiagramElementRemovalDto{diagramId='"
        + diagramId
        + "', diagramElementId='"
        + diagramElementId
        + "', shapeType='"
        + shapeType
        + "', modelElementId='"
        + modelElementId
        + "', removed="
        + removed
        + ", modelPreserved="
        + modelPreserved
        + "}";
  }
}
