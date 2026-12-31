package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.ProjectManager;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectProperties;
import com.vp.plugin.model.IProjectTransaction;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SandboxProjectInitializerTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldDetectCaseSensitiveSandboxMarkerFromProjectProperties() {
    IProject marked =
        stubProject(stubProjectProperties("vp-mcp-bridge:sandbox\nTest project", null));
    IProject markedInPropOnly =
        stubProject(stubProjectProperties("", "line1\nvp-mcp-bridge:sandbox"));
    IProject wrongCase = stubProject(stubProjectProperties("VP-MCP-BRIDGE:SANDBOX", null));
    IProject unmarked = stubProject(stubProjectProperties("Production architecture model", null));
    IProject nullProps = stubProject(null);

    assertThat(SandboxProjectInitializer.hasSandboxMarker(marked)).isTrue();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(markedInPropOnly)).isTrue();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(wrongCase)).isFalse();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(unmarked)).isFalse();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(nullProps)).isFalse();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(null)).isFalse();
  }

  @Test
  void shouldInitializeEmptyDescriptionOnEdtInsideTransactionAndSaveToTargetPath(
      @TempDir Path tempDir) {
    AtomicReference<String> description = new AtomicReference<>("");
    AtomicBoolean mutatedOnEdt = new AtomicBoolean(false);
    AtomicBoolean txStarted = new AtomicBoolean(false);
    AtomicBoolean txEnded = new AtomicBoolean(false);
    AtomicReference<File> savedFile = new AtomicReference<>();

    IProjectProperties props = stubMutableProjectProperties(description, mutatedOnEdt);
    IProject project = stubProjectWithTransaction(props, txStarted, txEnded);
    ProjectManager pm = stubProjectManager(project, savedFile, true);

    Path target = tempDir.resolve("nested/sandbox.vpp");
    SandboxProjectInitializer initializer =
        new SandboxProjectInitializer(new EdtExecutor(), () -> pm);
    initializer.initializeAndSave(target);

    assertThat(mutatedOnEdt.get()).isTrue();
    assertThat(txStarted.get()).isTrue();
    assertThat(txEnded.get()).isTrue();
    assertThat(description.get()).contains(SandboxProjectInitializer.SANDBOX_MARKER);
    assertThat(SandboxProjectInitializer.hasSandboxMarker(project)).isTrue();
    assertThat(savedFile.get()).isEqualTo(target.toAbsolutePath().normalize().toFile());
    assertThat(target.getParent()).exists();
  }

  @Test
  void shouldPreserveExistingDescriptionAndRemainIdempotent() {
    AtomicReference<String> description = new AtomicReference<>("Team sandbox notes");
    IProjectProperties props = stubMutableProjectProperties(description, new AtomicBoolean());
    IProject project = stubProjectWithTransaction(props, new AtomicBoolean(), new AtomicBoolean());
    ProjectManager pm = stubProjectManager(project, new AtomicReference<>(), true);

    SandboxProjectInitializer initializer =
        new SandboxProjectInitializer(new EdtExecutor(), () -> pm);
    initializer.initializeAndSave(null);
    assertThat(description.get()).isEqualTo("Team sandbox notes\nvp-mcp-bridge:sandbox");

    initializer.initializeAndSave(null);
    assertThat(description.get()).isEqualTo("Team sandbox notes\nvp-mcp-bridge:sandbox");
  }

  @Test
  void shouldRequireWhitespaceOrLineBoundariesForSandboxMarker() {
    IProject falseAssignment =
        stubProject(stubProjectProperties("vp-mcp-bridge:sandbox=false", null));
    IProject commentedOut = stubProject(stubProjectProperties("#vp-mcp-bridge:sandbox", null));
    IProject prefixedToken = stubProject(stubProjectProperties("not-vp-mcp-bridge:sandbox", null));

    IProject spacePadded = stubProject(stubProjectProperties("  vp-mcp-bridge:sandbox  ", null));
    IProject multiLineTabbed =
        stubProject(stubProjectProperties("header\n  vp-mcp-bridge:sandbox\tnotes", null));
    IProject crlfWrapped =
        stubProject(stubProjectProperties("header\r\nvp-mcp-bridge:sandbox\r\nfooter", null));

    assertThat(SandboxProjectInitializer.hasSandboxMarker(falseAssignment)).isFalse();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(commentedOut)).isFalse();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(prefixedToken)).isFalse();

    assertThat(SandboxProjectInitializer.hasSandboxMarker(spacePadded)).isTrue();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(multiLineTabbed)).isTrue();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(crlfWrapped)).isTrue();

    AtomicReference<String> description = new AtomicReference<>("#vp-mcp-bridge:sandbox");
    IProjectProperties props = stubMutableProjectProperties(description, new AtomicBoolean());
    IProject project = stubProjectWithTransaction(props, new AtomicBoolean(), new AtomicBoolean());
    ProjectManager pm = stubProjectManager(project, new AtomicReference<>(), true);

    SandboxProjectInitializer initializer =
        new SandboxProjectInitializer(new EdtExecutor(), () -> pm);
    initializer.initializeAndSave(null);

    assertThat(description.get()).isEqualTo("#vp-mcp-bridge:sandbox\nvp-mcp-bridge:sandbox");
    assertThat(SandboxProjectInitializer.hasSandboxMarker(project)).isTrue();
  }

  @Test
  void shouldHandleRuntimeExceptionFromGetDescriptionSafely() {
    IProjectProperties throwingWithFallback =
        (IProjectProperties)
            Proxy.newProxyInstance(
                IProjectProperties.class.getClassLoader(),
                new Class<?>[] {IProjectProperties.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getDescription":
                      throw new IllegalStateException("VP description API unavailable");
                    case "getProperty":
                      if (args != null
                          && args.length == 1
                          && IProjectProperties.PROP_DESCRIPTION.equals(args[0])) {
                        return "vp-mcp-bridge:sandbox";
                      }
                      return null;
                    default:
                      return null;
                  }
                });
    IProjectProperties throwingBoth =
        (IProjectProperties)
            Proxy.newProxyInstance(
                IProjectProperties.class.getClassLoader(),
                new Class<?>[] {IProjectProperties.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getDescription":
                    case "getProperty":
                      throw new IllegalStateException("VP properties API unavailable");
                    default:
                      return null;
                  }
                });

    assertThat(SandboxProjectInitializer.hasSandboxMarker(stubProject(throwingWithFallback)))
        .isTrue();
    assertThat(SandboxProjectInitializer.hasSandboxMarker(stubProject(throwingBoth))).isFalse();
  }

  @Test
  void shouldThrowWhenProjectSaveFails() {
    AtomicReference<String> description = new AtomicReference<>("");
    IProjectProperties props = stubMutableProjectProperties(description, new AtomicBoolean());
    IProject project = stubProjectWithTransaction(props, new AtomicBoolean(), new AtomicBoolean());
    ProjectManager pm = stubProjectManager(project, new AtomicReference<>(), false);

    SandboxProjectInitializer initializer =
        new SandboxProjectInitializer(new EdtExecutor(), () -> pm);
    assertThatThrownBy(() -> initializer.initializeAndSave(null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("save sandbox project");
  }

  private static IProjectProperties stubProjectProperties(
      String description, String propDescription) {
    return (IProjectProperties)
        Proxy.newProxyInstance(
            IProjectProperties.class.getClassLoader(),
            new Class<?>[] {IProjectProperties.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getDescription":
                  return description;
                case "getProperty":
                  if (args != null
                      && args.length == 1
                      && IProjectProperties.PROP_DESCRIPTION.equals(args[0])) {
                    return propDescription;
                  }
                  return null;
                default:
                  return null;
              }
            });
  }

  private static IProjectProperties stubMutableProjectProperties(
      AtomicReference<String> description, AtomicBoolean setOnEdt) {
    return (IProjectProperties)
        Proxy.newProxyInstance(
            IProjectProperties.class.getClassLoader(),
            new Class<?>[] {IProjectProperties.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getDescription":
                  return description.get();
                case "setDescription":
                  setOnEdt.set(SwingUtilities.isEventDispatchThread());
                  description.set((String) args[0]);
                  return null;
                case "getProperty":
                  if (args != null
                      && args.length == 1
                      && IProjectProperties.PROP_DESCRIPTION.equals(args[0])) {
                    return description.get();
                  }
                  return null;
                default:
                  return null;
              }
            });
  }

  private static IProject stubProject(IProjectProperties props) {
    return stubProjectWithTransaction(props, new AtomicBoolean(), new AtomicBoolean());
  }

  private static IProject stubProjectWithTransaction(
      IProjectProperties props, AtomicBoolean txStarted, AtomicBoolean txEnded) {
    IProjectTransaction tx =
        (IProjectTransaction)
            Proxy.newProxyInstance(
                IProjectTransaction.class.getClassLoader(),
                new Class<?>[] {IProjectTransaction.class},
                (proxy, method, args) -> {
                  if ("endTransaction".equals(method.getName())) {
                    txEnded.set(true);
                  }
                  return null;
                });
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getProjectProperties":
                  return props;
                case "startProjectTransaction":
                  txStarted.set(true);
                  return tx;
                case "getName":
                  return "vp-mcp-sandbox";
                default:
                  return null;
              }
            });
  }

  private static ProjectManager stubProjectManager(
      IProject project, AtomicReference<File> savedFile, boolean saveResult) {
    return (ProjectManager)
        Proxy.newProxyInstance(
            ProjectManager.class.getClassLoader(),
            new Class<?>[] {ProjectManager.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getProject":
                  return project;
                case "saveProjectAs":
                  savedFile.set((File) args[0]);
                  return saveResult;
                case "saveProject":
                  return saveResult;
                default:
                  return null;
              }
            });
  }
}
