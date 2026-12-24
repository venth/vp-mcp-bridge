package io.github.venth.vpmcp.ports;

import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramImageExportDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ExportDiagramImageRequest;
import io.github.venth.vpmcp.domain.HealthStatus;
import java.util.List;
import java.util.Optional;

public interface VpGateway {

  HealthStatus getHealth();

  List<DiagramSummary> listDiagrams();

  Optional<DiagramGraph> getDiagram(String diagramId, boolean includeBounds, boolean includeDocs);

  Optional<DiagramGraph> getActiveDiagram(boolean includeBounds, boolean includeDocs);

  default Optional<ElementDetailsDto> getElement(String elementId) {
    return getElement(elementId, false, false, false, false, false);
  }

  default Optional<ElementDetailsDto> getElement(String elementId, boolean includeChildren) {
    return getElement(elementId, includeChildren, false, false, false, false);
  }

  default Optional<ElementDetailsDto> getElement(
      String elementId,
      boolean includeChildren,
      boolean includeRelationships,
      boolean includeDiagrams) {
    return getElement(
        elementId, includeChildren, includeRelationships, includeDiagrams, false, false);
  }

  Optional<ElementDetailsDto> getElement(
      String elementId,
      boolean includeChildren,
      boolean includeRelationships,
      boolean includeDiagrams,
      boolean includeTaggedValues,
      boolean includeScenarios);

  ElementSearchResultDto searchElements(
      String query, String modelType, String stereotype, int limit, int offset);

  default Optional<DiagramImageExportDto> exportDiagramImage(
      String diagramId, ExportDiagramImageRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }
}
