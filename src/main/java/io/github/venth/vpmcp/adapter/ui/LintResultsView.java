package io.github.venth.vpmcp.adapter.ui;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.ViewManager;
import io.github.venth.vpmcp.adapter.VpPluginRuntime;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import io.github.venth.vpmcp.domain.linter.DiagramViolationDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * Non-blocking Visual Paradigm bottom message pane displaying deterministic linter violations,
 * inline rationales/suggestions, and click-to-highlight navigation. Uses composition over
 * inheritance to keep Swing components cleanly encapsulated and SpotBugs-compliant.
 */
public final class LintResultsView {

  public static final String PANE_ID = "io.github.venth.vpmcp.linter.pane";
  public static final String PANE_TITLE = "VP MCP Linter";

  private static final Color COLOR_VALID = new Color(0x1B, 0x6E, 0x2D);
  private static final Color COLOR_ERROR = new Color(0xB0, 0x00, 0x20);
  private static final Color COLOR_WARNING = new Color(0x9A, 0x5B, 0x00);
  private static final Color COLOR_INFO = new Color(0x2B, 0x5C, 0x8F);

  private static final Object SESSION_LOCK = new Object();
  private static LintResultsView activeView;

  private final LintUiService lintService;
  private final DiagramNavigator navigator;
  private final Consumer<String> infoNotifier;
  private final Runnable closePaneAction;
  private final LintResultsTableModel tableModel;

  private final JPanel rootPanel;
  private final JLabel diagramLabel;
  private final JLabel statusBadgeLabel;
  private final JLabel summaryLabel;
  private final JComboBox<SeverityChoice> severityCombo;
  private final JButton closeButton;
  private final JSplitPane splitPane;
  private final JTable table;
  private final MouseAdapter tableMouseAdapter;
  private final JTextArea detailsArea;
  private final JLabel footerStatusLabel;

  private String currentDiagramId;
  private ValidationSeverity currentMinSeverity = ValidationSeverity.INFO;
  private boolean updatingUi;
  private int lastSelectedRow = -1;
  private int selectedRowBeforePress = -1;

  LintResultsView(LintUiService lintService, DiagramNavigator navigator) {
    this(
        lintService,
        navigator,
        LintResultsView::showInfoMessage,
        LintResultsView::removeMessagePaneComponentSafely);
  }

  LintResultsView(
      LintUiService lintService, DiagramNavigator navigator, Consumer<String> infoNotifier) {
    this(lintService, navigator, infoNotifier, LintResultsView::removeMessagePaneComponentSafely);
  }

