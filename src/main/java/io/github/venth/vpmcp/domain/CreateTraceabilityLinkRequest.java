package io.github.venth.vpmcp.domain;

public final class CreateTraceabilityLinkRequest {

  private final String sourceId;
  private final String targetId;
  private final String kind;
  private final String name;
  private final String documentation;

  public CreateTraceabilityLinkRequest(
      String sourceId, String targetId, String kind, String name, String documentation) {
    this.sourceId = sourceId;
    this.targetId = targetId;
    this.kind = kind;
    this.name = name;
    this.documentation = documentation;
  }

  public String getSourceId() {
    return sourceId;
  }

  public String getTargetId() {
    return targetId;
  }

  public String getKind() {
    return kind;
  }

  public String getName() {
    return name;
  }

  public String getDocumentation() {
    return documentation;
  }
}
