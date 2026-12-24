package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class TraceabilityLinkDto {

  @SerializedName("kind")
  private final String kind;

  @SerializedName("source_id")
  private final String sourceId;

  @SerializedName("target_id")
  private final String targetId;

  @SerializedName("relationship_id")
  private final String relationshipId;

  @SerializedName("name")
  private final String name;

  @SerializedName("stereotype")
  private final String stereotype;

  public TraceabilityLinkDto(
      String kind,
      String sourceId,
      String targetId,
      String relationshipId,
      String name,
      String stereotype) {
    this.kind = Objects.requireNonNull(kind, "kind must not be null");
    this.sourceId = Objects.requireNonNull(sourceId, "sourceId must not be null");
    this.targetId = Objects.requireNonNull(targetId, "targetId must not be null");
    this.relationshipId =
        relationshipId != null && !relationshipId.isBlank() ? relationshipId : null;
    this.name = name != null && !name.isBlank() ? name : null;
    this.stereotype = stereotype != null && !stereotype.isBlank() ? stereotype : null;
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

  public String getName() {
    return name;
  }

  public String getStereotype() {
    return stereotype;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TraceabilityLinkDto)) {
      return false;
    }
    TraceabilityLinkDto that = (TraceabilityLinkDto) o;
    return kind.equals(that.kind)
        && sourceId.equals(that.sourceId)
        && targetId.equals(that.targetId)
        && Objects.equals(relationshipId, that.relationshipId)
        && Objects.equals(name, that.name)
        && Objects.equals(stereotype, that.stereotype);
  }

  @Override
  public int hashCode() {
    return Objects.hash(kind, sourceId, targetId, relationshipId, name, stereotype);
  }
}
