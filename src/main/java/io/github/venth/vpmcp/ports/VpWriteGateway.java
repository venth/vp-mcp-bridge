package io.github.venth.vpmcp.ports;

import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateElementRequest;

public interface VpWriteGateway {

  ElementDetailsDto updateElement(String elementId, UpdateElementRequest request);

  ElementDetailsDto createElement(CreateElementRequest request);

  NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request);

  CreatedRelationshipDto createRelationship(CreateRelationshipRequest request);

  DiagramElementRemovalDto removeDiagramElement(String diagramId, String diagramElementId);

  ElementDeletionDto deleteElement(String elementId, boolean confirm);
}
