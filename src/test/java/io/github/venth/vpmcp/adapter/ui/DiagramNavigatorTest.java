package io.github.venth.vpmcp.adapter.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.linter.DiagramViolationDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class DiagramNavigatorTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldNavigateAndHighlightElementFoundViaDirectLookup() {
    List<String> calls = new ArrayList<>();
    IDiagramElement shape = stubDiagramElement("shape-1");
    IDiagramUIModel diagram =
        stubDiagram("diag-1", Map.of("shape-1", shape), new IDiagramElement[0]);
    IProject project = stubProject(Map.of("diag-1", diagram));
    DiagramManager diagramManager = stubDiagramManager(diagram, calls, false);

    DiagramNavigator navigator = new DiagramNavigator(() -> project, () -> diagramManager);
    DiagramViolationDto violation = elementViolation("shape-1", "OrderTask");

    DiagramNavigator.NavigationResult result = navigator.navigateToViolation("diag-1", violation);

    assertThat(result.isNavigated()).isTrue();
    assertThat(result.isElementHighlighted()).isTrue();
    assertThat(result.getStatusMessage()).contains("OrderTask");
    assertThat(calls)
        .containsExactly(
            "openDiagram:diag-1",
            "clearHighlightAsAnimation:diag-1",
            "openDiagramElement:shape-1",
            "highlight:shape-1",
            "highlightAsAnimation:shape-1");
  }

  @Test
  void shouldFallBackToLinearScanAndTolerateHighlightAnimationFailure() {
    List<String> calls = new ArrayList<>();
    IDiagramElement shape = stubDiagramElement("shape-fallback");
    IDiagramUIModel diagram =
        stubDiagram("diag-2", Map.of(), new IDiagramElement[] {stubDiagramElement("other"), shape});
    IProject project = stubProject(Map.of());
    DiagramManager diagramManager = stubDiagramManager(diagram, calls, true);

    DiagramNavigator navigator = new DiagramNavigator(() -> project, () -> diagramManager);
    DiagramViolationDto violation = elementViolation("shape-fallback", "FallbackNode");

    DiagramNavigator.NavigationResult result = navigator.navigateToViolation("diag-2", violation);

    assertThat(result.isNavigated()).isTrue();
    assertThat(result.isElementHighlighted()).isTrue();
    assertThat(calls)
        .containsExactly(
            "openDiagram:diag-2",
            "clearHighlightAsAnimation:diag-2",
            "openDiagramElement:shape-fallback",
            "highlight:shape-fallback",
            "highlightAsAnimation:failed");
  }

  @Test
  void shouldOpenDiagramGracefullyForDiagramLevelViolationWithoutElementId() {
    List<String> calls = new ArrayList<>();
    IDiagramUIModel diagram = stubDiagram("diag-3", Map.of(), new IDiagramElement[0]);
    IProject project = stubProject(Map.of("diag-3", diagram));
    DiagramManager diagramManager = stubDiagramManager(diagram, calls, false);

    DiagramNavigator navigator = new DiagramNavigator(() -> project, () -> diagramManager);
    DiagramViolationDto violation =
        DiagramViolationDto.forDiagram(
            "BPMN-003",
            ValidationSeverity.WARNING,
            "bpmn",
            "Process has no end event.",
            "Explicit end events clarify completion.",
            "Add an End Event.");

    DiagramNavigator.NavigationResult result = navigator.navigateToViolation("diag-3", violation);

    assertThat(result.isNavigated()).isTrue();
    assertThat(result.isElementHighlighted()).isFalse();
    assertThat(result.getStatusMessage()).containsIgnoringCase("diagram");
    assertThat(calls).containsExactly("openDiagram:diag-3", "clearHighlightAsAnimation:diag-3");
  }

  @Test
  void shouldSurfaceGracefulStatusWhenElementWasDeletedSinceLastLintRun() {
    List<String> calls = new ArrayList<>();
    IDiagramUIModel diagram = stubDiagram("diag-4", Map.of(), new IDiagramElement[0]);
    IProject project = stubProject(Map.of("diag-4", diagram));
    DiagramManager diagramManager = stubDiagramManager(diagram, calls, false);

    DiagramNavigator navigator = new DiagramNavigator(() -> project, () -> diagramManager);
    DiagramViolationDto violation = elementViolation("deleted-shape", "StaleTask");

    DiagramNavigator.NavigationResult result = navigator.navigateToViolation("diag-4", violation);

    assertThat(result.isNavigated()).isTrue();
    assertThat(result.isElementHighlighted()).isFalse();
    assertThat(result.getStatusMessage()).contains("StaleTask").containsIgnoringCase("Re-validate");
    assertThat(calls).containsExactly("openDiagram:diag-4", "clearHighlightAsAnimation:diag-4");
  }

  @Test
  void shouldClearHighlightAnimationForDiagram() {
    List<String> calls = new ArrayList<>();
    IDiagramUIModel diagram = stubDiagram("diag-5", Map.of(), new IDiagramElement[0]);
    IProject project = stubProject(Map.of("diag-5", diagram));
    DiagramManager diagramManager = stubDiagramManager(diagram, calls, false);

    DiagramNavigator navigator = new DiagramNavigator(() -> project, () -> diagramManager);
    DiagramNavigator.NavigationResult result = navigator.clearHighlight("diag-5");

    assertThat(result.isNavigated()).isTrue();
    assertThat(result.isElementHighlighted()).isFalse();
    assertThat(calls).containsExactly("clearHighlightAsAnimation:diag-5");
  }

  @Test
  void shouldReturnNotNavigatedWhenDiagramManagerIsNull() {
    DiagramNavigator navigator = new DiagramNavigator(() -> null, () -> null);

    DiagramNavigator.NavigationResult navResult =
        navigator.navigateToViolation("diag-1", elementViolation("shape-1", "Task"));
    assertThat(navResult.isNavigated()).isFalse();
    assertThat(navResult.isElementHighlighted()).isFalse();
    assertThat(navResult.getStatusMessage()).contains("DiagramManager");

    DiagramNavigator.NavigationResult clearResult = navigator.clearHighlight("diag-1");
    assertThat(clearResult.isNavigated()).isFalse();
    assertThat(clearResult.isElementHighlighted()).isFalse();
  }

  @Test
  void shouldReturnNotNavigatedWhenDiagramWasDeleted() {
    List<String> calls = new ArrayList<>();
    IDiagramUIModel otherActive = stubDiagram("diag-other", Map.of(), new IDiagramElement[0]);
    IProject project = stubProject(Map.of());
    DiagramManager diagramManager = stubDiagramManager(otherActive, calls, false);

    DiagramNavigator navigator = new DiagramNavigator(() -> project, () -> diagramManager);
    DiagramNavigator.NavigationResult result =
        navigator.navigateToViolation("diag-deleted", elementViolation("shape-1", "Task"));

    assertThat(result.isNavigated()).isFalse();
    assertThat(result.isElementHighlighted()).isFalse();
    assertThat(result.getStatusMessage()).containsIgnoringCase("deleted");
    assertThat(calls).isEmpty();
  }

  @Test
  void shouldFallBackToActiveDiagramWhenProjectIsNull() {
    List<String> calls = new ArrayList<>();
    IDiagramElement shape = stubDiagramElement("shape-1");
    IDiagramUIModel active =
        stubDiagram("diag-active", Map.of("shape-1", shape), new IDiagramElement[0]);
    DiagramManager diagramManager = stubDiagramManager(active, calls, false);

    DiagramNavigator navigator = new DiagramNavigator(() -> null, () -> diagramManager);
    DiagramNavigator.NavigationResult result =
        navigator.navigateToViolation("diag-active", elementViolation("shape-1", "ActiveTask"));

    assertThat(result.isNavigated()).isTrue();
    assertThat(result.isElementHighlighted()).isTrue();
    assertThat(calls)
        .containsExactly(
            "openDiagram:diag-active",
            "clearHighlightAsAnimation:diag-active",
            "openDiagramElement:shape-1",
            "highlight:shape-1",
            "highlightAsAnimation:shape-1");

    DiagramNavigator.NavigationResult missingResult =
        navigator.navigateToViolation("diag-other", elementViolation("shape-1", "ActiveTask"));
    assertThat(missingResult.isNavigated()).isFalse();
    assertThat(missingResult.isElementHighlighted()).isFalse();
  }

  @Test
  void shouldReturnFailedResultWhenVpApiThrowsRuntimeException() {
    IDiagramElement shape = stubDiagramElement("shape-1");
    IDiagramUIModel diagram =
        stubDiagram("diag-err", Map.of("shape-1", shape), new IDiagramElement[0]);
    IProject project = stubProject(Map.of("diag-err", diagram));

    DiagramManager failingOpen =
        stubFailingDiagramManager(diagram, "openDiagram", new IllegalStateException("open boom"));
    DiagramNavigator openNav = new DiagramNavigator(() -> project, () -> failingOpen);
    DiagramNavigator.NavigationResult openResult =
        openNav.navigateToViolation("diag-err", elementViolation("shape-1", "Task"));
    assertThat(openResult.isNavigated()).isFalse();
    assertThat(openResult.isElementHighlighted()).isFalse();
    assertThat(openResult.getStatusMessage()).contains("open boom");

    DiagramManager failingHighlight =
        stubFailingDiagramManager(
            diagram, "highlight", new IllegalStateException("highlight boom"));
    DiagramNavigator highlightNav = new DiagramNavigator(() -> project, () -> failingHighlight);
    DiagramNavigator.NavigationResult highlightResult =
        highlightNav.navigateToViolation("diag-err", elementViolation("shape-1", "Task"));
    assertThat(highlightResult.isNavigated()).isFalse();
    assertThat(highlightResult.isElementHighlighted()).isFalse();
    assertThat(highlightResult.getStatusMessage()).contains("highlight boom");

    IProject failingProject =
        (IProject)
            Proxy.newProxyInstance(
                IProject.class.getClassLoader(),
                new Class<?>[] {IProject.class},
                (proxy, method, args) -> {
                  throw new IllegalStateException("project boom");
                });
    DiagramManager okManager = stubDiagramManager(diagram, new ArrayList<>(), false);
    DiagramNavigator projectNav = new DiagramNavigator(() -> failingProject, () -> okManager);
    DiagramNavigator.NavigationResult projectResult =
        projectNav.navigateToViolation("diag-err", elementViolation("shape-1", "Task"));
    assertThat(projectResult.isNavigated()).isFalse();
    assertThat(projectResult.getStatusMessage()).contains("project boom");
  }

  @Test
  void shouldClearLastHighlightedDiagramAndResetTracking() {
    List<String> calls = new ArrayList<>();
    IDiagramElement shape = stubDiagramElement("shape-1");
    IDiagramUIModel diagram =
        stubDiagram("diag-track", Map.of("shape-1", shape), new IDiagramElement[0]);
    IProject project = stubProject(Map.of("diag-track", diagram));
    DiagramManager diagramManager = stubDiagramManager(diagram, calls, false);

    DiagramNavigator navigator = new DiagramNavigator(() -> project, () -> diagramManager);
    navigator.navigateToViolation("diag-track", elementViolation("shape-1", "TrackedTask"));
    calls.clear();

    navigator.clearLastHighlight();
    assertThat(calls).containsExactly("clearHighlightAsAnimation:diag-track");

    calls.clear();
    navigator.clearLastHighlight();
    assertThat(calls).isEmpty();
  }

  private static DiagramViolationDto elementViolation(String diagramElementId, String name) {
    return new DiagramViolationDto(
        "BPMN-001",
        ValidationSeverity.ERROR,
        "bpmn",
        "Invalid flow.",
        "Rationale.",
        "Suggestion.",
        diagramElementId,
        "model-1",
        name,
        "BPTask");
  }

  private static IDiagramElement stubDiagramElement(String id) {
    return (IDiagramElement)
        Proxy.newProxyInstance(
            IDiagramElement.class.getClassLoader(),
            new Class<?>[] {IDiagramElement.class},
            (proxy, method, args) -> {
              if ("getId".equals(method.getName())) {
                return id;
              }
              if ("toString".equals(method.getName())) {
                return "StubDiagramElement(" + id + ")";
              }
              throw new UnsupportedOperationException("Unexpected call: " + method.getName());
            });
  }

  private static IDiagramUIModel stubDiagram(
      String id, Map<String, IDiagramElement> byId, IDiagramElement[] allElements) {
    return (IDiagramUIModel)
        Proxy.newProxyInstance(
            IDiagramUIModel.class.getClassLoader(),
            new Class<?>[] {IDiagramUIModel.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getDiagramElementById":
                  return byId.get(String.valueOf(args[0]));
                case "toDiagramElementArray":
                  return allElements.clone();
                case "toString":
                  return "StubDiagram(" + id + ")";
                default:
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
              }
            });
  }

  private static IProject stubProject(Map<String, IDiagramUIModel> diagrams) {
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              if ("getDiagramById".equals(method.getName())) {
                return diagrams.get(String.valueOf(args[0]));
              }
              throw new UnsupportedOperationException("Unexpected call: " + method.getName());
            });
  }

  private static DiagramManager stubDiagramManager(
      IDiagramUIModel activeDiagram, List<String> calls, boolean failAnimation) {
    return (DiagramManager)
        Proxy.newProxyInstance(
            DiagramManager.class.getClassLoader(),
            new Class<?>[] {DiagramManager.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getActiveDiagram":
                  return activeDiagram;
                case "openDiagram":
                  calls.add("openDiagram:" + ((IDiagramUIModel) args[0]).getId());
                  return null;
                case "clearHighlightAsAnimation":
                  calls.add("clearHighlightAsAnimation:" + ((IDiagramUIModel) args[0]).getId());
                  return null;
                case "openDiagramElement":
                  calls.add("openDiagramElement:" + ((IDiagramElement) args[0]).getId());
                  return null;
                case "highlight":
                  calls.add("highlight:" + ((IDiagramElement) args[0]).getId());
                  return null;
                case "highlightAsAnimation":
                  if (failAnimation) {
                    calls.add("highlightAsAnimation:failed");
                    throw new IllegalStateException("Animation unsupported");
                  }
                  IDiagramElement[] elements = (IDiagramElement[]) args[0];
                  calls.add(
                      "highlightAsAnimation:" + (elements.length > 0 ? elements[0].getId() : ""));
                  return null;
                default:
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
              }
            });
  }

  private static DiagramManager stubFailingDiagramManager(
      IDiagramUIModel activeDiagram, String failingMethod, RuntimeException exceptionToThrow) {
    return (DiagramManager)
        Proxy.newProxyInstance(
            DiagramManager.class.getClassLoader(),
            new Class<?>[] {DiagramManager.class},
            (proxy, method, args) -> {
              if (failingMethod.equals(method.getName())) {
                throw exceptionToThrow;
              }
              switch (method.getName()) {
                case "getActiveDiagram":
                  return activeDiagram;
                case "openDiagram":
                case "clearHighlightAsAnimation":
                case "openDiagramElement":
                case "highlight":
                case "highlightAsAnimation":
                  return null;
                default:
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
              }
            });
  }
}
