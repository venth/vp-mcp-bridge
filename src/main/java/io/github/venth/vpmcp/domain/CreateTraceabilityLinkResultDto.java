package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class CreateTraceabilityLinkResultDto {

  @SerializedName("created")
  private final boolean created;

  @SerializedName("already_exists")
  private final boolean alreadyExists;

  @SerializedName("kind")
  private final String kind;

  @SerializedName("source_id")
  private final String sourceId;

  @SerializedName("target_id")
  private final String targetId;

  @SerializedName("relationship_id")
  private final String relationshipId;

  public CreateTraceabilityLinkResultDto(
      boolean created,
      boolean alreadyExists,
      String kind,
      String sourceId,
      String targetId,
      String relationshipId) {
    this.created = created;
    this.alreadyExists = alreadyExists;
    this.kind = Objects.requireNonNull(kind, "kind must not be null");
    this.sourceId = Objects.requireNonNull(sourceId, "sourceId must not be null");
    this.targetId = Objects.requireNonNull(targetId, "targetId must not be null");
    this.relationshipId =
        relationshipId != null && !relationshipId.isBlank() ? relationshipId : null;
  }

  public boolean isCreated() {
    return created;
  }

  public boolean isAlreadyExists() {
    return alreadyExists;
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
    if (!(o instanceof CreateTraceabilityLinkResultDto)) {
      return false;
    }
    CreateTraceabilityLinkResultDto that = (CreateTraceabilityLinkResultDto) o;
    return created == that.created
        && alreadyExists == that.alreadyExists
        && kind.equals(that.kind)
        && sourceId.equals(that.sourceId)
        && targetId.equals(that.targetId)
        && Objects.equals(relationshipId, that.relationshipId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(created, alreadyExists, kind, sourceId, targetId, relationshipId);
  }
}
