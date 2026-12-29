package io.github.venth.vpmcp.adapter.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ViewManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IProject;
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
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JSplitPane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LintResultsViewTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void severityComboChangeShouldRevalidateAndRefilterDeterministically() {
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-1", "OrderProcess");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-1", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-1", diagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto initial =
        service.lintDiagram("diag-1", ValidationSeverity.INFO).orElseThrow();
    int initialCount = initial.getViolations().size();
    assertThat(initialCount).isGreaterThan(1);

    view.displayResult(initial, ValidationSeverity.INFO);
    assertThat(view.getTableRowCount()).isEqualTo(initialCount);
    assertThat(navCalls).isEmpty();

    // Switch combo from Info (0) to Error (2): only ERROR violations remain.
    view.selectSeverityIndex(2);
    DiagramValidationResultDto errorOnly =
        service.lintDiagram("diag-1", ValidationSeverity.ERROR).orElseThrow();
    assertThat(view.getTableRowCount()).isEqualTo(errorOnly.getViolations().size());
    assertThat(view.getTableRowCount()).isLessThan(initialCount);
    assertThat(view.getFooterStatusText()).isEqualTo("Re-validated diagram.");
    assertThat(navCalls).containsExactly("clearHighlightAsAnimation:diag-1");
  }

  @Test
  void displayResultRefreshShouldSuppressSpuriousNavigationViaUpdatingUiGuard() {
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-1", "OrderProcess");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-1", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-1", diagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto result =
        service.lintDiagram("diag-1", ValidationSeverity.INFO).orElseThrow();

    view.displayResult(result, ValidationSeverity.INFO);

    assertThat(view.getSelectedTableRow()).isEqualTo(0);
    assertThat(view.getDetailsText()).contains(result.getViolations().get(0).getRuleId());
    assertThat(navCalls).isEmpty();
  }

  @Test
  void shouldShowCleanStateTextWhenZeroViolationsMatch() {
    DiagramGraph validDiagram = validClassDiagram("diag-clean", "CleanModel");
    List<String> navCalls = new ArrayList<>();
    LintUiService service =
        new LintUiService(() -> stubGateway(Map.of("diag-clean", validDiagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-clean", validDiagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto result =
        service.lintDiagram("diag-clean", ValidationSeverity.INFO).orElseThrow();
    assertThat(result.getViolations()).isEmpty();

    view.displayResult(result, ValidationSeverity.INFO);

    assertThat(view.getTableRowCount()).isZero();
    assertThat(view.getStatusBadgeText()).isEqualTo("Valid");
    assertThat(view.getSummaryText()).isEqualTo("0E / 0W / 0I");
    assertThat(view.getSplitOrientation()).isEqualTo(JSplitPane.HORIZONTAL_SPLIT);
    assertThat(view.getDetailsText()).contains("No notation violations found");
    assertThat(view.getFooterStatusText()).isEqualTo("Validation complete.");
  }

  @Test
  void shouldShowDeletedDiagramStatusOnRevalidate() {
    Map<String, DiagramGraph> graphs = new LinkedHashMap<>();
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-del", "Ephemeral");
    graphs.put("diag-del", diagram);

    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(graphs));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-del", diagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    view.displayResult(
        service.lintDiagram("diag-del", ValidationSeverity.INFO).orElseThrow(),
        ValidationSeverity.INFO);

    graphs.remove("diag-del");
    view.revalidateCurrentDiagram();

    assertThat(view.getFooterStatusText()).contains("no longer available");
  }

  @Test
  void runtimeExceptionsFromValidationOrNavigationShouldSurfaceErrorsWithoutEscaping() {
    AtomicBoolean failLint = new AtomicBoolean(true);
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-ex", "Faulty");
    LintUiService service =
        new LintUiService(
            () ->
                new VpGateway() {
                  @Override
                  public HealthStatus getHealth() {
                    return new HealthStatus("ok", true, "Test");
                  }

                  @Override
                  public List<DiagramSummary> listDiagrams() {
                    return List.of();
                  }

                  @Override
                  public Optional<DiagramGraph> getDiagram(
                      String diagramId, boolean includeBounds, boolean includeDocs) {
                    if (failLint.get()) {
                      throw new IllegalStateException("gateway lint boom");
                    }
                    return Optional.of(diagram);
                  }

                  @Override
                  public Optional<DiagramGraph> getActiveDiagram(
                      boolean includeBounds, boolean includeDocs) {
                    if (failLint.get()) {
                      throw new IllegalStateException("active lint boom");
                    }
                    return Optional.of(diagram);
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
                });

    DiagramNavigator failingNavigator =
        new DiagramNavigator(
            () -> {
              throw new IllegalStateException("project lookup boom");
            },
            () ->
                (DiagramManager)
                    Proxy.newProxyInstance(
                        DiagramManager.class.getClassLoader(),
                        new Class<?>[] {DiagramManager.class},
                        (proxy, method, args) -> {
                          throw new IllegalStateException("vp nav boom");
                        }));

    List<String> infoMessages = new ArrayList<>();
    LintResultsView view = new LintResultsView(service, failingNavigator, infoMessages::add);

    assertThatCode(() -> view.runActiveDiagramValidation(() -> {})).doesNotThrowAnyException();
    assertThat(infoMessages).hasSize(1);
    assertThat(infoMessages.get(0)).contains("active lint boom");

    assertThatCode(() -> view.runDiagramValidation("diag-ex", () -> {})).doesNotThrowAnyException();
    assertThat(infoMessages).hasSize(2);
    assertThat(infoMessages.get(1)).contains("gateway lint boom");

    // Load a result, then verify revalidate, row navigation, and clearHighlight all stay safe.
    failLint.set(false);
    view.runDiagramValidation("diag-ex", () -> {});
    failLint.set(true);

    assertThatCode(view::revalidateCurrentDiagram).doesNotThrowAnyException();
    assertThat(view.getFooterStatusText()).contains("gateway lint boom");

    assertThatCode(() -> view.dispatchTableMouseClick(0)).doesNotThrowAnyException();
    assertThat(view.getFooterStatusText()).contains("project lookup boom");

    assertThatCode(view::clearCurrentHighlight).doesNotThrowAnyException();
    assertThat(view.getFooterStatusText()).contains("project lookup boom");
  }

  @Test
  void switchingDiagramsAndUnloadShouldClearPreviousHighlight() {
    DiagramGraph diag1 = mixedSeverityBpmnDiagram("diag-1", "First");
    DiagramGraph diag2 = mixedSeverityBpmnDiagram("diag-2", "Second");
    Map<String, DiagramGraph> diagrams = Map.of("diag-1", diag1, "diag-2", diag2);

    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(diagrams));
    DiagramNavigator navigator = navigatorForDiagrams(diagrams, navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto res1 =
        service.lintDiagram("diag-1", ValidationSeverity.INFO).orElseThrow();
    DiagramValidationResultDto res2 =
        service.lintDiagram("diag-2", ValidationSeverity.INFO).orElseThrow();

    view.displayResult(res1, ValidationSeverity.INFO);
    // Click row 0 on diag-1 so it gets highlighted and tracked.
    view.dispatchTableMouseClick(0);
    assertThat(navCalls).anyMatch(call -> call.startsWith("highlight:"));
    navCalls.clear();

    // Switching to diag-2 must clear diag-1's highlight before overwriting currentDiagramId.
    view.displayResult(res2, ValidationSeverity.INFO);
    assertThat(navCalls).containsExactly("clearHighlightAsAnimation:diag-1");

    // Highlight row 0 on diag-2, then simulate unload.
    navCalls.clear();
    view.dispatchTableMouseClick(0);
    assertThat(navCalls).anyMatch(call -> call.startsWith("highlight:"));

    navCalls.clear();
    view.clearLastHighlightOnUnload();
    assertThat(navCalls).containsExactly("clearHighlightAsAnimation:diag-2");
  }

  @Test
  void singleClickingPreselectedRowZeroShouldNavigateWithoutDoubleFiringOnRowSwitch() {
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-click", "ClickTest");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-click", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-click", diagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto result =
        service.lintDiagram("diag-click", ValidationSeverity.INFO).orElseThrow();
    assertThat(result.getViolations().size()).isGreaterThanOrEqualTo(2);

    view.displayResult(result, ValidationSeverity.INFO);
    assertThat(view.getSelectedTableRow()).isEqualTo(0);
    assertThat(navCalls).isEmpty();

    // Single-clicking already pre-selected row 0 triggers navigation exactly once.
    view.dispatchTableMouseClick(0);
    long openCallsAfterRow0 = navCalls.stream().filter(c -> c.startsWith("openDiagram:")).count();
    assertThat(openCallsAfterRow0).isEqualTo(1);

    // Single-clicking row 1 switches selection and triggers navigation exactly once (no double).
    navCalls.clear();
    view.dispatchTableMouseClick(1);
    assertThat(view.getSelectedTableRow()).isEqualTo(1);
    long openCallsAfterRow1 = navCalls.stream().filter(c -> c.startsWith("openDiagram:")).count();
    assertThat(openCallsAfterRow1).isEqualTo(1);

    // Re-clicking already-selected row 1 re-navigates once.
    navCalls.clear();
    view.dispatchTableMouseClick(1);
    long openCallsAfterReclickRow1 =
        navCalls.stream().filter(c -> c.startsWith("openDiagram:")).count();
    assertThat(openCallsAfterReclickRow1).isEqualTo(1);
  }

  @Test
  void closeButtonShouldClearLastHighlightAndInvokeCloseAction() {
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-close", "CloseTest");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-close", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-close", diagram), navCalls);

    AtomicInteger closeInvocations = new AtomicInteger();
    LintResultsView view =
        new LintResultsView(service, navigator, msg -> {}, closeInvocations::incrementAndGet);

    DiagramValidationResultDto result =
        service.lintDiagram("diag-close", ValidationSeverity.INFO).orElseThrow();
    view.displayResult(result, ValidationSeverity.INFO);
    view.dispatchTableMouseClick(0);
    assertThat(navCalls).anyMatch(call -> call.startsWith("highlight:"));

    navCalls.clear();
    view.clickCloseButton();

    assertThat(navCalls).containsExactly("clearHighlightAsAnimation:diag-close");
    assertThat(closeInvocations.get()).isEqualTo(1);
  }

  @Test
  void revalidatingSameDiagramShouldClearPreviousHighlight() {
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-same", "SameDiagram");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-same", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-same", diagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto res =
        service.lintDiagram("diag-same", ValidationSeverity.INFO).orElseThrow();

    view.displayResult(res, ValidationSeverity.INFO);
    view.dispatchTableMouseClick(0);
    assertThat(navCalls).anyMatch(call -> call.startsWith("highlight:"));

    navCalls.clear();
    view.displayResult(res, ValidationSeverity.INFO);
    assertThat(navCalls).containsExactly("clearHighlightAsAnimation:diag-same");
  }

  @Test
  void nonModalNoticeShouldUseViewManagerShowMessageAndNeverShowMessageDialog() {
    List<String> messages = new ArrayList<>();
    ViewManager viewManager =
        (ViewManager)
            Proxy.newProxyInstance(
                ViewManager.class.getClassLoader(),
                new Class<?>[] {ViewManager.class},
                (proxy, method, args) -> {
                  if ("showMessage".equals(method.getName())) {
                    messages.add(String.valueOf(args[0]) + "|" + String.valueOf(args[1]));
                    return null;
                  }
                  if ("showMessageDialog".equals(method.getName())) {
                    throw new AssertionError("Modal showMessageDialog must never be called");
                  }
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
                });

    VpMessagePaneHost.showNonModalNotice(viewManager, "No active diagram is open.");
    assertThat(messages)
        .containsExactly("No active diagram is open.|" + LintResultsView.PANE_TITLE);
  }

  @Test
  void dockToggleButtonShouldSwitchLabelTooltipAndInvokeCallback() {
    DiagramGraph diagram = validClassDiagram("diag-toggle", "ToggleTest");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-toggle", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-toggle", diagram), navCalls);

    AtomicInteger toggleCount = new AtomicInteger();
    LintResultsView view =
        new LintResultsView(service, navigator, msg -> {}, () -> {}, toggleCount::incrementAndGet);

    assertThat(view.getDockToggleButtonText()).isEqualTo("Undock");
    assertThat(view.getDockToggleButtonTooltip()).contains("separate window");
    assertThat(view.isCloseButtonVisible()).isTrue();

    view.setUndocked(true);
    assertThat(view.getDockToggleButtonText()).isEqualTo("Dock");
    assertThat(view.getDockToggleButtonTooltip()).contains("Message Pane");
    assertThat(view.isCloseButtonVisible()).isFalse();

    view.clickDockToggleButton();
    assertThat(toggleCount.get()).isEqualTo(1);

    view.setUndocked(false);
    assertThat(view.getDockToggleButtonText()).isEqualTo("Undock");
    assertThat(view.isCloseButtonVisible()).isTrue();
  }

  @Test
  void narrowHeaderLayoutShouldShrinkDiagramTitleWithoutOverlappingActionButtons() {
    String longName =
        "VeryLongEnterpriseOrderFulfillmentAndInvoiceReconciliationBusinessProcessDiagram";
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-long", longName);
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-long", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-long", diagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto result =
        service.lintDiagram("diag-long", ValidationSeverity.INFO).orElseThrow();
    view.displayResult(result, ValidationSeverity.INFO);
    view.setUndocked(true);

    int preferredTitleWidth = view.getDiagramLabelPreferredWidth();
    view.getRootComponent().setSize(640, 320);
    doLayoutRecursively(view.getRootComponent());

    Rectangle statusBounds = view.getHeaderStatusBounds();
    Rectangle controlsBounds = view.getHeaderControlsBounds();
    Rectangle titleBounds = view.getDiagramLabelBounds();

    assertThat(statusBounds.x + statusBounds.width).isLessThanOrEqualTo(controlsBounds.x);
    assertThat(titleBounds.width).isLessThan(preferredTitleWidth);
  }

  private static void doLayoutRecursively(Container container) {
    container.doLayout();
    for (Component child : container.getComponents()) {
      if (child instanceof Container) {
        doLayoutRecursively((Container) child);
      }
    }
  }

  @Test
  void throwingDockActionShouldReportDockingSpecificErrorWithoutMaskingValidation() {
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-dock", "DockTest");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-dock", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-dock", diagram), navCalls);

    List<String> infoMessages = new ArrayList<>();
    LintResultsView view = new LintResultsView(service, navigator, infoMessages::add);

    assertThatCode(
            () ->
                view.runDiagramValidation(
                    "diag-dock",
                    () -> {
                      throw new IllegalStateException("dock boom");
                    }))
        .doesNotThrowAnyException();

    assertThat(view.getTableRowCount()).isGreaterThan(0);
    assertThat(infoMessages).hasSize(1);
    assertThat(infoMessages.get(0))
        .contains("Could not dock linter results pane")
        .contains("dock boom")
        .doesNotContain("Could not validate");
    assertThat(view.getFooterStatusText())
        .contains("Could not dock linter results pane")
        .contains("dock boom");
  }

  @Test
  void arrowKeySelectionShouldUpdateDetailsOnlyAndEnterShouldNavigate() {
    DiagramGraph diagram = mixedSeverityBpmnDiagram("diag-kbd", "KeyboardTest");
    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(Map.of("diag-kbd", diagram)));
    DiagramNavigator navigator = navigatorForDiagrams(Map.of("diag-kbd", diagram), navCalls);

    LintResultsView view = new LintResultsView(service, navigator, msg -> {});
    DiagramValidationResultDto result =
        service.lintDiagram("diag-kbd", ValidationSeverity.INFO).orElseThrow();
    assertThat(result.getViolations().size()).isGreaterThanOrEqualTo(2);

    view.displayResult(result, ValidationSeverity.INFO);
    assertThat(view.getSelectedTableRow()).isEqualTo(0);
    assertThat(navCalls).isEmpty();

    // Moving table selection via keyboard arrow keys updates details without navigating.
    view.selectTableRow(1);
    assertThat(view.getSelectedTableRow()).isEqualTo(1);
    assertThat(view.getDetailsText()).contains(result.getViolations().get(1).getRuleId());
    assertThat(navCalls).isEmpty();

    // Pressing Enter navigates to and highlights the selected row without advancing selection.
    view.triggerTableEnterKey();
    assertThat(view.getSelectedTableRow()).isEqualTo(1);
    assertThat(navCalls).anyMatch(c -> c.startsWith("openDiagram:"));
  }

  @Test
  void prevAndNextButtonsShouldEnableOnlyForMultipleRowsAndNavigateWithWrapAround() {
    DiagramGraph clean = validClassDiagram("diag-clean", "Clean");
    DiagramGraph single = singleViolationClassDiagram("diag-one", "Single");
    DiagramGraph multi = mixedSeverityBpmnDiagram("diag-multi", "Multi");
    Map<String, DiagramGraph> diagrams =
        Map.of("diag-clean", clean, "diag-one", single, "diag-multi", multi);

    List<String> navCalls = new ArrayList<>();
    LintUiService service = new LintUiService(() -> stubGateway(diagrams));
    DiagramNavigator navigator = navigatorForDiagrams(diagrams, navCalls);
    LintResultsView view = new LintResultsView(service, navigator, msg -> {});

    // 0 rows -> both disabled.
    view.displayResult(
        service.lintDiagram("diag-clean", ValidationSeverity.INFO).orElseThrow(),
        ValidationSeverity.INFO);
    assertThat(view.isPrevButtonEnabled()).isFalse();
    assertThat(view.isNextButtonEnabled()).isFalse();

    // 1 row -> both disabled.
    DiagramValidationResultDto singleRes =
        service.lintDiagram("diag-one", ValidationSeverity.INFO).orElseThrow();
    assertThat(singleRes.getViolations()).hasSize(1);
    view.displayResult(singleRes, ValidationSeverity.INFO);
    assertThat(view.isPrevButtonEnabled()).isFalse();
    assertThat(view.isNextButtonEnabled()).isFalse();

    // >= 2 rows -> both enabled; clicking Next/Prev moves selection, updates details, and
    // navigates.
    DiagramValidationResultDto multiRes =
        service.lintDiagram("diag-multi", ValidationSeverity.INFO).orElseThrow();
    int total = multiRes.getViolations().size();
    assertThat(total).isGreaterThanOrEqualTo(2);
    view.displayResult(multiRes, ValidationSeverity.INFO);
    assertThat(view.isPrevButtonEnabled()).isTrue();
    assertThat(view.isNextButtonEnabled()).isTrue();
    assertThat(view.getSelectedTableRow()).isEqualTo(0);

    navCalls.clear();
    view.clickNextButton();
    assertThat(view.getSelectedTableRow()).isEqualTo(1);
    assertThat(view.getDetailsText()).contains(multiRes.getViolations().get(1).getRuleId());
    assertThat(navCalls).anyMatch(c -> c.startsWith("openDiagram:"));

    navCalls.clear();
    view.clickPrevButton();
    assertThat(view.getSelectedTableRow()).isEqualTo(0);
    assertThat(view.getDetailsText()).contains(multiRes.getViolations().get(0).getRuleId());
    assertThat(navCalls).anyMatch(c -> c.startsWith("openDiagram:"));

    // Wrap around backwards from row 0 -> last row.
    navCalls.clear();
    view.clickPrevButton();
    assertThat(view.getSelectedTableRow()).isEqualTo(total - 1);
    assertThat(navCalls).anyMatch(c -> c.startsWith("openDiagram:"));

    // Wrap around forwards from last row -> row 0.
    navCalls.clear();
    view.clickNextButton();
    assertThat(view.getSelectedTableRow()).isEqualTo(0);
    assertThat(navCalls).anyMatch(c -> c.startsWith("openDiagram:"));
  }

  private static DiagramGraph singleViolationClassDiagram(String id, String name) {
    NodeDto unnamed =
        new NodeDto(
            "shape-unnamed",
            "model-unnamed",
            "",
            "Class",
            "Class",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty());
    return new DiagramGraph(id, name, "ClassDiagram", "", List.of(unnamed), List.of());
  }

  private static DiagramGraph mixedSeverityBpmnDiagram(String id, String name) {
    // Produces at least one ERROR (StartEvent with incoming flow) and one WARNING (missing End).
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

  private static DiagramGraph validClassDiagram(String id, String name) {
    NodeDto classA =
        new NodeDto(
            "shape-a",
            "model-a",
            "OrderService",
            "Class",
            "Class",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty());
    NodeDto ifaceB =
        new NodeDto(
            "shape-b",
            "model-b",
            "PaymentPort",
            "Class",
            "Class",
            "",
            List.of("Interface"),
            Optional.empty(),
            Optional.empty());
    EdgeDto realization =
        new EdgeDto(
            "edge-1",
            "rel-1",
            "",
            "Realization",
            "Realization",
            "shape-a",
            "shape-b",
            Optional.empty());
    return new DiagramGraph(
        id, name, "ClassDiagram", "", List.of(classA, ifaceB), List.of(realization));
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

  private static DiagramNavigator navigatorForDiagrams(
      Map<String, DiagramGraph> graphs, List<String> calls) {
    Map<String, IDiagramUIModel> uiModels = new LinkedHashMap<>();
    AtomicReference<IDiagramUIModel> active = new AtomicReference<>();
    for (Map.Entry<String, DiagramGraph> entry : graphs.entrySet()) {
      Map<String, IDiagramElement> elements = new LinkedHashMap<>();
      for (NodeDto node : entry.getValue().getNodes()) {
        elements.put(node.getId(), stubDiagramElement(node.getId()));
      }
      for (EdgeDto edge : entry.getValue().getEdges()) {
        elements.put(edge.getId(), stubDiagramElement(edge.getId()));
      }
      IDiagramUIModel model = stubDiagram(entry.getKey(), elements);
      uiModels.put(entry.getKey(), model);
      active.compareAndSet(null, model);
    }

    IProject project =
        (IProject)
            Proxy.newProxyInstance(
                IProject.class.getClassLoader(),
                new Class<?>[] {IProject.class},
                (proxy, method, args) -> {
                  if ("getDiagramById".equals(method.getName())) {
                    return uiModels.get(String.valueOf(args[0]));
                  }
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
                });

    DiagramManager diagramManager =
        (DiagramManager)
            Proxy.newProxyInstance(
                DiagramManager.class.getClassLoader(),
                new Class<?>[] {DiagramManager.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getActiveDiagram":
                      return active.get();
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
                      IDiagramElement[] arr = (IDiagramElement[]) args[0];
                      calls.add("highlightAsAnimation:" + (arr.length > 0 ? arr[0].getId() : ""));
                      return null;
                    default:
                      throw new UnsupportedOperationException(
                          "Unexpected call: " + method.getName());
                  }
                });

    return new DiagramNavigator(() -> project, () -> diagramManager);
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

  private static IDiagramUIModel stubDiagram(String id, Map<String, IDiagramElement> byId) {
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
                  return byId.values().toArray(new IDiagramElement[0]);
                case "toString":
                  return "StubDiagram(" + id + ")";
                default:
                  throw new UnsupportedOperationException("Unexpected call: " + method.getName());
              }
            });
  }
}
