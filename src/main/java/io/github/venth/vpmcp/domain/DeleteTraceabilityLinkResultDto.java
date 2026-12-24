package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class DeleteTraceabilityLinkResultDto {

  @SerializedName("deleted")
  private final boolean deleted;

  @SerializedName("kind")
  private final String kind;

  @SerializedName("source_id")
  private final String sourceId;

  @SerializedName("target_id")
  private final String targetId;

  @SerializedName("relationship_id")
  private final String relationshipId;

  public DeleteTraceabilityLinkResultDto(
      boolean deleted, String kind, String sourceId, String targetId, String relationshipId) {
    this.deleted = deleted;
    this.kind = Objects.requireNonNull(kind, "kind must not be null");
    this.sourceId = Objects.requireNonNull(sourceId, "sourceId must not be null");
    this.targetId = Objects.requireNonNull(targetId, "targetId must not be null");
    this.relationshipId =
        relationshipId != null && !relationshipId.isBlank() ? relationshipId : null;
  }

  public boolean isDeleted() {
    return deleted;
  }

  public String getKind() {
    return kind;
  }

  public String getSourceId() {
    return sourceId;
  }

  public String getTargetId() {
    return targetId;
  }

  public String getRelationshipId() {
    return relationshipId;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DeleteTraceabilityLinkResultDto)) {
      return false;
    }
    DeleteTraceabilityLinkResultDto that = (DeleteTraceabilityLinkResultDto) o;
    return deleted == that.deleted
        && kind.equals(that.kind)
        && sourceId.equals(that.sourceId)
        && targetId.equals(that.targetId)
        && Objects.equals(relationshipId, that.relationshipId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(deleted, kind, sourceId, targetId, relationshipId);
  }
}