  LintResultsView(
      LintUiService lintService,
      DiagramNavigator navigator,
      Consumer<String> infoNotifier,
      Runnable closePaneAction) {
    this.lintService = Objects.requireNonNull(lintService, "lintService must not be null");
    this.navigator = Objects.requireNonNull(navigator, "navigator must not be null");
    this.infoNotifier = Objects.requireNonNull(infoNotifier, "infoNotifier must not be null");
    this.closePaneAction =
        Objects.requireNonNull(closePaneAction, "closePaneAction must not be null");
    this.tableModel = new LintResultsTableModel();

    this.rootPanel = new JPanel(new BorderLayout(4, 4));
    this.rootPanel.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

    this.diagramLabel = new JLabel("No diagram validated yet");
    this.diagramLabel.setFont(this.diagramLabel.getFont().deriveFont(Font.BOLD));

    this.statusBadgeLabel = new JLabel("");
    this.statusBadgeLabel.setFont(this.statusBadgeLabel.getFont().deriveFont(Font.BOLD));

    this.summaryLabel = new JLabel("");

    this.severityCombo =
        new JComboBox<>(
            new SeverityChoice[] {
              new SeverityChoice("Info", ValidationSeverity.INFO),
              new SeverityChoice("Warning", ValidationSeverity.WARNING),
              new SeverityChoice("Error", ValidationSeverity.ERROR)
            });
    this.severityCombo.addActionListener(e -> onSeverityChanged());

    JButton revalidateButton = new JButton("Re-validate");
    revalidateButton.addActionListener(e -> revalidateCurrentDiagram());

    JButton clearHighlightButton = new JButton("Clear Highlight");
    clearHighlightButton.addActionListener(e -> clearCurrentHighlight());

    this.closeButton = new JButton("Close");
    this.closeButton.addActionListener(e -> closePane());

    JPanel headerPanel = new JPanel(new BorderLayout(8, 0));

    JPanel leftInfo = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
    leftInfo.add(diagramLabel);
    leftInfo.add(statusBadgeLabel);
    leftInfo.add(summaryLabel);

    JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
    rightControls.add(new JLabel("Min Severity:"));
    rightControls.add(severityCombo);
    rightControls.add(revalidateButton);
    rightControls.add(clearHighlightButton);
    rightControls.add(this.closeButton);

    headerPanel.add(leftInfo, BorderLayout.WEST);
    headerPanel.add(rightControls, BorderLayout.EAST);

    this.table = new JTable(tableModel);
    this.table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    this.table.setFillsViewportHeight(true);
    this.table.getColumnModel().getColumn(0).setCellRenderer(new SeverityCellRenderer());
    this.table.getColumnModel().getColumn(0).setPreferredWidth(85);
    this.table.getColumnModel().getColumn(1).setPreferredWidth(120);
    this.table.getColumnModel().getColumn(2).setPreferredWidth(180);
    this.table.getColumnModel().getColumn(3).setPreferredWidth(140);
    this.table.getColumnModel().getColumn(4).setPreferredWidth(460);

    this.table
        .getSelectionModel()
        .addListSelectionListener(
            e -> {
              if (!e.getValueIsAdjusting() && !updatingUi) {
                lastSelectedRow = table.getSelectedRow();
                onRowSelected(true);
              }
            });
    this.tableMouseAdapter =
        new MouseAdapter() {
          @Override
          public void mousePressed(MouseEvent e) {
            selectedRowBeforePress = lastSelectedRow;
          }

          @Override
          public void mouseClicked(MouseEvent e) {
            if (e.getClickCount() >= 1 && !updatingUi) {
              int clickedRow = table.rowAtPoint(e.getPoint());
              if (clickedRow >= 0 && clickedRow == selectedRowBeforePress) {
                onRowSelected(true);
              }
            }
          }
        };
    this.table.addMouseListener(this.tableMouseAdapter);

    this.detailsArea = new JTextArea(5, 36);
    this.detailsArea.setEditable(false);
    this.detailsArea.setLineWrap(true);
    this.detailsArea.setWrapStyleWord(true);
    this.detailsArea.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

    JScrollPane tableScroll = new JScrollPane(table);
    tableScroll.setMinimumSize(new Dimension(240, 80));
    tableScroll.setPreferredSize(new Dimension(520, 140));

    JScrollPane detailsScroll = new JScrollPane(detailsArea);
    detailsScroll.setBorder(
        BorderFactory.createTitledBorder("Violation Details (Message, Rationale & Suggestion)"));
    detailsScroll.setMinimumSize(new Dimension(200, 80));
    detailsScroll.setPreferredSize(new Dimension(380, 140));

    this.splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tableScroll, detailsScroll);
    this.splitPane.setResizeWeight(0.55);
    this.splitPane.setContinuousLayout(true);

    this.footerStatusLabel = new JLabel("Select a violation row to navigate and highlight.");

