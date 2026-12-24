package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class CombinedFragmentDetailsDto {

  private final String operator;
  private final List<CombinedFragmentOperandDto> operands;
  private final List<String> coveredLifelineIds;

  public CombinedFragmentDetailsDto(
      Optional<String> operator,
      List<CombinedFragmentOperandDto> operands,
      List<String> coveredLifelineIds) {
    String rawOp = Objects.requireNonNull(operator, "operator must not be null").orElse(null);
    this.operator = (rawOp == null || rawOp.isEmpty()) ? null : rawOp;
    this.operands = List.copyOf(Objects.requireNonNull(operands, "operands must not be null"));
    List<String> copiedLifelines =
        coveredLifelineIds != null ? List.copyOf(coveredLifelineIds) : List.of();
    this.coveredLifelineIds = copiedLifelines.isEmpty() ? null : copiedLifelines;
  }

  public Optional<String> getOperator() {
    return Optional.ofNullable(operator);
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
    if (!(o instanceof CombinedFragmentDetailsDto)) {
      return false;
    }
    CombinedFragmentDetailsDto that = (CombinedFragmentDetailsDto) o;
    return Objects.equals(operator, that.operator)
        && operands.equals(that.operands)
        && Objects.equals(coveredLifelineIds, that.coveredLifelineIds);
  }

  @Override
  public int hashCode() {
    return Objects.hash(operator, operands, coveredLifelineIds);
  }

  @Override
  public String toString() {
    return "CombinedFragmentDetailsDto{operator="
        + Optional.ofNullable(operator)
        + ", operands="
        + operands
        + ", coveredLifelineIds="
        + getCoveredLifelineIds()
        + "}";
  }
}
