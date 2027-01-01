package io.github.venth.vpmcp.ports;

import io.github.venth.vpmcp.domain.BpmnXmlExportDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramImageExportDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ExportDiagramImageRequest;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.ModelTreeDto;
import io.github.venth.vpmcp.domain.OrphanAuditResultDto;
import io.github.venth.vpmcp.domain.PackageListDto;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.domain.TraceabilityGraphDto;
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

  default Optional<BpmnXmlExportDto> exportBpmnXml(String diagramId, boolean includeVpExtensions) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default ProjectInfoDto getProjectInfo() {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default PackageListDto listPackages(String rootElementId, int maxDepth) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default ModelTreeDto getModelTree(
      String rootElementId,
      int maxDepth,
      List<String> types,
      boolean offDiagramOnly,
      int maxNodes) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default OrphanAuditResultDto findOrphanElements(
      String rootElementId, List<String> types, boolean includeDuplicates, String duplicateScope) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default Optional<TraceabilityGraphDto> getTraceability(
      String elementId, String direction, int maxDepth, List<String> linkKinds, int maxNodes) {
    throw new UnsupportedOperationException("Not yet implemented");
  }
}
