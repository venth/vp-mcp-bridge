package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Objects;

public final class PackageNodeDto {

  @SerializedName("id")
  private final String id;

  @SerializedName("name")
  private final String name;

  @SerializedName("model_type")
  private final String modelType;

  @SerializedName("parent_id")
  private final String parentId;

  @SerializedName("child_element_count")
  private final int childElementCount;

  @SerializedName("diagram_view_count")
  private final int diagramViewCount;

  @SerializedName("truncated_children")
  private final boolean truncatedChildren;

  @SerializedName("children")
  private final List<PackageNodeDto> children;

  public PackageNodeDto(
      String id,
      String name,
      String modelType,
      String parentId,
      int childElementCount,
      int diagramViewCount,
      boolean truncatedChildren,
      List<PackageNodeDto> children) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.parentId = parentId != null && !parentId.isBlank() ? parentId : null;
    this.childElementCount = Math.max(0, childElementCount);
    this.diagramViewCount = Math.max(0, diagramViewCount);
    this.truncatedChildren = truncatedChildren;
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

  public int getChildElementCount() {
    return childElementCount;
  }

  public int getDiagramViewCount() {
    return diagramViewCount;
  }

  public boolean isTruncatedChildren() {
    return truncatedChildren;
  }

  public List<PackageNodeDto> getChildren() {
    return children;
  }
}
