package io.github.venth.vpmcp.domain.snapshot;

import java.util.Objects;

public final class SnapshotScopeDto {

  public static final String KIND_PROJECT = "project";
  public static final String KIND_DIAGRAM = "diagram";

  private final String kind;
  private final String rootDiagramId;

  public SnapshotScopeDto(String kind, String rootDiagramId) {
    this.kind = Objects.requireNonNull(kind, "kind must not be null");
    this.rootDiagramId = normalizeNonEmpty(rootDiagramId);
  }

  public static SnapshotScopeDto project() {
    return new SnapshotScopeDto(KIND_PROJECT, null);
  }

  public static SnapshotScopeDto diagram(String rootDiagramId) {
    return new SnapshotScopeDto(
        KIND_DIAGRAM, Objects.requireNonNull(rootDiagramId, "rootDiagramId must not be null"));
  }

  public String getKind() {
    return kind;
  }

  public String getRootDiagramId() {
    return rootDiagramId;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
