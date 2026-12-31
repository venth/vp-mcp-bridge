package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.VPPlugin;
import com.vp.plugin.VPPluginCommandLineSupport;
import com.vp.plugin.VPPluginInfo;
import com.vp.plugin.ViewManager;
import io.github.venth.vpmcp.adapter.snapshot.SnapshotExportService;
import io.github.venth.vpmcp.domain.CapabilitiesDto;
import io.github.venth.vpmcp.domain.PluginMetadata;
import io.github.venth.vpmcp.http.LoopbackHttpServer;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpSnapshotGateway;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

public final class VpBridgePlugin implements VPPlugin, VPPluginCommandLineSupport {

  public static final String SHUTDOWN_TOKEN_ENV = "VP_MCP_SHUTDOWN_TOKEN";
  public static final String CLI_ONLY_PROPERTY = "vp.bridge.cliOnly";

  private static final String MESSAGE_PANE_TITLE = "VP MCP Bridge";
  private static final String LOG_PREFIX = "[VP MCP Bridge] ";
  private static final String ARG_PORT_PREFIX = "--port=";
  private static final String ARG_SHUTDOWN_TOKEN_PREFIX = "--shutdown-token=";
  private static final String ARG_TIMEOUT_SECONDS_PREFIX = "--timeout-seconds=";
  private static final String ARG_GENERATE_FIXTURE = "--generate-fixture";
  private static final String ARG_GENERATE_FIXTURE_PREFIX = "--generate-fixture=";
  private static final String ARG_INIT_SANDBOX = "--init-sandbox";
  private static final String ARG_INIT_SANDBOX_PREFIX = "--init-sandbox=";

  private final Supplier<VpGateway> gatewayFactory;
  private final Supplier<VpWriteGateway> writeGatewayFactory;
  private final Supplier<VpSnapshotGateway> snapshotGatewayFactory;
  private final IntSupplier portSupplier;
  private final Supplier<ViewManager> viewManagerSupplier;
  private final Supplier<String> shutdownTokenSupplier;
  private final Consumer<Path> fixtureGenerator;
  private final Consumer<Path> sandboxInitializer;
  private final VpProductMetadata vpProductMetadata;
  private final VpCapabilitiesResolver capabilitiesResolver;
  private final BooleanSupplier headlessSupplier;
  private final Consumer<String> stderrLogger;

