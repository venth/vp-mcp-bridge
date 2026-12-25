package io.github.venth.vpmcp.adapter.ui;

import io.github.venth.vpmcp.domain.linter.DiagramViolationDto;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javax.swing.table.AbstractTableModel;

/** Read-only table model backing the Visual Paradigm linter results table. */
public final class LintResultsTableModel extends AbstractTableModel {

  private static final long serialVersionUID = 1L;

  private static final String[] COLUMN_NAMES = {
    "Severity", "Rule ID", "Element", "Type", "Message"
  };

  private transient List<DiagramViolationDto> rows = List.of();

  public void setViolations(List<DiagramViolationDto> violations) {
    this.rows = violations == null ? List.of() : List.copyOf(violations);
    fireTableDataChanged();
  }

  public Optional<DiagramViolationDto> getViolationAt(int rowIndex) {
    if (rowIndex < 0 || rowIndex >= rows.size()) {
      return Optional.empty();
    }
    return Optional.of(rows.get(rowIndex));
  }

  @Override
  public int getRowCount() {
    return rows.size();
  }

  @Override
  public int getColumnCount() {
    return COLUMN_NAMES.length;
  }

  @Override
  public String getColumnName(int column) {
    return COLUMN_NAMES[column];
  }

  @Override
  public Class<?> getColumnClass(int columnIndex) {
    return String.class;
  }

  @Override
  public boolean isCellEditable(int rowIndex, int columnIndex) {
    return false;
  }

  @Override
  public Object getValueAt(int rowIndex, int columnIndex) {
    DiagramViolationDto violation = rows.get(rowIndex);
    switch (columnIndex) {
      case 0:
        return violation.getSeverity().toUpperCase(Locale.ROOT);
      case 1:
        return violation.getRuleId();
      case 2:
        return violation.getElementName().orElse("(diagram)");
      case 3:
        return violation.getElementType().orElse("Diagram");
      case 4:
        return violation.getMessage();
      default:
        throw new IndexOutOfBoundsException("Invalid column index: " + columnIndex);
    }
  }
}
