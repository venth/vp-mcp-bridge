package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.Objects;
import java.util.Optional;

public final class DeploymentDetailExtractor {

  public static final String MANIFEST_STEREOTYPE = "manifest";

  private final TextSanitizer textSanitizer;

  public DeploymentDetailExtractor() {
    this(new TextSanitizer());
  }

  public DeploymentDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public Optional<DeploymentDetailsDto> extractDetails(IModelElement element) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof INode) {
      INode node = (INode) element;
      if (node.isActive()) {
        return Optional.of(DeploymentDetailsDto.node(true));
      }
      return Optional.empty();
    }
    if (element instanceof IArtifact) {
      IArtifact artifact = (IArtifact) element;
      String fileName = sanitizePlain(artifact.getFileName());
      DeploymentDetailsDto dto = DeploymentDetailsDto.artifact(fileName);
      return dto.isEmpty() ? Optional.empty() : Optional.of(dto);
    }
    if (element instanceof IDeploymentSpecification) {
      IDeploymentSpecification spec = (IDeploymentSpecification) element;
      String fileName = sanitizePlain(spec.getFileName());
      String deploymentLocation = sanitizePlain(spec.getDeploymentLocation());
      String executionLocation = sanitizePlain(spec.getExecutionLocation());
      DeploymentDetailsDto dto =
          DeploymentDetailsDto.deploymentSpecification(
              fileName, deploymentLocation, executionLocation);
      return dto.isEmpty() ? Optional.empty() : Optional.of(dto);
    }
    if (isManifestation(element)) {
      return Optional.of(DeploymentDetailsDto.manifestation());
    }
    return Optional.empty();
  }

  public Optional<DeploymentNodeSummaryDto> extractNodeSummary(
      IModelElement element, IShapeUIModel shape) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof INode) {
      INode node = (INode) element;
      String parentId = resolveDeploymentParentId(node, shape);
      Boolean isActive = node.isActive() ? Boolean.TRUE : null;
      DeploymentNodeSummaryDto summary =
          new DeploymentNodeSummaryDto(parentId, null, null, null, isActive);
      return summary.isEmpty() ? Optional.empty() : Optional.of(summary);
    }
    if (element instanceof IArtifact) {
      IArtifact artifact = (IArtifact) element;
      String parentId = resolveDeploymentParentId(artifact, shape);
      String fileName = sanitizePlain(artifact.getFileName());
      DeploymentNodeSummaryDto summary =
          new DeploymentNodeSummaryDto(parentId, fileName, null, null, null);
      return summary.isEmpty() ? Optional.empty() : Optional.of(summary);
    }
    if (element instanceof IDeploymentSpecification) {
      IDeploymentSpecification spec = (IDeploymentSpecification) element;
      String parentId = resolveDeploymentParentId(spec, shape);
      String fileName = sanitizePlain(spec.getFileName());
      String deploymentLocation = sanitizePlain(spec.getDeploymentLocation());
      String executionLocation = sanitizePlain(spec.getExecutionLocation());
      DeploymentNodeSummaryDto summary =
          new DeploymentNodeSummaryDto(
              parentId, fileName, deploymentLocation, executionLocation, null);
      return summary.isEmpty() ? Optional.empty() : Optional.of(summary);
    }
    return Optional.empty();
  }

  public Optional<DeploymentEdgeSummaryDto> extractEdgeSummary(IModelElement element) {
    if (isManifestation(element)) {
      return Optional.of(new DeploymentEdgeSummaryDto(Boolean.TRUE));
    }
    return Optional.empty();
  }

  public boolean isManifestation(IModelElement element) {
    if (!(element instanceof IDependency)) {
      return false;
    }
    if (element.hasStereotype(MANIFEST_STEREOTYPE)) {
      return true;
    }
    IStereotype[] stereotypeModels = element.toStereotypeModelArray();
    if (stereotypeModels != null) {
      for (IStereotype model : stereotypeModels) {
        if (model != null && MANIFEST_STEREOTYPE.equals(sanitizePlain(model.getName()))) {
          return true;
        }
      }
    }
    return false;
  }

  private String resolveDeploymentParentId(IModelElement element, IShapeUIModel shape) {
    IModelElement parent = element.getParent();
    if (isDeploymentContainer(parent)) {
      String id = sanitizePlain(parent.getId());
      if (!id.isEmpty()) {
        return id;
      }
    }
    if (shape != null) {
      IDiagramElement shapeParent = shape.getParent();
      if (shapeParent != null) {
        IModelElement modelParent = shapeParent.getModelElement();
        if (isDeploymentContainer(modelParent)) {
          String id = sanitizePlain(modelParent.getId());
          if (!id.isEmpty()) {
            return id;
          }
        }
      }
    }
    return null;
  }

  private static boolean isDeploymentContainer(IModelElement element) {
    return element instanceof INode
        || element instanceof IArtifact
        || element instanceof IDeploymentSpecification;
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }
}
