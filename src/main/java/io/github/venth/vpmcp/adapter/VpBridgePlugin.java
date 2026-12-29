package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.VPPlugin;
import com.vp.plugin.VPPluginCommandLineSupport;
import com.vp.plugin.VPPluginInfo;
import com.vp.plugin.ViewManager;
import io.github.venth.vpmcp.adapter.snapshot.SnapshotExportService;
import io.github.venth.vpmcp.http.LoopbackHttpServer;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpSnapshotGateway;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

public final class VpBridgePlugin implements VPPlugin, VPPluginCommandLineSupport {

  public static final String SHUTDOWN_TOKEN_ENV = "VP_MCP_SHUTDOWN_TOKEN";

  private static final String MESSAGE_PANE_TITLE = "VP MCP Bridge";
  private static final String ARG_PORT_PREFIX = "--port=";
  private static final String ARG_SHUTDOWN_TOKEN_PREFIX = "--shutdown-token=";
  private static final String ARG_TIMEOUT_SECONDS_PREFIX = "--timeout-seconds=";
  private static final String ARG_GENERATE_FIXTURE = "--generate-fixture";
  private static final String ARG_GENERATE_FIXTURE_PREFIX = "--generate-fixture=";

  private final Supplier<VpGateway> gatewayFactory;
  private final Supplier<VpWriteGateway> writeGatewayFactory;
  private final Supplier<VpSnapshotGateway> snapshotGatewayFactory;
  private final IntSupplier portSupplier;
  private final Supplier<ViewManager> viewManagerSupplier;
  private final Supplier<String> shutdownTokenSupplier;
  private final Consumer<Path> fixtureGenerator;

  private LoopbackHttpServer server;

  public VpBridgePlugin() {
    this(
        VpApiGateway::new,
        VpWriteApiGateway::new,
        SnapshotExportService::new,
        LoopbackHttpServer::resolvePort,
        () -> {
          ApplicationManager appManager = ApplicationManager.instance();
          return appManager != null ? appManager.getViewManager() : null;
        },
        () -> System.getenv(SHUTDOWN_TOKEN_ENV),
        outputPath -> new SampleFixtureGenerator().generateAndSave(outputPath));
  }

  VpBridgePlugin(
      Supplier<VpGateway> gatewayFactory,
      IntSupplier portSupplier,
      Supplier<ViewManager> viewManagerSupplier) {
    this(gatewayFactory, () -> null, portSupplier, viewManagerSupplier, () -> null);
  }

  VpBridgePlugin(
      Supplier<VpGateway> gatewayFactory,
      IntSupplier portSupplier,
      Supplier<ViewManager> viewManagerSupplier,
      Supplier<String> shutdownTokenSupplier) {
    this(gatewayFactory, () -> null, portSupplier, viewManagerSupplier, shutdownTokenSupplier);
  }

  VpBridgePlugin(
      Supplier<VpGateway> gatewayFactory,
      Supplier<VpWriteGateway> writeGatewayFactory,
      IntSupplier portSupplier,
      Supplier<ViewManager> viewManagerSupplier,
      Supplier<String> shutdownTokenSupplier) {
    this(
        gatewayFactory,
        writeGatewayFactory,
        portSupplier,
        viewManagerSupplier,
        shutdownTokenSupplier,
        outputPath -> new SampleFixtureGenerator().generateAndSave(outputPath));
  }

  VpBridgePlugin(
      Supplier<VpGateway> gatewayFactory,
      Supplier<VpWriteGateway> writeGatewayFactory,
      IntSupplier portSupplier,
      Supplier<ViewManager> viewManagerSupplier,
      Supplier<String> shutdownTokenSupplier,
      Consumer<Path> fixtureGenerator) {
    this(
        gatewayFactory,
        writeGatewayFactory,
        () -> null,
        portSupplier,
        viewManagerSupplier,
        shutdownTokenSupplier,
        fixtureGenerator);
  }

