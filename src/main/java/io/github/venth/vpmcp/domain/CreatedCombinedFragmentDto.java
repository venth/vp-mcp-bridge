package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class CreatedCombinedFragmentDto {

  private final String diagramId;
  private final String elementId;
  private final String shapeId;
  private final String name;
  private final String operator;
  private final List<CombinedFragmentOperandDto> operands;
  private final List<String> coveredLifelineIds;

  public CreatedCombinedFragmentDto(
      String diagramId,
      String elementId,
      String shapeId,
      String name,
      String operator,
      List<CombinedFragmentOperandDto> operands,
      List<String> coveredLifelineIds) {
    this.diagramId = Objects.requireNonNull(diagramId, "diagramId must not be null");
    this.elementId = Objects.requireNonNull(elementId, "elementId must not be null");
    this.shapeId = Objects.requireNonNull(shapeId, "shapeId must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.operator = Objects.requireNonNull(operator, "operator must not be null");
    this.operands = List.copyOf(Objects.requireNonNull(operands, "operands must not be null"));
    List<String> copiedLifelines =
        coveredLifelineIds != null ? List.copyOf(coveredLifelineIds) : List.of();
    this.coveredLifelineIds = copiedLifelines.isEmpty() ? null : copiedLifelines;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getElementId() {
    return elementId;
  }

  public String getShapeId() {
    return shapeId;
  }

  public String getName() {
    return name;
  }

  public String getOperator() {
    return operator;
  }

  public List<CombinedFragmentOperandDto> getOperands() {
    return operands;
  }

  public List<String> getCoveredLifelineIds() {
    return coveredLifelineIds != null ? coveredLifelineIds : List.of();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreatedCombinedFragmentDto)) {
      return false;
    }
    CreatedCombinedFragmentDto that = (CreatedCombinedFragmentDto) o;
    return diagramId.equals(that.diagramId)
        && elementId.equals(that.elementId)
        && shapeId.equals(that.shapeId)
        && name.equals(that.name)
        && operator.equals(that.operator)
        && operands.equals(that.operands)
        && Objects.equals(coveredLifelineIds, that.coveredLifelineIds);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        diagramId, elementId, shapeId, name, operator, operands, coveredLifelineIds);
  }

  @Override
  public String toString() {
    return "CreatedCombinedFragmentDto{diagramId='"
        + diagramId
        + "', elementId='"
        + elementId
        + "', shapeId='"
        + shapeId
        + "', name='"
        + name
        + "', operator='"
        + operator
        + "', operands="
        + operands
        + ", coveredLifelineIds="
        + getCoveredLifelineIds()
        + "}";
  }
}
