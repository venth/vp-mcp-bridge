package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class OrphanElementDto {

  @SerializedName("id")
  private final String id;

  @SerializedName("name")
  private final String name;

  @SerializedName("model_type")
  private final String modelType;

  @SerializedName("parent_id")
  private final String parentId;

  @SerializedName("parent_name")
  private final String parentName;

  @SerializedName("package_path")
  private final String packagePath;

  public OrphanElementDto(
      String id,
      String name,
      String modelType,
      String parentId,
      String parentName,
      String packagePath) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.parentId = parentId != null && !parentId.isBlank() ? parentId : null;
    this.parentName = parentName != null && !parentName.isBlank() ? parentName : null;
    this.packagePath = packagePath != null ? packagePath : "";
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

  public String getParentName() {
    return parentName;
  }

  public String getPackagePath() {
    return packagePath;
  }
}