    this.rootPanel.add(headerPanel, BorderLayout.NORTH);
    this.rootPanel.add(this.splitPane, BorderLayout.CENTER);
    this.rootPanel.add(footerStatusLabel, BorderLayout.SOUTH);
  }

  public static void showActiveDiagramValidation() {
    runOnEdt(
        () -> {
          try {
            LintResultsView view = getOrCreateView();
            view.runActiveDiagramValidation(view::dockInMessagePane);
          } catch (RuntimeException e) {
            showInfoMessage(formatErrorMessage("Could not validate active diagram", e));
          }
        });
  }

  public static void showDiagramValidation(String diagramId) {
    runOnEdt(
        () -> {
          try {
            LintResultsView view = getOrCreateView();
            view.runDiagramValidation(diagramId, view::dockInMessagePane);
          } catch (RuntimeException e) {
            showInfoMessage(formatErrorMessage("Could not validate diagram", e));
          }
        });
  }

  void runActiveDiagramValidation(Runnable dockAction) {
    try {
      Optional<DiagramValidationResultDto> result =
          lintService.lintActiveDiagram(currentMinSeverity);
      if (result.isEmpty()) {
        infoNotifier.accept("No active diagram is open. Open a diagram to run the VP MCP Linter.");
        return;
      }
      displayResult(result.get(), currentMinSeverity);
      dockAction.run();
    } catch (RuntimeException e) {
      infoNotifier.accept(formatErrorMessage("Could not validate active diagram", e));
    }
  }

  void runDiagramValidation(String diagramId, Runnable dockAction) {
    try {
      Optional<DiagramValidationResultDto> result =
          lintService.lintDiagram(diagramId, currentMinSeverity);
      if (result.isEmpty()) {
        infoNotifier.accept("Could not load the selected diagram for validation.");
        return;
      }
      displayResult(result.get(), currentMinSeverity);
      dockAction.run();
    } catch (RuntimeException e) {
      infoNotifier.accept(formatErrorMessage("Could not validate diagram", e));
    }
  }

  private static LintResultsView getOrCreateView() {
    synchronized (SESSION_LOCK) {
      if (activeView == null) {
        activeView = new LintResultsView(new LintUiService(), new DiagramNavigator());
      }
      return activeView;
    }
  }

  private void dockInMessagePane() {
    ViewManager viewManager = resolveViewManager();
    if (viewManager == null) {
      return;
    }
    viewManager.showMessagePaneComponent(PANE_ID, PANE_TITLE, rootPanel);
    VpPluginRuntime.registerUiUnloadHook(LintResultsView::removeMessagePaneOnUnload);
  }

  private static void removeMessagePaneOnUnload() {
    runOnEdt(
        () -> {
          LintResultsView viewToUnload;
          synchronized (SESSION_LOCK) {
            viewToUnload = activeView;
            activeView = null;
          }
          if (viewToUnload != null) {
            viewToUnload.clearLastHighlightOnUnload();
          }
          removeMessagePaneComponentSafely();
        });
  }

  private static void removeMessagePaneComponentSafely() {
    ViewManager viewManager = resolveViewManager();
    if (viewManager != null) {
      try {
        viewManager.removeMessagePaneComponent(PANE_ID);
      } catch (RuntimeException ignored) {
        // Ignore if pane was already closed by user or VP is shutting down.
      }
    }
  }

  void closePane() {
    try {
      navigator.clearLastHighlight();
    } catch (RuntimeException ignored) {
      // Proceed with closing the pane even if highlight cleanup fails.
    }
    try {
      closePaneAction.run();
    } catch (RuntimeException e) {
      footerStatusLabel.setText(formatErrorMessage("Could not close pane", e));
    }
  }

  void clearLastHighlightOnUnload() {
    try {
      navigator.clearLastHighlight();
    } catch (RuntimeException ignored) {
      // Ignore during plugin unload or VP shutdown.
    }
  }

  void displayResult(DiagramValidationResultDto result, ValidationSeverity minSeverity) {
    updatingUi = true;
    try {
      String nextDiagramId = result.getDiagramId();
      if (currentDiagramId != null && !currentDiagramId.equals(nextDiagramId)) {
        navigator.clearLastHighlight();
      }
      this.currentDiagramId = nextDiagramId;
      this.currentMinSeverity = minSeverity;

      diagramLabel.setText(result.getDiagramName() + " (" + result.getDiagramType() + ")");
      statusBadgeLabel.setText(LintUiService.formatStatusBadge(result));
      statusBadgeLabel.setForeground(result.isValid() ? COLOR_VALID : COLOR_ERROR);
      summaryLabel.setText(LintUiService.formatSummaryCounts(result));

      selectSeverityInCombo(minSeverity);
      tableModel.setViolations(result.getViolations());

      if (result.getViolations().isEmpty()) {
        lastSelectedRow = -1;
        detailsArea.setText(LintUiService.formatCleanStateDetails(result, minSeverity));
        detailsArea.setCaretPosition(0);
        footerStatusLabel.setText("Validation complete.");
      } else {
        table.setRowSelectionInterval(0, 0);
        lastSelectedRow = 0;
        Optional<DiagramViolationDto> first = tableModel.getViolationAt(0);
        first.ifPresent(
            v -> {
              detailsArea.setText(LintUiService.formatViolationDetails(v));
              detailsArea.setCaretPosition(0);
            });
        footerStatusLabel.setText("Click a violation to navigate and highlight.");
      }
    } finally {
      updatingUi = false;
    }
  }

  private void onSeverityChanged() {
    if (updatingUi) {
      return;
    }
    SeverityChoice choice = (SeverityChoice) severityCombo.getSelectedItem();
    if (choice == null) {
      return;
    }
    currentMinSeverity = choice.severity;
    if (currentDiagramId != null) {
      revalidateCurrentDiagram();
    }
  }

  void revalidateCurrentDiagram() {
    if (currentDiagramId == null || currentDiagramId.isBlank()) {
      return;
    }
    try {
      navigator.clearHighlight(currentDiagramId);
      Optional<DiagramValidationResultDto> refreshed =
          lintService.lintDiagram(currentDiagramId, currentMinSeverity);
      if (refreshed.isEmpty()) {
        footerStatusLabel.setText(
            "Diagram is no longer available in the active project. Open a diagram and re-run.");
        return;
      }
      displayResult(refreshed.get(), currentMinSeverity);
      footerStatusLabel.setText("Re-validated diagram.");
    } catch (RuntimeException e) {
      footerStatusLabel.setText(formatErrorMessage("Re-validation failed", e));
    }
  }

  void clearCurrentHighlight() {
    try {
      DiagramNavigator.NavigationResult result = navigator.clearHighlight(currentDiagramId);
      footerStatusLabel.setText(result.getStatusMessage());
    } catch (RuntimeException e) {
      footerStatusLabel.setText(formatErrorMessage("Could not clear highlight", e));
    }
  }

  private void onRowSelected(boolean navigate) {
    try {
      int selectedRow = table.getSelectedRow();
      Optional<DiagramViolationDto> violationOpt = tableModel.getViolationAt(selectedRow);
      if (violationOpt.isEmpty()) {
        return;
      }
      DiagramViolationDto violation = violationOpt.get();
      detailsArea.setText(LintUiService.formatViolationDetails(violation));
      detailsArea.setCaretPosition(0);
      if (navigate) {
        DiagramNavigator.NavigationResult result =
            navigator.navigateToViolation(currentDiagramId, violation);
        footerStatusLabel.setText(result.getStatusMessage());
      }
    } catch (RuntimeException e) {
      footerStatusLabel.setText(formatErrorMessage("Navigation failed", e));
    }
  }

  String getDiagramLabelText() {
    return diagramLabel.getText();
  }

  String getStatusBadgeText() {
    return statusBadgeLabel.getText();
  }

  String getSummaryText() {
    return summaryLabel.getText();
  }

  String getDetailsText() {
    return detailsArea.getText();
  }

  String getFooterStatusText() {
    return footerStatusLabel.getText();
  }

  int getTableRowCount() {
    return table.getRowCount();
  }

  int getSelectedTableRow() {
    return table.getSelectedRow();
  }

  void selectSeverityIndex(int index) {
    severityCombo.setSelectedIndex(index);
  }

  void clickCloseButton() {
    closeButton.doClick();
  }

  int getSplitOrientation() {
    return splitPane.getOrientation();
  }

  void dispatchTableMouseClick(int row) {
    Rectangle cellRect = table.getCellRect(row, 0, true);
    int x = Math.max(1, cellRect.x + Math.max(1, cellRect.width / 2));
    int y = cellRect.y + Math.max(1, cellRect.height / 2);
    long now = System.currentTimeMillis();
    MouseEvent pressed =
        new MouseEvent(table, MouseEvent.MOUSE_PRESSED, now, 0, x, y, 1, false, MouseEvent.BUTTON1);
    MouseEvent clicked =
        new MouseEvent(
            table, MouseEvent.MOUSE_CLICKED, now + 2, 0, x, y, 1, false, MouseEvent.BUTTON1);
    ListSelectionModel selectionModel = table.getSelectionModel();
    selectionModel.setValueIsAdjusting(true);
    selectionModel.setSelectionInterval(row, row);
    tableMouseAdapter.mousePressed(pressed);
    selectionModel.setValueIsAdjusting(false);
    tableMouseAdapter.mouseClicked(clicked);
  }

  private static String formatErrorMessage(String prefix, RuntimeException e) {
    String detail = e.getMessage();
    if (detail != null && !detail.isBlank()) {
      return prefix + ": " + detail;
    }
    return prefix + " (" + e.getClass().getSimpleName() + ").";
  }

  private void selectSeverityInCombo(ValidationSeverity severity) {
    for (int i = 0; i < severityCombo.getItemCount(); i++) {
      SeverityChoice item = severityCombo.getItemAt(i);
      if (item != null && item.severity == severity) {
        severityCombo.setSelectedIndex(i);
        return;
      }
    }
  }

  static void showInfoMessage(String message) {
    ViewManager viewManager = resolveViewManager();
    if (viewManager == null) {
      return;
    }
    try {
      viewManager.showMessageDialog(
          viewManager.getRootFrame(), message, PANE_TITLE, JOptionPane.INFORMATION_MESSAGE);
    } catch (RuntimeException e) {
      try {
        viewManager.showMessage(message, PANE_TITLE);
      } catch (RuntimeException ignored) {
        // Ignore if VP message UI is unavailable during shutdown.
      }
    }
  }

  private static ViewManager resolveViewManager() {
    ApplicationManager app = ApplicationManager.instance();
    return app != null ? app.getViewManager() : null;
  }

  private static void runOnEdt(Runnable task) {
    if (SwingUtilities.isEventDispatchThread()) {
      task.run();
    } else {
      SwingUtilities.invokeLater(task);
    }
  }

  private static final class SeverityChoice {

    final String label;
    final ValidationSeverity severity;

    SeverityChoice(String label, ValidationSeverity severity) {
      this.label = label;
      this.severity = severity;
    }

    @Override
    public String toString() {
      return label;
    }
  }

  private static final class SeverityCellRenderer extends DefaultTableCellRenderer {

    private static final long serialVersionUID = 1L;

    @Override
    public Component getTableCellRendererComponent(
        JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
      Component comp =
          super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
      if (!isSelected && value != null) {
        String text = value.toString();
        if ("ERROR".equals(text)) {
          comp.setForeground(COLOR_ERROR);
        } else if ("WARNING".equals(text)) {
          comp.setForeground(COLOR_WARNING);
        } else {
          comp.setForeground(COLOR_INFO);
        }
      }
      comp.setFont(comp.getFont().deriveFont(Font.BOLD));
      return comp;
    }
  }
}
