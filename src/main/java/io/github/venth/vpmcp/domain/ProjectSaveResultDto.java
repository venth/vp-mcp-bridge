package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class ProjectSaveResultDto {

  @SerializedName("saved")
  private final boolean saved;

  @SerializedName("was_dirty")
  private final boolean wasDirty;

  @SerializedName("dirty")
  private final boolean dirty;

  @SerializedName("project_name")
  private final String projectName;

  public ProjectSaveResultDto(boolean saved, boolean wasDirty, boolean dirty, String projectName) {
    this.saved = saved;
    this.wasDirty = wasDirty;
    this.dirty = dirty;
    this.projectName = Objects.requireNonNull(projectName, "projectName must not be null");
  }

  public boolean isSaved() {
    return saved;
  }

  public boolean isWasDirty() {
    return wasDirty;
  }

  public boolean isDirty() {
    return dirty;
  }

  public String getProjectName() {
    return projectName;
  }
}
