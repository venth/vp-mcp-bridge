package io.github.venth.vpmcp.adapter.ui;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import io.github.venth.vpmcp.domain.linter.DiagramViolationDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import io.github.venth.vpmcp.ports.VpGateway;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LintUiServiceAndTableModelTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldLintActiveDiagramAndFilterBySeverity() {
    DiagramGraph flawedClassDiagram = flawedClassDiagram("diag-1", "OrderModel");
    LintUiService service = new LintUiService(() -> stubGateway(flawedClassDiagram));

    DiagramValidationResultDto infoResult =
        service.lintActiveDiagram(ValidationSeverity.INFO).orElseThrow();
    assertThat(infoResult.getDiagramId()).isEqualTo("diag-1");
    assertThat(infoResult.getDiagramName()).isEqualTo("OrderModel");
    assertThat(infoResult.isValid()).isFalse();
    assertThat(infoResult.getSummary().getErrorCount()).isGreaterThanOrEqualTo(1);
    assertThat(LintUiService.formatStatusBadge(infoResult)).isEqualTo("Invalid");
    assertThat(LintUiService.formatSummaryCounts(infoResult))
        .isEqualTo(
            infoResult.getSummary().getErrorCount()
                + "E / "
                + infoResult.getSummary().getWarningCount()
                + "W / "
                + infoResult.getSummary().getInfoCount()
                + "I");

    DiagramValidationResultDto errorOnly =
        service.lintDiagram("diag-1", ValidationSeverity.ERROR).orElseThrow();
    assertThat(errorOnly.getViolations())
        .isNotEmpty()
        .allSatisfy(v -> assertThat(v.getSeverityLevel()).isEqualTo(ValidationSeverity.ERROR));

    assertThat(service.lintDiagram("unknown-id", ValidationSeverity.INFO)).isEmpty();
    assertThat(service.lintDiagram("   ", ValidationSeverity.INFO)).isEmpty();
  }

  @Test
  void shouldFormatValidAndCleanStateAndRevalidateAfterFix() {
    AtomicReference<DiagramGraph> currentGraph =
        new AtomicReference<>(flawedClassDiagram("diag-2", "Domain"));
    LintUiService service = new LintUiService(() -> stubGateway(currentGraph::get));

    DiagramValidationResultDto beforeFix =
        service.lintDiagram("diag-2", ValidationSeverity.INFO).orElseThrow();
    assertThat(beforeFix.isValid()).isFalse();

    currentGraph.set(validClassDiagram("diag-2", "Domain"));
    DiagramValidationResultDto afterFix =
        service.lintDiagram("diag-2", ValidationSeverity.INFO).orElseThrow();
    assertThat(afterFix.isValid()).isTrue();
    assertThat(afterFix.getViolations()).isEmpty();
    assertThat(LintUiService.formatStatusBadge(afterFix)).isEqualTo("Valid");
    assertThat(LintUiService.formatCleanStateDetails(afterFix, ValidationSeverity.INFO))
        .contains("No notation violations found");
  }

  @Test
  void shouldFormatViolationDetailsWithMessageWhyAndSuggestion() {
    DiagramViolationDto violation =
        new DiagramViolationDto(
            "UML-CLS-002",
            ValidationSeverity.ERROR,
            "class",
            "Realization must target an Interface.",
            "UML Realization expresses interface implementation, not concrete inheritance.",
            "Mark the target as an Interface or use Generalization instead.",
            "edge-1",
            "rel-1",
            "implements",
            "Realization");

    String details = LintUiService.formatViolationDetails(violation);
    assertThat(details)
        .contains("UML-CLS-002")
        .contains("ERROR")
        .contains("implements")
        .contains("Message:")
        .contains("Realization must target an Interface.")
        .contains("Why (Rationale):")
        .contains("UML Realization expresses interface implementation")
        .contains("Suggestion:")
        .contains("Mark the target as an Interface");
  }

  @Test
  void tableModelShouldRenderColumnsReadOnlyAndHandleDiagramLevelViolations() {
    LintResultsTableModel model = new LintResultsTableModel();
    AtomicInteger changeEvents = new AtomicInteger();
    model.addTableModelListener(e -> changeEvents.incrementAndGet());

    assertThat(model.getColumnCount()).isEqualTo(5);
    assertThat(model.getColumnName(0)).isEqualTo("Severity");
    assertThat(model.getColumnName(1)).isEqualTo("Rule ID");
    assertThat(model.getColumnName(2)).isEqualTo("Element");
    assertThat(model.getColumnName(3)).isEqualTo("Type");
    assertThat(model.getColumnName(4)).isEqualTo("Message");
    assertThat(model.getRowCount()).isZero();
    assertThat(model.getViolationAt(0)).isEmpty();

    DiagramViolationDto elementViolation =
        new DiagramViolationDto(
            "BPMN-001",
            ValidationSeverity.ERROR,
            "bpmn",
            "Start event cannot have incoming sequence flow.",
            "Start events initiate process instances.",
            "Remove the incoming SequenceFlow.",
            "shape-1",
            "model-1",
            "Order Received",
            "BPStartEvent");
    DiagramViolationDto unnamedElementViolation =
        new DiagramViolationDto(
            "BPMN-006",
            ValidationSeverity.INFO,
            "bpmn",
            "Gateway should have a clear decision label.",
            "Unnamed gateways are harder to read.",
            "Name the gateway with a short question.",
            "shape-2",
            "model-2",
            "   ",
            "BPGateway");
    DiagramViolationDto diagramViolation =
        DiagramViolationDto.forDiagram(
            "BPMN-003",
            ValidationSeverity.WARNING,
            "bpmn",
            "Process has no end event.",
            "Explicit end events clarify process completion.",
            "Add at least one End Event.");

    model.setViolations(List.of(elementViolation, unnamedElementViolation, diagramViolation));

    assertThat(changeEvents.get()).isEqualTo(1);
    assertThat(model.getRowCount()).isEqualTo(3);
    assertThat(model.isCellEditable(0, 0)).isFalse();
    assertThat(model.isCellEditable(2, 4)).isFalse();

    assertThat(model.getValueAt(0, 0)).isEqualTo("ERROR");
    assertThat(model.getValueAt(0, 1)).isEqualTo("BPMN-001");
    assertThat(model.getValueAt(0, 2)).isEqualTo("Order Received");
    assertThat(model.getValueAt(0, 3)).isEqualTo("BPStartEvent");
    assertThat(model.getValueAt(0, 4)).isEqualTo("Start event cannot have incoming sequence flow.");

    assertThat(model.getValueAt(1, 0)).isEqualTo("INFO");
    assertThat(model.getValueAt(1, 1)).isEqualTo("BPMN-006");
    assertThat(model.getValueAt(1, 2)).isEqualTo("(unnamed)");
    assertThat(model.getValueAt(1, 3)).isEqualTo("BPGateway");
    assertThat(LintUiService.formatViolationDetails(unnamedElementViolation))
        .contains("(unnamed) [BPGateway]");

    assertThat(model.getValueAt(2, 0)).isEqualTo("WARNING");
    assertThat(model.getValueAt(2, 1)).isEqualTo("BPMN-003");
    assertThat(model.getValueAt(2, 2)).isEqualTo("(diagram)");
    assertThat(model.getValueAt(2, 3)).isEqualTo("Diagram");
    assertThat(model.getValueAt(2, 4)).isEqualTo("Process has no end event.");

    assertThat(model.getViolationAt(0)).contains(elementViolation);
    assertThat(model.getViolationAt(1)).contains(unnamedElementViolation);
    assertThat(model.getViolationAt(2)).contains(diagramViolation);
    assertThat(model.getViolationAt(-1)).isEmpty();
    assertThat(model.getViolationAt(3)).isEmpty();
  }

  private static DiagramGraph flawedClassDiagram(String id, String name) {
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
    NodeDto classB =
        new NodeDto(
            "shape-b",
            "model-b",
            "PaymentService",
            "Class",
            "Class",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty());
    EdgeDto genAB =
        new EdgeDto(
            "edge-1",
            "rel-1",
            "",
            "Generalization",
            "Generalization",
            "shape-a",
            "shape-b",
            Optional.empty());
    EdgeDto genBA =
        new EdgeDto(
            "edge-2",
            "rel-2",
            "",
            "Generalization",
            "Generalization",
            "shape-b",
            "shape-a",
            Optional.empty());
    EdgeDto realizationToConcrete =
        new EdgeDto(
            "edge-3",
            "rel-3",
            "",
            "Realization",
            "Realization",
            "shape-a",
            "shape-b",
            Optional.empty());
    return new DiagramGraph(
        id,
        name,
        "ClassDiagram",
        "",
        List.of(classA, classB),
        List.of(genAB, genBA, realizationToConcrete));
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
    EdgeDto realizationToIface =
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
        id, name, "ClassDiagram", "", List.of(classA, ifaceB), List.of(realizationToIface));
  }

  private static VpGateway stubGateway(DiagramGraph graph) {
    return stubGateway(() -> graph);
  }

  private static VpGateway stubGateway(java.util.function.Supplier<DiagramGraph> graphSupplier) {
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
        DiagramGraph graph = graphSupplier.get();
        if (graph != null && graph.getId().equals(diagramId)) {
          return Optional.of(graph);
        }
        return Optional.empty();
      }

      @Override
      public Optional<DiagramGraph> getActiveDiagram(boolean includeBounds, boolean includeDocs) {
        return Optional.ofNullable(graphSupplier.get());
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
}
