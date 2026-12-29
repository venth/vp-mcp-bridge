package io.github.venth.vpmcp.adapter.ui;

import java.awt.Rectangle;
import javax.swing.JComponent;

/** Narrow host seam for presenting the undocked linter panel in an external window. */
interface UndockedWindowHost {

  void show(JComponent content, String title, Rectangle bounds);

  void bringToFront();

  Rectangle closeAndGetBounds();

  void onUserClose(Runnable listener);

  void dispose();
}
