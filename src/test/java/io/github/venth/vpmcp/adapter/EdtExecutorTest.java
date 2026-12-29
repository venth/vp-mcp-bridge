package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.venth.vpmcp.ports.VpGatewayTimeoutException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class EdtExecutorTest {

  @BeforeAll
  static void enableHeadlessAwtForTests() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldExposeFiveSecondDefaultTimeout() {
    EdtExecutor executor = new EdtExecutor();

    assertThat(EdtExecutor.DEFAULT_TIMEOUT_SECONDS).isEqualTo(5L);
    assertThat(executor.getTimeout()).isEqualTo(5L);
    assertThat(executor.getTimeUnit()).isEqualTo(TimeUnit.SECONDS);
  }

  @Test
  void shouldExecuteTaskOnSwingEventDispatchThread() {
    EdtExecutor executor = new EdtExecutor();
    AtomicBoolean ranOnEdt = new AtomicBoolean(false);

    String result =
        executor.supply(
            () -> {
              ranOnEdt.set(SwingUtilities.isEventDispatchThread());
              return "executed-on-edt";
            });

    assertThat(result).isEqualTo("executed-on-edt");
    assertThat(ranOnEdt.get()).isTrue();
  }

  @Test
  void shouldThrowVpGatewayTimeoutExceptionWhenEdtIsBlocked() throws Exception {
    CountDownLatch edtEntered = new CountDownLatch(1);
    CountDownLatch releaseEdt = new CountDownLatch(1);

    SwingUtilities.invokeLater(
        () -> {
          edtEntered.countDown();
          try {
            releaseEdt.await(5, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });

    try {
      assertThat(edtEntered.await(2, TimeUnit.SECONDS)).isTrue();
      EdtExecutor fastTimeoutExecutor = new EdtExecutor(100, TimeUnit.MILLISECONDS);

      assertThatThrownBy(() -> fastTimeoutExecutor.supply(() -> "never"))
          .isInstanceOf(VpGatewayTimeoutException.class)
          .hasMessageContaining("Swing EDT");
    } finally {
      releaseEdt.countDown();
    }
  }

  @Test
  void shouldPropagateRuntimeExceptionThrownOnEdt() {
    EdtExecutor executor = new EdtExecutor();

    assertThatThrownBy(
            () ->
                executor.supply(
                    () -> {
                      throw new IllegalArgumentException("bad model state");
                    }))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("bad model state");
  }

  @Test
  void shouldExecuteDirectlyWithoutDeadlockWhenAlreadyOnEdt() {
    EdtExecutor executor = new EdtExecutor(200, TimeUnit.MILLISECONDS);

    String nestedResult = executor.supply(() -> executor.supply(() -> "nested-ok"));

    assertThat(nestedResult).isEqualTo("nested-ok");
  }

  @Test
  void shouldSupportPerCallTimeoutOverloadsWithoutChangingDefault() throws Exception {
    CountDownLatch edtEntered = new CountDownLatch(1);
    CountDownLatch releaseEdt = new CountDownLatch(1);

    SwingUtilities.invokeLater(
        () -> {
          edtEntered.countDown();
          try {
            releaseEdt.await(5, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });

    try {
      assertThat(edtEntered.await(2, TimeUnit.SECONDS)).isTrue();
      EdtExecutor executor = new EdtExecutor();

      assertThatThrownBy(() -> executor.supply(() -> "late", 80, TimeUnit.MILLISECONDS))
          .isInstanceOf(VpGatewayTimeoutException.class)
          .hasMessageContaining("80 MILLISECONDS");
      assertThatThrownBy(() -> executor.supply(() -> "late", Duration.ofMillis(80)))
          .isInstanceOf(VpGatewayTimeoutException.class)
          .hasMessageContaining("80 MILLISECONDS");
      assertThat(executor.getTimeout()).isEqualTo(5L);
      assertThat(executor.getTimeUnit()).isEqualTo(TimeUnit.SECONDS);
    } finally {
      releaseEdt.countDown();
    }
  }

  @Test
  void shouldRejectInvalidConstructorArgumentsAndNullSupplier() {
    assertThatThrownBy(() -> new EdtExecutor(0, TimeUnit.SECONDS))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new EdtExecutor(5, null)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new EdtExecutor().supply(null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new EdtExecutor().supply(() -> "x", 0, TimeUnit.SECONDS))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new EdtExecutor().supply(() -> "x", 1, null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new EdtExecutor().supply(() -> "x", Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new EdtExecutor().supply(() -> "x", null))
        .isInstanceOf(NullPointerException.class);
  }
}
