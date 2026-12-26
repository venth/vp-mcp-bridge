package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Objects;

/**
 * Validation, structural containment sync, and mutation helpers for Component and Deployment
 * elements.
 */
public final class ComponentDeploymentWriteDelegate {

  private final VpWriteSupport support;

  public ComponentDeploymentWriteDelegate(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public static void syncStructuralContainment(
      IDiagramElement oldParentShape, IDiagramElement newParentShape, IModelElement childModel) {
    if (childModel == null) {
      return;
    }
    IModelElement oldParentModel = oldParentShape != null ? oldParentShape.getModelElement() : null;
    IModelElement newParentModel = newParentShape != null ? newParentShape.getModelElement() : null;
    if (oldParentModel == newParentModel) {
      return;
    }
    if (childModel instanceof IPort) {
      IPort port = (IPort) childModel;
      if (oldParentModel != null && port.getParent() == oldParentModel) {
        detachPortFromParent(oldParentModel, port);
      }
      if (newParentModel != null && port.getParent() != newParentModel) {
        attachPortToParentIfCompatible(newParentModel, port);
      }
      return;
    }
    if (childModel instanceof IDeploymentSpecification) {
      IDeploymentSpecification spec = (IDeploymentSpecification) childModel;
      if (oldParentModel != null && spec.getParent() == oldParentModel) {
        detachDeploymentSpecFromParent(oldParentModel, spec);
      }
      if (newParentModel != null && spec.getParent() != newParentModel) {
        attachDeploymentSpecToParentIfCompatible(newParentModel, spec);
      }
      return;
    }
    if (childModel instanceof INode) {
      INode node = (INode) childModel;
      if (oldParentModel instanceof INode && node.getParent() == oldParentModel) {
        ((INode) oldParentModel).removeNode(node);
      }
      if (newParentModel instanceof INode && node.getParent() != newParentModel) {
        ((INode) newParentModel).addNode(node);
      }
      return;
    }
    if (childModel instanceof IArtifact) {
      IArtifact artifact = (IArtifact) childModel;
      if (oldParentModel != null && artifact.getParent() == oldParentModel) {
        detachArtifactFromParent(oldParentModel, artifact);
      }
      if (newParentModel != null && artifact.getParent() != newParentModel) {
        attachArtifactToParentIfCompatible(newParentModel, artifact);
      }
      return;
    }
    if (childModel instanceof IComponent) {
      IComponent component = (IComponent) childModel;
      if (oldParentModel != null && component.getParent() == oldParentModel) {
        detachComponentFromParent(oldParentModel, component);
      }
      if (newParentModel != null && component.getParent() != newParentModel) {
        attachComponentToParentIfCompatible(newParentModel, component);
      }
    }
  }

  private static void detachPortFromParent(IModelElement parent, IPort port) {
    if (parent instanceof IComponent) {
      ((IComponent) parent).removePort(port);
    } else if (parent instanceof IClass) {
      ((IClass) parent).removePort(port);
    } else if (parent instanceof INode) {
      ((INode) parent).removePort(port);
    } else if (parent instanceof IPort) {
      ((IPort) parent).removePort(port);
    }
  }

  private static void attachPortToParentIfCompatible(IModelElement parent, IPort port) {
    if (parent instanceof IComponent) {
      ((IComponent) parent).addPort(port);
    } else if (parent instanceof IClass) {
      ((IClass) parent).addPort(port);
    } else if (parent instanceof INode) {
      ((INode) parent).addPort(port);
    } else if (parent instanceof IPort) {
      ((IPort) parent).addPort(port);
    }
  }

  private static void detachDeploymentSpecFromParent(
      IModelElement parent, IDeploymentSpecification spec) {
    if (parent instanceof IArtifact) {
      ((IArtifact) parent).removeDeploymentSpecification(spec);
    } else if (parent instanceof INode) {
      ((INode) parent).removeDeploymentSpecification(spec);
    }
  }

  private static void attachDeploymentSpecToParentIfCompatible(
      IModelElement parent, IDeploymentSpecification spec) {
    if (parent instanceof IArtifact) {
      ((IArtifact) parent).addDeploymentSpecification(spec);
    } else if (parent instanceof INode) {
      ((INode) parent).addDeploymentSpecification(spec);
    }
  }

  private static void detachArtifactFromParent(IModelElement parent, IArtifact artifact) {
    if (parent instanceof INode) {
      ((INode) parent).removeArtifact(artifact);
    } else if (parent instanceof IArtifact) {
      ((IArtifact) parent).removeArtifact(artifact);
    } else if (parent instanceof IDeploymentSpecification) {
      ((IDeploymentSpecification) parent).removeArtifact(artifact);
    }
  }

  private static void attachArtifactToParentIfCompatible(IModelElement parent, IArtifact artifact) {
    if (parent instanceof INode) {
      ((INode) parent).addArtifact(artifact);
    } else if (parent instanceof IArtifact) {
      ((IArtifact) parent).addArtifact(artifact);
    } else if (parent instanceof IDeploymentSpecification) {
      ((IDeploymentSpecification) parent).addArtifact(artifact);
    }
  }

  private static void detachComponentFromParent(IModelElement parent, IComponent component) {
    if (parent instanceof INode) {
      ((INode) parent).removeComponent(component);
    } else if (parent instanceof IComponent) {
      ((IComponent) parent).removeComponent(component);
    }
  }

  private static void attachComponentToParentIfCompatible(
      IModelElement parent, IComponent component) {
    if (parent instanceof INode) {
      ((INode) parent).addComponent(component);
    } else if (parent instanceof IComponent) {
      ((IComponent) parent).addComponent(component);
    }
  }

  public static void validateComponentSpecBasic(ComponentElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getVisibility() != null
        && !spec.getVisibility().isEmpty()
        && !AttributeSpec.isSupportedVisibility(spec.getVisibility())) {
      throw new VpValidationException("Unsupported component visibility: " + spec.getVisibility());
    }
    if (spec.getType() != null && spec.getTypeId() != null) {
      throw new VpValidationException("component.type and component.typeId are mutually exclusive");
    }
    if (spec.getTypeId() != null && !spec.getTypeId().isEmpty()) {
      VpWriteSupport.requireValidId(spec.getTypeId(), "component.typeId");
    }
  }

