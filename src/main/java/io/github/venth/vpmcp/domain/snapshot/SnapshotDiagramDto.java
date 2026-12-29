package io.github.venth.vpmcp.domain.snapshot;

import java.util.List;
import java.util.Objects;

public final class SnapshotDiagramDto {

  private final String id;
  private final String diagramType;
  private final String name;
  private final String documentation;
  private final String artifactRef;
  private final List<SnapshotDiagramNodeDto> nodes;
  private final List<SnapshotDiagramEdgeDto> edges;

  public SnapshotDiagramDto(
      String id,
      String diagramType,
      String name,
      String documentation,
      String artifactRef,
      List<SnapshotDiagramNodeDto> nodes,
      List<SnapshotDiagramEdgeDto> edges) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.diagramType = Objects.requireNonNull(diagramType, "diagramType must not be null");
    this.name = name != null ? name : "";
    this.documentation = normalizeNonEmpty(documentation);
    this.artifactRef = normalizeNonEmpty(artifactRef);
    this.nodes = nodes != null ? List.copyOf(nodes) : List.of();
    this.edges = edges != null ? List.copyOf(edges) : List.of();
  }

  public String getId() {
    return id;
  }

  public String getDiagramType() {
    return diagramType;
  }

  public String getName() {
    return name;
  }

  public String getDocumentation() {
    return documentation;
  }

  public String getArtifactRef() {
    return artifactRef;
  }

  public List<SnapshotDiagramNodeDto> getNodes() {
    return nodes;
  }

  public List<SnapshotDiagramEdgeDto> getEdges() {
    return edges;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
