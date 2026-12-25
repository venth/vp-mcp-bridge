package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class TestCaseElementSpec {

  private final String modelId;
  private final List<TestCaseStepSpec> steps;

  public TestCaseElementSpec(String modelId, List<TestCaseStepSpec> steps) {
    this.modelId = modelId;
    this.steps = steps != null ? List.copyOf(steps) : null;
  }

  public String getModelId() {
    return modelId;
  }

  public List<TestCaseStepSpec> getSteps() {
    return steps;
  }

  public boolean hasSteps() {
    return steps != null;
  }

  public boolean hasAnyField() {
    return modelId != null || steps != null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TestCaseElementSpec)) {
      return false;
    }
    TestCaseElementSpec that = (TestCaseElementSpec) o;
    return Objects.equals(modelId, that.modelId) && Objects.equals(steps, that.steps);
  }

  @Override
  public int hashCode() {
    return Objects.hash(modelId, steps);
  }

  @Override
  public String toString() {
    return "TestCaseElementSpec{modelId='" + modelId + "', steps=" + steps + "}";
  }
}
