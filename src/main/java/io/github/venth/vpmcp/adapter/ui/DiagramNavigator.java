package io.github.venth.vpmcp.adapter.ui;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.linter.DiagramViolationDto;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Navigates from a linter violation row to the corresponding Visual Paradigm diagram and element,
 * highlighting it on the Swing EDT while gracefully handling diagram-level or deleted elements.
 */
public final class DiagramNavigator {

  private final Supplier<IProject> projectSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;

  public DiagramNavigator() {
    this(
        () -> {
          ApplicationManager app = ApplicationManager.instance();
          ProjectManager pm = app != null ? app.getProjectManager() : null;
          return pm != null ? pm.getProject() : null;
        },
        () -> {
          ApplicationManager app = ApplicationManager.instance();
          return app != null ? app.getDiagramManager() : null;
        });
  }

  public DiagramNavigator(
      Supplier<IProject> projectSupplier, Supplier<DiagramManager> diagramManagerSupplier) {
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
  }

  public NavigationResult navigateToViolation(String diagramId, DiagramViolationDto violation) {
    Objects.requireNonNull(violation, "violation must not be null");
    DiagramManager diagramManager = diagramManagerSupplier.get();
    if (diagramManager == null) {
      return new NavigationResult(false, false, "Visual Paradigm DiagramManager is unavailable.");
    }
    IDiagramUIModel diagram = resolveDiagram(diagramId, diagramManager);
    if (diagram == null) {
      return new NavigationResult(
          false, false, "Diagram is no longer open or was deleted. Re-run linter on an open view.");
    }

    diagramManager.openDiagram(diagram);
    clearHighlightSafely(diagramManager, diagram);

    Optional<String> elementIdOpt = violation.getDiagramElementId();
    if (elementIdOpt.isEmpty()) {
      return new NavigationResult(
          true, false, "Opened diagram (diagram-level rule has no specific element to highlight).");
    }

    String elementId = elementIdOpt.get();
    IDiagramElement element = findDiagramElement(diagram, elementId);
    if (element == null) {
      String label = violation.getElementName().orElse(elementId);
      return new NavigationResult(
          true,
          false,
          "Opened diagram, but element '"
              + label
              + "' was removed since the last lint run. Click Re-validate to refresh.");
    }

    diagramManager.openDiagramElement(element);
    diagramManager.highlight(element);
    try {
      diagramManager.highlightAsAnimation(new IDiagramElement[] {element});
    } catch (RuntimeException ignored) {
      // Fallback cleanly to static highlight(element) already applied above.
    }

    String label = violation.getElementName().orElse(elementId);
    return new NavigationResult(true, true, "Navigated to " + label + ".");
  }

  public NavigationResult clearHighlight(String diagramId) {
    DiagramManager diagramManager = diagramManagerSupplier.get();
    if (diagramManager == null) {
      return new NavigationResult(false, false, "Visual Paradigm DiagramManager is unavailable.");
    }
    IDiagramUIModel diagram = resolveDiagram(diagramId, diagramManager);
    if (diagram == null) {
      return new NavigationResult(false, false, "No open diagram found to clear highlight.");
    }
    clearHighlightSafely(diagramManager, diagram);
    return new NavigationResult(true, false, "Highlight cleared.");
  }

  private IDiagramUIModel resolveDiagram(String diagramId, DiagramManager diagramManager) {
    if (diagramId == null || diagramId.isBlank()) {
      return diagramManager.getActiveDiagram();
    }
    IProject project = projectSupplier.get();
    if (project != null) {
      IDiagramUIModel byId = project.getDiagramById(diagramId);
      if (byId != null) {
        return byId;
      }
    }
    IDiagramUIModel active = diagramManager.getActiveDiagram();
    if (active != null && diagramId.equals(active.getId())) {
      return active;
    }
    return null;
  }

  private static IDiagramElement findDiagramElement(IDiagramUIModel diagram, String elementId) {
    IDiagramElement direct = diagram.getDiagramElementById(elementId);
    if (direct != null) {
      return direct;
    }
    IDiagramElement[] elements = diagram.toDiagramElementArray();
    if (elements != null) {
      for (IDiagramElement candidate : elements) {
        if (candidate != null && elementId.equals(candidate.getId())) {
          return candidate;
        }
      }
    }
    return null;
  }

  private static void clearHighlightSafely(DiagramManager diagramManager, IDiagramUIModel diagram) {
    try {
      diagramManager.clearHighlightAsAnimation(diagram);
    } catch (RuntimeException ignored) {
      // Some diagram views may not have an active animation to clear.
    }
  }

  public static final class NavigationResult {

    private final boolean navigated;
    private final boolean elementHighlighted;
    private final String statusMessage;

    public NavigationResult(boolean navigated, boolean elementHighlighted, String statusMessage) {
      this.navigated = navigated;
      this.elementHighlighted = elementHighlighted;
      this.statusMessage = Objects.requireNonNull(statusMessage, "statusMessage must not be null");
    }

    public boolean isNavigated() {
      return navigated;
    }

    public boolean isElementHighlighted() {
      return elementHighlighted;
    }

    public String getStatusMessage() {
      return statusMessage;
    }
  }
}
