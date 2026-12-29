package io.github.venth.vpmcp.adapter.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.WindowConstants;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class SwingLintWindowHostTest {

  @Test
  void shouldCreateNonAlwaysOnTopReusableFrameCaptureBoundsAndDisposeCleanly() {
    Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a display environment");

    SwingLintWindowHost host = new SwingLintWindowHost(() -> null);
    AtomicInteger closeCount = new AtomicInteger();
    host.onUserClose(closeCount::incrementAndGet);

    try {
      JPanel content = new JPanel();
      content.add(new JLabel("Linter content"));
      Rectangle undersized = new Rectangle(120, 120, 300, 180);

      host.show(content, "VP MCP Linter", undersized);

      assertThat(host.hasFrame()).isTrue();
      assertThat(host.isFrameVisible()).isTrue();
      assertThat(host.isFrameAlwaysOnTop()).isFalse();
      assertThat(host.getFrameDefaultCloseOperation())
          .isEqualTo(WindowConstants.DO_NOTHING_ON_CLOSE);

      Dimension minSize = host.getFrameMinimumSize();
      assertThat(minSize.width).isGreaterThanOrEqualTo(SwingLintWindowHost.MIN_WIDTH);
      assertThat(minSize.height).isGreaterThanOrEqualTo(SwingLintWindowHost.MIN_HEIGHT);

      Rectangle actualBounds = host.getFrameBounds();
      assertThat(actualBounds.width).isGreaterThanOrEqualTo(minSize.width);
      assertThat(actualBounds.height).isGreaterThanOrEqualTo(minSize.height);

      int firstFrameId = host.getFrameIdentityHash();
      host.bringToFront();
      assertThat(host.getFrameIdentityHash()).isEqualTo(firstFrameId);

      host.simulateUserWindowClosing();
      assertThat(closeCount.get()).isEqualTo(1);

      Rectangle captured = host.closeAndGetBounds();
      assertThat(captured).isNotNull();
      assertThat(captured.width).isPositive();
      assertThat(captured.height).isPositive();
      assertThat(host.isFrameVisible()).isFalse();

      // Re-showing reuses the same JFrame instance.
      host.show(content, "VP MCP Linter", captured);
      assertThat(host.getFrameIdentityHash()).isEqualTo(firstFrameId);
      assertThat(host.isFrameVisible()).isTrue();

      host.dispose();
      host.dispose();
      assertThat(host.hasFrame()).isFalse();
    } finally {
      host.dispose();
    }
  }

  @Test
  void shouldBeHeadlessSafeWhenNeverShownAndDisposedRepeatedly() {
    SwingLintWindowHost host = new SwingLintWindowHost(() -> null);
    host.onUserClose(() -> {});
    host.bringToFront();
    host.simulateUserWindowClosing();

    assertThat(host.hasFrame()).isFalse();
    assertThat(host.isFrameVisible()).isFalse();
    assertThat(host.closeAndGetBounds()).isNull();

    host.dispose();
    host.dispose();
    assertThat(host.hasFrame()).isFalse();
  }

  @Test
  void shouldComputeMinimumAndDefaultSizesRespectingHeaderControlsInHeadlessMode() {
    JPanel minimal = new JPanel();
    Dimension minimalMin =
        SwingLintWindowHost.computeMinimumFrameSize(minimal, new Insets(0, 0, 0, 0));
    assertThat(minimalMin)
        .isEqualTo(new Dimension(SwingLintWindowHost.MIN_WIDTH, SwingLintWindowHost.MIN_HEIGHT));

    LintResultsView view =
        new LintResultsView(
            new LintUiService(() -> null), new DiagramNavigator(() -> null, () -> null));
    view.setUndocked(true);
    Dimension viewMin =
        SwingLintWindowHost.computeMinimumFrameSize(
            view.getRootComponent(), new Insets(0, 0, 0, 0));
    assertThat(viewMin.width).isGreaterThan(SwingLintWindowHost.MIN_WIDTH);
    assertThat(viewMin.height).isEqualTo(SwingLintWindowHost.MIN_HEIGHT);

    Dimension defaultSize = SwingLintWindowHost.resolveDefaultSize(viewMin);
    assertThat(defaultSize.width)
        .isGreaterThanOrEqualTo(Math.max(SwingLintWindowHost.DEFAULT_WIDTH, viewMin.width));
    assertThat(defaultSize.height)
        .isGreaterThanOrEqualTo(Math.max(SwingLintWindowHost.DEFAULT_HEIGHT, viewMin.height));

    Rectangle clamped =
        SwingLintWindowHost.clampBoundsToMinimum(new Rectangle(40, 50, 300, 180), viewMin);
    assertThat(clamped).isEqualTo(new Rectangle(40, 50, viewMin.width, viewMin.height));
  }
}
