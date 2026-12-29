package io.github.venth.vpmcp.domain.snapshot;

import java.util.Objects;

public final class SnapshotDiagramNodeDto {

  private final String nodeId;
  private final String elementId;
  private final String shapeType;
  private final String parentNodeId;
  private final Boolean blackBox;
  private final Boolean collapsed;

  public SnapshotDiagramNodeDto(
      String nodeId,
      String elementId,
      String shapeType,
      String parentNodeId,
      Boolean blackBox,
      Boolean collapsed) {
    this.nodeId = Objects.requireNonNull(nodeId, "nodeId must not be null");
    this.elementId = normalizeNonEmpty(elementId);
    this.shapeType = shapeType != null ? shapeType : "";
    this.parentNodeId = normalizeNonEmpty(parentNodeId);
    this.blackBox = blackBox;
    this.collapsed = collapsed;
  }

  public String getNodeId() {
    return nodeId;
  }

  public String getElementId() {
    return elementId;
  }

  public String getShapeType() {
    return shapeType;
  }

  public String getParentNodeId() {
    return parentNodeId;
  }

  public Boolean getBlackBox() {
    return blackBox;
  }

  public Boolean getCollapsed() {
    return collapsed;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
