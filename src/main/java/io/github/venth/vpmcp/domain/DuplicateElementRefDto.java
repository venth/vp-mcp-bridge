package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class DuplicateElementRefDto {

  @SerializedName("id")
  private final String id;

  @SerializedName("name")
  private final String name;

  @SerializedName("model_type")
  private final String modelType;

  @SerializedName("parent_id")
  private final String parentId;

  @SerializedName("package_path")
  private final String packagePath;

  @SerializedName("diagram_view_count")
  private final int diagramViewCount;

  public DuplicateElementRefDto(
      String id,
      String name,
      String modelType,
      String parentId,
      String packagePath,
      int diagramViewCount) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.parentId = parentId != null && !parentId.isBlank() ? parentId : null;
    this.packagePath = packagePath != null ? packagePath : "";
    this.diagramViewCount = Math.max(0, diagramViewCount);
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

  public String getPackagePath() {
    return packagePath;
  }

  public int getDiagramViewCount() {
    return diagramViewCount;
  }
}