  public static void validateComponentSpecForModelType(
      ComponentElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateComponentSpecBasic(spec);
    if ("Port".equals(normalizedType)) {
      if (spec.hasComponentFields()) {
        throw new VpValidationException(
            "component.indirectlyInstantiated is only valid for Component");
      }
      return;
    }
    if ("Component".equals(normalizedType)) {
      if (spec.hasPortFields()) {
        throw new VpValidationException(
            "Port fields in component payload are only valid for Port elements");
      }
      return;
    }
    throw new VpValidationException(
        "component payload is only valid for Port and Component elements, got: " + normalizedType);
  }

  public void validateComponentSpecForTargetElement(
      ComponentElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateComponentSpecBasic(spec);
    if (element instanceof IPort) {
      if (spec.hasComponentFields()) {
        throw new VpValidationException(
            "component.indirectlyInstantiated is only valid for Component");
      }
      return;
    }
    if (element instanceof IComponent) {
      if (spec.hasPortFields()) {
        throw new VpValidationException(
            "Port fields in component payload are only valid for Port elements");
      }
      return;
    }
    throw new VpValidationException(
        "component payload is only valid for Port and Component elements, got: "
            + support.sanitizePlain(element.getModelType()));
  }

  public static void validateDeploymentSpecBasic(DeploymentElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getFileName() != null
        && spec.getFileName().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "deployment.fileName exceeds maximum length of " + VpWriteSupport.MAX_NAME_LENGTH);
    }
    if (spec.getDeploymentLocation() != null
        && spec.getDeploymentLocation().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "deployment.deploymentLocation exceeds maximum length of "
              + VpWriteSupport.MAX_NAME_LENGTH);
    }
    if (spec.getExecutionLocation() != null
        && spec.getExecutionLocation().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "deployment.executionLocation exceeds maximum length of "
              + VpWriteSupport.MAX_NAME_LENGTH);
    }
  }

  public static void validateDeploymentSpecForModelType(
      DeploymentElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateDeploymentSpecBasic(spec);
    if ("Node".equals(normalizedType)) {
      if (spec.hasArtifactFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "fileName, deploymentLocation, and executionLocation are not valid on Node");
      }
      return;
    }
    if ("Artifact".equals(normalizedType)) {
      if (spec.hasNodeFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "isActive, deploymentLocation, and executionLocation are not valid on Artifact");
      }
      return;
    }
    if ("DeploymentSpecification".equals(normalizedType)) {
      if (spec.hasNodeFields()) {
        throw new VpValidationException("isActive is only valid on Node");
      }
      return;
    }
    throw new VpValidationException(
        "deployment payload is only valid for Node, Artifact, and DeploymentSpecification"
            + " elements, got: "
            + normalizedType);
  }

  public void validateDeploymentSpecForTargetElement(
      DeploymentElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateDeploymentSpecBasic(spec);
    if (element instanceof INode) {
      if (spec.hasArtifactFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "fileName, deploymentLocation, and executionLocation are not valid on Node");
      }
      return;
    }
    if (element instanceof IArtifact) {
      if (spec.hasNodeFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "isActive, deploymentLocation, and executionLocation are not valid on Artifact");
      }
      return;
    }
    if (element instanceof IDeploymentSpecification) {
      if (spec.hasNodeFields()) {
        throw new VpValidationException("isActive is only valid on Node");
      }
      return;
    }
    throw new VpValidationException(
        "deployment payload is only valid for Node, Artifact, and DeploymentSpecification"
            + " elements, got: "
            + support.sanitizePlain(element.getModelType()));
  }

  public static void applyComponentSpec(
      IModelElement element, ComponentElementSpec spec, IModelElement resolvedPortType) {
    if (element instanceof IPort) {
      IPort port = (IPort) element;
      if (spec.getTypeId() != null) {
        if (spec.getTypeId().isEmpty()) {
          port.setType((IModelElement) null);
          port.setType("");
        } else if (resolvedPortType != null) {
          port.setType(resolvedPortType);
        }
      } else if (spec.getType() != null) {
        if (spec.getType().isEmpty()) {
          port.setType((IModelElement) null);
          port.setType("");
        } else {
          port.setType((IModelElement) null);
          port.setType(spec.getType());
        }
      }
      if (spec.getIsService() != null) {
        port.setService(spec.getIsService());
      }
      if (spec.getIsBehavior() != null) {
        port.setBehavior(spec.getIsBehavior());
      }
      if (spec.getIsConjugated() != null) {
        port.setConjugated(spec.getIsConjugated());
      }
      if (spec.getMultiplicity() != null) {
        if (spec.getMultiplicity().isEmpty()) {
          port.setMultiplicity(IPort.MULTIPLICITY_UNSPECIFIED);
        } else {
          port.setMultiplicity(spec.getMultiplicity());
        }
      }
      if (spec.getVisibility() != null) {
        if (spec.getVisibility().isEmpty()) {
          port.setVisibility(IPort.VISIBILITY_UNSPECIFIED);
        } else {
          port.setVisibility(mapPortVisibility(spec.getVisibility()));
        }
      }
    } else if (element instanceof IComponent) {
      IComponent component = (IComponent) element;
      if (spec.getIndirectlyInstantiated() != null) {
        component.setIndirectlyInstantiated(spec.getIndirectlyInstantiated());
      }
    }
  }

  private static String mapPortVisibility(String visibility) {
    switch (visibility) {
      case "public":
        return IPort.VISIBILITY_PUBLIC;
      case "private":
        return IPort.VISIBILITY_PRIVATE;
      case "protected":
        return IPort.VISIBILITY_PROTECTED;
      case "package":
        return IPort.VISIBILITY_PACKAGE;
      case "unspecified":
      default:
        return IPort.VISIBILITY_UNSPECIFIED;
    }
  }

  public static void applyDeploymentSpec(IModelElement element, DeploymentElementSpec spec) {
    if (element instanceof INode) {
      INode node = (INode) element;
      if (spec.getIsActive() != null) {
        node.setActive(spec.getIsActive());
      }
    } else if (element instanceof IArtifact) {
      IArtifact artifact = (IArtifact) element;
      if (spec.getFileName() != null) {
        artifact.setFileName(spec.getFileName());
      }
    } else if (element instanceof IDeploymentSpecification) {
      IDeploymentSpecification depSpec = (IDeploymentSpecification) element;
      if (spec.getFileName() != null) {
        depSpec.setFileName(spec.getFileName());
      }
      if (spec.getDeploymentLocation() != null) {
        depSpec.setDeploymentLocation(spec.getDeploymentLocation());
      }
      if (spec.getExecutionLocation() != null) {
        depSpec.setExecutionLocation(spec.getExecutionLocation());
      }
    }
  }

  public IModelElement resolveOptionalPortTypeElement(
      IProject project, ComponentElementSpec spec, RichUmlWriteDelegate richUmlWriteDelegate) {
    if (spec == null || spec.getTypeId() == null || spec.getTypeId().isEmpty()) {
      return null;
    }
    return richUmlWriteDelegate.resolveTypeElement(project, spec.getTypeId(), "component.typeId");
  }
}
