package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class TestCaseElementSpec {

  private final List<TestCaseStepSpec> steps;

  public TestCaseElementSpec(List<TestCaseStepSpec> steps) {
    this.steps = steps != null ? List.copyOf(steps) : null;
  }

  public List<TestCaseStepSpec> getSteps() {
    return steps;
  }

  public boolean hasSteps() {
    return steps != null;
  }

  public boolean hasAnyField() {
    return steps != null;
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
    return Objects.equals(steps, that.steps);
  }

  @Override
  public int hashCode() {
    return Objects.hash(steps);
  }

  @Override
  public String toString() {
    return "TestCaseElementSpec{steps=" + steps + "}";
  }
}