  VpBridgePlugin(
      Supplier<VpGateway> gatewayFactory,
      Supplier<VpWriteGateway> writeGatewayFactory,
      Supplier<VpSnapshotGateway> snapshotGatewayFactory,
      IntSupplier portSupplier,
      Supplier<ViewManager> viewManagerSupplier,
      Supplier<String> shutdownTokenSupplier,
      Consumer<Path> fixtureGenerator) {
    this.gatewayFactory = Objects.requireNonNull(gatewayFactory, "gatewayFactory must not be null");
    this.writeGatewayFactory =
        Objects.requireNonNull(writeGatewayFactory, "writeGatewayFactory must not be null");
    this.snapshotGatewayFactory =
        Objects.requireNonNull(snapshotGatewayFactory, "snapshotGatewayFactory must not be null");
    this.portSupplier = Objects.requireNonNull(portSupplier, "portSupplier must not be null");
    this.viewManagerSupplier =
        Objects.requireNonNull(viewManagerSupplier, "viewManagerSupplier must not be null");
    this.shutdownTokenSupplier =
        Objects.requireNonNull(shutdownTokenSupplier, "shutdownTokenSupplier must not be null");
    this.fixtureGenerator =
        Objects.requireNonNull(fixtureGenerator, "fixtureGenerator must not be null");
  }

  @Override
  public synchronized void loaded(VPPluginInfo pluginInfo) {
    stopCurrentServer();
    LoopbackHttpServer candidate = null;
    try {
      int port = portSupplier.getAsInt();
      VpGateway gateway = gatewayFactory.get();
      VpWriteGateway writeGateway = writeGatewayFactory.get();
      VpSnapshotGateway snapshotGateway = snapshotGatewayFactory.get();
      candidate = new LoopbackHttpServer(gateway, writeGateway, snapshotGateway, port);
      candidate.start();
      this.server = candidate;
      VpPluginRuntime.setActiveGateway(gateway);
      logToMessagePane("VP MCP Bridge started on 127.0.0.1:" + candidate.getPort());
    } catch (IOException | RuntimeException e) {
      if (candidate != null) {
        candidate.stop();
      }
      logToMessagePane("VP MCP Bridge failed to start: " + e.getMessage());
    }
  }

  @Override
  public synchronized void unloaded() {
    VpPluginRuntime.clearActiveGateway();
    VpPluginRuntime.runAndClearUiUnloadHook();
    if (stopCurrentServer()) {
      logToMessagePane("VP MCP Bridge stopped.");
    }
  }

