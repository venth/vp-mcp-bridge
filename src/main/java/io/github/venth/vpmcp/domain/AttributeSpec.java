package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Set;

public final class AttributeSpec {

  public static final Set<String> SUPPORTED_VISIBILITIES =
      Set.of("public", "private", "protected", "package");

  private final String visibility;
  private final String type;
  private final String typeId;
  private final String multiplicity;
  private final String initialValue;
  private final Boolean isStatic;

  public AttributeSpec(
      String visibility,
      String type,
      String typeId,
      String multiplicity,
      String initialValue,
      Boolean isStatic) {
    this.visibility = visibility;
    this.type = type;
    this.typeId = typeId;
    this.multiplicity = multiplicity;
    this.initialValue = initialValue;
    this.isStatic = isStatic;
  }

  public static boolean isSupportedVisibility(String visibility) {
    return visibility != null && SUPPORTED_VISIBILITIES.contains(visibility);
  }

  public String getVisibility() {
    return visibility;
  }

  public String getType() {
    return type;
  }

  public String getTypeId() {
    return typeId;
  }

  public String getMultiplicity() {
    return multiplicity;
  }

  public String getInitialValue() {
    return initialValue;
  }

  public Boolean getIsStatic() {
    return isStatic;
  }

  public boolean hasAnyField() {
    return visibility != null
        || type != null
        || typeId != null
        || multiplicity != null
        || initialValue != null
        || isStatic != null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof AttributeSpec)) {
      return false;
    }
    AttributeSpec that = (AttributeSpec) o;
    return Objects.equals(visibility, that.visibility)
        && Objects.equals(type, that.type)
        && Objects.equals(typeId, that.typeId)
        && Objects.equals(multiplicity, that.multiplicity)
        && Objects.equals(initialValue, that.initialValue)
        && Objects.equals(isStatic, that.isStatic);
  }

  @Override
  public int hashCode() {
    return Objects.hash(visibility, type, typeId, multiplicity, initialValue, isStatic);
  }

  @Override
  public String toString() {
    return "AttributeSpec{visibility='"
        + visibility
        + "', type='"
        + type
        + "', typeId='"
        + typeId
        + "', multiplicity='"
        + multiplicity
        + "', initialValue='"
        + initialValue
        + "', isStatic="
        + isStatic
        + "}";
  }
}
