package io.github.venth.vpmcp.adapter.ui;

import io.github.venth.vpmcp.adapter.ui.LintResultsTableSupport.SeverityChoice;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import io.github.venth.vpmcp.domain.linter.DiagramViolationDto;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;

/**
 * Pure Swing view displaying deterministic linter violations, inline rationales/suggestions, and
 * click-to-highlight navigation. Hosting (docked Message Pane vs. separate window) is owned by
 * {@link LintPanelHostController}.
 */
public final class LintResultsView {

  public static final String PANE_ID = "io.github.venth.vpmcp.linter.pane";
  public static final String PANE_TITLE = "VP MCP Linter";
  static final int HEADER_STATUS_MIN_WIDTH = 220;

  private static final String DOCK_BUTTON_LABEL_UNDOCK = "Undock";
  private static final String DOCK_BUTTON_LABEL_DOCK = "Dock";
  private static final String DOCK_BUTTON_TOOLTIP_UNDOCK =
      "Open linter results in a separate window";
  private static final String DOCK_BUTTON_TOOLTIP_DOCK =
      "Dock linter results back into Visual Paradigm Message Pane";

  private final LintUiService lintService;
  private final DiagramNavigator navigator;
  private final Consumer<String> infoNotifier;
  private final LintResultsTableModel tableModel;

  private Runnable closePaneAction;
  private Runnable toggleDockAction;

  private final JPanel rootPanel;
  private final JPanel headerPanel;
  private final JPanel leftInfoPanel;
  private final JPanel rightControlsPanel;
  private final JLabel diagramLabel;
  private final JLabel statusBadgeLabel;
  private final JLabel summaryLabel;
  private final JComboBox<SeverityChoice> severityCombo;
  private final JButton prevButton;
  private final JButton nextButton;
  private final JButton dockToggleButton;
  private final JButton closeButton;
  private final JSplitPane splitPane;
  private final JTable table;
  private final MouseAdapter tableMouseAdapter;
  private final JTextArea detailsArea;
  private final JLabel footerStatusLabel;

  private String currentDiagramId;
  private ValidationSeverity currentMinSeverity = ValidationSeverity.INFO;
  private boolean updatingUi;

  LintResultsView(LintUiService lintService, DiagramNavigator navigator) {
    this(lintService, navigator, msg -> {}, () -> {}, () -> {});
  }

  LintResultsView(
      LintUiService lintService, DiagramNavigator navigator, Consumer<String> infoNotifier) {
    this(lintService, navigator, infoNotifier, () -> {}, () -> {});
  }

  LintResultsView(
      LintUiService lintService,
      DiagramNavigator navigator,
      Consumer<String> infoNotifier,
      Runnable closePaneAction) {
    this(lintService, navigator, infoNotifier, closePaneAction, () -> {});
  }

