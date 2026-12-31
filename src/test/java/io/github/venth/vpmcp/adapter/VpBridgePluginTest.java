package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.vp.plugin.VPPluginInfo;
import com.vp.plugin.ViewManager;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.ports.VpGateway;
import java.io.File;
import java.lang.reflect.Proxy;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VpBridgePluginTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldStartServerOnLoadedLogMessagesAndStopOnUnloadedInGuiMode() throws Exception {
    List<String> messages = new CopyOnWriteArrayList<>();
    List<String> stderrLines = new CopyOnWriteArrayList<>();
    ViewManager viewManager = stubViewManager(messages);

    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", true, "BridgeSmokeProject")),
            () -> null,
            () -> null,
            () -> 0,
            () -> viewManager,
            () -> null,
            path -> {},
            new VpProductMetadata(
                () -> "Visual Paradigm Enterprise",
                () -> "Visual Paradigm Enterprise",
                () -> "18.1",
                () -> "20260914"),
            new VpCapabilitiesResolver(),
            () -> false,
            stderrLines::add);

    try {
      plugin.loaded(new VPPluginInfo("io.github.venth.vpmcp", new File(".")));
      flushEdt();

      int port = plugin.getRunningPort();
      assertThat(port).isPositive();
      String expectedUrl = "http://127.0.0.1:" + port;
      String expectedBannerPrefix =
          "v" + io.github.venth.vpmcp.domain.PluginMetadata.getPluginVersion() + " started at ";
      assertThat(messages)
          .anyMatch(
              msg ->
                  msg.startsWith(expectedBannerPrefix + expectedUrl)
                      && msg.contains("Visual Paradigm Enterprise 18.1 build 20260914")
                      && msg.contains("tier=enterprise")
                      && msg.contains("diagram_types=9"));
      assertThat(stderrLines)
          .anyMatch(
              line ->
                  line.startsWith("[VP MCP Bridge] " + expectedBannerPrefix + expectedUrl)
                      && !line.contains("[VP MCP Bridge] VP MCP Bridge")
                      && line.contains("Visual Paradigm Enterprise 18.1 build 20260914")
                      && line.contains("tier=enterprise"));

      HttpClient client = HttpClient.newHttpClient();
      URI healthUri = URI.create("http://127.0.0.1:" + port + "/health");
      HttpResponse<String> response =
          client.send(
              HttpRequest.newBuilder(healthUri).GET().build(),
              HttpResponse.BodyHandlers.ofString());

      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).contains("BridgeSmokeProject");

      plugin.unloaded();
      flushEdt();

      assertThat(plugin.getRunningPort()).isEqualTo(-1);
      assertThat(messages).anyMatch(msg -> msg.contains("stopped"));
      assertThatCode(
              () ->
                  client.send(
                      HttpRequest.newBuilder(healthUri).GET().build(),
                      HttpResponse.BodyHandlers.ofString()))
          .isInstanceOf(ConnectException.class);
    } finally {
      plugin.unloaded();
    }
  }

  @Test
  void shouldNeverTouchViewManagerInHeadlessModeAndAvoidDuplicateBannerAcrossLoadedAndInvoke()
      throws Exception {
    AtomicBoolean viewManagerTouched = new AtomicBoolean(false);
    List<String> stderrLines = new CopyOnWriteArrayList<>();

    int ephemeralPort;
    try (java.net.ServerSocket probe = new java.net.ServerSocket(0)) {
      ephemeralPort = probe.getLocalPort();
    }

    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", true, "HeadlessBannerProject")),
            () -> null,
            () -> null,
            () -> ephemeralPort,
            () -> {
              viewManagerTouched.set(true);
              throw new AssertionError("ViewManager must never be touched in headless mode");
            },
            () -> null,
            path -> {},
            new VpProductMetadata(
                () -> "Visual Paradigm Community Edition",
                () -> "Visual Paradigm Community Edition",
                () -> "18.1",
                () -> "20260914"),
            new VpCapabilitiesResolver(),
            () -> true,
            stderrLines::add);

    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      // Simulate VP headless CLI calling loaded() first, then invoke() on the same port.
      plugin.loaded(new VPPluginInfo("io.github.venth.vpmcp", new File(".")));
      assertThat(viewManagerTouched.get()).isFalse();
      assertThat(stderrLines).hasSize(1);
      assertThat(stderrLines.get(0))
          .startsWith(
              "[VP MCP Bridge] v"
                  + io.github.venth.vpmcp.domain.PluginMetadata.getPluginVersion()
                  + " started at http://127.0.0.1:"
                  + ephemeralPort)
          .doesNotContain("[VP MCP Bridge] VP MCP Bridge")
          .contains("Visual Paradigm Community Edition 18.1 build 20260914")
          .contains("tier=community")
          .contains("diagram_types=7");

      Future<?> invokeFuture =
          executor.submit(
              () ->
                  plugin.invoke(
                      new String[] {
                        "--port=" + ephemeralPort,
                        "--shutdown-token=headless-dedup-token",
                        "--timeout-seconds=10"
                      }));

      HttpClient client = HttpClient.newHttpClient();
      HttpResponse<String> shutdownRes = null;
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (System.nanoTime() < deadline) {
        try {
          HttpResponse<String> candidate =
              client.send(
                  HttpRequest.newBuilder(
                          URI.create("http://127.0.0.1:" + ephemeralPort + "/shutdown"))
                      .header("X-VP-Bridge-Shutdown-Token", "headless-dedup-token")
                      .POST(HttpRequest.BodyPublishers.noBody())
                      .build(),
                  HttpResponse.BodyHandlers.ofString());
          if (candidate.statusCode() == 200) {
            shutdownRes = candidate;
            break;
          }
        } catch (ConnectException ignored) {
          // Server is restarting between loaded() stop and invoke() start.
        }
        Thread.sleep(25);
      }
      assertThat(shutdownRes).isNotNull();
      assertThat(shutdownRes.statusCode()).isEqualTo(200);
      invokeFuture.get(5, TimeUnit.SECONDS);

      assertThat(viewManagerTouched.get()).isFalse();
      long startupBannerCount =
          stderrLines.stream()
              .filter(line -> line.contains("started at http://127.0.0.1:"))
              .count();
      assertThat(startupBannerCount).isEqualTo(1L);
    } finally {
      plugin.unloaded();
      executor.shutdownNow();
    }
  }

  @Test
  void shouldNotThrowFromLoadedWhenPortConfigurationFailsAndShouldLogFailure() throws Exception {
    List<String> messages = new CopyOnWriteArrayList<>();
    List<String> stderrLines = new CopyOnWriteArrayList<>();
    ViewManager viewManager = stubViewManager(messages);

    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", false, "")),
            () -> null,
            () -> null,
            () -> {
              throw new IllegalArgumentException("Invalid port");
            },
            () -> viewManager,
            () -> null,
            path -> {},
            new VpProductMetadata(() -> null, () -> null, () -> null, () -> null),
            new VpCapabilitiesResolver(),
            () -> false,
            stderrLines::add);

    assertThatCode(() -> plugin.loaded(new VPPluginInfo("io.github.venth.vpmcp", new File("."))))
        .doesNotThrowAnyException();
    flushEdt();

    assertThat(plugin.getRunningPort()).isEqualTo(-1);
    assertThat(messages).anyMatch(msg -> msg.contains("Invalid port"));
    assertThat(stderrLines).anyMatch(line -> line.contains("Invalid port"));
  }

  @Test
  void shouldServeHeadlessCliModeAndStopDeterministicallyOnAuthenticatedShutdown()
      throws Exception {
    List<String> messages = new CopyOnWriteArrayList<>();
    ViewManager viewManager = stubViewManager(messages);

    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", true, "HeadlessProject")),
            () -> 0,
            () -> viewManager);

    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<?> invokeFuture =
          executor.submit(
              () ->
                  plugin.invoke(
                      new String[] {
                        "--port=0", "--shutdown-token=test-headless-token", "--timeout-seconds=10"
                      }));

      int port = -1;
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (System.nanoTime() < deadline) {
        port = plugin.getRunningPort();
        if (port > 0) {
          break;
        }
        Thread.sleep(25);
      }
      assertThat(port).isPositive();

      HttpClient client = HttpClient.newHttpClient();
      HttpResponse<String> healthResponse =
          client.send(
              HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/health"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(healthResponse.statusCode()).isEqualTo(200);
      assertThat(healthResponse.body()).contains("HeadlessProject");

      HttpResponse<String> shutdownResponse =
          client.send(
              HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/shutdown"))
                  .header("X-VP-Bridge-Shutdown-Token", "test-headless-token")
                  .POST(HttpRequest.BodyPublishers.noBody())
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(shutdownResponse.statusCode()).isEqualTo(200);
      assertThat(shutdownResponse.body()).contains("stopping");

      invokeFuture.get(5, TimeUnit.SECONDS);
      assertThat(plugin.getRunningPort()).isEqualTo(-1);
    } finally {
      plugin.unloaded();
      executor.shutdownNow();
    }
  }

  @Test
  void shouldInvokeSampleFixtureGeneratorWithoutStartingHttpServer() {
    AtomicBoolean generatorCalled = new AtomicBoolean(false);
    AtomicReference<Path> capturedOutputPath = new AtomicReference<>();
    AtomicBoolean portSupplierCalled = new AtomicBoolean(false);

    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", true, "FixtureProject")),
            () -> null,
            () -> {
              portSupplierCalled.set(true);
              return 0;
            },
            () -> stubViewManager(new CopyOnWriteArrayList<>()),
            () -> null,
            outputPath -> {
              generatorCalled.set(true);
              capturedOutputPath.set(outputPath);
            });

    plugin.invoke(new String[] {"--generate-fixture=test-fixtures/sample.vpp"});

    assertThat(generatorCalled.get()).isTrue();
    assertThat(capturedOutputPath.get()).isEqualTo(Path.of("test-fixtures/sample.vpp"));
    assertThat(portSupplierCalled.get()).isFalse();
    assertThat(plugin.getRunningPort()).isEqualTo(-1);
  }

  @Test
  void shouldInvokeSampleFixtureGeneratorInPlaceWhenNoOutputPathSpecified() {
    AtomicBoolean generatorCalled = new AtomicBoolean(false);
    AtomicReference<Path> capturedOutputPath = new AtomicReference<>(Path.of("sentinel.vpp"));

    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", true, "FixtureProject")),
            () -> null,
            () -> 0,
            () -> stubViewManager(new CopyOnWriteArrayList<>()),
            () -> null,
            outputPath -> {
              generatorCalled.set(true);
              capturedOutputPath.set(outputPath);
            });

    plugin.invoke(new String[] {"--generate-fixture"});

    assertThat(generatorCalled.get()).isTrue();
    assertThat(capturedOutputPath.get()).isNull();
    assertThat(plugin.getRunningPort()).isEqualTo(-1);
  }

  @Test
  void shouldInvokeSandboxInitializerWithoutStartingHttpServer() {
    AtomicBoolean initializerCalled = new AtomicBoolean(false);
    AtomicReference<Path> capturedOutputPath = new AtomicReference<>();
    AtomicBoolean portSupplierCalled = new AtomicBoolean(false);

    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", true, "SandboxProject")),
            () -> null,
            () -> null,
            () -> {
              portSupplierCalled.set(true);
              return 0;
            },
            () -> stubViewManager(new CopyOnWriteArrayList<>()),
            () -> null,
            path -> {},
            outputPath -> {
              initializerCalled.set(true);
              capturedOutputPath.set(outputPath);
            },
            new VpProductMetadata(() -> null, () -> null, () -> null, () -> null),
            new VpCapabilitiesResolver(),
            () -> true,
            msg -> {});

    plugin.invoke(new String[] {"--init-sandbox=.cache/sandbox.vpp"});

    assertThat(initializerCalled.get()).isTrue();
    assertThat(capturedOutputPath.get()).isEqualTo(Path.of(".cache/sandbox.vpp"));
    assertThat(portSupplierCalled.get()).isFalse();
    assertThat(plugin.getRunningPort()).isEqualTo(-1);
  }

  @Test
  void shouldSkipStartingServerInLoadedWhenCliOnlyPropertyIsSet() {
    AtomicBoolean portSupplierCalled = new AtomicBoolean(false);
    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> healthOnlyGateway(new HealthStatus("ok", true, "CliOnlyProject")),
            () -> {
              portSupplierCalled.set(true);
              return 0;
            },
            () -> stubViewManager(new CopyOnWriteArrayList<>()));

    String previous = System.getProperty(VpBridgePlugin.CLI_ONLY_PROPERTY);
    System.setProperty(VpBridgePlugin.CLI_ONLY_PROPERTY, "true");
    try {
      plugin.loaded(new VPPluginInfo("io.github.venth.vpmcp", new File(".")));
      assertThat(portSupplierCalled.get()).isFalse();
      assertThat(plugin.getRunningPort()).isEqualTo(-1);
    } finally {
      if (previous == null) {
        System.clearProperty(VpBridgePlugin.CLI_ONLY_PROPERTY);
      } else {
        System.setProperty(VpBridgePlugin.CLI_ONLY_PROPERTY, previous);
      }
      plugin.unloaded();
    }
  }

  @Test
  void shouldRegisterSharedGatewayOnLoadedAndInvokeUiUnloadHookOnUnloaded() throws Exception {
    VpGateway sharedGateway = healthOnlyGateway(new HealthStatus("ok", true, "RuntimeProject"));
    AtomicBoolean uiCleanedUp = new AtomicBoolean(false);
    VpBridgePlugin plugin =
        new VpBridgePlugin(
            () -> sharedGateway, () -> 0, () -> stubViewManager(new CopyOnWriteArrayList<>()));

    try {
      plugin.loaded(new VPPluginInfo("io.github.venth.vpmcp", new File(".")));
      flushEdt();

      assertThat(VpPluginRuntime.getOrCreateGateway()).isSameAs(sharedGateway);

      VpPluginRuntime.registerUiUnloadHook(() -> uiCleanedUp.set(true));
      plugin.unloaded();
      flushEdt();

      assertThat(uiCleanedUp.get()).isTrue();
      assertThat(VpPluginRuntime.getOrCreateGateway()).isNotSameAs(sharedGateway);
    } finally {
      VpPluginRuntime.clearActiveGateway();
      VpPluginRuntime.runAndClearUiUnloadHook();
      plugin.unloaded();
    }
  }

  private static void flushEdt() throws Exception {
    SwingUtilities.invokeAndWait(() -> {});
  }

  private static VpGateway healthOnlyGateway(HealthStatus status) {
    return new VpGateway() {
      @Override
      public HealthStatus getHealth() {
        return status;
      }

      @Override
      public List<DiagramSummary> listDiagrams() {
        return List.of();
      }

      @Override
      public Optional<DiagramGraph> getDiagram(
          String diagramId, boolean includeBounds, boolean includeDocs) {
        return Optional.empty();
      }

      @Override
      public Optional<DiagramGraph> getActiveDiagram(boolean includeBounds, boolean includeDocs) {
        return Optional.empty();
      }

      @Override
      public Optional<ElementDetailsDto> getElement(
          String elementId,
          boolean includeChildren,
          boolean includeRelationships,
          boolean includeDiagrams,
          boolean includeTaggedValues,
          boolean includeScenarios) {
        return Optional.empty();
      }

      @Override
      public ElementSearchResultDto searchElements(
          String query, String modelType, String stereotype, int limit, int offset) {
        return new ElementSearchResultDto(List.of(), 0, offset, limit, false);
      }
    };
  }

  private static ViewManager stubViewManager(List<String> messages) {
    return (ViewManager)
        Proxy.newProxyInstance(
            ViewManager.class.getClassLoader(),
            new Class<?>[] {ViewManager.class},
            (proxy, method, args) -> {
              if ("showMessage".equals(method.getName()) && args != null && args.length >= 1) {
                messages.add(String.valueOf(args[0]));
                return null;
              }
              throw new UnsupportedOperationException("Unexpected call: " + method.getName());
            });
  }
}
