package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class ProjectInfoDto {

  @SerializedName("project_name")
  private final String projectName;

  @SerializedName("has_project_file")
  private final boolean hasProjectFile;

  @SerializedName("project_file_name")
  private final String projectFileName;

  @SerializedName("dirty")
  private final boolean dirty;

  @SerializedName("diagram_count")
  private final int diagramCount;

  @SerializedName("diagram_counts_by_type")
  private final Map<String, Integer> diagramCountsByType;

  @SerializedName("model_element_count")
  private final int modelElementCount;

  @SerializedName("vp_edition")
  private final String vpEdition;

  @SerializedName("capabilities")
  private final CapabilitiesDto capabilities;

  public ProjectInfoDto(
      String projectName,
      boolean hasProjectFile,
      String projectFileName,
      boolean dirty,
      int diagramCount,
      Map<String, Integer> diagramCountsByType,
      int modelElementCount,
      String vpEdition) {
    this(
        projectName,
        hasProjectFile,
        projectFileName,
        dirty,
        diagramCount,
        diagramCountsByType,
        modelElementCount,
        vpEdition,
        null);
  }

  public ProjectInfoDto(
      String projectName,
      boolean hasProjectFile,
      String projectFileName,
      boolean dirty,
      int diagramCount,
      Map<String, Integer> diagramCountsByType,
      int modelElementCount,
      String vpEdition,
      CapabilitiesDto capabilities) {
    this.projectName = Objects.requireNonNull(projectName, "projectName must not be null");
    this.hasProjectFile = hasProjectFile;
    this.projectFileName =
        hasProjectFile && projectFileName != null && !projectFileName.isBlank()
            ? sanitizeBasename(projectFileName)
            : null;
    this.dirty = dirty;
    this.diagramCount = Math.max(0, diagramCount);
    this.diagramCountsByType =
        diagramCountsByType == null
            ? Collections.emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<>(diagramCountsByType));
    this.modelElementCount = Math.max(0, modelElementCount);
    this.vpEdition = vpEdition != null && !vpEdition.isBlank() ? vpEdition : null;
    this.capabilities = capabilities;
  }

  public ProjectInfoDto withCapabilities(CapabilitiesDto newCapabilities) {
    return new ProjectInfoDto(
        projectName,
        hasProjectFile,
        projectFileName,
        dirty,
        diagramCount,
        diagramCountsByType,
        modelElementCount,
        vpEdition,
        newCapabilities);
  }

  private static String sanitizeBasename(String name) {
    int lastSlash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
    String base = lastSlash >= 0 ? name.substring(lastSlash + 1) : name;
    return base.isBlank() ? null : base;
  }

  public String getProjectName() {
    return projectName;
  }

  public boolean isHasProjectFile() {
    return hasProjectFile;
  }

  public String getProjectFileName() {
    return projectFileName;
  }

  public boolean isDirty() {
    return dirty;
  }

  public int getDiagramCount() {
    return diagramCount;
  }

  public Map<String, Integer> getDiagramCountsByType() {
    return diagramCountsByType;
  }

  public int getModelElementCount() {
    return modelElementCount;
  }

  public String getVpEdition() {
    return vpEdition;
  }

  public CapabilitiesDto getCapabilities() {
    return capabilities;
  }
}
