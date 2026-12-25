package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class TestCaseNodeSummaryDto {

  private final String modelId;
  private final Integer stepCount;

  public TestCaseNodeSummaryDto(String modelId, Integer stepCount) {
    this.modelId = normalizeNonEmpty(modelId);
    this.stepCount = stepCount;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getModelId() {
    return Optional.ofNullable(modelId);
  }

  public Optional<Integer> getStepCount() {
    return Optional.ofNullable(stepCount);
  }

  public boolean isEmpty() {
    return modelId == null && (stepCount == null || stepCount == 0);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TestCaseNodeSummaryDto)) {
      return false;
    }
    TestCaseNodeSummaryDto that = (TestCaseNodeSummaryDto) o;
    return Objects.equals(modelId, that.modelId) && Objects.equals(stepCount, that.stepCount);
  }

  @Override
  public int hashCode() {
    return Objects.hash(modelId, stepCount);
  }

  @Override
  public String toString() {
    return "TestCaseNodeSummaryDto{modelId='" + modelId + "', stepCount=" + stepCount + "}";
  }
}
