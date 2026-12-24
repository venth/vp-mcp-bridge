package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class HealthStatus {

  private final String status;
  private final boolean projectLoaded;
  private final String projectName;

  public HealthStatus(String status, boolean projectLoaded, String projectName) {
    Objects.requireNonNull(status, "status must not be null");
    if (status.isBlank()) {
      throw new IllegalArgumentException("status must not be blank");
    }
    this.status = status;
    this.projectLoaded = projectLoaded;
    this.projectName = Objects.requireNonNull(projectName, "projectName must not be null");
  }

  public String getStatus() {
    return status;
  }

  public boolean isProjectLoaded() {
    return projectLoaded;
  }

  public String getProjectName() {
    return projectName;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof HealthStatus)) {
      return false;
    }
    HealthStatus that = (HealthStatus) o;
    return projectLoaded == that.projectLoaded
        && status.equals(that.status)
        && projectName.equals(that.projectName);
  }

  @Override
  public int hashCode() {
    return Objects.hash(status, projectLoaded, projectName);
  }

  @Override
  public String toString() {
    return "HealthStatus{status='"
        + status
        + "', projectLoaded="
        + projectLoaded
        + ", projectName='"
        + projectName
        + "'}";
  }
}
