package io.github.venth.vpmcp.adapter.batch;

import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenBaseModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IUseCase;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.VpElementInstantiator;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Objects;
import java.util.Set;

/** Parent-child hierarchy and BPMN endpoint compatibility checks for batch Phase 1 validation. */
public final class BatchHierarchyValidator {

  public static final Set<String> BPMN_FLOW_NODE_MODEL_TYPES =
      Set.of(
          "BPTask",
          "BPSubProcess",
          "BPCallActivity",
          "BPStartEvent",
          "BPIntermediateEvent",
          "BPEndEvent",
          "BPGateway");
  public static final Set<String> BPMN_MESSAGE_ENDPOINT_MODEL_TYPES =
      Set.of(
          "BPPool",
          "BPTask",
          "BPSubProcess",
          "BPCallActivity",
          "BPStartEvent",
          "BPIntermediateEvent",
          "BPEndEvent");
  private static final Set<String> NO_CHILDREN_MODEL_TYPES =
      Set.of(
          "Attribute",
          "Operation",
          "NOTE",
          "BPStartEvent",
          "BPIntermediateEvent",
          "BPEndEvent",
          "BPGateway",
          "InitialNode",
          "ActivityFinalNode",
          "FlowFinalNode",
          "DecisionNode",
          "MergeNode",
          "ForkNode",
          "JoinNode",
          "ObjectNode",
          "InitialPseudoState",
          "Choice",
          "Junction",
          "ShallowHistory",
          "DeepHistory",
          "Terminate",
          "Fork",
          "Join");

  private final VpWriteSupport support;

  public BatchHierarchyValidator(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public void validateParentTypeCompatibility(
      String childType,
      String parentType,
      boolean requiresUmlTypedParent,
      boolean isBpmnLane,
      boolean isBpmnFlowNode) {
    if (requiresUmlTypedParent) {
      if (!"Class".equals(parentType)
          && !"Component".equals(parentType)
          && !"Actor".equals(parentType)) {
        throw new VpValidationException(
            childType + " parent must be a Class, Component, or Actor, got: " + parentType);
      }
    } else if (isBpmnLane) {
      if (!"BPPool".equals(parentType) && !"BPLane".equals(parentType)) {
        throw new VpValidationException(
            "BPLane parent must be a BPPool or BPLane, got: " + parentType);
      }
    } else if (isBpmnFlowNode) {
      if (!"BPPool".equals(parentType)
          && !"BPLane".equals(parentType)
          && !"BPSubProcess".equals(parentType)
          && !"Package".equals(parentType)) {
        throw new VpValidationException(
            childType
                + " parent must be a BPPool, BPLane, BPSubProcess, or Package, got: "
                + parentType);
      }
    } else if ("Port".equals(childType)) {
      if (!"Component".equals(parentType)
          && !"Class".equals(parentType)
          && !"Node".equals(parentType)
          && !"Port".equals(parentType)) {
        throw new VpValidationException(
            "Port parent must be a Component, Class, Node, or Port, got: " + parentType);
      }
    } else if ("Requirement".equals(childType) && "UseCase".equals(parentType)) {
      throw new VpValidationException(
          "Requirement parent cannot be a UseCase; use an RQRefine relationship"
              + " (UseCase -> Requirement) instead");
    } else if ("ActivityPartition".equals(parentType)) {
      if (!VpElementInstantiator.ACTIVITY_PARTITION_CONTAINABLE_TYPES.contains(childType)) {
        throw new VpValidationException("ActivityPartition cannot contain " + childType);
      }
    } else if (NO_CHILDREN_MODEL_TYPES.contains(parentType)) {
      throw new VpValidationException("Parent element cannot contain children: " + parentType);
    }
  }

  public void validateLiteralParentCompatibility(
      String childType,
      IModelElement parent,
      boolean requiresUmlTypedParent,
      boolean isBpmnLane,
      boolean isBpmnFlowNode) {
    if (requiresUmlTypedParent) {
      if (!(parent instanceof IClass)
          && !(parent instanceof IComponent)
          && !(parent instanceof IActor)) {
        throw new VpValidationException(
            childType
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
            childType
                + " parent must be a BPPool, BPLane, BPSubProcess, or Package, got: "
                + support.sanitizePlain(parent.getModelType()));
      }
    } else if ("Port".equals(childType)) {
      if (!(parent instanceof IComponent)
          && !(parent instanceof IClass)
          && !(parent instanceof INode)
          && !(parent instanceof IPort)) {
        throw new VpValidationException(
            "Port parent must be a Component, Class, Node, or Port, got: "
                + support.sanitizePlain(parent.getModelType()));
      }
    } else if ("Requirement".equals(childType) && parent instanceof IUseCase) {
      throw new VpValidationException(
          "Requirement parent cannot be a UseCase; use an RQRefine relationship"
              + " (UseCase -> Requirement) instead");
    } else if (parent instanceof IActivityPartition) {
      if (!VpElementInstantiator.ACTIVITY_PARTITION_CONTAINABLE_TYPES.contains(childType)) {
        throw new VpValidationException("ActivityPartition cannot contain " + childType);
      }
    } else if (parent instanceof INoChildrenBaseModelElement) {
      throw new VpValidationException(
          "Parent element cannot contain children: "
              + support.sanitizePlain(parent.getModelType()));
    }
  }

  public void validateFlowEndpointType(
      String fieldName, ResolvedRef ref, IModelElement literal, Set<String> allowedTypes) {
    String actualType =
        ref.isAliasRef()
            ? ref.aliasMeta().modelOrDiagramType()
            : (literal != null ? support.sanitizePlain(literal.getModelType()) : "");
    if (!allowedTypes.contains(actualType)) {
      throw new VpValidationException(
          fieldName + " references incompatible BPMN endpoint type: " + actualType);
    }
  }
}
