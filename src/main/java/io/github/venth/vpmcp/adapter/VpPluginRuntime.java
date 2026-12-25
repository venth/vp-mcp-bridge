package io.github.venth.vpmcp.adapter;

import io.github.venth.vpmcp.ports.VpGateway;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Process-local runtime holder connecting {@link VpBridgePlugin} lifecycle with in-process Visual
 * Paradigm UI actions without starting a second HTTP server or coupling headless startup to Swing
 * UI classes.
 */
public final class VpPluginRuntime {

  private static volatile VpGateway activeGateway;
  private static volatile VpGateway fallbackGateway;
  private static final Object FALLBACK_LOCK = new Object();
  private static final AtomicReference<Runnable> UI_UNLOAD_HOOK = new AtomicReference<>();

  private VpPluginRuntime() {}

  public static void setActiveGateway(VpGateway gateway) {
    activeGateway = gateway;
  }

  public static void clearActiveGateway() {
    activeGateway = null;
  }

  public static VpGateway getOrCreateGateway() {
    VpGateway current = activeGateway;
    if (current != null) {
      return current;
    }
    VpGateway fallback = fallbackGateway;
    if (fallback != null) {
      return fallback;
    }
    synchronized (FALLBACK_LOCK) {
      if (fallbackGateway == null) {
        fallbackGateway = new VpApiGateway();
      }
      return fallbackGateway;
    }
  }

  public static void registerUiUnloadHook(Runnable hook) {
    UI_UNLOAD_HOOK.set(hook);
  }

  public static void runAndClearUiUnloadHook() {
    Runnable hook = UI_UNLOAD_HOOK.getAndSet(null);
    if (hook != null) {
      try {
        hook.run();
      } catch (RuntimeException ignored) {
        // Unload must never fail if Visual Paradigm UI is already shutting down.
      }
    }
  }
}
