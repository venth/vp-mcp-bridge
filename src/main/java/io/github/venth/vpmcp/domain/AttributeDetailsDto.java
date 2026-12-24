package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class AttributeDetailsDto {

  private final String visibility;
  private final String type;
  private final String typeElementId;
  private final String multiplicity;
  private final String initialValue;
  private final String scope;
  private final Boolean isStatic;
  private final Boolean isReadOnly;
  private final Boolean isDerived;

  public AttributeDetailsDto(
      Optional<String> visibility,
      Optional<String> type,
      Optional<String> typeElementId,
      Optional<String> multiplicity,
      Optional<String> initialValue,
      Optional<String> scope,
      boolean isStatic,
      boolean isReadOnly,
      boolean isDerived) {
    this.visibility = normalizeOptional(visibility, "visibility");
    this.type = normalizeOptional(type, "type");
    this.typeElementId = normalizeOptional(typeElementId, "typeElementId");
    this.multiplicity = normalizeOptional(multiplicity, "multiplicity");
    this.initialValue = normalizeOptional(initialValue, "initialValue");
    this.scope = normalizeOptional(scope, "scope");
    this.isStatic = isStatic ? Boolean.TRUE : null;
    this.isReadOnly = isReadOnly ? Boolean.TRUE : null;
    this.isDerived = isDerived ? Boolean.TRUE : null;
  }

  public Optional<String> getVisibility() {
    return Optional.ofNullable(visibility);
  }

  public Optional<String> getType() {
    return Optional.ofNullable(type);
  }

  public Optional<String> getTypeElementId() {
    return Optional.ofNullable(typeElementId);
  }

  public Optional<String> getMultiplicity() {
    return Optional.ofNullable(multiplicity);
  }

  public Optional<String> getInitialValue() {
    return Optional.ofNullable(initialValue);
  }

  public Optional<String> getScope() {
    return Optional.ofNullable(scope);
  }

  public boolean isStatic() {
    return Boolean.TRUE.equals(isStatic);
  }

  public boolean isReadOnly() {
    return Boolean.TRUE.equals(isReadOnly);
  }

  public boolean isDerived() {
    return Boolean.TRUE.equals(isDerived);
  }

  private static String normalizeOptional(Optional<String> optional, String fieldName) {
    String raw = Objects.requireNonNull(optional, fieldName + " must not be null").orElse(null);
    return (raw == null || raw.isEmpty()) ? null : raw;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof AttributeDetailsDto)) {
      return false;
    }
    AttributeDetailsDto that = (AttributeDetailsDto) o;
    return Objects.equals(visibility, that.visibility)
        && Objects.equals(type, that.type)
        && Objects.equals(typeElementId, that.typeElementId)
        && Objects.equals(multiplicity, that.multiplicity)
        && Objects.equals(initialValue, that.initialValue)
        && Objects.equals(scope, that.scope)
        && Objects.equals(isStatic, that.isStatic)
        && Objects.equals(isReadOnly, that.isReadOnly)
        && Objects.equals(isDerived, that.isDerived);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        visibility,
        type,
        typeElementId,
        multiplicity,
        initialValue,
        scope,
        isStatic,
        isReadOnly,
        isDerived);
  }

  @Override
  public String toString() {
    return "AttributeDetailsDto{visibility="
        + Optional.ofNullable(visibility)
        + ", type="
        + Optional.ofNullable(type)
        + ", typeElementId="
        + Optional.ofNullable(typeElementId)
        + ", multiplicity="
        + Optional.ofNullable(multiplicity)
        + ", initialValue="
        + Optional.ofNullable(initialValue)
        + ", scope="
        + Optional.ofNullable(scope)
        + ", isStatic="
        + isStatic()
        + ", isReadOnly="
        + isReadOnly()
        + ", isDerived="
        + isDerived()
        + "}";
  }
}
