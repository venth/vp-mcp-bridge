package io.github.venth.vpmcp.domain;

public final class DeleteTraceabilityLinkRequest {

  private final String sourceId;
  private final String targetId;
  private final String kind;
  private final String relationshipId;

  public DeleteTraceabilityLinkRequest(
      String sourceId, String targetId, String kind, String relationshipId) {
    this.sourceId = sourceId;
    this.targetId = targetId;
    this.kind = kind;
    this.relationshipId = relationshipId;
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

  public String getRelationshipId() {
    return relationshipId;
  }
}
