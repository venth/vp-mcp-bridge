package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class UseCaseDetailsDto {

  private final String preConditions;
  private final String postConditions;
  private final List<UseCaseScenarioDto> scenarios;
  private final List<UseCaseFlowDto> flows;
  private final List<UseCaseExtensionPointDto> extensionPoints;
  private final Boolean scenariosTruncated;

  public UseCaseDetailsDto(
      Optional<String> preConditions,
      Optional<String> postConditions,
      List<UseCaseScenarioDto> scenarios,
      List<UseCaseFlowDto> flows,
      List<UseCaseExtensionPointDto> extensionPoints,
      boolean scenariosTruncated) {
    String rawPre =
        Objects.requireNonNull(preConditions, "preConditions must not be null").orElse(null);
    this.preConditions = (rawPre == null || rawPre.isEmpty()) ? null : rawPre;
    String rawPost =
        Objects.requireNonNull(postConditions, "postConditions must not be null").orElse(null);
    this.postConditions = (rawPost == null || rawPost.isEmpty()) ? null : rawPost;
    this.scenarios = List.copyOf(Objects.requireNonNull(scenarios, "scenarios must not be null"));
    this.flows = List.copyOf(Objects.requireNonNull(flows, "flows must not be null"));
    this.extensionPoints =
        List.copyOf(Objects.requireNonNull(extensionPoints, "extensionPoints must not be null"));
    this.scenariosTruncated = scenariosTruncated ? Boolean.TRUE : null;
  }

  public Optional<String> getPreConditions() {
    return Optional.ofNullable(preConditions);
  }

  public Optional<String> getPostConditions() {
    return Optional.ofNullable(postConditions);
  }

  public List<UseCaseScenarioDto> getScenarios() {
    return scenarios;
  }

  public List<UseCaseFlowDto> getFlows() {
    return flows;
  }

  public List<UseCaseExtensionPointDto> getExtensionPoints() {
    return extensionPoints;
  }

  public boolean isScenariosTruncated() {
    return Boolean.TRUE.equals(scenariosTruncated);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UseCaseDetailsDto)) {
      return false;
    }
    UseCaseDetailsDto that = (UseCaseDetailsDto) o;
    return Objects.equals(preConditions, that.preConditions)
        && Objects.equals(postConditions, that.postConditions)
        && scenarios.equals(that.scenarios)
        && flows.equals(that.flows)
        && extensionPoints.equals(that.extensionPoints)
        && Objects.equals(scenariosTruncated, that.scenariosTruncated);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        preConditions, postConditions, scenarios, flows, extensionPoints, scenariosTruncated);
  }

  @Override
  public String toString() {
    return "UseCaseDetailsDto{preConditions="
        + Optional.ofNullable(preConditions)
        + ", postConditions="
        + Optional.ofNullable(postConditions)
        + ", scenarios="
        + scenarios
        + ", flows="
        + flows
        + ", extensionPoints="
        + extensionPoints
        + ", scenariosTruncated="
        + isScenariosTruncated()
        + "}";
  }
}
