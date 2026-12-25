package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class ComponentElementSpec {

  private final String typeId;
  private final String type;
  private final Boolean isService;
  private final Boolean isBehavior;
  private final Boolean isConjugated;
  private final String multiplicity;
  private final String visibility;
  private final Boolean indirectlyInstantiated;

  public ComponentElementSpec(
      String typeId,
      String type,
      Boolean isService,
      Boolean isBehavior,
      Boolean isConjugated,
      String multiplicity,
      String visibility,
      Boolean indirectlyInstantiated) {
    this.typeId = typeId;
    this.type = type;
    this.isService = isService;
    this.isBehavior = isBehavior;
    this.isConjugated = isConjugated;
    this.multiplicity = multiplicity;
    this.visibility = visibility;
    this.indirectlyInstantiated = indirectlyInstantiated;
  }

  public static ComponentElementSpec port(
      String typeId,
      String type,
      Boolean isService,
      Boolean isBehavior,
      Boolean isConjugated,
      String multiplicity,
      String visibility) {
    return new ComponentElementSpec(
        typeId, type, isService, isBehavior, isConjugated, multiplicity, visibility, null);
  }

  public static ComponentElementSpec component(Boolean indirectlyInstantiated) {
    return new ComponentElementSpec(
        null, null, null, null, null, null, null, indirectlyInstantiated);
  }

  public String getTypeId() {
    return typeId;
  }

  public String getType() {
    return type;
  }

  public Boolean getIsService() {
    return isService;
  }

  public Boolean getIsBehavior() {
    return isBehavior;
  }

  public Boolean getIsConjugated() {
    return isConjugated;
  }

  public String getMultiplicity() {
    return multiplicity;
  }

  public String getVisibility() {
    return visibility;
  }

  public Boolean getIndirectlyInstantiated() {
    return indirectlyInstantiated;
  }

  public boolean hasPortFields() {
    return typeId != null
        || type != null
        || isService != null
        || isBehavior != null
        || isConjugated != null
        || multiplicity != null
        || visibility != null;
  }

  public boolean hasComponentFields() {
    return indirectlyInstantiated != null;
  }

  public boolean hasAnyField() {
    return hasPortFields() || hasComponentFields();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ComponentElementSpec)) {
      return false;
    }
    ComponentElementSpec that = (ComponentElementSpec) o;
    return Objects.equals(typeId, that.typeId)
        && Objects.equals(type, that.type)
        && Objects.equals(isService, that.isService)
        && Objects.equals(isBehavior, that.isBehavior)
        && Objects.equals(isConjugated, that.isConjugated)
        && Objects.equals(multiplicity, that.multiplicity)
        && Objects.equals(visibility, that.visibility)
        && Objects.equals(indirectlyInstantiated, that.indirectlyInstantiated);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        typeId,
        type,
        isService,
        isBehavior,
        isConjugated,
        multiplicity,
        visibility,
        indirectlyInstantiated);
  }

  @Override
  public String toString() {
    return "ComponentElementSpec{typeId='"
        + typeId
        + "', type='"
        + type
        + "', isService="
        + isService
        + ", isBehavior="
        + isBehavior
        + ", isConjugated="
        + isConjugated
        + ", multiplicity='"
        + multiplicity
        + "', visibility='"
        + visibility
        + "', indirectlyInstantiated="
        + indirectlyInstantiated
        + "}";
  }
}
