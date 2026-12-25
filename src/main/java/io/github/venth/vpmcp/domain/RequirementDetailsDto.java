package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class RequirementDetailsDto {

  private final String requirementId;
  private final String text;
  private final String source;
  private final String kind;
  private final String verifyMethod;
  private final String risk;
  private final String parentRequirementId;

  public RequirementDetailsDto(
      String requirementId,
      String text,
      String source,
      String kind,
      String verifyMethod,
      String risk,
      String parentRequirementId) {
    this.requirementId = normalizeNonEmpty(requirementId);
    this.text = normalizeNonEmpty(text);
    this.source = normalizeNonEmpty(source);
    this.kind = normalizeNonEmpty(kind);
    this.verifyMethod = normalizeNonEmpty(verifyMethod);
    this.risk = normalizeNonEmpty(risk);
    this.parentRequirementId = normalizeNonEmpty(parentRequirementId);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getRequirementId() {
    return Optional.ofNullable(requirementId);
  }

  public Optional<String> getText() {
    return Optional.ofNullable(text);
  }

  public Optional<String> getSource() {
    return Optional.ofNullable(source);
  }

  public Optional<String> getKind() {
    return Optional.ofNullable(kind);
  }

  public Optional<String> getVerifyMethod() {
    return Optional.ofNullable(verifyMethod);
  }

  public Optional<String> getRisk() {
    return Optional.ofNullable(risk);
  }

  public Optional<String> getParentRequirementId() {
    return Optional.ofNullable(parentRequirementId);
  }

  public boolean isEmpty() {
    return requirementId == null
        && text == null
        && source == null
        && kind == null
        && verifyMethod == null
        && risk == null
        && parentRequirementId == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof RequirementDetailsDto)) {
      return false;
    }
    RequirementDetailsDto that = (RequirementDetailsDto) o;
    return Objects.equals(requirementId, that.requirementId)
        && Objects.equals(text, that.text)
        && Objects.equals(source, that.source)
        && Objects.equals(kind, that.kind)
        && Objects.equals(verifyMethod, that.verifyMethod)
        && Objects.equals(risk, that.risk)
        && Objects.equals(parentRequirementId, that.parentRequirementId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(requirementId, text, source, kind, verifyMethod, risk, parentRequirementId);
  }

  @Override
  public String toString() {
    return "RequirementDetailsDto{requirementId='"
        + requirementId
        + "', text='"
        + text
        + "', source='"
        + source
        + "', kind='"
        + kind
        + "', verifyMethod='"
        + verifyMethod
        + "', risk='"
        + risk
        + "', parentRequirementId='"
        + parentRequirementId
        + "'}";
  }
}
