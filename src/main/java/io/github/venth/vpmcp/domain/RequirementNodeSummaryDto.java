package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class RequirementNodeSummaryDto {

  private final String parentId;
  private final String requirementId;
  private final String text;
  private final String kind;
  private final String verifyMethod;
  private final String risk;

  public RequirementNodeSummaryDto(
      String parentId,
      String requirementId,
      String text,
      String kind,
      String verifyMethod,
      String risk) {
    this.parentId = normalizeNonEmpty(parentId);
    this.requirementId = normalizeNonEmpty(requirementId);
    this.text = normalizeNonEmpty(text);
    this.kind = normalizeNonEmpty(kind);
    this.verifyMethod = normalizeNonEmpty(verifyMethod);
    this.risk = normalizeNonEmpty(risk);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getParentId() {
    return Optional.ofNullable(parentId);
  }

  public Optional<String> getRequirementId() {
    return Optional.ofNullable(requirementId);
  }

  public Optional<String> getText() {
    return Optional.ofNullable(text);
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

  public boolean isEmpty() {
    return parentId == null
        && requirementId == null
        && text == null
        && kind == null
        && verifyMethod == null
        && risk == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof RequirementNodeSummaryDto)) {
      return false;
    }
    RequirementNodeSummaryDto that = (RequirementNodeSummaryDto) o;
    return Objects.equals(parentId, that.parentId)
        && Objects.equals(requirementId, that.requirementId)
        && Objects.equals(text, that.text)
        && Objects.equals(kind, that.kind)
        && Objects.equals(verifyMethod, that.verifyMethod)
        && Objects.equals(risk, that.risk);
  }

  @Override
  public int hashCode() {
    return Objects.hash(parentId, requirementId, text, kind, verifyMethod, risk);
  }

  @Override
  public String toString() {
    return "RequirementNodeSummaryDto{parentId='"
        + parentId
        + "', requirementId='"
        + requirementId
        + "', text='"
        + text
        + "', kind='"
        + kind
        + "', verifyMethod='"
        + verifyMethod
        + "', risk='"
        + risk
        + "'}";
  }
}
