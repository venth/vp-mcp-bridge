package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IChoice;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IDeepHistory;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IFinalState2;
import com.vp.plugin.model.IFork;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInitialPseudoState;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IJoin;
import com.vp.plugin.model.IJunction;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenBaseModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IRegion;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.IShallowHistory;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITerminate;
import com.vp.plugin.model.IUseCase;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpValidationException;

/** Parent compatibility validation and containment attachment helpers for model elements. */
public final class VpParentAttachmentSupport {

  private VpParentAttachmentSupport() {}

  public static void validateParentForCreate(
      IModelElement parent,
      String normalizedType,
      boolean requiresUmlTypedParent,
      boolean isBpmnLane,
      boolean isBpmnFlowNode,
      VpWriteSupport support) {
    if (requiresUmlTypedParent) {
      if (!(parent instanceof IClass)
          && !(parent instanceof IComponent)
          && !(parent instanceof IActor)) {
        throw new VpConflictException(
            normalizedType
                + " parent must be a Class, Component, or Actor, got: "
                + support.sanitizePlain(parent.getModelType()));
      }
    } else if (isBpmnLane) {
      if (!(parent instanceof IBPPool) && !(parent instanceof IBPLane)) {
        throw new VpValidationException(
            "BPLane parent must be a BPPool or BPLane, got: "
                + support.sanitizePlain(parent.getModelType()));
      }
    } else if (isBpmnFlowNode) {
      if (!(parent instanceof IBPPool)
          && !(parent instanceof IBPLane)
          && !(parent instanceof IBPSubProcess)
          && !(parent instanceof IPackage)) {
        throw new VpValidationException(
            normalizedType
                + " parent must be a BPPool, BPLane, BPSubProcess, or Package, got: "
                + support.sanitizePlain(parent.getModelType()));
      }
    } else if ("Port".equals(normalizedType)) {
      if (!(parent instanceof IComponent)
          && !(parent instanceof IClass)
          && !(parent instanceof INode)
          && !(parent instanceof IPort)) {
        throw new VpValidationException(
            "Port parent must be a Component, Class, Node, or Port, got: "
                + support.sanitizePlain(parent.getModelType()));
      }
    } else if ("Requirement".equals(normalizedType) && parent instanceof IUseCase) {
      throw new VpValidationException(
          "Requirement parent cannot be a UseCase; use an RQRefine relationship"
              + " (UseCase -> Requirement) instead");
    } else if (parent instanceof IActivityPartition) {
      if (!VpElementInstantiator.ACTIVITY_PARTITION_CONTAINABLE_TYPES.contains(normalizedType)) {
        throw new VpConflictException("ActivityPartition cannot contain " + normalizedType);
      }
    } else if (parent instanceof INoChildrenBaseModelElement) {
      throw new VpConflictException(
          "Parent element cannot contain children: "
              + support.sanitizePlain(parent.getModelType()));
    }
  }

