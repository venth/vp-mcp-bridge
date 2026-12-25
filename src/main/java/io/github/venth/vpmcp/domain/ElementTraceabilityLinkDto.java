package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;

public final class ElementTraceabilityLinkDto {

  @SerializedName("kind")
  private final String kind;

  @SerializedName("element_id")
  private final String elementId;

  @SerializedName("element_name")
  private final String elementName;

  @SerializedName("element_type")
  private final String elementType;

  @SerializedName("relationship_id")
  private final String relationshipId;

  @SerializedName("relationship_type")
  private final String relationshipType;

  public ElementTraceabilityLinkDto(
      String kind,
      String elementId,
      String elementName,
      String elementType,
      String relationshipId) {
    this(kind, elementId, elementName, elementType, relationshipId, null);
  }

  public ElementTraceabilityLinkDto(
      String kind,
      String elementId,
      String elementName,
      String elementType,
      String relationshipId,
      String relationshipType) {
    this.kind = Objects.requireNonNull(kind, "kind must not be null");
    this.elementId = Objects.requireNonNull(elementId, "elementId must not be null");
    this.elementName = Objects.requireNonNull(elementName, "elementName must not be null");
    this.elementType = Objects.requireNonNull(elementType, "elementType must not be null");
    this.relationshipId =
        relationshipId != null && !relationshipId.isBlank() ? relationshipId : null;
    this.relationshipType =
        relationshipType != null && !relationshipType.isBlank() ? relationshipType : null;
  }

  public String getKind() {
    return kind;
  }

  public String getElementId() {
    return elementId;
  }

  public String getElementName() {
    return elementName;
  }

  public String getElementType() {
    return elementType;
  }

  public String getRelationshipId() {
    return relationshipId;
  }

  public String getRelationshipType() {
    return relationshipType;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ElementTraceabilityLinkDto)) {
      return false;
    }
    ElementTraceabilityLinkDto that = (ElementTraceabilityLinkDto) o;
    return kind.equals(that.kind)
        && elementId.equals(that.elementId)
        && elementName.equals(that.elementName)
        && elementType.equals(that.elementType)
        && Objects.equals(relationshipId, that.relationshipId)
        && Objects.equals(relationshipType, that.relationshipType);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        kind, elementId, elementName, elementType, relationshipId, relationshipType);
  }
}
