package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class HealthStatus {

  private final String status;
  private final boolean projectLoaded;
  private final String projectName;
  private final String projectFileName;
  private final boolean sandbox;
  private final String pluginVersion;
  private final String vpVersion;
  private final CapabilitiesDto capabilities;

  public HealthStatus(String status, boolean projectLoaded, String projectName) {
    this(
        status,
        projectLoaded,
        projectName,
        null,
        false,
        PluginMetadata.getPluginVersion(),
        null,
        null);
  }

  public HealthStatus(
      String status,
      boolean projectLoaded,
      String projectName,
      String pluginVersion,
      String vpVersion) {
    this(status, projectLoaded, projectName, null, false, pluginVersion, vpVersion, null);
  }

  public HealthStatus(
      String status,
      boolean projectLoaded,
      String projectName,
      String projectFileName,
      String pluginVersion,
      String vpVersion,
      CapabilitiesDto capabilities) {
    this(
        status,
        projectLoaded,
        projectName,
        projectFileName,
        false,
        pluginVersion,
        vpVersion,
        capabilities);
  }

  public HealthStatus(
      String status,
      boolean projectLoaded,
      String projectName,
      String projectFileName,
      boolean sandbox,
      String pluginVersion,
      String vpVersion,
      CapabilitiesDto capabilities) {
    Objects.requireNonNull(status, "status must not be null");
    if (status.isBlank()) {
      throw new IllegalArgumentException("status must not be blank");
    }
    this.status = status;
    this.projectLoaded = projectLoaded;
    this.projectName = Objects.requireNonNull(projectName, "projectName must not be null");
    this.projectFileName = projectLoaded ? sanitizeBasename(projectFileName) : null;
    this.sandbox = projectLoaded && sandbox;
    this.pluginVersion = normalizeOptional(pluginVersion);
    this.vpVersion = normalizeOptional(vpVersion);
    this.capabilities = capabilities;
  }

  private static String normalizeOptional(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private static String sanitizeBasename(String name) {
    String trimmed = normalizeOptional(name);
    if (trimmed == null) {
      return null;
    }
    int lastSlash = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'));
    String base = lastSlash >= 0 ? trimmed.substring(lastSlash + 1).trim() : trimmed;
    return base.isEmpty() ? null : base;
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

  public String getProjectFileName() {
    return projectFileName;
  }

  public boolean isSandbox() {
    return sandbox;
  }

  public String getPluginVersion() {
    return pluginVersion;
  }

  public String getVpVersion() {
    return vpVersion;
  }

  public CapabilitiesDto getCapabilities() {
    return capabilities;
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
        && sandbox == that.sandbox
        && status.equals(that.status)
        && projectName.equals(that.projectName)
        && Objects.equals(projectFileName, that.projectFileName)
        && Objects.equals(pluginVersion, that.pluginVersion)
        && Objects.equals(vpVersion, that.vpVersion)
        && Objects.equals(capabilities, that.capabilities);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        status,
        projectLoaded,
        projectName,
        projectFileName,
        sandbox,
        pluginVersion,
        vpVersion,
        capabilities);
  }

  @Override
  public String toString() {
    return "HealthStatus{status='"
        + status
        + "', projectLoaded="
        + projectLoaded
        + ", projectName='"
        + projectName
        + "', projectFileName='"
        + projectFileName
        + "', sandbox="
        + sandbox
        + ", pluginVersion='"
        + pluginVersion
        + "', vpVersion='"
        + vpVersion
        + "', capabilities="
        + capabilities
        + "}";
  }
}
