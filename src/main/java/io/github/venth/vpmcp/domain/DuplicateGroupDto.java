package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Objects;

public final class DuplicateGroupDto {

  @SerializedName("name")
  private final String name;

  @SerializedName("model_type")
  private final String modelType;

  @SerializedName("scope_key")
  private final String scopeKey;

  @SerializedName("elements")
  private final List<DuplicateElementRefDto> elements;

  public DuplicateGroupDto(
      String name, String modelType, String scopeKey, List<DuplicateElementRefDto> elements) {
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.scopeKey = Objects.requireNonNull(scopeKey, "scopeKey must not be null");
    this.elements = elements == null ? List.of() : List.copyOf(elements);
  }

  public String getName() {
    return name;
  }

  public String getModelType() {
    return modelType;
  }

  public String getScopeKey() {
    return scopeKey;
  }

  public List<DuplicateElementRefDto> getElements() {
    return elements;
  }
}
