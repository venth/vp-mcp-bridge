package io.github.venth.vpmcp.adapter.ui;

import com.vp.plugin.ViewManager;
import io.github.venth.vpmcp.domain.linter.ValidationSeverity;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.BooleanSupplier;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;

/** Swing table interaction, rendering, and non-modal notice helpers for {@link LintResultsView}. */
final class LintResultsTableSupport {

  static final String NAVIGATE_ACTION_KEY = "vpMcpNavigateViolation";

  static final Color COLOR_VALID = new Color(0x1B, 0x6E, 0x2D);
  static final Color COLOR_ERROR = new Color(0xB0, 0x00, 0x20);
  static final Color COLOR_WARNING = new Color(0x9A, 0x5B, 0x00);
  static final Color COLOR_INFO = new Color(0x2B, 0x5C, 0x8F);

  private LintResultsTableSupport() {}

  static MouseAdapter configureTable(
      JTable table, Runnable onDetailsOnly, Runnable onNavigate, BooleanSupplier isUpdatingUi) {
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.getColumnModel().getColumn(0).setCellRenderer(new SeverityCellRenderer());
    table.getColumnModel().getColumn(0).setPreferredWidth(85);
    table.getColumnModel().getColumn(1).setPreferredWidth(120);
    table.getColumnModel().getColumn(2).setPreferredWidth(180);
    table.getColumnModel().getColumn(3).setPreferredWidth(140);
    table.getColumnModel().getColumn(4).setPreferredWidth(460);

    table
        .getSelectionModel()
        .addListSelectionListener(
            e -> {
              if (!e.getValueIsAdjusting() && !isUpdatingUi.getAsBoolean()) {
                onDetailsOnly.run();
              }
            });

    table
        .getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
        .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), NAVIGATE_ACTION_KEY);
    table
        .getActionMap()
        .put(
            NAVIGATE_ACTION_KEY,
            new AbstractAction() {
              private static final long serialVersionUID = 1L;

              @Override
              public void actionPerformed(ActionEvent e) {
                if (!isUpdatingUi.getAsBoolean() && table.getSelectedRow() >= 0) {
                  onNavigate.run();
                }
              }
            });

    MouseAdapter mouseAdapter =
        new MouseAdapter() {
          @Override
          public void mouseClicked(MouseEvent e) {
            if (e.getClickCount() >= 1 && !isUpdatingUi.getAsBoolean()) {
              int clickedRow = table.rowAtPoint(e.getPoint());
              if (clickedRow >= 0) {
                if (table.getSelectedRow() != clickedRow) {
                  table.setRowSelectionInterval(clickedRow, clickedRow);
                }
                onNavigate.run();
              }
            }
          }
        };
    table.addMouseListener(mouseAdapter);
    return mouseAdapter;
  }

  static void showNonModalNotice(ViewManager viewManager, String message, String title) {
    if (viewManager == null) {
      return;
    }
    try {
      viewManager.showMessage(message, title);
    } catch (RuntimeException e) {
      try {
        viewManager.showMessage(message);
      } catch (RuntimeException ignored) {
        // Ignore if VP message UI is unavailable during shutdown.
      }
    }
  }

  static String formatErrorMessage(String prefix, RuntimeException e) {
    String detail = e.getMessage();
    if (detail != null && !detail.isBlank()) {
      return prefix + ": " + detail;
    }
    return prefix + " (" + e.getClass().getSimpleName() + ").";
  }

  static final class SeverityChoice {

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
