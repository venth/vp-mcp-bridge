package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class UseCaseScenarioDto {

  private final String id;
  private final String name;
  private final List<UseCaseStepDto> steps;
  private final List<UseCaseExtensionDto> extensions;
  private final String activityDiagramId;
  private final String sequenceDiagramId;

  public UseCaseScenarioDto(
      String id,
      String name,
      List<UseCaseStepDto> steps,
      List<UseCaseExtensionDto> extensions,
      Optional<String> activityDiagramId,
      Optional<String> sequenceDiagramId) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.steps = List.copyOf(Objects.requireNonNull(steps, "steps must not be null"));
    this.extensions =
        List.copyOf(Objects.requireNonNull(extensions, "extensions must not be null"));
    String rawActivityId =
        Objects.requireNonNull(activityDiagramId, "activityDiagramId must not be null")
            .orElse(null);
    this.activityDiagramId =
        (rawActivityId == null || rawActivityId.isEmpty()) ? null : rawActivityId;
    String rawSequenceId =
        Objects.requireNonNull(sequenceDiagramId, "sequenceDiagramId must not be null")
            .orElse(null);
    this.sequenceDiagramId =
        (rawSequenceId == null || rawSequenceId.isEmpty()) ? null : rawSequenceId;
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public List<UseCaseStepDto> getSteps() {
    return steps;
  }

  public List<UseCaseExtensionDto> getExtensions() {
    return extensions;
  }

  public Optional<String> getActivityDiagramId() {
    return Optional.ofNullable(activityDiagramId);
  }

  public Optional<String> getSequenceDiagramId() {
    return Optional.ofNullable(sequenceDiagramId);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UseCaseScenarioDto)) {
      return false;
    }
    UseCaseScenarioDto that = (UseCaseScenarioDto) o;
    return id.equals(that.id)
        && name.equals(that.name)
        && steps.equals(that.steps)
        && extensions.equals(that.extensions)
        && Objects.equals(activityDiagramId, that.activityDiagramId)
        && Objects.equals(sequenceDiagramId, that.sequenceDiagramId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, steps, extensions, activityDiagramId, sequenceDiagramId);
  }

  @Override
  public String toString() {
    return "UseCaseScenarioDto{id='"
        + id
        + "', name='"
        + name
        + "', steps="
        + steps
        + ", extensions="
        + extensions
        + ", activityDiagramId="
        + Optional.ofNullable(activityDiagramId)
        + ", sequenceDiagramId="
        + Optional.ofNullable(sequenceDiagramId)
        + "}";
  }
}
