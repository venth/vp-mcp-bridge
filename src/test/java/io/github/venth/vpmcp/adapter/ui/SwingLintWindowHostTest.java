package io.github.venth.vpmcp.adapter.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.GraphicsEnvironment;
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
      Rectangle requested = new Rectangle(120, 120, 820, 380);

      host.show(content, "VP MCP Linter", requested);

      assertThat(host.hasFrame()).isTrue();
      assertThat(host.isFrameVisible()).isTrue();
      assertThat(host.isFrameAlwaysOnTop()).isFalse();
      assertThat(host.getFrameDefaultCloseOperation())
          .isEqualTo(WindowConstants.DO_NOTHING_ON_CLOSE);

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
}
