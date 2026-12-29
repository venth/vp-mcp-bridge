package io.github.venth.vpmcp.domain.snapshot;

public final class SnapshotAssociationEndDto {

  private final String name;
  private final String multiplicity;
  private final String aggregationKind;
  private final Boolean navigable;
  private final String visibility;
  private final Boolean isLeaf;

  public SnapshotAssociationEndDto(
      String name,
      String multiplicity,
      String aggregationKind,
      Boolean navigable,
      String visibility,
      Boolean isLeaf) {
    this.name = normalizeNonEmpty(name);
    this.multiplicity = normalizeNonEmpty(multiplicity);
    this.aggregationKind =
        aggregationKind != null && !aggregationKind.isEmpty() ? aggregationKind : "none";
    this.navigable = navigable;
    this.visibility = normalizeNonEmpty(visibility);
    this.isLeaf = Boolean.TRUE.equals(isLeaf) ? Boolean.TRUE : null;
  }

  public String getName() {
    return name;
  }

  public String getMultiplicity() {
    return multiplicity;
  }

  public String getAggregationKind() {
    return aggregationKind;
  }

  public Boolean getNavigable() {
    return navigable;
  }

  public String getVisibility() {
    return visibility;
  }

  public Boolean getIsLeaf() {
    return isLeaf;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
