package io.github.venth.vpmcp.domain.snapshot;

/**
 * Snapshot metadata strictly free of timestamps, local {@code .vpp} filesystem paths, and dirty
 * flags so repeated exports of an unmodified project are byte-identical.
 */
public final class SnapshotMetadataDto {

  private final String projectName;
  private final String vpVersion;
  private final String pluginVersion;

  public SnapshotMetadataDto(String projectName, String vpVersion, String pluginVersion) {
    this.projectName = projectName != null ? projectName : "";
    this.vpVersion = normalizeNonEmpty(vpVersion);
    this.pluginVersion = normalizeNonEmpty(pluginVersion);
  }

  public String getProjectName() {
    return projectName;
  }

  public String getVpVersion() {
    return vpVersion;
  }

  public String getPluginVersion() {
    return pluginVersion;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
