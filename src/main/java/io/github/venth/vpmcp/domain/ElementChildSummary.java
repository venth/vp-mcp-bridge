package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ElementChildSummary {

  private final String id;
  private final String name;
  private final String modelType;
  private final List<String> stereotypes;
  private final String classifierId;

  public ElementChildSummary(String id, String name, String modelType, List<String> stereotypes) {
    this(id, name, modelType, stereotypes, Optional.empty());
  }

  public ElementChildSummary(
      String id,
      String name,
      String modelType,
      List<String> stereotypes,
      Optional<String> classifierId) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.stereotypes =
        List.copyOf(Objects.requireNonNull(stereotypes, "stereotypes must not be null"));
    String rawClassifierId =
        Objects.requireNonNull(classifierId, "classifierId must not be null").orElse(null);
    this.classifierId =
        (rawClassifierId == null || rawClassifierId.isEmpty()) ? null : rawClassifierId;
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getModelType() {
    return modelType;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public Optional<String> getClassifierId() {
    return Optional.ofNullable(classifierId);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ElementChildSummary)) {
      return false;
    }
    ElementChildSummary that = (ElementChildSummary) o;
    return id.equals(that.id)
        && name.equals(that.name)
        && modelType.equals(that.modelType)
        && stereotypes.equals(that.stereotypes)
        && Objects.equals(classifierId, that.classifierId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, modelType, stereotypes, classifierId);
  }

  @Override
  public String toString() {
    return "ElementChildSummary{id='"
        + id
        + "', name='"
        + name
        + "', modelType='"
        + modelType
        + "', stereotypes="
        + stereotypes
        + ", classifierId="
        + Optional.ofNullable(classifierId)
        + "}";
  }
}
