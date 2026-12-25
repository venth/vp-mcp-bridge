package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class TestCaseStepSpec {

  private final String name;
  private final String procedure;
  private final String expectedResults;
  private final List<TestCaseStepSpec> steps;

  public TestCaseStepSpec(String name, String procedure, String expectedResults) {
    this(name, procedure, expectedResults, List.of());
  }

  public TestCaseStepSpec(
      String name, String procedure, String expectedResults, List<TestCaseStepSpec> steps) {
    this.name = name;
    this.procedure = procedure;
    this.expectedResults = expectedResults;
    this.steps = steps != null ? List.copyOf(steps) : List.of();
  }

  public String getName() {
    return name;
  }

  public String getProcedure() {
    return procedure;
  }

  public String getExpectedResults() {
    return expectedResults;
  }

  public List<TestCaseStepSpec> getSteps() {
    return steps;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TestCaseStepSpec)) {
      return false;
    }
    TestCaseStepSpec that = (TestCaseStepSpec) o;
    return Objects.equals(name, that.name)
        && Objects.equals(procedure, that.procedure)
        && Objects.equals(expectedResults, that.expectedResults)
        && steps.equals(that.steps);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, procedure, expectedResults, steps);
  }

  @Override
  public String toString() {
    return "TestCaseStepSpec{name='"
        + name
        + "', procedure='"
        + procedure
        + "', expectedResults='"
        + expectedResults
        + "', steps="
        + steps
        + "}";
  }
}
