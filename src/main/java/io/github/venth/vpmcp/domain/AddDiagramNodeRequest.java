package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class AddDiagramNodeRequest {

  private final String modelElementId;
  private final Integer x;
  private final Integer y;
  private final Integer width;
  private final Integer height;

  public AddDiagramNodeRequest(
      String modelElementId, Integer x, Integer y, Integer width, Integer height) {
    this.modelElementId = modelElementId;
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
  }

  public String getModelElementId() {
    return modelElementId;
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

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof AddDiagramNodeRequest)) {
      return false;
    }
    AddDiagramNodeRequest that = (AddDiagramNodeRequest) o;
    return Objects.equals(modelElementId, that.modelElementId)
        && Objects.equals(x, that.x)
        && Objects.equals(y, that.y)
        && Objects.equals(width, that.width)
        && Objects.equals(height, that.height);
  }

  @Override
  public int hashCode() {
    return Objects.hash(modelElementId, x, y, width, height);
  }

  @Override
  public String toString() {
    return "AddDiagramNodeRequest{modelElementId='"
        + modelElementId
        + "', x="
        + x
        + ", y="
        + y
        + ", width="
        + width
        + ", height="
        + height
        + "}";
  }
}
