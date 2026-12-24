package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class UpdateDiagramElementRequest {

  private final Integer x;
  private final Integer y;
  private final Integer width;
  private final Integer height;
  private final boolean parentChangeRequested;
  private final String parentDiagramElementId;

  public UpdateDiagramElementRequest(
      Integer x,
      Integer y,
      Integer width,
      Integer height,
      boolean parentChangeRequested,
      String parentDiagramElementId) {
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
    this.parentChangeRequested = parentChangeRequested;
    this.parentDiagramElementId =
        parentChangeRequested && parentDiagramElementId != null && !parentDiagramElementId.isEmpty()
            ? parentDiagramElementId
            : null;
  }

  public static UpdateDiagramElementRequest boundsOnly(
      Integer x, Integer y, Integer width, Integer height) {
    return new UpdateDiagramElementRequest(x, y, width, height, false, null);
  }

  public static UpdateDiagramElementRequest attachToParent(
      Integer x, Integer y, Integer width, Integer height, String parentDiagramElementId) {
    return new UpdateDiagramElementRequest(x, y, width, height, true, parentDiagramElementId);
  }

  public static UpdateDiagramElementRequest detachToRoot(
      Integer x, Integer y, Integer width, Integer height) {
    return new UpdateDiagramElementRequest(x, y, width, height, true, null);
  }

  public Integer getX() {
    return x;
  }

  public Integer getY() {
    return y;
  }

  public Integer getWidth() {
    return width;
  }

  public Integer getHeight() {
    return height;
  }

  public boolean isParentChangeRequested() {
    return parentChangeRequested;
  }

  public String getParentDiagramElementId() {
    return parentDiagramElementId;
  }

  public boolean isDetachToRoot() {
    return parentChangeRequested
        && (parentDiagramElementId == null || parentDiagramElementId.isEmpty());
  }

  public boolean hasAnyMutation() {
    return x != null || y != null || width != null || height != null || parentChangeRequested;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UpdateDiagramElementRequest)) {
      return false;
    }
    UpdateDiagramElementRequest that = (UpdateDiagramElementRequest) o;
    return parentChangeRequested == that.parentChangeRequested
        && Objects.equals(x, that.x)
        && Objects.equals(y, that.y)
        && Objects.equals(width, that.width)
        && Objects.equals(height, that.height)
        && Objects.equals(parentDiagramElementId, that.parentDiagramElementId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(x, y, width, height, parentChangeRequested, parentDiagramElementId);
  }

  @Override
  public String toString() {
    return "UpdateDiagramElementRequest{x="
        + x
        + ", y="
        + y
        + ", width="
        + width
        + ", height="
        + height
        + ", parentChangeRequested="
        + parentChangeRequested
        + ", parentDiagramElementId='"
        + parentDiagramElementId
        + "'}";
  }
}
