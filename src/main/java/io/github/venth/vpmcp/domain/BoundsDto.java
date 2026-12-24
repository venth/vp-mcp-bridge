package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class BoundsDto {

  private final int x;
  private final int y;
  private final int width;
  private final int height;

  public BoundsDto(int x, int y, int width, int height) {
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
  }

  public int getX() {
    return x;
  }

  public int getY() {
    return y;
  }

  public int getWidth() {
    return width;
  }

  public int getHeight() {
    return height;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BoundsDto)) {
      return false;
    }
    BoundsDto that = (BoundsDto) o;
    return x == that.x && y == that.y && width == that.width && height == that.height;
  }

  @Override
  public int hashCode() {
    return Objects.hash(x, y, width, height);
  }

  @Override
  public String toString() {
    return "BoundsDto{x=" + x + ", y=" + y + ", width=" + width + ", height=" + height + "}";
  }
}
