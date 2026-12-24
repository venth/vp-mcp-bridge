package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class CreateCombinedFragmentRequest {

  public static final Set<String> SUPPORTED_OPERATORS =
      Set.of(
          "alt",
          "opt",
          "loop",
          "par",
          "break",
          "critical",
          "neg",
          "assert",
          "ignore",
          "consider",
          "strict",
          "seq");

  private final String diagramId;
  private final String name;
  private final String operator;
  private final List<CombinedFragmentOperandSpec> operands;
  private final Integer x;
  private final Integer y;
  private final Integer width;
  private final Integer height;
  private final List<String> coveredLifelineIds;
  private final String documentation;

  public CreateCombinedFragmentRequest(
      String diagramId,
      String name,
      String operator,
      List<CombinedFragmentOperandSpec> operands,
      Integer x,
      Integer y,
      Integer width,
      Integer height,
      List<String> coveredLifelineIds,
      String documentation) {
    this.diagramId = diagramId;
    this.name = name;
    this.operator = operator;
    this.operands = operands != null ? List.copyOf(operands) : List.of();
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
    this.coveredLifelineIds =
        coveredLifelineIds != null ? List.copyOf(coveredLifelineIds) : List.of();
    this.documentation = documentation;
  }

  public static boolean isSupportedOperator(String operator) {
    return operator != null && SUPPORTED_OPERATORS.contains(operator);
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getName() {
    return name;
  }

  public String getOperator() {
    return operator;
  }

  public List<CombinedFragmentOperandSpec> getOperands() {
    return operands;
  }

  public Integer getX() {
    return x;
  }

  public Integer getY() {
    return y;
  }

  public Integer getWidth() {
    return width;
  }

  public Integer getHeight() {
    return height;
  }

  public List<String> getCoveredLifelineIds() {
    return coveredLifelineIds;
  }

  public String getDocumentation() {
    return documentation;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreateCombinedFragmentRequest)) {
      return false;
    }
    CreateCombinedFragmentRequest that = (CreateCombinedFragmentRequest) o;
    return Objects.equals(diagramId, that.diagramId)
        && Objects.equals(name, that.name)
        && Objects.equals(operator, that.operator)
        && operands.equals(that.operands)
        && Objects.equals(x, that.x)
        && Objects.equals(y, that.y)
        && Objects.equals(width, that.width)
        && Objects.equals(height, that.height)
        && coveredLifelineIds.equals(that.coveredLifelineIds)
        && Objects.equals(documentation, that.documentation);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        diagramId,
        name,
        operator,
        operands,
        x,
        y,
        width,
        height,
        coveredLifelineIds,
        documentation);
  }

  @Override
  public String toString() {
    return "CreateCombinedFragmentRequest{diagramId='"
        + diagramId
        + "', name='"
        + name
        + "', operator='"
        + operator
        + "', operands="
        + operands
        + ", x="
        + x
        + ", y="
        + y
        + ", width="
        + width
        + ", height="
        + height
        + ", coveredLifelineIds="
        + coveredLifelineIds
        + ", documentation='"
        + documentation
        + "'}";
  }
}
