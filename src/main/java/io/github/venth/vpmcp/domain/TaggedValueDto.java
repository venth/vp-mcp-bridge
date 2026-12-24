package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class TaggedValueDto {

  private final String name;
  private final String value;
  private final String type;
  private final String valueElementId;
  private final String stereotype;

  public TaggedValueDto(String name, String value, String type) {
    this(name, value, type, Optional.empty(), Optional.empty());
  }

  public TaggedValueDto(
      String name,
      String value,
      String type,
      Optional<String> valueElementId,
      Optional<String> stereotype) {
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.value = Objects.requireNonNull(value, "value must not be null");
    this.type = Objects.requireNonNull(type, "type must not be null");
    this.valueElementId = normalizeOptional(valueElementId, "valueElementId");
    this.stereotype = normalizeOptional(stereotype, "stereotype");
  }

  public String getName() {
    return name;
  }

  public String getValue() {
    return value;
  }

  public String getType() {
    return type;
  }

  public Optional<String> getValueElementId() {
    return Optional.ofNullable(valueElementId);
  }

  public Optional<String> getStereotype() {
    return Optional.ofNullable(stereotype);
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
    if (!(o instanceof TaggedValueDto)) {
      return false;
    }
    TaggedValueDto that = (TaggedValueDto) o;
    return name.equals(that.name)
        && value.equals(that.value)
        && type.equals(that.type)
        && Objects.equals(valueElementId, that.valueElementId)
        && Objects.equals(stereotype, that.stereotype);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, value, type, valueElementId, stereotype);
  }

  @Override
  public String toString() {
    return "TaggedValueDto{name='"
        + name
        + "', value='"
        + value
        + "', type='"
        + type
        + "', valueElementId="
        + Optional.ofNullable(valueElementId)
        + ", stereotype="
        + Optional.ofNullable(stereotype)
        + "}";
  }
}
