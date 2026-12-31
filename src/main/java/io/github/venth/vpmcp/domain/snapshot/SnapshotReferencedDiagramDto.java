package io.github.venth.vpmcp.domain.snapshot;

import java.util.Objects;

public final class SnapshotReferencedDiagramDto {

  private final String id;
  private final String diagramType;
  private final String name;

  public SnapshotReferencedDiagramDto(String id, String diagramType, String name) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.diagramType = Objects.requireNonNull(diagramType, "diagramType must not be null");
    this.name = name != null ? name : "";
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
}
