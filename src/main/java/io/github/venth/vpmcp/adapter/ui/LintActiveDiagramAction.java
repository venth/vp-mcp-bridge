package io.github.venth.vpmcp.adapter.ui;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.action.VPAction;
import com.vp.plugin.action.VPActionController;

/**
 * Global toolbar and Tools-menu action controller that runs the deterministic linter against the
 * currently active Visual Paradigm diagram.
 */
public final class LintActiveDiagramAction implements VPActionController {

  public LintActiveDiagramAction() {
    // Intentionally empty: must remain safe to instantiate in headless mode without touching Swing.
  }

  @Override
  public void performAction(VPAction action) {
    LintPanelHostController.showActiveDiagramValidation();
  }

  @Override
  public void update(VPAction action) {
    if (action == null) {
      return;
    }
    try {
      ApplicationManager app = ApplicationManager.instance();
      DiagramManager diagramManager = app != null ? app.getDiagramManager() : null;
      action.setEnabled(diagramManager != null && diagramManager.getActiveDiagram() != null);
    } catch (RuntimeException e) {
      action.setEnabled(false);
    }
  }
}
