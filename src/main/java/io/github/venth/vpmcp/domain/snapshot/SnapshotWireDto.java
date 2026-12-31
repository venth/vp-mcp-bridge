package io.github.venth.vpmcp.domain.snapshot;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Raw, geometry-free semantic snapshot wire envelope ({@code wireVersion: 1}) exported in a single
 * Swing EDT pass. Canonicalization, semantic keys, fingerprinting, and {@code contentHash} belong
 * to the Go {@code internal/modeldiff} package.
 */
public final class SnapshotWireDto {

  public static final int WIRE_VERSION = 1;

  private final int wireVersion;
  private final SnapshotScopeDto scope;
  private final SnapshotMetadataDto metadata;
  private final List<SnapshotElementDto> elements;
  private final List<SnapshotRelationshipDto> relationships;
  private final List<SnapshotDiagramDto> diagrams;
  private final List<SnapshotReferencedDiagramDto> referencedDiagrams;
  private final Map<String, Object> artifacts;

  public SnapshotWireDto(
      SnapshotScopeDto scope,
      SnapshotMetadataDto metadata,
      List<SnapshotElementDto> elements,
      List<SnapshotRelationshipDto> relationships,
      List<SnapshotDiagramDto> diagrams) {
    this(
        WIRE_VERSION,
        scope,
        metadata,
        elements,
        relationships,
        diagrams,
        null,
        Collections.emptyMap());
  }

  public SnapshotWireDto(
      SnapshotScopeDto scope,
      SnapshotMetadataDto metadata,
      List<SnapshotElementDto> elements,
      List<SnapshotRelationshipDto> relationships,
      List<SnapshotDiagramDto> diagrams,
      List<SnapshotReferencedDiagramDto> referencedDiagrams) {
    this(
        WIRE_VERSION,
        scope,
        metadata,
        elements,
        relationships,
        diagrams,
        referencedDiagrams,
        Collections.emptyMap());
  }

  public SnapshotWireDto(
      int wireVersion,
      SnapshotScopeDto scope,
      SnapshotMetadataDto metadata,
      List<SnapshotElementDto> elements,
      List<SnapshotRelationshipDto> relationships,
      List<SnapshotDiagramDto> diagrams,
      Map<String, Object> artifacts) {
    this(wireVersion, scope, metadata, elements, relationships, diagrams, null, artifacts);
  }

  public SnapshotWireDto(
      int wireVersion,
      SnapshotScopeDto scope,
      SnapshotMetadataDto metadata,
      List<SnapshotElementDto> elements,
      List<SnapshotRelationshipDto> relationships,
      List<SnapshotDiagramDto> diagrams,
      List<SnapshotReferencedDiagramDto> referencedDiagrams,
      Map<String, Object> artifacts) {
    this.wireVersion = wireVersion;
    this.scope = Objects.requireNonNull(scope, "scope must not be null");
    this.metadata = Objects.requireNonNull(metadata, "metadata must not be null");
    this.elements = elements != null ? List.copyOf(elements) : List.of();
    this.relationships = relationships != null ? List.copyOf(relationships) : List.of();
    this.diagrams = diagrams != null ? List.copyOf(diagrams) : List.of();
    this.referencedDiagrams =
        (referencedDiagrams == null || referencedDiagrams.isEmpty())
            ? null
            : List.copyOf(referencedDiagrams);
    this.artifacts = artifacts != null ? Map.copyOf(artifacts) : Collections.emptyMap();
  }

  public int getWireVersion() {
    return wireVersion;
  }

  public SnapshotScopeDto getScope() {
    return scope;
  }

  public SnapshotMetadataDto getMetadata() {
    return metadata;
  }

  public List<SnapshotElementDto> getElements() {
    return elements;
  }

  public List<SnapshotRelationshipDto> getRelationships() {
    return relationships;
  }

  public List<SnapshotDiagramDto> getDiagrams() {
    return diagrams;
  }

  public List<SnapshotReferencedDiagramDto> getReferencedDiagrams() {
    return referencedDiagrams;
  }

  public Map<String, Object> getArtifacts() {
    return artifacts;
  }
}
