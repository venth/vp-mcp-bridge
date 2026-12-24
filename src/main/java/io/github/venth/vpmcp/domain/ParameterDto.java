package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class ParameterDto {

  private final String name;
  private final String type;
  private final String typeElementId;
  private final String direction;
  private final String multiplicity;
  private final String defaultValue;

  public ParameterDto(String name, String type) {
    this(name, type, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
  }

  public ParameterDto(
      String name,
      String type,
      Optional<String> typeElementId,
      Optional<String> direction,
      Optional<String> multiplicity,
      Optional<String> defaultValue) {
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.type = Objects.requireNonNull(type, "type must not be null");
    this.typeElementId = normalizeOptional(typeElementId, "typeElementId");
    this.direction = normalizeOptional(direction, "direction");
    this.multiplicity = normalizeOptional(multiplicity, "multiplicity");
    this.defaultValue = normalizeOptional(defaultValue, "defaultValue");
  }

  public String getName() {
    return name;
  }

  public String getType() {
    return type;
  }

  public Optional<String> getTypeElementId() {
    return Optional.ofNullable(typeElementId);
  }

  public Optional<String> getDirection() {
    return Optional.ofNullable(direction);
  }

  public Optional<String> getMultiplicity() {
    return Optional.ofNullable(multiplicity);
  }

  public Optional<String> getDefaultValue() {
    return Optional.ofNullable(defaultValue);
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
    if (!(o instanceof ParameterDto)) {
      return false;
    }
    ParameterDto that = (ParameterDto) o;
    return name.equals(that.name)
        && type.equals(that.type)
        && Objects.equals(typeElementId, that.typeElementId)
        && Objects.equals(direction, that.direction)
        && Objects.equals(multiplicity, that.multiplicity)
        && Objects.equals(defaultValue, that.defaultValue);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, type, typeElementId, direction, multiplicity, defaultValue);
  }

  @Override
  public String toString() {
    return "ParameterDto{name='"
        + name
        + "', type='"
        + type
        + "', typeElementId="
        + Optional.ofNullable(typeElementId)
        + ", direction="
        + Optional.ofNullable(direction)
        + ", multiplicity="
        + Optional.ofNullable(multiplicity)
        + ", defaultValue="
        + Optional.ofNullable(defaultValue)
        + "}";
  }
}
