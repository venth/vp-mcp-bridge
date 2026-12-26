package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class HealthStatus {

  private final String status;
  private final boolean projectLoaded;
  private final String projectName;
  private final String pluginVersion;
  private final String vpVersion;

  public HealthStatus(String status, boolean projectLoaded, String projectName) {
    this(status, projectLoaded, projectName, PluginMetadata.getPluginVersion(), null);
  }

  public HealthStatus(
      String status,
      boolean projectLoaded,
      String projectName,
      String pluginVersion,
      String vpVersion) {
    Objects.requireNonNull(status, "status must not be null");
    if (status.isBlank()) {
      throw new IllegalArgumentException("status must not be blank");
    }
    this.status = status;
    this.projectLoaded = projectLoaded;
    this.projectName = Objects.requireNonNull(projectName, "projectName must not be null");
    this.pluginVersion = normalizeOptional(pluginVersion);
    this.vpVersion = normalizeOptional(vpVersion);
  }

  private static String normalizeOptional(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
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

  public String getPluginVersion() {
    return pluginVersion;
  }

  public String getVpVersion() {
    return vpVersion;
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
        && projectName.equals(that.projectName)
        && Objects.equals(pluginVersion, that.pluginVersion)
        && Objects.equals(vpVersion, that.vpVersion);
  }

  @Override
  public int hashCode() {
    return Objects.hash(status, projectLoaded, projectName, pluginVersion, vpVersion);
  }

  @Override
  public String toString() {
    return "HealthStatus{status='"
        + status
        + "', projectLoaded="
        + projectLoaded
        + ", projectName='"
        + projectName
        + "', pluginVersion='"
        + pluginVersion
        + "', vpVersion='"
        + vpVersion
        + "'}";
  }
}
