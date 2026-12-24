package io.github.venth.vpmcp.domain;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class LayoutDiagramRequest {

  public static final String DEFAULT_LAYOUT_TYPE = "auto";

  public static final Set<String> SUPPORTED_LAYOUT_TYPES =
      Collections.unmodifiableSet(
          new LinkedHashSet<>(
              List.of(
                  "auto",
                  "hierarchical",
                  "orthogonal",
                  "organic",
                  "circular",
                  "tree",
                  "compact",
                  "balloon_tree",
                  "compact_tree",
                  "directed_tree",
                  "hv_tree",
                  "smart_organic")));

  public static final Set<String> SUPPORTED_ORIENTATIONS =
      Collections.unmodifiableSet(
          new LinkedHashSet<>(
              List.of("top_to_bottom", "left_to_right", "bottom_to_top", "right_to_left")));

  private final String layoutType;
  private final String orientation;

  public LayoutDiagramRequest(String layoutType, String orientation) {
    this.layoutType = normalizeLayoutType(layoutType);
    this.orientation = normalizeOrientation(orientation);
  }

  public static String normalizeLayoutType(String layoutType) {
    if (layoutType == null || layoutType.isBlank()) {
      return DEFAULT_LAYOUT_TYPE;
    }
    return layoutType.trim().toLowerCase(Locale.ROOT);
  }

  public static boolean isSupportedLayoutType(String layoutType) {
    return SUPPORTED_LAYOUT_TYPES.contains(normalizeLayoutType(layoutType));
  }

  public static String normalizeOrientation(String orientation) {
    if (orientation == null || orientation.isBlank()) {
      return null;
    }
    return orientation.trim().toLowerCase(Locale.ROOT);
  }

  public static boolean isSupportedOrientation(String orientation) {
    String normalized = normalizeOrientation(orientation);
    return normalized != null && SUPPORTED_ORIENTATIONS.contains(normalized);
  }

  public String getLayoutType() {
    return layoutType;
  }

  public String getOrientation() {
    return orientation;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof LayoutDiagramRequest)) {
      return false;
    }
    LayoutDiagramRequest that = (LayoutDiagramRequest) o;
    return Objects.equals(layoutType, that.layoutType)
        && Objects.equals(orientation, that.orientation);
  }

  @Override
  public int hashCode() {
    return Objects.hash(layoutType, orientation);
  }

  @Override
  public String toString() {
    return "LayoutDiagramRequest{layoutType='"
        + layoutType
        + "', orientation='"
        + orientation
        + "'}";
  }
}