  @Override
  public void invoke(String[] args) {
    CliOptions options = parseCliOptions(args);
    if (options.generateFixture) {
      synchronized (this) {
        stopCurrentServer();
      }
      try {
        fixtureGenerator.accept(options.fixtureOutputPath);
        String target =
            options.fixtureOutputPath != null
                ? options.fixtureOutputPath.toString()
                : "(active project)";
        System.out.println("[VP MCP Bridge] Sample fixture generated: " + target);
      } catch (RuntimeException e) {
        System.err.println("[VP MCP Bridge] Sample fixture generation failed: " + e.getMessage());
        throw e;
      }
      return;
    }

    CountDownLatch shutdownLatch = new CountDownLatch(1);
    int boundPort;

    synchronized (this) {
      stopCurrentServer();
      LoopbackHttpServer candidate = null;
      try {
        int port = options.port != null ? options.port : portSupplier.getAsInt();
        String token =
            options.shutdownToken != null ? options.shutdownToken : shutdownTokenSupplier.get();
        VpGateway gateway = gatewayFactory.get();
        VpWriteGateway writeGateway = writeGatewayFactory.get();
        VpSnapshotGateway snapshotGateway = snapshotGatewayFactory.get();
        candidate =
            (token != null && !token.isBlank())
                ? new LoopbackHttpServer(
                    gateway, writeGateway, snapshotGateway, port, token, shutdownLatch::countDown)
                : new LoopbackHttpServer(gateway, writeGateway, snapshotGateway, port);
        candidate.start();
        this.server = candidate;
        boundPort = candidate.getPort();
      } catch (IOException | RuntimeException e) {
        if (candidate != null) {
          candidate.stop();
        }
        System.err.println("[VP MCP Bridge] Headless server failed to start: " + e.getMessage());
        return;
      }
    }

    System.out.println("[VP MCP Bridge] Headless server listening on 127.0.0.1:" + boundPort);
    try {
      if (options.timeoutSeconds > 0) {
        boolean signaled = shutdownLatch.await(options.timeoutSeconds, TimeUnit.SECONDS);
        if (!signaled) {
          System.out.println(
              "[VP MCP Bridge] Headless server reached timeout ("
                  + options.timeoutSeconds
                  + "s), stopping.");
        }
      } else {
        shutdownLatch.await();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      synchronized (this) {
        stopCurrentServer();
      }
      System.out.println("[VP MCP Bridge] Headless server stopped.");
    }
  }

  synchronized int getRunningPort() {
    return server != null ? server.getPort() : -1;
  }

  private boolean stopCurrentServer() {
    if (server == null) {
      return false;
    }
    server.stop();
    server = null;
    return true;
  }

  private static CliOptions parseCliOptions(String[] args) {
    Integer port = null;
    String shutdownToken = null;
    long timeoutSeconds = 0L;
    boolean generateFixture = false;
    Path fixtureOutputPath = null;

    if (args != null) {
      for (String arg : args) {
        if (arg == null) {
          continue;
        }
        String trimmed = arg.trim();
        if (trimmed.startsWith(ARG_PORT_PREFIX)) {
          String rawPort = trimmed.substring(ARG_PORT_PREFIX.length()).trim();
          int parsed = Integer.parseInt(rawPort);
          if (parsed < 0 || parsed > 65535) {
            throw new IllegalArgumentException("Invalid CLI port: " + parsed);
          }
          port = parsed;
        } else if (trimmed.startsWith(ARG_SHUTDOWN_TOKEN_PREFIX)) {
          shutdownToken = trimmed.substring(ARG_SHUTDOWN_TOKEN_PREFIX.length()).trim();
        } else if (trimmed.startsWith(ARG_TIMEOUT_SECONDS_PREFIX)) {
          String rawTimeout = trimmed.substring(ARG_TIMEOUT_SECONDS_PREFIX.length()).trim();
          long parsed = Long.parseLong(rawTimeout);
          if (parsed < 0) {
            throw new IllegalArgumentException("Invalid CLI timeout: " + parsed);
          }
          timeoutSeconds = parsed;
        } else if (ARG_GENERATE_FIXTURE.equals(trimmed)) {
          generateFixture = true;
        } else if (trimmed.startsWith(ARG_GENERATE_FIXTURE_PREFIX)) {
          generateFixture = true;
          String rawPath = trimmed.substring(ARG_GENERATE_FIXTURE_PREFIX.length()).trim();
          if (!rawPath.isEmpty()) {
            fixtureOutputPath = Path.of(rawPath);
          }
        }
      }
    }
    return new CliOptions(port, shutdownToken, timeoutSeconds, generateFixture, fixtureOutputPath);
  }

  private void logToMessagePane(String message) {
    Runnable logAction =
        () -> {
          try {
            ViewManager viewManager = viewManagerSupplier.get();
            if (viewManager != null) {
              viewManager.showMessage(message, MESSAGE_PANE_TITLE);
            }
          } catch (RuntimeException e) {
            System.err.println("[VP MCP Bridge] " + message + " (" + e.getMessage() + ")");
          }
        };
    if (SwingUtilities.isEventDispatchThread()) {
      logAction.run();
    } else {
      SwingUtilities.invokeLater(logAction);
    }
  }

  private static final class CliOptions {

    final Integer port;
    final String shutdownToken;
    final long timeoutSeconds;
    final boolean generateFixture;
    final Path fixtureOutputPath;

    CliOptions(
        Integer port,
        String shutdownToken,
        long timeoutSeconds,
        boolean generateFixture,
        Path fixtureOutputPath) {
      this.port = port;
      this.shutdownToken = shutdownToken;
      this.timeoutSeconds = timeoutSeconds;
      this.generateFixture = generateFixture;
      this.fixtureOutputPath = fixtureOutputPath;
    }
  }
}
