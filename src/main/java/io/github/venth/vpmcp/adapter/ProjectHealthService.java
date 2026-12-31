package io.github.venth.vpmcp.adapter;

import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.CapabilitiesDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.PluginMetadata;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.File;
import java.util.Objects;

/**
 * Builds runtime health and project-info metadata enriched with non-mutating {@link
 * CapabilitiesDto} derived from {@link VpProductMetadata}.
 */
final class ProjectHealthService {

  private final VpProductMetadata vpProductMetadata;
  private final VpCapabilitiesResolver capabilitiesResolver;
  private final TextSanitizer textSanitizer;

  ProjectHealthService(VpProductMetadata vpProductMetadata, TextSanitizer textSanitizer) {
    this(vpProductMetadata, new VpCapabilitiesResolver(), textSanitizer);
  }

  ProjectHealthService(
      VpProductMetadata vpProductMetadata,
      VpCapabilitiesResolver capabilitiesResolver,
      TextSanitizer textSanitizer) {
    this.vpProductMetadata =
        Objects.requireNonNull(vpProductMetadata, "vpProductMetadata must not be null");
    this.capabilitiesResolver =
        Objects.requireNonNull(capabilitiesResolver, "capabilitiesResolver must not be null");
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  HealthStatus buildHealth(IProject project) {
    String rawVpVersion = vpProductMetadata.readVersion();
    String vpVersion = rawVpVersion != null ? sanitizePlain(rawVpVersion) : null;
    String pluginVersion = PluginMetadata.getPluginVersion();
    CapabilitiesDto capabilities = capabilitiesResolver.resolve(vpProductMetadata);
    if (project == null) {
      return new HealthStatus("ok", false, "", null, false, pluginVersion, vpVersion, capabilities);
    }
    String safeProjectName = sanitizePlain(project.getName());
    File projectFile = project.getProjectFile();
    String projectFileName = projectFile != null ? sanitizePlain(projectFile.getName()) : null;
    boolean sandbox = SandboxProjectInitializer.hasSandboxMarker(project);
    return new HealthStatus(
        "ok",
        true,
        safeProjectName,
        projectFileName,
        sandbox,
        pluginVersion,
        vpVersion,
        capabilities);
  }

  ProjectInfoDto buildProjectInfo(RepositoryNavigationService navigationService, IProject project) {
    ProjectInfoDto base =
        navigationService.getProjectInfo(project, vpProductMetadata.readEdition());
    return base.withCapabilities(capabilitiesResolver.resolve(vpProductMetadata));
  }

  private String sanitizePlain(String raw) {
    return textSanitizer.sanitize(raw == null ? "" : raw, false);
  }
}