  private LoopbackHttpServer server;
  private int announcedHeadlessPort = -1;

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
        outputPath -> new SampleFixtureGenerator().generateAndSave(outputPath),
        outputPath -> new SandboxProjectInitializer().initializeAndSave(outputPath),
        new VpProductMetadata(),
        new VpCapabilitiesResolver(),
        GraphicsEnvironment::isHeadless,
        System.err::println);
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
    this(
        gatewayFactory,
        writeGatewayFactory,
        snapshotGatewayFactory,
        portSupplier,
        viewManagerSupplier,
        shutdownTokenSupplier,
        fixtureGenerator,
        new VpProductMetadata(() -> null, () -> null, () -> null, () -> null),
        new VpCapabilitiesResolver(),
        GraphicsEnvironment::isHeadless,
        System.err::println);
  }

  VpBridgePlugin(
      Supplier<VpGateway> gatewayFactory,
      Supplier<VpWriteGateway> writeGatewayFactory,
      Supplier<VpSnapshotGateway> snapshotGatewayFactory,
      IntSupplier portSupplier,
      Supplier<ViewManager> viewManagerSupplier,
      Supplier<String> shutdownTokenSupplier,
      Consumer<Path> fixtureGenerator,
      VpProductMetadata vpProductMetadata,
      VpCapabilitiesResolver capabilitiesResolver,
      BooleanSupplier headlessSupplier,
      Consumer<String> stderrLogger) {
    this(
        gatewayFactory,
        writeGatewayFactory,
        snapshotGatewayFactory,
        portSupplier,
        viewManagerSupplier,
        shutdownTokenSupplier,
        fixtureGenerator,
        outputPath -> new SandboxProjectInitializer().initializeAndSave(outputPath),
        vpProductMetadata,
        capabilitiesResolver,
        headlessSupplier,
        stderrLogger);
  }

  VpBridgePlugin(
      Supplier<VpGateway> gatewayFactory,
      Supplier<VpWriteGateway> writeGatewayFactory,
      Supplier<VpSnapshotGateway> snapshotGatewayFactory,
      IntSupplier portSupplier,
      Supplier<ViewManager> viewManagerSupplier,
      Supplier<String> shutdownTokenSupplier,
      Consumer<Path> fixtureGenerator,
      Consumer<Path> sandboxInitializer,
      VpProductMetadata vpProductMetadata,
      VpCapabilitiesResolver capabilitiesResolver,
      BooleanSupplier headlessSupplier,
      Consumer<String> stderrLogger) {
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
    this.sandboxInitializer =
        Objects.requireNonNull(sandboxInitializer, "sandboxInitializer must not be null");
    this.vpProductMetadata =
        Objects.requireNonNull(vpProductMetadata, "vpProductMetadata must not be null");
    this.capabilitiesResolver =
        Objects.requireNonNull(capabilitiesResolver, "capabilitiesResolver must not be null");
    this.headlessSupplier =
        Objects.requireNonNull(headlessSupplier, "headlessSupplier must not be null");
    this.stderrLogger = Objects.requireNonNull(stderrLogger, "stderrLogger must not be null");
  }

  @Override
  public synchronized void loaded(VPPluginInfo pluginInfo) {
    stopCurrentServer();
    announcedHeadlessPort = -1;
    if (Boolean.getBoolean(CLI_ONLY_PROPERTY)) {
      return;
    }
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
      int boundPort = candidate.getPort();
      emitDiagnostic(buildStartupSummary(boundPort));
      if (headlessSupplier.getAsBoolean()) {
        announcedHeadlessPort = boundPort;
      }
    } catch (IOException | RuntimeException e) {
      if (candidate != null) {
        candidate.stop();
      }
      emitDiagnostic("VP MCP Bridge failed to start: " + e.getMessage());
    }
  }

  @Override
  public synchronized void unloaded() {
    VpPluginRuntime.clearActiveGateway();
    VpPluginRuntime.runAndClearUiUnloadHook();
    announcedHeadlessPort = -1;
    if (stopCurrentServer()) {
      emitDiagnostic("VP MCP Bridge stopped.");
    }
  }

  @Override
  public void invoke(String[] args) {
    CliOptions options = parseCliOptions(args);
    if (options.initSandbox) {
      synchronized (this) {
        stopCurrentServer();
        announcedHeadlessPort = -1;
      }
      try {
        sandboxInitializer.accept(options.sandboxOutputPath);
        String target =
            options.sandboxOutputPath != null
                ? options.sandboxOutputPath.toString()
                : "(active project)";
        System.out.println(LOG_PREFIX + "Sandbox project initialized: " + target);
      } catch (RuntimeException e) {
        stderrLogger.accept(LOG_PREFIX + "Sandbox initialization failed: " + e.getMessage());
        throw e;
      }
      return;
    }
    if (options.generateFixture) {
      synchronized (this) {
        stopCurrentServer();
        announcedHeadlessPort = -1;
      }
      try {
        fixtureGenerator.accept(options.fixtureOutputPath);
        String target =
            options.fixtureOutputPath != null
                ? options.fixtureOutputPath.toString()
                : "(active project)";
        System.out.println(LOG_PREFIX + "Sample fixture generated: " + target);
      } catch (RuntimeException e) {
        stderrLogger.accept(LOG_PREFIX + "Sample fixture generation failed: " + e.getMessage());
        throw e;
      }
      return;
    }

    CountDownLatch shutdownLatch = new CountDownLatch(1);
    int boundPort;
    boolean shouldAnnounceBanner;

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
        shouldAnnounceBanner = boundPort != announcedHeadlessPort;
        announcedHeadlessPort = boundPort;
      } catch (IOException | RuntimeException e) {
        if (candidate != null) {
          candidate.stop();
        }
        announcedHeadlessPort = -1;
        stderrLogger.accept(LOG_PREFIX + "Headless server failed to start: " + e.getMessage());
        return;
      }
    }

    if (shouldAnnounceBanner) {
      stderrLogger.accept(LOG_PREFIX + buildStartupSummary(boundPort));
    }
    System.out.println(LOG_PREFIX + "Headless server listening on 127.0.0.1:" + boundPort);
    try {
      if (options.timeoutSeconds > 0) {
        boolean signaled = shutdownLatch.await(options.timeoutSeconds, TimeUnit.SECONDS);
        if (!signaled) {
          System.out.println(
              LOG_PREFIX
                  + "Headless server reached timeout ("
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
        announcedHeadlessPort = -1;
      }
      System.out.println(LOG_PREFIX + "Headless server stopped.");
    }
  }

  synchronized int getRunningPort() {
    return server != null ? server.getPort() : -1;
  }

  String buildStartupSummary(int port) {
    String pluginVersion = PluginMetadata.getPluginVersion();
    CapabilitiesDto capabilities = capabilitiesResolver.resolve(vpProductMetadata);
    String productSummary = formatProductSummary(vpProductMetadata);
    return "v"
        + pluginVersion
        + " started at http://127.0.0.1:"
        + port
        + " (VP: "
        + productSummary
        + "; tier="
        + capabilities.getEditionTier()
        + ", diagram_types="
        + capabilities.getDiagramTypes().size()
        + ")";
  }

  private static String formatProductSummary(VpProductMetadata metadata) {
    String edition = metadata.readEdition();
    if (edition == null) {
      edition = metadata.readShortName();
    }
    String version = metadata.readVersion();
    String build = metadata.readBuildNumber();
    StringBuilder sb = new StringBuilder();
    if (edition != null) {
      sb.append(edition);
    }
    if (version != null) {
      if (sb.length() > 0) {
        sb.append(' ');
      }
      sb.append(version);
    }
    if (build != null) {
      if (sb.length() > 0) {
        sb.append(' ');
      }
      sb.append("build ").append(build);
    }
    return sb.length() > 0 ? sb.toString() : "unknown";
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
    boolean initSandbox = false;
    Path sandboxOutputPath = null;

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
        } else if (ARG_INIT_SANDBOX.equals(trimmed) || "init-sandbox".equals(trimmed)) {
          initSandbox = true;
        } else if (trimmed.startsWith(ARG_INIT_SANDBOX_PREFIX)) {
          initSandbox = true;
          String rawPath = trimmed.substring(ARG_INIT_SANDBOX_PREFIX.length()).trim();
          if (!rawPath.isEmpty()) {
            sandboxOutputPath = Path.of(rawPath);
          }
        }
      }
    }
    return new CliOptions(
        port,
        shutdownToken,
        timeoutSeconds,
        generateFixture,
        fixtureOutputPath,
        initSandbox,
        sandboxOutputPath);
  }

  private void emitDiagnostic(String message) {
    stderrLogger.accept(LOG_PREFIX + message);
    if (headlessSupplier.getAsBoolean()) {
      return;
    }
    Runnable logAction =
        () -> {
          try {
            ViewManager viewManager = viewManagerSupplier.get();
            if (viewManager != null) {
              viewManager.showMessage(message, MESSAGE_PANE_TITLE);
            }
          } catch (RuntimeException e) {
            stderrLogger.accept(LOG_PREFIX + "Message Pane notice failed (" + e.getMessage() + ")");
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
    final boolean initSandbox;
    final Path sandboxOutputPath;

    CliOptions(
        Integer port,
        String shutdownToken,
        long timeoutSeconds,
        boolean generateFixture,
        Path fixtureOutputPath,
        boolean initSandbox,
        Path sandboxOutputPath) {
      this.port = port;
      this.shutdownToken = shutdownToken;
      this.timeoutSeconds = timeoutSeconds;
      this.generateFixture = generateFixture;
      this.fixtureOutputPath = fixtureOutputPath;
      this.initSandbox = initSandbox;
      this.sandboxOutputPath = sandboxOutputPath;
    }
  }
}
