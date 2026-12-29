package io.github.venth.vpmcp.adapter.ui;

import com.vp.plugin.action.VPAction;
import com.vp.plugin.action.VPContext;
import com.vp.plugin.action.VPContextActionController;
import com.vp.plugin.diagram.IDiagramUIModel;
import java.awt.event.ActionEvent;

/**
 * Diagram context-menu action controller that runs the deterministic linter against the right-
 * clicked Visual Paradigm diagram.
 */
public final class LintDiagramContextAction implements VPContextActionController {

  public LintDiagramContextAction() {
    // Intentionally empty: must remain safe to instantiate in headless mode without touching Swing.
  }

  @Override
  public void performAction(VPAction action, VPContext context, ActionEvent event) {
    IDiagramUIModel diagram = context != null ? context.getDiagram() : null;
    if (diagram == null || diagram.getId() == null || diagram.getId().isBlank()) {
      LintPanelHostController.showInfoMessage("No diagram is available in the current context.");
      return;
    }
    LintPanelHostController.showDiagramValidation(diagram.getId());
  }

  @Override
  public void update(VPAction action, VPContext context) {
    if (action == null) {
      return;
    }
    action.setEnabled(context != null && context.getDiagram() != null);
  }
}