  LintResultsView(
      LintUiService lintService,
      DiagramNavigator navigator,
      Consumer<String> infoNotifier,
      Runnable closePaneAction,
      Runnable toggleDockAction) {
    this.lintService = Objects.requireNonNull(lintService, "lintService must not be null");
    this.navigator = Objects.requireNonNull(navigator, "navigator must not be null");
    this.infoNotifier = Objects.requireNonNull(infoNotifier, "infoNotifier must not be null");
    this.closePaneAction =
        Objects.requireNonNull(closePaneAction, "closePaneAction must not be null");
    this.toggleDockAction =
        Objects.requireNonNull(toggleDockAction, "toggleDockAction must not be null");
    this.tableModel = new LintResultsTableModel();

    this.rootPanel = new JPanel(new BorderLayout(4, 4));
    this.rootPanel.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

    this.diagramLabel = new JLabel("No diagram validated yet");
    this.diagramLabel.setFont(this.diagramLabel.getFont().deriveFont(Font.BOLD));
    this.diagramLabel.setMinimumSize(new Dimension(0, 0));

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

    this.prevButton = new JButton("\u2191");
    this.prevButton.setToolTipText("Previous violation");
    this.prevButton.setEnabled(false);
    this.prevButton.addActionListener(e -> selectRelativeRow(-1));

    this.nextButton = new JButton("\u2193");
    this.nextButton.setToolTipText("Next violation");
    this.nextButton.setEnabled(false);
    this.nextButton.addActionListener(e -> selectRelativeRow(1));

    JButton revalidateButton = new JButton("Re-validate");
    revalidateButton.addActionListener(e -> revalidateCurrentDiagram());

    JButton clearHighlightButton = new JButton("Clear Highlight");
    clearHighlightButton.addActionListener(e -> clearCurrentHighlight());

    this.dockToggleButton = new JButton(DOCK_BUTTON_LABEL_UNDOCK);
    this.dockToggleButton.setToolTipText(DOCK_BUTTON_TOOLTIP_UNDOCK);
    this.dockToggleButton.addActionListener(e -> this.toggleDockAction.run());

    this.closeButton = new JButton("Close");
    this.closeButton.addActionListener(e -> closePane());

    this.headerPanel = new JPanel(new BorderLayout(8, 0));

    this.leftInfoPanel = new JPanel();
    this.leftInfoPanel.setLayout(new BoxLayout(this.leftInfoPanel, BoxLayout.X_AXIS));
    this.leftInfoPanel.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 0));
    this.leftInfoPanel.setMinimumSize(new Dimension(HEADER_STATUS_MIN_WIDTH, 0));
    this.leftInfoPanel.add(diagramLabel);
    this.leftInfoPanel.add(Box.createHorizontalStrut(8));
    this.leftInfoPanel.add(statusBadgeLabel);
    this.leftInfoPanel.add(Box.createHorizontalStrut(8));
    this.leftInfoPanel.add(summaryLabel);
    this.leftInfoPanel.add(Box.createHorizontalGlue());

    this.rightControlsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
    this.rightControlsPanel.add(this.prevButton);
    this.rightControlsPanel.add(this.nextButton);
    this.rightControlsPanel.add(new JLabel("Min Severity:"));
    this.rightControlsPanel.add(severityCombo);
    this.rightControlsPanel.add(revalidateButton);
    this.rightControlsPanel.add(clearHighlightButton);
    this.rightControlsPanel.add(this.dockToggleButton);
    this.rightControlsPanel.add(this.closeButton);

    this.headerPanel.add(this.leftInfoPanel, BorderLayout.CENTER);
    this.headerPanel.add(this.rightControlsPanel, BorderLayout.EAST);

    this.table = new JTable(tableModel);
    this.tableMouseAdapter =
        LintResultsTableSupport.configureTable(
            this.table, () -> onRowSelected(false), () -> onRowSelected(true), () -> updatingUi);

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

    this.footerStatusLabel =
        new JLabel("Click a violation, press Enter, or use \u2191/\u2193 to navigate.");
    this.footerStatusLabel.setMinimumSize(new Dimension(0, 0));

    this.rootPanel.add(this.headerPanel, BorderLayout.NORTH);
    this.rootPanel.add(this.splitPane, BorderLayout.CENTER);
    this.rootPanel.add(footerStatusLabel, BorderLayout.SOUTH);
  }

  void runActiveDiagramValidation(Runnable dockAction) {
    Optional<DiagramValidationResultDto> result;
    try {
      result = lintService.lintActiveDiagram(currentMinSeverity);
      if (result.isEmpty()) {
        notifyNonModal("No active diagram is open. Open a diagram to run the VP MCP Linter.");
        return;
      }
      displayResult(result.get(), currentMinSeverity);
    } catch (RuntimeException e) {
      notifyNonModal(
          LintResultsTableSupport.formatErrorMessage("Could not validate active diagram", e));
      return;
    }
    dockSafely(dockAction);
  }

  void runDiagramValidation(String diagramId, Runnable dockAction) {
    Optional<DiagramValidationResultDto> result;
    try {
      result = lintService.lintDiagram(diagramId, currentMinSeverity);
      if (result.isEmpty()) {
        notifyNonModal("Could not load the selected diagram for validation.");
        return;
      }
      displayResult(result.get(), currentMinSeverity);
    } catch (RuntimeException e) {
      notifyNonModal(LintResultsTableSupport.formatErrorMessage("Could not validate diagram", e));
      return;
    }
    dockSafely(dockAction);
  }

  private void dockSafely(Runnable dockAction) {
    try {
      dockAction.run();
    } catch (RuntimeException e) {
      notifyNonModal(
          LintResultsTableSupport.formatErrorMessage("Could not dock linter results pane", e));
    }
  }

  private void notifyNonModal(String message) {
    footerStatusLabel.setText(message);
    infoNotifier.accept(message);
  }

  void setClosePaneAction(Runnable closePaneAction) {
    this.closePaneAction =
        Objects.requireNonNull(closePaneAction, "closePaneAction must not be null");
  }

  void setToggleDockAction(Runnable toggleDockAction) {
    this.toggleDockAction =
        Objects.requireNonNull(toggleDockAction, "toggleDockAction must not be null");
  }

  void setUndocked(boolean undocked) {
    if (undocked) {
      dockToggleButton.setText(DOCK_BUTTON_LABEL_DOCK);
      dockToggleButton.setToolTipText(DOCK_BUTTON_TOOLTIP_DOCK);
      closeButton.setVisible(false);
    } else {
      dockToggleButton.setText(DOCK_BUTTON_LABEL_UNDOCK);
      dockToggleButton.setToolTipText(DOCK_BUTTON_TOOLTIP_UNDOCK);
      closeButton.setVisible(true);
    }
    headerPanel.revalidate();
    headerPanel.repaint();
  }

  JComponent getRootComponent() {
    return rootPanel;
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
      footerStatusLabel.setText(
          LintResultsTableSupport.formatErrorMessage("Could not close pane", e));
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
      navigator.clearLastHighlight();
      this.currentDiagramId = result.getDiagramId();
      this.currentMinSeverity = minSeverity;

      diagramLabel.setText(result.getDiagramName() + " (" + result.getDiagramType() + ")");
      statusBadgeLabel.setText(LintUiService.formatStatusBadge(result));
      statusBadgeLabel.setForeground(
          result.isValid()
              ? LintResultsTableSupport.COLOR_VALID
              : LintResultsTableSupport.COLOR_ERROR);
      summaryLabel.setText(LintUiService.formatSummaryCounts(result));

      selectSeverityInCombo(minSeverity);
      tableModel.setViolations(result.getViolations());
      updateNavigationButtons();

      if (result.getViolations().isEmpty()) {
        detailsArea.setText(LintUiService.formatCleanStateDetails(result, minSeverity));
        detailsArea.setCaretPosition(0);
        footerStatusLabel.setText("Validation complete.");
      } else {
        table.setRowSelectionInterval(0, 0);
        Optional<DiagramViolationDto> first = tableModel.getViolationAt(0);
        first.ifPresent(
            v -> {
              detailsArea.setText(LintUiService.formatViolationDetails(v));
              detailsArea.setCaretPosition(0);
            });
        footerStatusLabel.setText(
            "Click a violation, press Enter, or use \u2191/\u2193 to navigate.");
      }
    } finally {
      updatingUi = false;
    }
  }

  private void updateNavigationButtons() {
    boolean canStep = tableModel.getRowCount() > 1;
    prevButton.setEnabled(canStep);
    nextButton.setEnabled(canStep);
  }

  private void selectRelativeRow(int delta) {
    int rowCount = table.getRowCount();
    if (rowCount <= 1) {
      return;
    }
    int current = table.getSelectedRow();
    int targetRow;
    if (current < 0) {
      targetRow = delta >= 0 ? 0 : rowCount - 1;
    } else {
      targetRow = (current + delta + rowCount) % rowCount;
    }
    updatingUi = true;
    try {
      table.setRowSelectionInterval(targetRow, targetRow);
      table.scrollRectToVisible(table.getCellRect(targetRow, 0, true));
    } finally {
      updatingUi = false;
    }
    onRowSelected(true);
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
      footerStatusLabel.setText(
          LintResultsTableSupport.formatErrorMessage("Re-validation failed", e));
    }
  }

  void clearCurrentHighlight() {
    try {
      DiagramNavigator.NavigationResult result = navigator.clearHighlight(currentDiagramId);
      footerStatusLabel.setText(result.getStatusMessage());
    } catch (RuntimeException e) {
      footerStatusLabel.setText(
          LintResultsTableSupport.formatErrorMessage("Could not clear highlight", e));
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
      footerStatusLabel.setText(LintResultsTableSupport.formatErrorMessage("Navigation failed", e));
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

  void selectTableRow(int row) {
    table.setRowSelectionInterval(row, row);
  }

  void triggerTableEnterKey() {
    Action action = table.getActionMap().get(LintResultsTableSupport.NAVIGATE_ACTION_KEY);
    if (action != null) {
      action.actionPerformed(new ActionEvent(table, ActionEvent.ACTION_PERFORMED, "enter"));
    }
  }

  boolean isPrevButtonEnabled() {
    return prevButton.isEnabled();
  }

  boolean isNextButtonEnabled() {
    return nextButton.isEnabled();
  }

  void clickPrevButton() {
    prevButton.doClick();
  }

  void clickNextButton() {
    nextButton.doClick();
  }

  String getDockToggleButtonText() {
    return dockToggleButton.getText();
  }

  String getDockToggleButtonTooltip() {
    return dockToggleButton.getToolTipText();
  }

  void clickDockToggleButton() {
    dockToggleButton.doClick();
  }

  void clickCloseButton() {
    closeButton.doClick();
  }

  boolean isCloseButtonVisible() {
    return closeButton.isVisible();
  }

  Rectangle getHeaderStatusBounds() {
    return new Rectangle(leftInfoPanel.getBounds());
  }

  Rectangle getHeaderControlsBounds() {
    return new Rectangle(rightControlsPanel.getBounds());
  }

  Rectangle getDiagramLabelBounds() {
    return new Rectangle(diagramLabel.getBounds());
  }

  int getDiagramLabelPreferredWidth() {
    return diagramLabel.getPreferredSize().width;
  }

  int getSplitOrientation() {
    return splitPane.getOrientation();
  }

  void dispatchTableMouseClick(int row) {
    Rectangle cellRect = table.getCellRect(row, 0, true);
    int x = Math.max(1, cellRect.x + Math.max(1, cellRect.width / 2));
    int y = cellRect.y + Math.max(1, cellRect.height / 2);
    long now = System.currentTimeMillis();
    MouseEvent clicked =
        new MouseEvent(
            table, MouseEvent.MOUSE_CLICKED, now + 2, 0, x, y, 1, false, MouseEvent.BUTTON1);
    ListSelectionModel selectionModel = table.getSelectionModel();
    selectionModel.setValueIsAdjusting(true);
    selectionModel.setSelectionInterval(row, row);
    selectionModel.setValueIsAdjusting(false);
    tableMouseAdapter.mouseClicked(clicked);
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
}
