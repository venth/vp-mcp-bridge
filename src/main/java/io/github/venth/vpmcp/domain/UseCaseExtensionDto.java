package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class UseCaseExtensionDto {

  private final String id;
  private final String text;
  private final String type;
  private final String extensionPointUseCaseId;
  private final List<UseCaseStepDto> subSteps;

  public UseCaseExtensionDto(
      String id,
      String text,
      String type,
      Optional<String> extensionPointUseCaseId,
      List<UseCaseStepDto> subSteps) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.text = Objects.requireNonNull(text, "text must not be null");
    this.type = Objects.requireNonNull(type, "type must not be null");
    String rawExtensionPointId =
        Objects.requireNonNull(extensionPointUseCaseId, "extensionPointUseCaseId must not be null")
            .orElse(null);
    this.extensionPointUseCaseId =
        (rawExtensionPointId == null || rawExtensionPointId.isEmpty()) ? null : rawExtensionPointId;
    this.subSteps = List.copyOf(Objects.requireNonNull(subSteps, "subSteps must not be null"));
  }

  public String getId() {
    return id;
  }

  public String getText() {
    return text;
  }

  public String getType() {
    return type;
  }

  public Optional<String> getExtensionPointUseCaseId() {
    return Optional.ofNullable(extensionPointUseCaseId);
  }

  public List<UseCaseStepDto> getSubSteps() {
    return subSteps;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UseCaseExtensionDto)) {
      return false;
    }
    UseCaseExtensionDto that = (UseCaseExtensionDto) o;
    return id.equals(that.id)
        && text.equals(that.text)
        && type.equals(that.type)
        && Objects.equals(extensionPointUseCaseId, that.extensionPointUseCaseId)
        && subSteps.equals(that.subSteps);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, text, type, extensionPointUseCaseId, subSteps);
  }

  @Override
  public String toString() {
    return "UseCaseExtensionDto{id='"
        + id
        + "', text='"
        + text
        + "', type='"
        + type
        + "', extensionPointUseCaseId="
        + Optional.ofNullable(extensionPointUseCaseId)
        + ", subSteps="
        + subSteps
        + "}";
  }
}
