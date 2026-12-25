package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class TestCaseDetailsDto {

  private final String modelId;
  private final String modelName;
  private final List<TestCaseStepDto> steps;

  public TestCaseDetailsDto(String modelId, String modelName, List<TestCaseStepDto> steps) {
    this.modelId = normalizeNonEmpty(modelId);
    this.modelName = normalizeNonEmpty(modelName);
    this.steps = (steps == null || steps.isEmpty()) ? null : List.copyOf(steps);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getModelId() {
    return Optional.ofNullable(modelId);
  }

  public Optional<String> getModelName() {
    return Optional.ofNullable(modelName);
  }

  public List<TestCaseStepDto> getSteps() {
    return steps != null ? steps : List.of();
  }

  public boolean isEmpty() {
    return modelId == null && modelName == null && (steps == null || steps.isEmpty());
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TestCaseDetailsDto)) {
      return false;
    }
    TestCaseDetailsDto that = (TestCaseDetailsDto) o;
    return Objects.equals(modelId, that.modelId)
        && Objects.equals(modelName, that.modelName)
        && Objects.equals(steps, that.steps);
  }

  @Override
  public int hashCode() {
    return Objects.hash(modelId, modelName, steps);
  }

  @Override
  public String toString() {
    return "TestCaseDetailsDto{modelId='"
        + modelId
        + "', modelName='"
        + modelName
        + "', steps="
        + getSteps()
        + "}";
  }
}
