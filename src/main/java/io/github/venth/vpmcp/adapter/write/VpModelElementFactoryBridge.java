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
import com.vp.plugin.model.factory.IModelElementFactory;

/** Bridges Visual Paradigm's {@link IModelElementFactory} to {@link VpModelElementFactory}. */
public final class VpModelElementFactoryBridge extends VpBpmnModelElementFactoryBridge
    implements VpModelElementFactory {

  private VpModelElementFactoryBridge(IModelElementFactory delegate) {
    super(delegate);
  }

  public static VpModelElementFactory wrap(IModelElementFactory delegate) {
    if (delegate == null) {
      return null;
    }
    return new VpModelElementFactoryBridge(delegate);
  }

  @Override
  public IPackage createPackage() {
    return delegate.createPackage();
  }

  @Override
  public IClass createClass() {
    return delegate.createClass();
  }

  @Override
  public IInterface createInterface() {
    return delegate.createInterface();
  }

  @Override
  public IActor createActor() {
    return delegate.createActor();
  }

  @Override
  public IUseCase createUseCase() {
    return delegate.createUseCase();
  }

  @Override
  public IComponent createComponent() {
    return delegate.createComponent();
  }

  @Override
  public IAttribute createAttribute() {
    return delegate.createAttribute();
  }

  @Override
  public IOperation createOperation() {
    return delegate.createOperation();
  }

  @Override
  public IInteractionLifeLine createInteractionLifeLine() {
    return delegate.createInteractionLifeLine();
  }

  @Override
  public INOTE createNOTE() {
    return delegate.createNOTE();
  }

  @Override
  public IAssociation createAssociation() {
    return delegate.createAssociation();
  }

  @Override
  public IDependency createDependency() {
    return delegate.createDependency();
  }

  @Override
  public IGeneralization createGeneralization() {
    return delegate.createGeneralization();
  }

  @Override
  public IRealization createRealization() {
    return delegate.createRealization();
  }

  @Override
  public IUsage createUsage() {
    return delegate.createUsage();
  }

  @Override
  public IMessage createMessage() {
    return delegate.createMessage();
  }

  @Override
  public ITaggedValueContainer createTaggedValueContainer() {
    return delegate.createTaggedValueContainer();
  }

  @Override
  public IParameter createParameter() {
    return delegate.createParameter();
  }

  @Override
  public ICombinedFragment createCombinedFragment() {
    return delegate.createCombinedFragment();
  }

  @Override
  public IInteractionOperand createInteractionOperand() {
    return delegate.createInteractionOperand();
  }

  @Override
  public IInteractionConstraint createInteractionConstraint() {
    return delegate.createInteractionConstraint();
  }

  @Override
  public IActionTypeCall createActionTypeCall() {
    return delegate.createActionTypeCall();
  }

  @Override
  public IActionTypeReturn createActionTypeReturn() {
    return delegate.createActionTypeReturn();
  }

  @Override
  public IActionTypeCreate createActionTypeCreate() {
    return delegate.createActionTypeCreate();
  }

  @Override
  public IActionTypeDestroy createActionTypeDestroy() {
    return delegate.createActionTypeDestroy();
  }

  @Override
  public IActionTypeSend createActionTypeSend() {
    return delegate.createActionTypeSend();
  }

  @Override
  public IActivityAction createActivityAction() {
    return delegate.createActivityAction();
  }

  @Override
  public IInitialNode createInitialNode() {
    return delegate.createInitialNode();
  }

  @Override
  public IActivityFinalNode createActivityFinalNode() {
    return delegate.createActivityFinalNode();
  }

  @Override
  public IFlowFinalNode createFlowFinalNode() {
    return delegate.createFlowFinalNode();
  }

  @Override
  public IDecisionNode createDecisionNode() {
    return delegate.createDecisionNode();
  }

  @Override
  public IMergeNode createMergeNode() {
    return delegate.createMergeNode();
  }

  @Override
  public IForkNode createForkNode() {
    return delegate.createForkNode();
  }

  @Override
  public IJoinNode createJoinNode() {
    return delegate.createJoinNode();
  }

  @Override
  public IActivityPartition createActivityPartition() {
    return delegate.createActivityPartition();
  }

  @Override
  public IObjectNode createObjectNode() {
    return delegate.createObjectNode();
  }

  @Override
  public IControlFlow createControlFlow() {
    return delegate.createControlFlow();
  }

  @Override
  public IObjectFlow createObjectFlow() {
    return delegate.createObjectFlow();
  }

  @Override
  public IActivityObjectFlow createActivityObjectFlow() {
    return delegate.createActivityObjectFlow();
  }

  @Override
  public IGuard createGuard() {
    return delegate.createGuard();
  }

  @Override
  public IState2 createState2() {
    return delegate.createState2();
  }

  @Override
  public IRegion createRegion() {
    return delegate.createRegion();
  }

  @Override
  public IInitialPseudoState createInitialPseudoState() {
    return delegate.createInitialPseudoState();
  }

  @Override
  public IFinalState2 createFinalState2() {
    return delegate.createFinalState2();
  }

  @Override
  public IChoice createChoice() {
    return delegate.createChoice();
  }

  @Override
  public IJunction createJunction() {
    return delegate.createJunction();
  }

  @Override
  public IShallowHistory createShallowHistory() {
    return delegate.createShallowHistory();
  }

  @Override
  public IDeepHistory createDeepHistory() {
    return delegate.createDeepHistory();
  }

  @Override
  public ITerminate createTerminate() {
    return delegate.createTerminate();
  }

  @Override
  public IFork createFork() {
    return delegate.createFork();
  }

  @Override
  public IJoin createJoin() {
    return delegate.createJoin();
  }

  @Override
  public ITransition2 createTransition2() {
    return delegate.createTransition2();
  }

  @Override
  public ITrigger createTrigger() {
    return delegate.createTrigger();
  }

  @Override
  public IConstraintElement createConstraintElement() {
    return delegate.createConstraintElement();
  }

  @Override
  public ICompositeValueSpecification createCompositeValueSpecification() {
    return delegate.createCompositeValueSpecification();
  }

  @Override
  public IActivity createActivity() {
    return delegate.createActivity();
  }

  @Override
  public IPort createPort() {
    return delegate.createPort();
  }

  @Override
  public INode createNode() {
    return delegate.createNode();
  }

  @Override
  public IArtifact createArtifact() {
    return delegate.createArtifact();
  }

  @Override
  public IDeploymentSpecification createDeploymentSpecification() {
    return delegate.createDeploymentSpecification();
  }

  @Override
  public IConnector createConnector() {
    return delegate.createConnector();
  }

  @Override
  public IDeployment createDeployment() {
    return delegate.createDeployment();
  }

  @Override
  public IRequirement createRequirement() {
    return delegate.createRequirement();
  }

  @Override
  public ITestCase createTestCase() {
    return delegate.createTestCase();
  }

  @Override
  public ITestCaseStep createTestCaseStep() {
    return delegate.createTestCaseStep();
  }

  @Override
  public IRequirementDerive createRequirementDerive() {
    return delegate.createRequirementDerive();
  }

  @Override
  public IRQTrace createRQTrace() {
    return delegate.createRQTrace();
  }

  @Override
  public IRQRefine createRQRefine() {
    return delegate.createRQRefine();
  }

  @Override
  public ISatisfy createSatisfy() {
    return delegate.createSatisfy();
  }

  @Override
  public IVerify createVerify() {
    return delegate.createVerify();
  }

  @Override
  public ISysMLCopy createSysMLCopy() {
    return delegate.createSysMLCopy();
  }
}
