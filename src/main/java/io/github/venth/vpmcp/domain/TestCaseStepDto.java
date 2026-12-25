package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class TestCaseStepDto {

  private final String name;
  private final String procedure;
  private final String expectedResults;
  private final List<TestCaseStepDto> steps;

  public TestCaseStepDto(String name, String procedure, String expectedResults) {
    this(name, procedure, expectedResults, List.of());
  }

  public TestCaseStepDto(
      String name, String procedure, String expectedResults, List<TestCaseStepDto> steps) {
    this.name = normalizeNonEmpty(name);
    this.procedure = normalizeNonEmpty(procedure);
    this.expectedResults = normalizeNonEmpty(expectedResults);
    this.steps = (steps == null || steps.isEmpty()) ? null : List.copyOf(steps);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getName() {
    return Optional.ofNullable(name);
  }

  public Optional<String> getProcedure() {
    return Optional.ofNullable(procedure);
  }

  public Optional<String> getExpectedResults() {
    return Optional.ofNullable(expectedResults);
  }

  public List<TestCaseStepDto> getSteps() {
    return steps != null ? steps : List.of();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TestCaseStepDto)) {
      return false;
    }
    TestCaseStepDto that = (TestCaseStepDto) o;
    return Objects.equals(name, that.name)
        && Objects.equals(procedure, that.procedure)
        && Objects.equals(expectedResults, that.expectedResults)
        && Objects.equals(steps, that.steps);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, procedure, expectedResults, steps);
  }

  @Override
  public String toString() {
    return "TestCaseStepDto{name='"
        + name
        + "', procedure='"
        + procedure
        + "', expectedResults='"
        + expectedResults
        + "', steps="
        + getSteps()
        + "}";
  }
}
