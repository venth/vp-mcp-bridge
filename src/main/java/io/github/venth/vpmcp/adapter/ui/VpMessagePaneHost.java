package io.github.venth.vpmcp.adapter.ui;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.ViewManager;
import java.awt.Component;
import java.util.Objects;
import java.util.function.Supplier;
import javax.swing.JComponent;

/** Thin Visual Paradigm {@link ViewManager} adapter implementing {@link DockedPaneHost}. */
final class VpMessagePaneHost implements DockedPaneHost {

  private final Supplier<ViewManager> viewManagerSupplier;

  VpMessagePaneHost() {
    this(VpMessagePaneHost::resolveViewManager);
  }

  VpMessagePaneHost(Supplier<ViewManager> viewManagerSupplier) {
    this.viewManagerSupplier =
        Objects.requireNonNull(viewManagerSupplier, "viewManagerSupplier must not be null");
  }

  @Override
  public void show(String paneId, String title, JComponent content) {
    ViewManager viewManager = viewManagerSupplier.get();
    if (viewManager == null) {
      return;
    }
    viewManager.showMessagePaneComponent(paneId, title, content);
    content.revalidate();
    content.repaint();
  }

  @Override
  public void detach(String paneId) {
    ViewManager viewManager = viewManagerSupplier.get();
    if (viewManager == null) {
      return;
    }
    try {
      viewManager.removeMessagePaneComponent(paneId);
    } catch (RuntimeException ignored) {
      // Ignore if pane was already closed by user or VP is shutting down.
    }
  }

  static ViewManager resolveViewManager() {
    ApplicationManager app = ApplicationManager.instance();
    return app != null ? app.getViewManager() : null;
  }

  static Component resolveRootFrame() {
    ViewManager viewManager = resolveViewManager();
    if (viewManager == null) {
      return null;
    }
    try {
      return viewManager.getRootFrame();
    } catch (RuntimeException ignored) {
      return null;
    }
  }

  static void showInfoMessage(String message) {
    showNonModalNotice(resolveViewManager(), message);
  }

  static void showNonModalNotice(ViewManager viewManager, String message) {
    LintResultsTableSupport.showNonModalNotice(viewManager, message, LintResultsView.PANE_TITLE);
  }
}
