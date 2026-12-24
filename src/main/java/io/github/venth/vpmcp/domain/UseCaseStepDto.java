package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class UseCaseStepDto {

  private final String id;
  private final String text;
  private final String type;
  private final List<UseCaseStepDto> subSteps;
  private final List<UseCaseExtensionDto> extensions;

  public UseCaseStepDto(
      String id,
      String text,
      String type,
      List<UseCaseStepDto> subSteps,
      List<UseCaseExtensionDto> extensions) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.text = Objects.requireNonNull(text, "text must not be null");
    this.type = Objects.requireNonNull(type, "type must not be null");
    this.subSteps = List.copyOf(Objects.requireNonNull(subSteps, "subSteps must not be null"));
    this.extensions =
        List.copyOf(Objects.requireNonNull(extensions, "extensions must not be null"));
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

  public List<UseCaseStepDto> getSubSteps() {
    return subSteps;
  }

  public List<UseCaseExtensionDto> getExtensions() {
    return extensions;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UseCaseStepDto)) {
      return false;
    }
    UseCaseStepDto that = (UseCaseStepDto) o;
    return id.equals(that.id)
        && text.equals(that.text)
        && type.equals(that.type)
        && subSteps.equals(that.subSteps)
        && extensions.equals(that.extensions);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, text, type, subSteps, extensions);
  }

  @Override
  public String toString() {
    return "UseCaseStepDto{id='"
        + id
        + "', text='"
        + text
        + "', type='"
        + type
        + "', subSteps="
        + subSteps
        + ", extensions="
        + extensions
        + "}";
  }
}
