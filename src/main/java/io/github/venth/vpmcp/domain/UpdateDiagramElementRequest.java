package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class UpdateDiagramElementRequest {

  private final Integer x;
  private final Integer y;
  private final Integer width;
  private final Integer height;
  private final boolean parentChangeRequested;
  private final String parentDiagramElementId;
  private final Boolean collapsed;
  private final Boolean blackBox;

  public UpdateDiagramElementRequest(
      Integer x,
      Integer y,
      Integer width,
      Integer height,
      boolean parentChangeRequested,
      String parentDiagramElementId) {
    this(x, y, width, height, parentChangeRequested, parentDiagramElementId, null, null);
  }

  public UpdateDiagramElementRequest(
      Integer x,
      Integer y,
      Integer width,
      Integer height,
      boolean parentChangeRequested,
      String parentDiagramElementId,
      Boolean collapsed,
      Boolean blackBox) {
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
    this.parentChangeRequested = parentChangeRequested;
    this.parentDiagramElementId =
        parentChangeRequested && parentDiagramElementId != null && !parentDiagramElementId.isEmpty()
            ? parentDiagramElementId
            : null;
    this.collapsed = collapsed;
    this.blackBox = blackBox;
  }

  public static UpdateDiagramElementRequest boundsOnly(
      Integer x, Integer y, Integer width, Integer height) {
    return new UpdateDiagramElementRequest(x, y, width, height, false, null, null, null);
  }

  public static UpdateDiagramElementRequest attachToParent(
      Integer x, Integer y, Integer width, Integer height, String parentDiagramElementId) {
    return new UpdateDiagramElementRequest(
        x, y, width, height, true, parentDiagramElementId, null, null);
  }

  public static UpdateDiagramElementRequest detachToRoot(
      Integer x, Integer y, Integer width, Integer height) {
    return new UpdateDiagramElementRequest(x, y, width, height, true, null, null, null);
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

  public Boolean getCollapsed() {
    return collapsed;
  }

  public Boolean getBlackBox() {
    return blackBox;
  }

  public boolean isDetachToRoot() {
    return parentChangeRequested
        && (parentDiagramElementId == null || parentDiagramElementId.isEmpty());
  }

  public boolean hasAnyMutation() {
    return x != null
        || y != null
        || width != null
        || height != null
        || parentChangeRequested
        || collapsed != null
        || blackBox != null;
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
        && Objects.equals(parentDiagramElementId, that.parentDiagramElementId)
        && Objects.equals(collapsed, that.collapsed)
        && Objects.equals(blackBox, that.blackBox);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        x, y, width, height, parentChangeRequested, parentDiagramElementId, collapsed, blackBox);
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
        + "', collapsed="
        + collapsed
        + ", blackBox="
        + blackBox
        + "}";
  }
}
