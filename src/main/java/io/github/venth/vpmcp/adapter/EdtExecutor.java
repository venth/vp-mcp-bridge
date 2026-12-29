package io.github.venth.vpmcp.adapter;

import io.github.venth.vpmcp.ports.VpGatewayTimeoutException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

public final class EdtExecutor {

  public static final long DEFAULT_TIMEOUT_SECONDS = 5L;

  private final long timeout;
  private final TimeUnit timeUnit;

  public EdtExecutor() {
    this(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
  }

  public EdtExecutor(long timeout, TimeUnit timeUnit) {
    if (timeout <= 0) {
      throw new IllegalArgumentException("timeout must be positive, got: " + timeout);
    }
    this.timeout = timeout;
    this.timeUnit = Objects.requireNonNull(timeUnit, "timeUnit must not be null");
  }

  public long getTimeout() {
    return timeout;
  }

  public TimeUnit getTimeUnit() {
    return timeUnit;
  }

  public <T> T supply(Supplier<T> supplier) {
    return supply(supplier, timeout, timeUnit);
  }

  public <T> T supply(Supplier<T> supplier, Duration customTimeout) {
    Objects.requireNonNull(customTimeout, "customTimeout must not be null");
    long millis = customTimeout.toMillis();
    if (millis <= 0) {
      throw new IllegalArgumentException("customTimeout must be positive, got: " + customTimeout);
    }
    return supply(supplier, millis, TimeUnit.MILLISECONDS);
  }

  public <T> T supply(Supplier<T> supplier, long customTimeout, TimeUnit customTimeUnit) {
    Objects.requireNonNull(supplier, "supplier must not be null");
    if (customTimeout <= 0) {
      throw new IllegalArgumentException("timeout must be positive, got: " + customTimeout);
    }
    Objects.requireNonNull(customTimeUnit, "timeUnit must not be null");
    if (SwingUtilities.isEventDispatchThread()) {
      return supplier.get();
    }

    CompletableFuture<T> future = new CompletableFuture<>();
    SwingUtilities.invokeLater(
        () -> {
          try {
            future.complete(supplier.get());
          } catch (RuntimeException | Error e) {
            future.completeExceptionally(e);
          }
        });

    try {
      return future.get(customTimeout, customTimeUnit);
    } catch (TimeoutException e) {
      future.cancel(false);
      throw new VpGatewayTimeoutException(
          "Timed out after " + customTimeout + " " + customTimeUnit + " waiting for Swing EDT", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new VpGatewayTimeoutException("Interrupted while waiting for Swing EDT", e);
    } catch (ExecutionException e) {
      Throwable cause = e.getCause();
      if (cause instanceof RuntimeException) {
        throw (RuntimeException) cause;
      }
      if (cause instanceof Error) {
        throw (Error) cause;
      }
      throw new IllegalStateException("Unexpected exception executing task on Swing EDT", cause);
    }
  }
}
