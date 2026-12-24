package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class TraceabilityNodeDto {

  @SerializedName("id")
  private final String id;

  @SerializedName("name")
  private final String name;

  @SerializedName("model_type")
  private final String modelType;

  @SerializedName("package_path")
  private final String packagePath;

  @SerializedName("depth")
  private final int depth;

  public TraceabilityNodeDto(
      String id, String name, String modelType, String packagePath, int depth) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.packagePath = packagePath != null ? packagePath : "";
    this.depth = Math.max(0, depth);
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

  public String getPackagePath() {
    return packagePath;
  }

  public int getDepth() {
    return depth;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TraceabilityNodeDto)) {
      return false;
    }
    TraceabilityNodeDto that = (TraceabilityNodeDto) o;
    return depth == that.depth
        && id.equals(that.id)
        && name.equals(that.name)
        && modelType.equals(that.modelType)
        && packagePath.equals(that.packagePath);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, modelType, packagePath, depth);
  }
}