  public static void attachToParent(
      IModelElement parent, IModelElement child, String normalizedType) {
    if ("Attribute".equals(normalizedType)) {
      IAttribute attr = (IAttribute) child;
      if (parent instanceof IClass) {
        ((IClass) parent).addAttribute(attr);
      } else if (parent instanceof IComponent) {
        ((IComponent) parent).addAttribute(attr);
      } else if (parent instanceof IActor) {
        ((IActor) parent).addAttribute(attr);
      } else {
        throw new VpConflictException("Incompatible parent for Attribute");
      }
      return;
    }
    if ("Operation".equals(normalizedType)) {
      IOperation op = (IOperation) child;
      if (parent instanceof IClass) {
        ((IClass) parent).addOperation(op);
      } else if (parent instanceof IComponent) {
        ((IComponent) parent).addOperation(op);
      } else if (parent instanceof IActor) {
        ((IActor) parent).addOperation(op);
      } else {
        throw new VpConflictException("Incompatible parent for Operation");
      }
      return;
    }
    if ("BPLane".equals(normalizedType)) {
      IBPLane lane = (IBPLane) child;
      if (parent instanceof IBPPool) {
        ((IBPPool) parent).addBPLane(lane);
      } else if (parent instanceof IBPLane) {
        ((IBPLane) parent).addBPLane(lane);
      } else {
        throw new VpValidationException("BPLane parent must be a BPPool or BPLane");
      }
      return;
    }
    if ("BPTask".equals(normalizedType)) {
      IBPTask task = (IBPTask) child;
      if (parent instanceof IBPPool) {
        ((IBPPool) parent).addBPTask(task);
      } else if (parent instanceof IBPLane) {
        ((IBPLane) parent).addBPTask(task);
      } else if (parent instanceof IBPSubProcess) {
        ((IBPSubProcess) parent).addBPTask(task);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("BPSubProcess".equals(normalizedType)) {
      IBPSubProcess subProcess = (IBPSubProcess) child;
      if (parent instanceof IBPPool) {
        ((IBPPool) parent).addBPSubProcess(subProcess);
      } else if (parent instanceof IBPLane) {
        ((IBPLane) parent).addBPSubProcess(subProcess);
      } else if (parent instanceof IBPSubProcess) {
        ((IBPSubProcess) parent).addBPSubProcess(subProcess);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("BPStartEvent".equals(normalizedType)) {
      IBPStartEvent startEvent = (IBPStartEvent) child;
      if (parent instanceof IBPPool) {
        ((IBPPool) parent).addBPStartEvent(startEvent);
      } else if (parent instanceof IBPLane) {
        ((IBPLane) parent).addBPStartEvent(startEvent);
      } else if (parent instanceof IBPSubProcess) {
        ((IBPSubProcess) parent).addBPStartEvent(startEvent);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("BPIntermediateEvent".equals(normalizedType)) {
      IBPIntermediateEvent intermediateEvent = (IBPIntermediateEvent) child;
      if (parent instanceof IBPPool) {
        ((IBPPool) parent).addBPIntermediateEvent(intermediateEvent);
      } else if (parent instanceof IBPLane) {
        ((IBPLane) parent).addBPIntermediateEvent(intermediateEvent);
      } else if (parent instanceof IBPSubProcess) {
        ((IBPSubProcess) parent).addBPIntermediateEvent(intermediateEvent);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("BPEndEvent".equals(normalizedType)) {
      IBPEndEvent endEvent = (IBPEndEvent) child;
      if (parent instanceof IBPPool) {
        ((IBPPool) parent).addBPEndEvent(endEvent);
      } else if (parent instanceof IBPLane) {
        ((IBPLane) parent).addBPEndEvent(endEvent);
      } else if (parent instanceof IBPSubProcess) {
        ((IBPSubProcess) parent).addBPEndEvent(endEvent);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("BPGateway".equals(normalizedType)) {
      IBPGateway gateway = (IBPGateway) child;
      if (parent instanceof IBPPool) {
        ((IBPPool) parent).addBPGateway(gateway);
      } else if (parent instanceof IBPLane) {
        ((IBPLane) parent).addBPGateway(gateway);
      } else if (parent instanceof IBPSubProcess) {
        ((IBPSubProcess) parent).addBPGateway(gateway);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("Port".equals(normalizedType)) {
      IPort port = (IPort) child;
      if (parent instanceof IComponent) {
        ((IComponent) parent).addPort(port);
      } else if (parent instanceof IClass) {
        ((IClass) parent).addPort(port);
      } else if (parent instanceof INode) {
        ((INode) parent).addPort(port);
      } else if (parent instanceof IPort) {
        ((IPort) parent).addPort(port);
      } else {
        throw new VpValidationException("Port parent must be a Component, Class, Node, or Port");
      }
      return;
    }
    if ("DeploymentSpecification".equals(normalizedType)) {
      IDeploymentSpecification spec = (IDeploymentSpecification) child;
      if (parent instanceof IArtifact) {
        ((IArtifact) parent).addDeploymentSpecification(spec);
      } else if (parent instanceof INode) {
        ((INode) parent).addDeploymentSpecification(spec);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("Node".equals(normalizedType)) {
      INode node = (INode) child;
      if (parent instanceof INode) {
        ((INode) parent).addNode(node);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("Artifact".equals(normalizedType)) {
      IArtifact artifact = (IArtifact) child;
      if (parent instanceof INode) {
        ((INode) parent).addArtifact(artifact);
      } else if (parent instanceof IArtifact) {
        ((IArtifact) parent).addArtifact(artifact);
      } else if (parent instanceof IDeploymentSpecification) {
        ((IDeploymentSpecification) parent).addArtifact(artifact);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("Component".equals(normalizedType)) {
      IComponent component = (IComponent) child;
      if (parent instanceof INode) {
        ((INode) parent).addComponent(component);
      } else if (parent instanceof IComponent) {
        ((IComponent) parent).addComponent(component);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("Requirement".equals(normalizedType)) {
      IRequirement requirement = (IRequirement) child;
      if (parent instanceof IRequirement) {
        ((IRequirement) parent).addRequirement(requirement);
      } else {
        parent.addChild(child);
      }
      return;
    }
    if ("InteractionLifeLine".equals(normalizedType) && parent instanceof IFrame) {
      ((IFrame) parent).addInteractionLifeLine((IInteractionLifeLine) child);
      return;
    }
    if (parent instanceof IActivityPartition
        && VpElementInstantiator.ACTIVITY_PARTITION_CONTAINABLE_TYPES.contains(normalizedType)) {
      ((IActivityPartition) parent).addContainedElement(child);
      return;
    }
    if ("Region".equals(normalizedType) && parent instanceof IState2) {
      ((IState2) parent).addRegion((IRegion) child);
      return;
    }
    if (parent instanceof IRegion) {
      IRegion region = (IRegion) parent;
      if (child instanceof IState2) {
        region.addState2((IState2) child);
        return;
      }
      if (child instanceof IInitialPseudoState) {
        region.addInitialPseudoState((IInitialPseudoState) child);
        return;
      }
      if (child instanceof IFinalState2) {
        region.addFinalState2((IFinalState2) child);
        return;
      }
      if (child instanceof IChoice) {
        region.addChoice((IChoice) child);
        return;
      }
      if (child instanceof IJunction) {
        region.addJunction((IJunction) child);
        return;
      }
      if (child instanceof IShallowHistory) {
        region.addShallowHistory((IShallowHistory) child);
        return;
      }
      if (child instanceof IDeepHistory) {
        region.addDeepHistory((IDeepHistory) child);
        return;
      }
      if (child instanceof ITerminate) {
        region.addTerminate((ITerminate) child);
        return;
      }
      if (child instanceof IFork) {
        region.addFork((IFork) child);
        return;
      }
      if (child instanceof IJoin) {
        region.addJoin((IJoin) child);
        return;
      }
    }
    parent.addChild(child);
  }

  public static void syncDiagramContainment(
      IDiagramElement oldParent, IDiagramElement newParent, IModelElement modelElement) {
    ActivityStateWriteDelegate.syncActivityPartitionContainment(oldParent, newParent, modelElement);
    ComponentDeploymentWriteDelegate.syncStructuralContainment(oldParent, newParent, modelElement);
    RequirementWriteDelegate.syncRequirementContainment(oldParent, newParent, modelElement);
  }
}
