package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeCreate;
import com.vp.plugin.model.IActionTypeDestroy;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IActivityAction;
import com.vp.plugin.model.IActivityFinalNode;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IChoice;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConnector;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IDecisionNode;
import com.vp.plugin.model.IDeepHistory;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IDeployment;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IFinalState2;
import com.vp.plugin.model.IFlowFinalNode;
import com.vp.plugin.model.IFork;
import com.vp.plugin.model.IForkNode;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IInitialNode;
import com.vp.plugin.model.IInitialPseudoState;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IInterface;
import com.vp.plugin.model.IJoin;
import com.vp.plugin.model.IJoinNode;
import com.vp.plugin.model.IJunction;
import com.vp.plugin.model.IMergeNode;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.INOTE;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IObjectNode;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IRQRefine;
import com.vp.plugin.model.IRQTrace;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.IRegion;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.IRequirementDerive;
import com.vp.plugin.model.ISatisfy;
import com.vp.plugin.model.IShallowHistory;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ISysMLCopy;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.ITerminate;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import com.vp.plugin.model.IUsage;
import com.vp.plugin.model.IUseCase;
import com.vp.plugin.model.IVerify;

/** Abstraction over Visual Paradigm's {@code IModelElementFactory} for testability. */
public interface VpModelElementFactory extends VpBpmnModelElementFactory {

  IPackage createPackage();

  IClass createClass();

  IInterface createInterface();

  IActor createActor();

  IUseCase createUseCase();

  IComponent createComponent();

  IAttribute createAttribute();

  IOperation createOperation();

  IInteractionLifeLine createInteractionLifeLine();

  INOTE createNOTE();

  IAssociation createAssociation();

  IDependency createDependency();

  IGeneralization createGeneralization();

  IRealization createRealization();

  IUsage createUsage();

  IMessage createMessage();

  ITaggedValueContainer createTaggedValueContainer();

  IParameter createParameter();

  ICombinedFragment createCombinedFragment();

  IInteractionOperand createInteractionOperand();

  IInteractionConstraint createInteractionConstraint();

  IActionTypeCall createActionTypeCall();

  IActionTypeReturn createActionTypeReturn();

  IActionTypeCreate createActionTypeCreate();

  IActionTypeDestroy createActionTypeDestroy();

  IActionTypeSend createActionTypeSend();

  default IActivityAction createActivityAction() {
    throw new UnsupportedOperationException("createActivityAction");
  }

  default IInitialNode createInitialNode() {
    throw new UnsupportedOperationException("createInitialNode");
  }

  default IActivityFinalNode createActivityFinalNode() {
    throw new UnsupportedOperationException("createActivityFinalNode");
  }

  default IFlowFinalNode createFlowFinalNode() {
    throw new UnsupportedOperationException("createFlowFinalNode");
  }

  default IDecisionNode createDecisionNode() {
    throw new UnsupportedOperationException("createDecisionNode");
  }

  default IMergeNode createMergeNode() {
    throw new UnsupportedOperationException("createMergeNode");
  }

  default IForkNode createForkNode() {
    throw new UnsupportedOperationException("createForkNode");
  }

  default IJoinNode createJoinNode() {
    throw new UnsupportedOperationException("createJoinNode");
  }

  default IActivityPartition createActivityPartition() {
    throw new UnsupportedOperationException("createActivityPartition");
  }

  default IObjectNode createObjectNode() {
    throw new UnsupportedOperationException("createObjectNode");
  }

  default IControlFlow createControlFlow() {
    throw new UnsupportedOperationException("createControlFlow");
  }

  default IObjectFlow createObjectFlow() {
    throw new UnsupportedOperationException("createObjectFlow");
  }

  default IActivityObjectFlow createActivityObjectFlow() {
    throw new UnsupportedOperationException("createActivityObjectFlow");
  }

  default IGuard createGuard() {
    throw new UnsupportedOperationException("createGuard");
  }

  default IState2 createState2() {
    throw new UnsupportedOperationException("createState2");
  }

  default IRegion createRegion() {
    throw new UnsupportedOperationException("createRegion");
  }

  default IInitialPseudoState createInitialPseudoState() {
    throw new UnsupportedOperationException("createInitialPseudoState");
  }

  default IFinalState2 createFinalState2() {
    throw new UnsupportedOperationException("createFinalState2");
  }

  default IChoice createChoice() {
    throw new UnsupportedOperationException("createChoice");
  }

  default IJunction createJunction() {
    throw new UnsupportedOperationException("createJunction");
  }

  default IShallowHistory createShallowHistory() {
    throw new UnsupportedOperationException("createShallowHistory");
  }

  default IDeepHistory createDeepHistory() {
    throw new UnsupportedOperationException("createDeepHistory");
  }

  default ITerminate createTerminate() {
    throw new UnsupportedOperationException("createTerminate");
  }

  default IFork createFork() {
    throw new UnsupportedOperationException("createFork");
  }

  default IJoin createJoin() {
    throw new UnsupportedOperationException("createJoin");
  }

  default ITransition2 createTransition2() {
    throw new UnsupportedOperationException("createTransition2");
  }

  default ITrigger createTrigger() {
    throw new UnsupportedOperationException("createTrigger");
  }

  default IConstraintElement createConstraintElement() {
    throw new UnsupportedOperationException("createConstraintElement");
  }

  default ICompositeValueSpecification createCompositeValueSpecification() {
    throw new UnsupportedOperationException("createCompositeValueSpecification");
  }

  default IActivity createActivity() {
    throw new UnsupportedOperationException("createActivity");
  }

  default IPort createPort() {
    throw new UnsupportedOperationException("createPort");
  }

  default INode createNode() {
    throw new UnsupportedOperationException("createNode");
  }

  default IArtifact createArtifact() {
    throw new UnsupportedOperationException("createArtifact");
  }

  default IDeploymentSpecification createDeploymentSpecification() {
    throw new UnsupportedOperationException("createDeploymentSpecification");
  }

  default IConnector createConnector() {
    throw new UnsupportedOperationException("createConnector");
  }

  default IDeployment createDeployment() {
    throw new UnsupportedOperationException("createDeployment");
  }

  default IRequirement createRequirement() {
    throw new UnsupportedOperationException("createRequirement");
  }

  default ITestCase createTestCase() {
    throw new UnsupportedOperationException("createTestCase");
  }

  default ITestCaseStep createTestCaseStep() {
    throw new UnsupportedOperationException("createTestCaseStep");
  }

  default IRequirementDerive createRequirementDerive() {
    throw new UnsupportedOperationException("createRequirementDerive");
  }

  default IRQTrace createRQTrace() {
    throw new UnsupportedOperationException("createRQTrace");
  }

  default IRQRefine createRQRefine() {
    throw new UnsupportedOperationException("createRQRefine");
  }

  default ISatisfy createSatisfy() {
    throw new UnsupportedOperationException("createSatisfy");
  }

  default IVerify createVerify() {
    throw new UnsupportedOperationException("createVerify");
  }

  default ISysMLCopy createSysMLCopy() {
    throw new UnsupportedOperationException("createSysMLCopy");
  }
}
