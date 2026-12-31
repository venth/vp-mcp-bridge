package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectProperties;
import com.vp.plugin.model.IProjectTransaction;
import java.io.File;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * CLI-only initializer and read-only detector for the {@value #SANDBOX_MARKER} project-level
 * sandbox metadata marker stored in {@link IProjectProperties#getDescription()}.
 *
 * <p>Security invariant: {@link #initializeAndSave(Path)} is invoked strictly via {@code
 * VpBridgePlugin.invoke(String[])} in headless CLI mode and is never exposed over HTTP or MCP.
 */
public final class SandboxProjectInitializer {

  public static final String SANDBOX_MARKER = "vp-mcp-bridge:sandbox";
  public static final long DEFAULT_TIMEOUT_SECONDS = 30L;

  private static final Pattern SANDBOX_MARKER_PATTERN =
      Pattern.compile("(?:^|\\s)" + Pattern.quote(SANDBOX_MARKER) + "(?:\\s|$)");

  static final String DEFAULT_SANDBOX_DESCRIPTION =
      SANDBOX_MARKER
          + "\n"
          + "Isolated sandbox Visual Paradigm project for vp-mcp-bridge live integration tests.";

  private final EdtExecutor edtExecutor;
  private final Supplier<ProjectManager> projectManagerSupplier;

  public SandboxProjectInitializer() {
    this(
        new EdtExecutor(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
        () -> {
          ApplicationManager appManager = ApplicationManager.instance();
          return appManager != null ? appManager.getProjectManager() : null;
        });
  }

  SandboxProjectInitializer(
      EdtExecutor edtExecutor, Supplier<ProjectManager> projectManagerSupplier) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectManagerSupplier =
        Objects.requireNonNull(projectManagerSupplier, "projectManagerSupplier must not be null");
  }

  /**
   * Read-only check returning {@code true} iff {@code project}'s {@link IProjectProperties} carries
   * the exact case-sensitive {@link #SANDBOX_MARKER} token in its project description.
   */
  public static boolean hasSandboxMarker(IProject project) {
    if (project == null) {
      return false;
    }
    IProjectProperties properties;
    try {
      properties = project.getProjectProperties();
    } catch (RuntimeException ignored) {
      return false;
    }
    if (properties == null) {
      return false;
    }
    String description = safeReadDescription(properties);
    return containsSandboxMarker(description);
  }

  public void initializeAndSave(Path outputPath) {
    edtExecutor.supply(
        () -> {
          ProjectManager projectManager = projectManagerSupplier.get();
          if (projectManager == null) {
            throw new IllegalStateException("Visual Paradigm ProjectManager is unavailable");
          }
          IProject project = projectManager.getProject();
          if (project == null) {
            throw new IllegalStateException("No active Visual Paradigm project is open");
          }
          IProjectProperties properties = project.getProjectProperties();
          if (properties == null) {
            throw new IllegalStateException("Visual Paradigm IProjectProperties is unavailable");
          }

          IProjectTransaction tx = project.startProjectTransaction();
          try {
            String existing = safeReadDescription(properties);
            if (existing == null || existing.isBlank()) {
              properties.setDescription(DEFAULT_SANDBOX_DESCRIPTION);
            } else if (!containsSandboxMarker(existing)) {
              properties.setDescription(existing.stripTrailing() + "\n" + SANDBOX_MARKER);
            }
          } finally {
            if (tx != null) {
              tx.endTransaction();
            }
          }

          boolean saved;
          if (outputPath != null) {
            File targetFile = outputPath.toAbsolutePath().normalize().toFile();
            File parentDir = targetFile.getParentFile();
            if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
              throw new IllegalStateException(
                  "Failed to create parent directory for sandbox project: " + parentDir);
            }
            saved = projectManager.saveProjectAs(targetFile);
          } else {
            saved = projectManager.saveProject();
          }
          if (!saved) {
            throw new IllegalStateException("Visual Paradigm failed to save sandbox project");
          }
          return null;
        });
  }

  private static boolean containsSandboxMarker(String description) {
    return description != null && SANDBOX_MARKER_PATTERN.matcher(description).find();
  }

  private static String safeReadDescription(IProjectProperties properties) {
    String description = null;
    try {
      description = properties.getDescription();
    } catch (RuntimeException ignored) {
      // Fall back to PROP_DESCRIPTION below when getDescription() fails.
    }
    if (description != null && !description.isEmpty()) {
      return description;
    }
    try {
      return properties.getProperty(IProjectProperties.PROP_DESCRIPTION);
    } catch (RuntimeException ignored) {
      return description;
    }
  }
}
