package io.github.venth.vpmcp.adapter.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * Thin Swing adapter hosting the undocked linter panel in a dedicated non-modal {@link JFrame}
 * (explicitly non-always-on-top) to avoid macOS JIDE floating Message Pane defects.
 */
final class SwingLintWindowHost implements UndockedWindowHost {

  static final int DEFAULT_WIDTH = 900;
  static final int DEFAULT_HEIGHT = 420;

  private final Supplier<Component> parentFrameSupplier;
  private volatile Runnable userCloseListener = () -> {};
  private JFrame frame;

  SwingLintWindowHost() {
    this(VpMessagePaneHost::resolveRootFrame);
  }

  SwingLintWindowHost(Supplier<Component> parentFrameSupplier) {
    this.parentFrameSupplier =
        Objects.requireNonNull(parentFrameSupplier, "parentFrameSupplier must not be null");
  }

  @Override
  public void show(JComponent content, String title, Rectangle bounds) {
    Objects.requireNonNull(content, "content must not be null");
    Rectangle boundsCopy = bounds != null ? new Rectangle(bounds) : null;
    runOnEdtSync(
        () -> {
          if (frame == null) {
            frame = createFrame(title);
          } else {
            frame.setTitle(title);
          }

          Container previousParent = content.getParent();
          Container contentPane = frame.getContentPane();
          if (previousParent != null && previousParent != contentPane) {
            previousParent.remove(content);
            previousParent.revalidate();
            previousParent.repaint();
          }

          contentPane.removeAll();
          contentPane.setLayout(new BorderLayout());
          contentPane.add(content, BorderLayout.CENTER);
          contentPane.revalidate();
          contentPane.repaint();
          content.revalidate();
          content.repaint();

          if (boundsCopy != null && boundsCopy.width > 0 && boundsCopy.height > 0) {
            frame.setBounds(new Rectangle(boundsCopy));
          } else {
            frame.setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
            frame.setLocationRelativeTo(resolveParentSafely());
          }

          frame.setVisible(true);
          restoreFromIconified(frame);
          frame.toFront();
          frame.requestFocus();
        });
  }

  @Override
  public void bringToFront() {
    runOnEdtSync(
        () -> {
          if (frame == null) {
            return;
          }
          if (!frame.isVisible()) {
            frame.setVisible(true);
          }
          restoreFromIconified(frame);
          frame.toFront();
          frame.requestFocus();
        });
  }

  @Override
  public Rectangle closeAndGetBounds() {
    return supplyOnEdtSync(
        () -> {
          if (frame == null) {
            return null;
          }
          Rectangle captured = new Rectangle(frame.getBounds());
          Container contentPane = frame.getContentPane();
          contentPane.removeAll();
          contentPane.revalidate();
          contentPane.repaint();
          frame.setVisible(false);
          frame.dispose();
          return captured;
        });
  }

  @Override
  public void onUserClose(Runnable listener) {
    this.userCloseListener = Objects.requireNonNull(listener, "listener must not be null");
  }

  @Override
  public void dispose() {
    runOnEdtSync(
        () -> {
          if (frame == null) {
            return;
          }
          Container contentPane = frame.getContentPane();
          contentPane.removeAll();
          frame.dispose();
          frame = null;
        });
  }

  boolean hasFrame() {
    return supplyOnEdtSync(() -> frame != null);
  }

  boolean isFrameVisible() {
    return supplyOnEdtSync(() -> frame != null && frame.isVisible());
  }

  boolean isFrameAlwaysOnTop() {
    return supplyOnEdtSync(() -> frame != null && frame.isAlwaysOnTop());
  }

  int getFrameDefaultCloseOperation() {
    return supplyOnEdtSync(() -> frame != null ? frame.getDefaultCloseOperation() : -1);
  }

  int getFrameIdentityHash() {
    return supplyOnEdtSync(() -> frame != null ? System.identityHashCode(frame) : 0);
  }

  void simulateUserWindowClosing() {
    runOnEdtSync(
        () -> {
          if (frame != null) {
            frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
          }
        });
  }

  private JFrame createFrame(String title) {
    JFrame created = new JFrame(title);
    created.setAlwaysOnTop(false);
    created.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
    created.addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowClosing(WindowEvent e) {
            userCloseListener.run();
          }
        });
    return created;
  }

  private Component resolveParentSafely() {
    try {
      return parentFrameSupplier.get();
    } catch (RuntimeException ignored) {
      return null;
    }
  }

  private static void restoreFromIconified(JFrame target) {
    int extendedState = target.getExtendedState();
    if ((extendedState & Frame.ICONIFIED) != 0) {
      target.setExtendedState(extendedState & ~Frame.ICONIFIED);
    }
  }

  private static void runOnEdtSync(Runnable task) {
    if (SwingUtilities.isEventDispatchThread()) {
      task.run();
      return;
    }
    try {
      SwingUtilities.invokeAndWait(task);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while running Swing window operation on EDT", e);
    } catch (InvocationTargetException e) {
      Throwable cause = e.getCause();
      if (cause instanceof RuntimeException) {
        throw (RuntimeException) cause;
      }
      if (cause instanceof Error) {
        throw (Error) cause;
      }
      throw new IllegalStateException("Swing window operation failed on EDT", cause);
    }
  }

  private static <T> T supplyOnEdtSync(Supplier<T> supplier) {
    AtomicReference<T> result = new AtomicReference<>();
    runOnEdtSync(() -> result.set(supplier.get()));
    return result.get();
  }
}
