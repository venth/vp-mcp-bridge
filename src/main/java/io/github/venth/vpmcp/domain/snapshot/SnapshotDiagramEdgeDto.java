package io.github.venth.vpmcp.domain.snapshot;

import java.util.List;
import java.util.Objects;

public final class SnapshotDiagramEdgeDto {

  private final String edgeId;
  private final String relationshipId;
  private final String modelType;
  private final String sourceNodeId;
  private final String targetNodeId;
  private final String name;
  private final List<String> stereotypes;
  private final Integer sequenceIndex;

  public SnapshotDiagramEdgeDto(
      String edgeId,
      String relationshipId,
      String modelType,
      String sourceNodeId,
      String targetNodeId,
      String name,
      List<String> stereotypes,
      Integer sequenceIndex) {
    this.edgeId = Objects.requireNonNull(edgeId, "edgeId must not be null");
    this.relationshipId = normalizeNonEmpty(relationshipId);
    this.modelType = modelType != null ? modelType : "";
    this.sourceNodeId = normalizeNonEmpty(sourceNodeId);
    this.targetNodeId = normalizeNonEmpty(targetNodeId);
    this.name = name != null ? name : "";
    this.stereotypes = stereotypes != null ? List.copyOf(stereotypes) : List.of();
    this.sequenceIndex = sequenceIndex;
  }

  public String getEdgeId() {
    return edgeId;
  }

  public String getRelationshipId() {
    return relationshipId;
  }

  public String getModelType() {
    return modelType;
  }

  public String getSourceNodeId() {
    return sourceNodeId;
  }

  public String getTargetNodeId() {
    return targetNodeId;
  }

  public String getName() {
    return name;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public Integer getSequenceIndex() {
    return sequenceIndex;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
