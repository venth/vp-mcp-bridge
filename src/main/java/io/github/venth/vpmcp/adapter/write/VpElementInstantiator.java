package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IClassDiagramUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeTypeConstants;
import com.vp.plugin.model.IInterface;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRelationship;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Set;

/**
 * Type constants and factory instantiation helpers for model elements, relationships, and shapes.
 */
public final class VpElementInstantiator {

  public static final Set<String> ALLOWED_ELEMENT_TYPES =
      Set.of(
          "Package",
          "Class",
          "Interface",
          "Actor",
          "UseCase",
          "Component",
          "Port",
          "Node",
          "Artifact",
          "DeploymentSpecification",
          "Attribute",
          "Operation",
          "InteractionLifeLine",
          "NOTE",
          "BPPool",
          "BPLane",
          "BPTask",
          "BPSubProcess",
          "BPStartEvent",
          "BPIntermediateEvent",
          "BPEndEvent",
          "BPGateway",
          "ActivityAction",
          "InitialNode",
          "ActivityFinalNode",
          "FlowFinalNode",
          "DecisionNode",
          "MergeNode",
          "ForkNode",
          "JoinNode",
          "ActivityPartition",
          "ObjectNode",
          "State2",
          "Region",
          "InitialPseudoState",
          "FinalState2",
          "Choice",
          "Junction",
          "ShallowHistory",
          "DeepHistory",
          "Terminate",
          "Fork",
          "Join",
          "Requirement",
          "TestCase");

  public static final Set<String> ACTIVITY_PARTITION_CONTAINABLE_TYPES =
      Set.of(
          "ActivityAction",
          "InitialNode",
          "ActivityFinalNode",
          "FlowFinalNode",
          "DecisionNode",
          "MergeNode",
          "ForkNode",
          "JoinNode",
          "ObjectNode");

  public static final Set<String> ALLOWED_RELATIONSHIP_TYPES =
      Set.of(
          "Association",
          "Dependency",
          "Generalization",
          "Realization",
          "Usage",
          "Connector",
          "Deployment",
          "Manifestation",
          "Message",
          "BPSequenceFlow",
          "BPMessageFlow",
          "ControlFlow",
          "ObjectFlow",
          "Transition2",
          "RequirementDerive",
          "RQTrace",
          "RQRefine",
          "Satisfy",
          "Verify",
          "SysMLCopy");

  private VpElementInstantiator() {}

  public static String normalizeElementType(String rawType) {
    if (rawType == null || rawType.isBlank()) {
      throw new VpValidationException("modelType is required");
    }
    String normalized = CreateElementRequest.normalizeModelType(rawType);
    if (!ALLOWED_ELEMENT_TYPES.contains(normalized)) {
      throw new VpValidationException("Unsupported modelType: " + rawType);
    }
    return normalized;
  }

