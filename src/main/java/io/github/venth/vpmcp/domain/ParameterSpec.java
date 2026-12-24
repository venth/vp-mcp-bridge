package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Set;

public final class ParameterSpec {

  public static final Set<String> SUPPORTED_DIRECTIONS = Set.of("in", "out", "inout", "return");

  private final String name;
  private final String type;
  private final String typeId;
  private final String direction;
  private final String multiplicity;
  private final String defaultValue;

  public ParameterSpec(
      String name,
      String type,
      String typeId,
      String direction,
      String multiplicity,
      String defaultValue) {
    this.name = name;
    this.type = type;
    this.typeId = typeId;
    this.direction = direction;
    this.multiplicity = multiplicity;
    this.defaultValue = defaultValue;
  }

  public static boolean isSupportedDirection(String direction) {
    return direction != null && SUPPORTED_DIRECTIONS.contains(direction);
  }

  public String getName() {
    return name;
  }

  public String getType() {
    return type;
  }

  public String getTypeId() {
    return typeId;
  }

  public String getDirection() {
    return direction;
  }

  public String getMultiplicity() {
    return multiplicity;
  }

  public String getDefaultValue() {
    return defaultValue;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ParameterSpec)) {
      return false;
    }
    ParameterSpec that = (ParameterSpec) o;
    return Objects.equals(name, that.name)
        && Objects.equals(type, that.type)
        && Objects.equals(typeId, that.typeId)
        && Objects.equals(direction, that.direction)
        && Objects.equals(multiplicity, that.multiplicity)
        && Objects.equals(defaultValue, that.defaultValue);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, type, typeId, direction, multiplicity, defaultValue);
  }

  @Override
  public String toString() {
    return "ParameterSpec{name='"
        + name
        + "', type='"
        + type
        + "', typeId='"
        + typeId
        + "', direction='"
        + direction
        + "', multiplicity='"
        + multiplicity
        + "', defaultValue='"
        + defaultValue
        + "'}";
  }
}
