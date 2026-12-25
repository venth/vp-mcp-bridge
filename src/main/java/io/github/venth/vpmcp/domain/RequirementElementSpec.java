package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class RequirementElementSpec {

  private final String requirementId;
  private final String text;
  private final String source;
  private final String kind;
  private final String verifyMethod;
  private final String risk;

  public RequirementElementSpec(
      String requirementId,
      String text,
      String source,
      String kind,
      String verifyMethod,
      String risk) {
    this.requirementId = requirementId;
    this.text = text;
    this.source = source;
    this.kind = kind;
    this.verifyMethod = verifyMethod;
    this.risk = risk;
  }

  public String getRequirementId() {
    return requirementId;
  }

  public String getText() {
    return text;
  }

  public String getSource() {
    return source;
  }

  public String getKind() {
    return kind;
  }

  public String getVerifyMethod() {
    return verifyMethod;
  }

  public String getRisk() {
    return risk;
  }

  public boolean hasAnyField() {
    return requirementId != null
        || text != null
        || source != null
        || kind != null
        || verifyMethod != null
        || risk != null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof RequirementElementSpec)) {
      return false;
    }
    RequirementElementSpec that = (RequirementElementSpec) o;
    return Objects.equals(requirementId, that.requirementId)
        && Objects.equals(text, that.text)
        && Objects.equals(source, that.source)
        && Objects.equals(kind, that.kind)
        && Objects.equals(verifyMethod, that.verifyMethod)
        && Objects.equals(risk, that.risk);
  }

  @Override
  public int hashCode() {
    return Objects.hash(requirementId, text, source, kind, verifyMethod, risk);
  }

  @Override
  public String toString() {
    return "RequirementElementSpec{requirementId='"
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
        + "'}";
  }
}
