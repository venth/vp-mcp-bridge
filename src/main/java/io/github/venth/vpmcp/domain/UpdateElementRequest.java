package io.github.venth.vpmcp.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class UpdateElementRequest {

  private final String name;
  private final String documentation;
  private final List<String> addStereotypes;
  private final List<String> removeStereotypes;
  private final Map<String, String> setTaggedValues;
  private final List<String> removeTaggedValues;

  public UpdateElementRequest(
      String name,
      String documentation,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues) {
    this.name = name;
    this.documentation = documentation;
    this.addStereotypes = addStereotypes != null ? List.copyOf(addStereotypes) : List.of();
    this.removeStereotypes = removeStereotypes != null ? List.copyOf(removeStereotypes) : List.of();
    this.setTaggedValues =
        setTaggedValues != null
            ? Collections.unmodifiableMap(new LinkedHashMap<>(setTaggedValues))
            : Map.of();
    this.removeTaggedValues =
        removeTaggedValues != null ? List.copyOf(removeTaggedValues) : List.of();
  }

  public String getName() {
    return name;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<String> getAddStereotypes() {
    return addStereotypes;
  }

  public List<String> getRemoveStereotypes() {
    return removeStereotypes;
  }

  public Map<String, String> getSetTaggedValues() {
    return setTaggedValues;
  }

  public List<String> getRemoveTaggedValues() {
    return removeTaggedValues;
  }

  public boolean hasAnyMutation() {
    return name != null
        || documentation != null
        || !addStereotypes.isEmpty()
        || !removeStereotypes.isEmpty()
        || !setTaggedValues.isEmpty()
        || !removeTaggedValues.isEmpty();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UpdateElementRequest)) {
      return false;
    }
    UpdateElementRequest that = (UpdateElementRequest) o;
    return Objects.equals(name, that.name)
        && Objects.equals(documentation, that.documentation)
        && addStereotypes.equals(that.addStereotypes)
        && removeStereotypes.equals(that.removeStereotypes)
        && setTaggedValues.equals(that.setTaggedValues)
        && removeTaggedValues.equals(that.removeTaggedValues);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        name,
        documentation,
        addStereotypes,
        removeStereotypes,
        setTaggedValues,
        removeTaggedValues);
  }

  @Override
  public String toString() {
    return "UpdateElementRequest{name='"
        + name
        + "', documentation='"
        + documentation
        + "', addStereotypes="
        + addStereotypes
        + ", removeStereotypes="
        + removeStereotypes
        + ", setTaggedValues="
        + setTaggedValues
        + ", removeTaggedValues="
        + removeTaggedValues
        + "}";
  }
}
