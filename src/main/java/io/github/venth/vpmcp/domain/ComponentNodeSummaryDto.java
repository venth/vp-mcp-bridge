package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class ComponentNodeSummaryDto {

  private final String parentId;
  private final Boolean isService;
  private final Boolean isBehavior;
  private final Boolean isConjugated;
  private final String typeName;
  private final String multiplicity;
  private final Boolean indirectlyInstantiated;

  public ComponentNodeSummaryDto(
      String parentId,
      Boolean isService,
      Boolean isBehavior,
      Boolean isConjugated,
      String typeName,
      String multiplicity,
      Boolean indirectlyInstantiated) {
    this.parentId = normalizeNonEmpty(parentId);
    this.isService = isService;
    this.isBehavior = isBehavior;
    this.isConjugated = isConjugated;
    this.typeName = normalizeNonEmpty(typeName);
    this.multiplicity = normalizeNonEmpty(multiplicity);
    this.indirectlyInstantiated = indirectlyInstantiated;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getParentId() {
    return Optional.ofNullable(parentId);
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

  public Optional<String> getTypeName() {
    return Optional.ofNullable(typeName);
  }

  public Optional<String> getMultiplicity() {
    return Optional.ofNullable(multiplicity);
  }

  public Optional<Boolean> getIndirectlyInstantiated() {
    return Optional.ofNullable(indirectlyInstantiated);
  }

  public boolean isEmpty() {
    return parentId == null
        && isService == null
        && isBehavior == null
        && isConjugated == null
        && typeName == null
        && multiplicity == null
        && indirectlyInstantiated == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ComponentNodeSummaryDto)) {
      return false;
    }
    ComponentNodeSummaryDto that = (ComponentNodeSummaryDto) o;
    return Objects.equals(parentId, that.parentId)
        && Objects.equals(isService, that.isService)
        && Objects.equals(isBehavior, that.isBehavior)
        && Objects.equals(isConjugated, that.isConjugated)
        && Objects.equals(typeName, that.typeName)
        && Objects.equals(multiplicity, that.multiplicity)
        && Objects.equals(indirectlyInstantiated, that.indirectlyInstantiated);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        parentId,
        isService,
        isBehavior,
        isConjugated,
        typeName,
        multiplicity,
        indirectlyInstantiated);
  }

  @Override
  public String toString() {
    return "ComponentNodeSummaryDto{parentId='"
        + parentId
        + "', isService="
        + isService
        + ", isBehavior="
        + isBehavior
        + ", isConjugated="
        + isConjugated
        + ", typeName='"
        + typeName
        + "', multiplicity='"
        + multiplicity
        + "', indirectlyInstantiated="
        + indirectlyInstantiated
        + "}";
  }
}
