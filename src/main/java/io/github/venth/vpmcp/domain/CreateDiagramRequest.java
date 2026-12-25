package io.github.venth.vpmcp.domain;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class CreateDiagramRequest {

  public static final Set<String> SUPPORTED_DIAGRAM_TYPES =
      Collections.unmodifiableSet(
          new LinkedHashSet<>(
              List.of(
                  "ClassDiagram",
                  "InteractionDiagram",
                  "UseCaseDiagram",
                  "ComponentDiagram",
                  "ActivityDiagram",
                  "StateDiagram",
                  "DeploymentDiagram",
                  "PackageDiagram",
                  "CompositeStructureDiagram",
                  "CommunicationDiagram",
                  "TimingDiagram",
                  "BusinessProcessDiagram",
                  "ERDiagram",
                  "RequirementDiagram")));

  public static final Map<String, String> DIAGRAM_TYPE_ALIASES =
      Map.of(
          "BPMNDiagram", "BusinessProcessDiagram",
          "SequenceDiagram", "InteractionDiagram",
          "StateMachineDiagram", "StateDiagram");

  private final String diagramType;
  private final String name;
  private final String documentation;

  public CreateDiagramRequest(String diagramType, String name, String documentation) {
    this.diagramType = diagramType;
    this.name = name;
    this.documentation = documentation;
  }

  public static String normalizeDiagramType(String diagramType) {
    if (diagramType == null) {
      return null;
    }
    String trimmed = diagramType.trim();
    return DIAGRAM_TYPE_ALIASES.getOrDefault(trimmed, trimmed);
  }

  public static boolean isSupportedDiagramType(String diagramType) {
    String normalized = normalizeDiagramType(diagramType);
    return normalized != null && SUPPORTED_DIAGRAM_TYPES.contains(normalized);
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

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreateDiagramRequest)) {
      return false;
    }
    CreateDiagramRequest that = (CreateDiagramRequest) o;
    return Objects.equals(diagramType, that.diagramType)
        && Objects.equals(name, that.name)
        && Objects.equals(documentation, that.documentation);
  }

  @Override
  public int hashCode() {
    return Objects.hash(diagramType, name, documentation);
  }

  @Override
  public String toString() {
    return "CreateDiagramRequest{diagramType='"
        + diagramType
        + "', name='"
        + name
        + "', documentation='"
        + documentation
        + "'}";
  }
}
