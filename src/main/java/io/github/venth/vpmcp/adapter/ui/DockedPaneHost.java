package io.github.venth.vpmcp.adapter.ui;

import javax.swing.JComponent;

/** Narrow host seam for presenting and detaching the docked linter panel. */
interface DockedPaneHost {

  void show(String paneId, String title, JComponent content);

  void detach(String paneId);
}
