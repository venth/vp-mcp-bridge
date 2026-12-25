package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class ComponentDetailsDto {

  private final Boolean isService;
  private final Boolean isBehavior;
  private final Boolean isConjugated;
  private final String typeId;
  private final String typeName;
  private final String ownerId;
  private final String multiplicity;
  private final String visibility;
  private final Boolean indirectlyInstantiated;

  public ComponentDetailsDto(
      Boolean isService,
      Boolean isBehavior,
      Boolean isConjugated,
      String typeId,
      String typeName,
      String ownerId,
      String multiplicity,
      String visibility,
      Boolean indirectlyInstantiated) {
    this.isService = isService;
    this.isBehavior = isBehavior;
    this.isConjugated = isConjugated;
    this.typeId = normalizeNonEmpty(typeId);
    this.typeName = normalizeNonEmpty(typeName);
    this.ownerId = normalizeNonEmpty(ownerId);
    this.multiplicity = normalizeNonEmpty(multiplicity);
    this.visibility = normalizeNonEmpty(visibility);
    this.indirectlyInstantiated = indirectlyInstantiated;
  }

  public static ComponentDetailsDto port(
      boolean isService,
      boolean isBehavior,
      boolean isConjugated,
      String typeId,
      String typeName,
      String ownerId,
      String multiplicity,
      String visibility) {
    return new ComponentDetailsDto(
        isService,
        isBehavior,
        isConjugated,
        typeId,
        typeName,
        ownerId,
        multiplicity,
        visibility,
        null);
  }

  public static ComponentDetailsDto component(boolean indirectlyInstantiated) {
    return new ComponentDetailsDto(
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        indirectlyInstantiated ? Boolean.TRUE : null);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<Boolean> getIsService() {
    return Optional.ofNullable(isService);
  }

  public Optional<Boolean> getIsBehavior() {
    return Optional.ofNullable(isBehavior);
  }

  public Optional<Boolean> getIsConjugated() {
    return Optional.ofNullable(isConjugated);
  }

  public Optional<String> getTypeId() {
    return Optional.ofNullable(typeId);
  }

  public Optional<String> getTypeName() {
    return Optional.ofNullable(typeName);
  }

  public Optional<String> getOwnerId() {
    return Optional.ofNullable(ownerId);
  }

  public Optional<String> getMultiplicity() {
    return Optional.ofNullable(multiplicity);
  }

  public Optional<String> getVisibility() {
    return Optional.ofNullable(visibility);
  }

  public Optional<Boolean> getIndirectlyInstantiated() {
    return Optional.ofNullable(indirectlyInstantiated);
  }

  public boolean isEmpty() {
    return isService == null
        && isBehavior == null
        && isConjugated == null
        && typeId == null
        && typeName == null
        && ownerId == null
        && multiplicity == null
        && visibility == null
        && indirectlyInstantiated == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ComponentDetailsDto)) {
      return false;
    }
    ComponentDetailsDto that = (ComponentDetailsDto) o;
    return Objects.equals(isService, that.isService)
        && Objects.equals(isBehavior, that.isBehavior)
        && Objects.equals(isConjugated, that.isConjugated)
        && Objects.equals(typeId, that.typeId)
        && Objects.equals(typeName, that.typeName)
        && Objects.equals(ownerId, that.ownerId)
        && Objects.equals(multiplicity, that.multiplicity)
        && Objects.equals(visibility, that.visibility)
        && Objects.equals(indirectlyInstantiated, that.indirectlyInstantiated);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        isService,
        isBehavior,
        isConjugated,
        typeId,
        typeName,
        ownerId,
        multiplicity,
        visibility,
        indirectlyInstantiated);
  }

  @Override
  public String toString() {
    return "ComponentDetailsDto{isService="
        + isService
        + ", isBehavior="
        + isBehavior
        + ", isConjugated="
        + isConjugated
        + ", typeId='"
        + typeId
        + "', typeName='"
        + typeName
        + "', ownerId='"
        + ownerId
        + "', multiplicity='"
        + multiplicity
        + "', visibility='"
        + visibility
        + "', indirectlyInstantiated="
        + indirectlyInstantiated
        + "}";
  }
}
