package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class CreateRelationshipRequest {

  private final String relationshipType;
  private final String fromId;
  private final String toId;
  private final String name;
  private final String documentation;
  private final List<String> stereotypes;
  private final String diagramId;
  private final String fromShapeId;
  private final String toShapeId;

  public CreateRelationshipRequest(
      String relationshipType,
      String fromId,
      String toId,
      String name,
      String documentation,
      List<String> stereotypes,
      String diagramId,
      String fromShapeId,
      String toShapeId) {
    this.relationshipType = relationshipType;
    this.fromId = fromId;
    this.toId = toId;
    this.name = name;
    this.documentation = documentation;
    this.stereotypes = stereotypes != null ? List.copyOf(stereotypes) : List.of();
    this.diagramId = diagramId;
    this.fromShapeId = fromShapeId;
    this.toShapeId = toShapeId;
  }

  public String getRelationshipType() {
    return relationshipType;
  }

  public String getFromId() {
    return fromId;
  }

  public String getToId() {
    return toId;
  }

  public String getName() {
    return name;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getFromShapeId() {
    return fromShapeId;
  }

  public String getToShapeId() {
    return toShapeId;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreateRelationshipRequest)) {
      return false;
    }
    CreateRelationshipRequest that = (CreateRelationshipRequest) o;
    return Objects.equals(relationshipType, that.relationshipType)
        && Objects.equals(fromId, that.fromId)
        && Objects.equals(toId, that.toId)
        && Objects.equals(name, that.name)
        && Objects.equals(documentation, that.documentation)
        && stereotypes.equals(that.stereotypes)
        && Objects.equals(diagramId, that.diagramId)
        && Objects.equals(fromShapeId, that.fromShapeId)
        && Objects.equals(toShapeId, that.toShapeId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        relationshipType,
        fromId,
        toId,
        name,
        documentation,
        stereotypes,
        diagramId,
        fromShapeId,
        toShapeId);
  }

  @Override
  public String toString() {
    return "CreateRelationshipRequest{relationshipType='"
        + relationshipType
        + "', fromId='"
        + fromId
        + "', toId='"
        + toId
        + "', name='"
        + name
        + "', documentation='"
        + documentation
        + "', stereotypes="
        + stereotypes
        + ", diagramId='"
        + diagramId
        + "', fromShapeId='"
        + fromShapeId
        + "', toShapeId='"
        + toShapeId
        + "'}";
  }
}
