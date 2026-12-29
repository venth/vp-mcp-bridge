package io.github.venth.vpmcp.domain.snapshot;

import java.util.List;

public final class SnapshotClassifierDetailsDto {

  private final String visibility;
  private final Boolean isAbstract;
  private final Boolean isLeaf;
  private final Boolean isActive;
  private final List<String> enumerationLiterals;

  public SnapshotClassifierDetailsDto(
      String visibility,
      Boolean isAbstract,
      Boolean isLeaf,
      Boolean isActive,
      List<String> enumerationLiterals) {
    this.visibility = normalizeNonEmpty(visibility);
    this.isAbstract = Boolean.TRUE.equals(isAbstract) ? Boolean.TRUE : null;
    this.isLeaf = Boolean.TRUE.equals(isLeaf) ? Boolean.TRUE : null;
    this.isActive = Boolean.TRUE.equals(isActive) ? Boolean.TRUE : null;
    this.enumerationLiterals =
        (enumerationLiterals == null || enumerationLiterals.isEmpty())
            ? null
            : List.copyOf(enumerationLiterals);
  }

  public String getVisibility() {
    return visibility;
  }

  public Boolean getIsAbstract() {
    return isAbstract;
  }

  public Boolean getIsLeaf() {
    return isLeaf;
  }

  public Boolean getIsActive() {
    return isActive;
  }

  public List<String> getEnumerationLiterals() {
    return enumerationLiterals != null ? enumerationLiterals : List.of();
  }

  public boolean isEmpty() {
    return visibility == null
        && isAbstract == null
        && isLeaf == null
        && isActive == null
        && enumerationLiterals == null;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
