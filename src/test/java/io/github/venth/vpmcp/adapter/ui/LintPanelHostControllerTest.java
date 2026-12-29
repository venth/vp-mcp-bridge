package io.github.venth.vpmcp.adapter.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.VpBridgePlugin;
import io.github.venth.vpmcp.adapter.VpPluginRuntime;
import io.github.venth.vpmcp.adapter.ui.LintPanelHostController.PresentationMode;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import io.github.venth.vpmcp.ports.VpGateway;
import java.awt.Rectangle;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LintPanelHostControllerTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void initialModeShouldBeDockedWithUndockButtonLabel() {
    TestHarness harness = new TestHarness();

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.DOCKED);
    assertThat(harness.view.getDockToggleButtonText()).isEqualTo("Undock");
    assertThat(harness.view.isCloseButtonVisible()).isTrue();
    assertThat(harness.dockedHost.events).isEmpty();
    assertThat(harness.undockedHost.events).isEmpty();
  }

  @Test
  void showResultsWhileDockedShouldUpdateViewAndShowDockedHost() {
    TestHarness harness = new TestHarness();
    DiagramValidationResultDto result = harness.lintResult("diag-1");

    harness.controller.showResults(result, ValidationSeverity.INFO);

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.DOCKED);
    assertThat(harness.view.getDiagramLabelText()).contains("OrderProcess");
    assertThat(harness.dockedHost.events).containsExactly("show:" + LintResultsView.PANE_ID);
    assertThat(harness.undockedHost.events).isEmpty();
  }

  @Test
  void undockAndDockCycleShouldPreserveBoundsAndToggleButtonState() {
    TestHarness harness = new TestHarness();
    Rectangle movedBounds = new Rectangle(120, 80, 960, 480);

    harness.controller.showResults(harness.lintResult("diag-1"), ValidationSeverity.INFO);
    harness.dockedHost.events.clear();
    harness.undockedHost.events.clear();

    // DOCKED -> UNDOCKED via toolbar toggle button.
    harness.undockedHost.onShowAction =
        () -> assertThat(harness.view.isCloseButtonVisible()).isFalse();
    harness.view.clickDockToggleButton();

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.UNDOCKED);
    assertThat(harness.view.getDockToggleButtonText()).isEqualTo("Dock");
    assertThat(harness.view.isCloseButtonVisible()).isFalse();
    assertThat(harness.dockedHost.events).containsExactly("detach:" + LintResultsView.PANE_ID);
    assertThat(harness.undockedHost.events).containsExactly("show:null");

    // Simulate user dragging/resizing window before docking back.
    harness.undockedHost.nextBounds = new Rectangle(movedBounds);
    harness.dockedHost.events.clear();
    harness.undockedHost.events.clear();

    // UNDOCKED -> DOCKED via toolbar toggle button.
    harness.view.clickDockToggleButton();

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.DOCKED);
    assertThat(harness.view.getDockToggleButtonText()).isEqualTo("Undock");
    assertThat(harness.view.isCloseButtonVisible()).isTrue();
    assertThat(harness.controller.getRememberedBounds()).isEqualTo(movedBounds);
    assertThat(harness.undockedHost.events).containsExactly("closeAndGetBounds");
    assertThat(harness.dockedHost.events).containsExactly("show:" + LintResultsView.PANE_ID);

    // Undocking again must restore saved session bounds.
    harness.dockedHost.events.clear();
    harness.undockedHost.events.clear();
    harness.view.clickDockToggleButton();

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.UNDOCKED);
    assertThat(harness.undockedHost.lastShownBounds).isEqualTo(movedBounds);
    assertThat(harness.undockedHost.events).containsExactly("show:" + movedBounds);
  }

  @Test
  void showResultsWhileUndockedShouldUpdateInPlaceAndBringToFrontWithoutTouchingDockedHost() {
    TestHarness harness = new TestHarness();
    harness.controller.showResults(harness.lintResult("diag-1"), ValidationSeverity.INFO);
    harness.view.clickDockToggleButton();
    harness.dockedHost.events.clear();
    harness.undockedHost.events.clear();

    // Run validation again while undocked.
    harness.controller.showDiagramValidationResults("diag-2");

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.UNDOCKED);
    assertThat(harness.view.getDiagramLabelText()).contains("SecondProcess");
    assertThat(harness.dockedHost.events).isEmpty();
    assertThat(harness.undockedHost.events).containsExactly("bringToFront");
    assertThat(harness.undockedHost.showCalls).isEqualTo(1);
  }

  @Test
  void systemWindowCloseShouldCaptureBoundsResetToDockedWithoutOpeningMessagePane() {
    TestHarness harness = new TestHarness();
    Rectangle savedBounds = new Rectangle(240, 140, 1024, 520);

    harness.controller.showResults(harness.lintResult("diag-1"), ValidationSeverity.INFO);
    harness.view.clickDockToggleButton();
    harness.view.dispatchTableMouseClick(0);
    harness.navCalls.clear();
    harness.dockedHost.events.clear();
    harness.undockedHost.events.clear();
    harness.undockedHost.nextBounds = new Rectangle(savedBounds);

    // Simulate OS window 'X' button close.
    harness.undockedHost.triggerUserClose();

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.DOCKED);
    assertThat(harness.view.getDockToggleButtonText()).isEqualTo("Undock");
    assertThat(harness.view.isCloseButtonVisible()).isTrue();
    assertThat(harness.controller.getRememberedBounds()).isEqualTo(savedBounds);
    assertThat(harness.navCalls).containsExactly("clearHighlightAsAnimation:diag-1");
    assertThat(harness.undockedHost.events).containsExactly("closeAndGetBounds");
    assertThat(harness.dockedHost.events).isEmpty();

    // Next showResults opens cleanly in DOCKED mode.
    harness.controller.showResults(harness.lintResult("diag-2"), ValidationSeverity.INFO);
    assertThat(harness.dockedHost.events).containsExactly("show:" + LintResultsView.PANE_ID);

    // Subsequent Undock restores saved bounds.
    harness.undockedHost.events.clear();
    harness.view.clickDockToggleButton();
    assertThat(harness.undockedHost.lastShownBounds).isEqualTo(savedBounds);
    assertThat(harness.undockedHost.events).containsExactly("show:" + savedBounds);
  }

  @Test
  void toolbarCloseButtonShouldRespectActiveMode() {
    TestHarness harness = new TestHarness();
    harness.controller.showResults(harness.lintResult("diag-1"), ValidationSeverity.INFO);
    harness.dockedHost.events.clear();

    // While DOCKED: detaches docked pane without touching undocked host.
    harness.view.clickCloseButton();
    assertThat(harness.dockedHost.events).containsExactly("detach:" + LintResultsView.PANE_ID);
    assertThat(harness.undockedHost.events).isEmpty();

    // While UNDOCKED: closes window, resets to DOCKED, does NOT reopen docked pane.
    harness.view.clickDockToggleButton();
    harness.dockedHost.events.clear();
    harness.undockedHost.events.clear();
    Rectangle closedBounds = new Rectangle(50, 60, 880, 400);
    harness.undockedHost.nextBounds = new Rectangle(closedBounds);

    harness.view.clickCloseButton();

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.DOCKED);
    assertThat(harness.view.getDockToggleButtonText()).isEqualTo("Undock");
    assertThat(harness.controller.getRememberedBounds()).isEqualTo(closedBounds);
    assertThat(harness.undockedHost.events).containsExactly("closeAndGetBounds");
    assertThat(harness.dockedHost.events).isEmpty();
  }

  @Test
  void disposeShouldBeIdempotentAndTearDownActiveWindow() {
    TestHarness harness = new TestHarness();
    harness.controller.showResults(harness.lintResult("diag-1"), ValidationSeverity.INFO);
    harness.view.clickDockToggleButton();
    harness.view.dispatchTableMouseClick(0);
    harness.navCalls.clear();
    harness.dockedHost.events.clear();
    harness.undockedHost.events.clear();

    harness.controller.dispose();
    harness.controller.dispose();

    assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.DOCKED);
    assertThat(harness.view.getDockToggleButtonText()).isEqualTo("Undock");
    assertThat(harness.view.isCloseButtonVisible()).isTrue();
    assertThat(harness.undockedHost.disposeCalls).isEqualTo(1);
    assertThat(harness.undockedHost.events).containsExactly("dispose");
    assertThat(harness.dockedHost.events).containsExactly("detach:" + LintResultsView.PANE_ID);
    assertThat(harness.navCalls).containsExactly("clearHighlightAsAnimation:diag-1");
  }

  @Test
  void disposeActiveSessionWhenNeverOpenedShouldBeSafeIdempotentNoOp() throws Exception {
    try {
      LintPanelHostController.disposeActiveSession();
      LintPanelHostController.disposeActiveSession();
      SwingUtilities.invokeAndWait(() -> {});
    } finally {
      LintPanelHostController.disposeActiveSession();
      VpPluginRuntime.runAndClearUiUnloadHook();
      SwingUtilities.invokeAndWait(() -> {});
    }
  }

  @Test
  void pluginUnloadShouldDisposeActiveUndockedSessionOnEdtAndBeIdempotent() throws Exception {
    TestHarness harness = new TestHarness();
    LintPanelHostController.registerActiveController(harness.controller);
    try {
      harness.controller.showResults(harness.lintResult("diag-1"), ValidationSeverity.INFO);
      harness.view.clickDockToggleButton();
      harness.view.dispatchTableMouseClick(0);
      harness.navCalls.clear();
      harness.dockedHost.events.clear();
      harness.undockedHost.events.clear();

      new VpBridgePlugin().unloaded();
      SwingUtilities.invokeAndWait(() -> {});

      assertThat(harness.undockedHost.disposeCalls).isEqualTo(1);
      assertThat(harness.undockedHost.lastDisposeOnEdt).isTrue();
      assertThat(harness.dockedHost.lastDetachOnEdt).isTrue();
      assertThat(harness.dockedHost.events).containsExactly("detach:" + LintResultsView.PANE_ID);
      assertThat(harness.navCalls).containsExactly("clearHighlightAsAnimation:diag-1");
      assertThat(harness.controller.getMode()).isEqualTo(PresentationMode.DOCKED);
      assertThat(harness.view.getDockToggleButtonText()).isEqualTo("Undock");

      new VpBridgePlugin().unloaded();
      LintPanelHostController.disposeActiveSession();
      SwingUtilities.invokeAndWait(() -> {});

      assertThat(harness.undockedHost.disposeCalls).isEqualTo(1);
    } finally {
      LintPanelHostController.disposeActiveSession();
      VpPluginRuntime.runAndClearUiUnloadHook();
      SwingUtilities.invokeAndWait(() -> {});
    }
  }

  private static final class TestHarness {

    final List<String> navCalls = new ArrayList<>();
    final Map<String, DiagramGraph> diagrams =
        Map.of(
            "diag-1", bpmnDiagram("diag-1", "OrderProcess"),
            "diag-2", bpmnDiagram("diag-2", "SecondProcess"));
    final LintUiService service = new LintUiService(() -> stubGateway(diagrams));
    final DiagramNavigator navigator = stubNavigator(diagrams, navCalls);
    final LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    final FakeDockedPaneHost dockedHost = new FakeDockedPaneHost();
    final FakeUndockedWindowHost undockedHost = new FakeUndockedWindowHost();
    final LintPanelHostController controller =
        new LintPanelHostController(view, dockedHost, undockedHost);

    DiagramValidationResultDto lintResult(String diagramId) {
      return service.lintDiagram(diagramId, ValidationSeverity.INFO).orElseThrow();
    }
  }

  private static final class FakeDockedPaneHost implements DockedPaneHost {

    final List<String> events = new ArrayList<>();
    boolean lastDetachOnEdt;

    @Override
    public void show(String paneId, String title, JComponent content) {
      events.add("show:" + paneId);
    }

    @Override
    public void detach(String paneId) {
      lastDetachOnEdt = SwingUtilities.isEventDispatchThread();
      events.add("detach:" + paneId);
    }
  }

  private static final class FakeUndockedWindowHost implements UndockedWindowHost {

    final List<String> events = new ArrayList<>();
    int showCalls;
    int disposeCalls;
    boolean lastDisposeOnEdt;
    Rectangle nextBounds = new Rectangle(100, 100, 900, 420);
    Rectangle lastShownBounds;
    Runnable onShowAction = () -> {};
    Runnable userCloseListener = () -> {};

    @Override
    public void show(JComponent content, String title, Rectangle bounds) {
      showCalls++;
      onShowAction.run();
      lastShownBounds = bounds != null ? new Rectangle(bounds) : null;
      events.add("show:" + bounds);
    }

    @Override
    public void bringToFront() {
      events.add("bringToFront");
    }

    @Override
    public Rectangle closeAndGetBounds() {
      events.add("closeAndGetBounds");
      return nextBounds != null ? new Rectangle(nextBounds) : null;
    }

    @Override
    public void onUserClose(Runnable listener) {
      this.userCloseListener = listener;
    }

    @Override
    public void dispose() {
      disposeCalls++;
      lastDisposeOnEdt = SwingUtilities.isEventDispatchThread();
      events.add("dispose");
    }

    void triggerUserClose() {
      userCloseListener.run();
    }
  }

  private static DiagramGraph bpmnDiagram(String id, String name) {
    NodeDto start =
        new NodeDto(
            "shape-start",
            "model-start",
            "Start",
            "BPStartEvent",
            "BPStartEvent",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty());
    NodeDto task =
        new NodeDto(
            "shape-task",
            "model-task",
            "Process Order",
            "BPTask",
            "BPTask",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty());
    EdgeDto incomingToStart =
        new EdgeDto(
            "edge-1",
            "rel-1",
            "",
            "BPSequenceFlow",
            "BPSequenceFlow",
            "shape-task",
            "shape-start",
            Optional.empty());
    return new DiagramGraph(
        id, name, "BusinessProcessDiagram", "", List.of(start, task), List.of(incomingToStart));
  }

  private static VpGateway stubGateway(Map<String, DiagramGraph> diagrams) {
    return new VpGateway() {
      @Override
      public HealthStatus getHealth() {
        return new HealthStatus("ok", true, "TestProject");
      }

      @Override
      public List<DiagramSummary> listDiagrams() {
        return List.of();
      }

      @Override
      public Optional<DiagramGraph> getDiagram(
          String diagramId, boolean includeBounds, boolean includeDocs) {
        return Optional.ofNullable(diagrams.get(diagramId));
      }

      @Override
      public Optional<DiagramGraph> getActiveDiagram(boolean includeBounds, boolean includeDocs) {
        return diagrams.values().stream().findFirst();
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

  private static DiagramNavigator stubNavigator(
      Map<String, DiagramGraph> graphs, List<String> calls) {
    IDiagramElement elem =
        (IDiagramElement)
            Proxy.newProxyInstance(
                IDiagramElement.class.getClassLoader(),
                new Class<?>[] {IDiagramElement.class},
                (proxy, method, args) -> "getId".equals(method.getName()) ? "shape-start" : null);
    IProject project =
        (IProject)
            Proxy.newProxyInstance(
                IProject.class.getClassLoader(),
                new Class<?>[] {IProject.class},
                (proxy, method, args) -> {
                  String id = String.valueOf(args[0]);
                  if (!graphs.containsKey(id)) {
                    return null;
                  }
                  return (IDiagramUIModel)
                      Proxy.newProxyInstance(
                          IDiagramUIModel.class.getClassLoader(),
                          new Class<?>[] {IDiagramUIModel.class},
                          (p, m, a) -> {
                            switch (m.getName()) {
                              case "getId":
                                return id;
                              case "getDiagramElementById":
                                return elem;
                              case "toDiagramElementArray":
                                return new IDiagramElement[] {elem};
                              default:
                                return null;
                            }
                          });
                });
    DiagramManager dm =
        (DiagramManager)
            Proxy.newProxyInstance(
                DiagramManager.class.getClassLoader(),
                new Class<?>[] {DiagramManager.class},
                (proxy, method, args) -> {
                  if ("clearHighlightAsAnimation".equals(method.getName())) {
                    calls.add("clearHighlightAsAnimation:" + ((IDiagramUIModel) args[0]).getId());
                  } else if ("highlight".equals(method.getName())) {
                    calls.add("highlight:" + ((IDiagramElement) args[0]).getId());
                  }
                  return null;
                });
    return new DiagramNavigator(() -> project, () -> dm);
  }
}
