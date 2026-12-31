package io.github.venth.vpmcp.ports;

import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.DiagramDeletionDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.ProjectSaveResultDto;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;

public interface VpWriteGateway {

  ElementDetailsDto updateElement(String elementId, UpdateElementRequest request);

  ElementDetailsDto createElement(CreateElementRequest request);

  NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request);

  CreatedRelationshipDto createRelationship(CreateRelationshipRequest request);

  DiagramElementRemovalDto removeDiagramElement(String diagramId, String diagramElementId);

  ElementDeletionDto deleteElement(String elementId, boolean confirm);

  default DiagramDeletionDto deleteDiagram(String diagramId, boolean confirm) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default DiagramSummary createDiagram(CreateDiagramRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default SubdiagramLinkDto linkSubdiagram(String elementId, LinkSubdiagramRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default NodeDto updateDiagramElement(
      String diagramId, String diagramElementId, UpdateDiagramElementRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default DiagramLayoutResultDto layoutDiagram(String diagramId, LayoutDiagramRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default CreatedCombinedFragmentDto createCombinedFragment(CreateCombinedFragmentRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default ProjectSaveResultDto saveProject() {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default CreateTraceabilityLinkResultDto createTraceabilityLink(
      CreateTraceabilityLinkRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default DeleteTraceabilityLinkResultDto deleteTraceabilityLink(
      DeleteTraceabilityLinkRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }

  default BatchMutateResultDto batchMutate(BatchMutateRequest request) {
    throw new UnsupportedOperationException("Not yet implemented");
  }
}
