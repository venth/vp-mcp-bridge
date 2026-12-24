package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class DiagramLayoutResultDto {

  private final String diagramId;
  private final String layoutType;
  private final String orientation;
  private final int elementCount;

  public DiagramLayoutResultDto(
      String diagramId, String layoutType, String orientation, int elementCount) {
    this.diagramId = Objects.requireNonNull(diagramId, "diagramId must not be null");
    this.layoutType = Objects.requireNonNull(layoutType, "layoutType must not be null");
    this.orientation = orientation;
    if (elementCount < 0) {
      throw new IllegalArgumentException("elementCount must not be negative");
    }
    this.elementCount = elementCount;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getLayoutType() {
    return layoutType;
  }

  public String getOrientation() {
    return orientation;
  }

  public int getElementCount() {
    return elementCount;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramLayoutResultDto)) {
      return false;
    }
    DiagramLayoutResultDto that = (DiagramLayoutResultDto) o;
    return elementCount == that.elementCount
        && diagramId.equals(that.diagramId)
        && layoutType.equals(that.layoutType)
        && Objects.equals(orientation, that.orientation);
  }

  @Override
  public int hashCode() {
    return Objects.hash(diagramId, layoutType, orientation, elementCount);
  }

  @Override
  public String toString() {
    return "DiagramLayoutResultDto{diagramId='"
        + diagramId
        + "', layoutType='"
        + layoutType
        + "', orientation='"
        + orientation
        + "', elementCount="
        + elementCount
        + "}";
  }
}
