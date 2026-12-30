package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

public final class CapabilitiesDto {

  @SerializedName("edition_tier")
  private final String editionTier;

  @SerializedName("diagram_types")
  private final List<String> diagramTypes;

  @SerializedName("export_formats")
  private final List<String> exportFormats;

  @SerializedName("resolution_source")
  private final String resolutionSource;

  public CapabilitiesDto(
      String editionTier,
      Collection<String> diagramTypes,
      Collection<String> exportFormats,
      String resolutionSource) {
    this.editionTier = requireNonBlank(editionTier, "editionTier");
    this.diagramTypes = normalizeSorted(diagramTypes);
    this.exportFormats = normalizeSorted(exportFormats);
    this.resolutionSource = requireNonBlank(resolutionSource, "resolutionSource");
  }

  private static String requireNonBlank(String value, String fieldName) {
    Objects.requireNonNull(value, fieldName + " must not be null");
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(fieldName + " must not be blank");
    }
    return trimmed;
  }

  private static List<String> normalizeSorted(Collection<String> values) {
    if (values == null || values.isEmpty()) {
      return List.of();
    }
    Set<String> sorted = new TreeSet<>();
    for (String value : values) {
      if (value != null && !value.isBlank()) {
        sorted.add(value.trim());
      }
    }
    return List.copyOf(new ArrayList<>(sorted));
  }

  public String getEditionTier() {
    return editionTier;
  }

  public List<String> getDiagramTypes() {
    return diagramTypes;
  }

  public List<String> getExportFormats() {
    return exportFormats;
  }

  public String getResolutionSource() {
    return resolutionSource;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CapabilitiesDto)) {
      return false;
    }
    CapabilitiesDto that = (CapabilitiesDto) o;
    return editionTier.equals(that.editionTier)
        && diagramTypes.equals(that.diagramTypes)
        && exportFormats.equals(that.exportFormats)
        && resolutionSource.equals(that.resolutionSource);
  }

  @Override
  public int hashCode() {
    return Objects.hash(editionTier, diagramTypes, exportFormats, resolutionSource);
  }

  @Override
  public String toString() {
    return "CapabilitiesDto{editionTier='"
        + editionTier
        + "', diagramTypes="
        + diagramTypes
        + ", exportFormats="
        + exportFormats
        + ", resolutionSource='"
        + resolutionSource
        + "'}";
  }
}
