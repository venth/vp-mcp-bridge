package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class CreatedRelationshipDto {

  private final String id;
  private final String modelType;
  private final String name;
  private final String fromId;
  private final String toId;
  private final List<String> stereotypes;
  private final String documentation;
  private final String diagramId;
  private final String connectorId;

  public CreatedRelationshipDto(
      String id,
      String modelType,
      String name,
      String fromId,
      String toId,
      List<String> stereotypes,
      String documentation,
      String diagramId,
      String connectorId) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.fromId = Objects.requireNonNull(fromId, "fromId must not be null");
    this.toId = Objects.requireNonNull(toId, "toId must not be null");
    this.stereotypes =
        List.copyOf(Objects.requireNonNull(stereotypes, "stereotypes must not be null"));
    this.documentation = Objects.requireNonNull(documentation, "documentation must not be null");
    this.diagramId = (diagramId == null || diagramId.isEmpty()) ? null : diagramId;
    this.connectorId = (connectorId == null || connectorId.isEmpty()) ? null : connectorId;
  }

  public String getId() {
    return id;
  }

  public String getModelType() {
    return modelType;
  }

  public String getName() {
    return name;
  }

  public String getFromId() {
    return fromId;
  }

  public String getToId() {
    return toId;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDocumentation() {
    return documentation;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getConnectorId() {
    return connectorId;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreatedRelationshipDto)) {
      return false;
    }
    CreatedRelationshipDto that = (CreatedRelationshipDto) o;
    return id.equals(that.id)
        && modelType.equals(that.modelType)
        && name.equals(that.name)
        && fromId.equals(that.fromId)
        && toId.equals(that.toId)
        && stereotypes.equals(that.stereotypes)
        && documentation.equals(that.documentation)
        && Objects.equals(diagramId, that.diagramId)
        && Objects.equals(connectorId, that.connectorId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        id, modelType, name, fromId, toId, stereotypes, documentation, diagramId, connectorId);
  }

  @Override
  public String toString() {
    return "CreatedRelationshipDto{id='"
        + id
        + "', modelType='"
        + modelType
        + "', name='"
        + name
        + "', fromId='"
        + fromId
        + "', toId='"
        + toId
        + "', stereotypes="
        + stereotypes
        + ", documentation='"
        + documentation
        + "', diagramId='"
        + diagramId
        + "', connectorId='"
        + connectorId
        + "'}";
  }
}
