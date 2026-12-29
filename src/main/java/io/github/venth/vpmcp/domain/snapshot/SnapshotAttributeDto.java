package io.github.venth.vpmcp.domain.snapshot;

import io.github.venth.vpmcp.domain.TaggedValueDto;
import java.util.List;
import java.util.Objects;

public final class SnapshotAttributeDto {

  private final String id;
  private final String name;
  private final String visibility;
  private final String type;
  private final String typeElementId;
  private final String multiplicity;
  private final String initialValue;
  private final String scope;
  private final Boolean isStatic;
  private final Boolean isReadOnly;
  private final Boolean isDerived;
  private final List<String> stereotypes;
  private final String documentation;
  private final List<TaggedValueDto> taggedValues;

  public SnapshotAttributeDto(
      String id,
      String name,
      String visibility,
      String type,
      String typeElementId,
      String multiplicity,
      String initialValue,
      String scope,
      boolean isStatic,
      boolean isReadOnly,
      boolean isDerived,
      List<String> stereotypes,
      String documentation,
      List<TaggedValueDto> taggedValues) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = name != null ? name : "";
    this.visibility = normalizeNonEmpty(visibility);
    this.type = normalizeNonEmpty(type);
    this.typeElementId = normalizeNonEmpty(typeElementId);
    this.multiplicity = normalizeNonEmpty(multiplicity);
    this.initialValue = normalizeNonEmpty(initialValue);
    this.scope = normalizeNonEmpty(scope);
    this.isStatic = isStatic ? Boolean.TRUE : null;
    this.isReadOnly = isReadOnly ? Boolean.TRUE : null;
    this.isDerived = isDerived ? Boolean.TRUE : null;
    this.stereotypes = stereotypes != null ? List.copyOf(stereotypes) : List.of();
    this.documentation = normalizeNonEmpty(documentation);
    this.taggedValues =
        (taggedValues == null || taggedValues.isEmpty()) ? null : List.copyOf(taggedValues);
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getVisibility() {
    return visibility;
  }

  public String getType() {
    return type;
  }

  public String getTypeElementId() {
    return typeElementId;
  }

  public String getMultiplicity() {
    return multiplicity;
  }

  public String getInitialValue() {
    return initialValue;
  }

  public String getScope() {
    return scope;
  }

  public Boolean getIsStatic() {
    return isStatic;
  }

  public Boolean getIsReadOnly() {
    return isReadOnly;
  }

  public Boolean getIsDerived() {
    return isDerived;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<TaggedValueDto> getTaggedValues() {
    return taggedValues != null ? taggedValues : List.of();
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
