package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Objects;

public final class ModelTreeNodeDto {

  @SerializedName("id")
  private final String id;

  @SerializedName("name")
  private final String name;

  @SerializedName("model_type")
  private final String modelType;

  @SerializedName("parent_id")
  private final String parentId;

  @SerializedName("diagram_view_count")
  private final int diagramViewCount;

  @SerializedName("child_count")
  private final int childCount;

  @SerializedName("truncated_children")
  private final boolean truncatedChildren;

  @SerializedName("matches_filter")
  private final Boolean matchesFilter;

  @SerializedName("children")
  private final List<ModelTreeNodeDto> children;

  public ModelTreeNodeDto(
      String id,
      String name,
      String modelType,
      String parentId,
      int diagramViewCount,
      int childCount,
      boolean truncatedChildren,
      Boolean matchesFilter,
      List<ModelTreeNodeDto> children) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.parentId = parentId != null && !parentId.isBlank() ? parentId : null;
    this.diagramViewCount = Math.max(0, diagramViewCount);
    this.childCount = Math.max(0, childCount);
    this.truncatedChildren = truncatedChildren;
    this.matchesFilter = matchesFilter;
    this.children = children == null ? List.of() : List.copyOf(children);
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

  public String getParentId() {
    return parentId;
  }

  public int getDiagramViewCount() {
    return diagramViewCount;
  }

  public int getChildCount() {
    return childCount;
  }

  public boolean isTruncatedChildren() {
    return truncatedChildren;
  }

  public Boolean getMatchesFilter() {
    return matchesFilter;
  }

  public List<ModelTreeNodeDto> getChildren() {
    return children;
  }
}
