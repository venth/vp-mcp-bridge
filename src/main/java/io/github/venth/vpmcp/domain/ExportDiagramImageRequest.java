package io.github.venth.vpmcp.domain;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class ExportDiagramImageRequest {

  public static final String FORMAT_PNG = "png";
  public static final String FORMAT_SVG = "svg";
  public static final String DEFAULT_FORMAT = FORMAT_PNG;
  public static final Set<String> SUPPORTED_FORMATS =
      Collections.unmodifiableSet(new LinkedHashSet<>(List.of(FORMAT_PNG, FORMAT_SVG)));

  public static final double DEFAULT_SCALE = 1.0;
  public static final double MIN_SCALE = 0.25;
  public static final double MAX_SCALE = 4.0;

  private final String format;
  private final Double scale;

  public ExportDiagramImageRequest(String format, Double scale) {
    this.format = normalizeFormat(format);
    this.scale = scale;
  }

  public static String normalizeFormat(String format) {
    if (format == null || format.isBlank()) {
      return DEFAULT_FORMAT;
    }
    return format.trim().toLowerCase(Locale.ROOT);
  }

  public static boolean isSupportedFormat(String format) {
    return SUPPORTED_FORMATS.contains(normalizeFormat(format));
  }

  public static boolean isValidScale(double scale) {
    return !Double.isNaN(scale)
        && !Double.isInfinite(scale)
        && scale >= MIN_SCALE
        && scale <= MAX_SCALE;
  }

  public String getFormat() {
    return format;
  }

  public Double getScale() {
    return scale;
  }

  public double getEffectiveScale() {
    return scale != null ? scale : DEFAULT_SCALE;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ExportDiagramImageRequest)) {
      return false;
    }
    ExportDiagramImageRequest that = (ExportDiagramImageRequest) o;
    return Objects.equals(format, that.format) && Objects.equals(scale, that.scale);
  }

  @Override
  public int hashCode() {
    return Objects.hash(format, scale);
  }

  @Override
  public String toString() {
    return "ExportDiagramImageRequest{format='" + format + "', scale=" + scale + "}";
  }
}