  public static IModelElement instantiateElement(
      VpModelElementFactory factory, String normalizedType) {
    switch (normalizedType) {
      case "Package":
        return factory.createPackage();
      case "Class":
        return factory.createClass();
      case "Interface":
        return factory.createClass();
      case "Actor":
        return factory.createActor();
      case "UseCase":
        return factory.createUseCase();
      case "Component":
        return factory.createComponent();
      case "Port":
        return factory.createPort();
      case "Node":
        return factory.createNode();
      case "Artifact":
        return factory.createArtifact();
      case "DeploymentSpecification":
        return factory.createDeploymentSpecification();
      case "Attribute":
        return factory.createAttribute();
      case "Operation":
        return factory.createOperation();
      case "InteractionLifeLine":
        return factory.createInteractionLifeLine();
      case "NOTE":
        return factory.createNOTE();
      case "BPPool":
        return factory.createBPPool();
      case "BPLane":
        return factory.createBPLane();
      case "BPTask":
        return factory.createBPTask();
      case "BPSubProcess":
        return factory.createBPSubProcess();
      case "BPStartEvent":
        return factory.createBPStartEvent();
      case "BPIntermediateEvent":
        return factory.createBPIntermediateEvent();
      case "BPEndEvent":
        return factory.createBPEndEvent();
      case "BPGateway":
        return factory.createBPGateway();
      case "ActivityAction":
        return factory.createActivityAction();
      case "InitialNode":
        return factory.createInitialNode();
      case "ActivityFinalNode":
        return factory.createActivityFinalNode();
      case "FlowFinalNode":
        return factory.createFlowFinalNode();
      case "DecisionNode":
        return factory.createDecisionNode();
      case "MergeNode":
        return factory.createMergeNode();
      case "ForkNode":
        return factory.createForkNode();
      case "JoinNode":
        return factory.createJoinNode();
      case "ActivityPartition":
        return factory.createActivityPartition();
      case "ObjectNode":
        return factory.createObjectNode();
      case "State2":
        return factory.createState2();
      case "Region":
        return factory.createRegion();
      case "InitialPseudoState":
        return factory.createInitialPseudoState();
      case "FinalState2":
        return factory.createFinalState2();
      case "Choice":
        return factory.createChoice();
      case "Junction":
        return factory.createJunction();
      case "ShallowHistory":
        return factory.createShallowHistory();
      case "DeepHistory":
        return factory.createDeepHistory();
      case "Terminate":
        return factory.createTerminate();
      case "Fork":
        return factory.createFork();
      case "Join":
        return factory.createJoin();
      case "Requirement":
        return factory.createRequirement();
      case "TestCase":
        return factory.createTestCase();
      default:
        throw new VpValidationException("Unsupported modelType: " + normalizedType);
    }
  }

  public static IDiagramElement createShapeForModelElement(
      DiagramManager diagramManager, IDiagramUIModel diagram, IModelElement modelElement) {
    if (modelElement instanceof IInterface) {
      String shapeType =
          IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM.equals(diagram.getType())
              ? IClassDiagramUIModel.SHAPETYPE_INTERFACE_CLASS
              : IShapeTypeConstants.SHAPE_TYPE_COMPONENT_INTERFACE;
      IDiagramElement shape = diagramManager.createDiagramElement(diagram, shapeType);
      if (shape != null) {
        IModelElement autoModel = shape.getModelElement();
        shape.setModelElement(modelElement);
        if (autoModel != null && autoModel != modelElement) {
          autoModel.delete();
        }
      }
      return shape;
    }
    return diagramManager.createDiagramElement(diagram, modelElement);
  }

  public static IRelationship instantiateRelationship(
      VpModelElementFactory factory, String relationshipType) {
    switch (relationshipType) {
      case "Association":
        return factory.createAssociation();
      case "Dependency":
        return factory.createDependency();
      case "Generalization":
        return factory.createGeneralization();
      case "Realization":
        return factory.createRealization();
      case "Usage":
        return factory.createUsage();
      case "Connector":
        return factory.createConnector();
      case "Deployment":
        return factory.createDeployment();
      case "Manifestation":
        return factory.createDependency();
      case "Message":
        return factory.createMessage();
      case "BPSequenceFlow":
        return factory.createBPSequenceFlow();
      case "BPMessageFlow":
        return factory.createBPMessageFlow();
      case "ControlFlow":
        return factory.createControlFlow();
      case "ObjectFlow":
        return factory.createActivityObjectFlow();
      case "Transition2":
        return factory.createTransition2();
      case "RequirementDerive":
        return factory.createRequirementDerive();
      case "RQTrace":
        return factory.createRQTrace();
      case "RQRefine":
        return factory.createRQRefine();
      case "Satisfy":
        return factory.createSatisfy();
      case "Verify":
        return factory.createVerify();
      case "SysMLCopy":
        return factory.createSysMLCopy();
      default:
        throw new VpValidationException("Unsupported relationshipType: " + relationshipType);
    }
  }
}
