package io.github.venth.vpmcp.adapter.ui;

import io.github.venth.vpmcp.adapter.VpPluginRuntime;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import java.awt.Rectangle;
import java.util.Objects;
import javax.swing.SwingUtilities;

/**
 * Coordinates presentation of {@link LintResultsView} between the docked Visual Paradigm Message
 * Pane and a single reusable non-modal external window, preserving in-session window bounds.
 */
public final class LintPanelHostController {

  enum PresentationMode {
    DOCKED,
    UNDOCKED
  }

  private static final Object SESSION_LOCK = new Object();
  private static LintPanelHostController activeController;

  private final LintResultsView view;
  private final DockedPaneHost dockedHost;
  private final UndockedWindowHost undockedHost;

  private PresentationMode mode = PresentationMode.DOCKED;
  private Rectangle rememberedBounds;
  private boolean disposed;

  LintPanelHostController(
      LintResultsView view, DockedPaneHost dockedHost, UndockedWindowHost undockedHost) {
    this.view = Objects.requireNonNull(view, "view must not be null");
    this.dockedHost = Objects.requireNonNull(dockedHost, "dockedHost must not be null");
    this.undockedHost = Objects.requireNonNull(undockedHost, "undockedHost must not be null");
    this.view.setToggleDockAction(this::toggleDockMode);
    this.view.setClosePaneAction(this::closeActivePresentation);
    this.undockedHost.onUserClose(this::handleUndockedWindowClosed);
    this.view.setUndocked(false);
  }

  public static void showActiveDiagramValidation() {
    runOnEdt(
        () -> {
          try {
            getOrCreateController().showActiveDiagramValidationResults();
          } catch (RuntimeException e) {
            showInfoMessage(
                LintResultsTableSupport.formatErrorMessage("Could not validate active diagram", e));
          }
        });
  }

  public static void showDiagramValidation(String diagramId) {
    runOnEdt(
        () -> {
          try {
            getOrCreateController().showDiagramValidationResults(diagramId);
          } catch (RuntimeException e) {
            showInfoMessage(
                LintResultsTableSupport.formatErrorMessage("Could not validate diagram", e));
          }
        });
  }

  public static void showInfoMessage(String message) {
    runOnEdt(() -> VpMessagePaneHost.showInfoMessage(message));
  }

  public static void disposeActiveSession() {
    runOnEdt(
        () -> {
          LintPanelHostController toDispose;
          synchronized (SESSION_LOCK) {
            toDispose = activeController;
            activeController = null;
          }
          if (toDispose != null) {
            toDispose.dispose();
          }
        });
  }

  void showActiveDiagramValidationResults() {
    view.runActiveDiagramValidation(this::presentActiveView);
  }

  void showDiagramValidationResults(String diagramId) {
    view.runDiagramValidation(diagramId, this::presentActiveView);
  }

  void showResults(DiagramValidationResultDto result, ValidationSeverity minSeverity) {
    view.displayResult(result, minSeverity);
    presentActiveView();
  }

  void toggleDockMode() {
    if (mode == PresentationMode.DOCKED) {
      undock();
    } else {
      dock();
    }
  }

  void undock() {
    if (mode == PresentationMode.UNDOCKED) {
      return;
    }
    dockedHost.detach(LintResultsView.PANE_ID);
    view.setUndocked(true);
    try {
      undockedHost.show(
          view.getRootComponent(), LintResultsView.PANE_TITLE, copyOf(rememberedBounds));
      mode = PresentationMode.UNDOCKED;
    } catch (RuntimeException e) {
      view.setUndocked(false);
      throw e;
    }
  }

  void dock() {
    if (mode == PresentationMode.DOCKED) {
      return;
    }
    Rectangle bounds = undockedHost.closeAndGetBounds();
    if (bounds != null) {
      rememberedBounds = copyOf(bounds);
    }
    mode = PresentationMode.DOCKED;
    view.setUndocked(false);
    dockedHost.show(LintResultsView.PANE_ID, LintResultsView.PANE_TITLE, view.getRootComponent());
  }

  void handleUndockedWindowClosed() {
    if (mode != PresentationMode.UNDOCKED) {
      return;
    }
    view.clearLastHighlightOnUnload();
    Rectangle bounds = undockedHost.closeAndGetBounds();
    if (bounds != null) {
      rememberedBounds = copyOf(bounds);
    }
    mode = PresentationMode.DOCKED;
    view.setUndocked(false);
  }

  void closeActivePresentation() {
    if (mode == PresentationMode.UNDOCKED) {
      handleUndockedWindowClosed();
    } else {
      dockedHost.detach(LintResultsView.PANE_ID);
    }
  }

  void dispose() {
    if (disposed) {
      return;
    }
    disposed = true;
    view.clearLastHighlightOnUnload();
    try {
      undockedHost.dispose();
    } catch (RuntimeException ignored) {
      // Ignore during plugin unload or VP shutdown.
    }
    try {
      dockedHost.detach(LintResultsView.PANE_ID);
    } catch (RuntimeException ignored) {
      // Ignore during plugin unload or VP shutdown.
    }
    mode = PresentationMode.DOCKED;
    view.setUndocked(false);
  }

  PresentationMode getMode() {
    return mode;
  }

  Rectangle getRememberedBounds() {
    return copyOf(rememberedBounds);
  }

  private void presentActiveView() {
    if (mode == PresentationMode.DOCKED) {
      dockedHost.show(LintResultsView.PANE_ID, LintResultsView.PANE_TITLE, view.getRootComponent());
    } else {
      undockedHost.bringToFront();
    }
  }

  private static LintPanelHostController getOrCreateController() {
    synchronized (SESSION_LOCK) {
      if (activeController == null) {
        LintResultsView resultsView =
            new LintResultsView(
                new LintUiService(), new DiagramNavigator(), VpMessagePaneHost::showInfoMessage);
        registerActiveController(
            new LintPanelHostController(
                resultsView, new VpMessagePaneHost(), new SwingLintWindowHost()));
      }
      return activeController;
    }
  }

  static void registerActiveController(LintPanelHostController controller) {
    synchronized (SESSION_LOCK) {
      activeController = Objects.requireNonNull(controller, "controller must not be null");
      VpPluginRuntime.registerUiUnloadHook(LintPanelHostController::disposeActiveSession);
    }
  }

  private static Rectangle copyOf(Rectangle rectangle) {
    return rectangle != null ? new Rectangle(rectangle) : null;
  }

  private static void runOnEdt(Runnable task) {
    if (SwingUtilities.isEventDispatchThread()) {
      task.run();
    } else {
      SwingUtilities.invokeLater(task);
    }
  }
}
