package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IFlowOfEventItem;
import com.vp.plugin.model.IFlowOfEventItemContainer;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INOTE;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.IStep;
import com.vp.plugin.model.IStepContainer;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.IUseCase;
import com.vp.plugin.model.IUseCaseDescriptionItemContainer;
import com.vp.plugin.model.factory.IModelElementFactory;
import java.awt.Point;
import java.io.File;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class SampleFixtureGenerator {

  public static final long DEFAULT_TIMEOUT_SECONDS = 30L;

  private final EdtExecutor edtExecutor;
  private final Supplier<ProjectManager> projectManagerSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final Supplier<FixtureElementFactory> factorySupplier;

  public SampleFixtureGenerator() {
    this(
        new EdtExecutor(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
        () -> {
          ApplicationManager appManager = ApplicationManager.instance();
          return appManager != null ? appManager.getProjectManager() : null;
        },
        () -> {
          ApplicationManager appManager = ApplicationManager.instance();
          return appManager != null ? appManager.getDiagramManager() : null;
        },
        () -> wrapVpFactory(IModelElementFactory.instance()));
  }

  SampleFixtureGenerator(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      Supplier<FixtureElementFactory> factorySupplier) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectManagerSupplier =
        Objects.requireNonNull(projectManagerSupplier, "projectManagerSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
    this.factorySupplier =
        Objects.requireNonNull(factorySupplier, "factorySupplier must not be null");
  }

  public void generateAndSave(Path outputPath) {
    edtExecutor.supply(
        () -> {
          ProjectManager projectManager = projectManagerSupplier.get();
          if (projectManager == null) {
            throw new IllegalStateException("Visual Paradigm ProjectManager is unavailable");
          }
          IProject project = projectManager.getProject();
          if (project == null) {
            throw new IllegalStateException("No active Visual Paradigm project is open");
          }
          DiagramManager diagramManager = diagramManagerSupplier.get();
          if (diagramManager == null) {
            throw new IllegalStateException("Visual Paradigm DiagramManager is unavailable");
          }
          FixtureElementFactory factory = factorySupplier.get();
          if (factory == null) {
            throw new IllegalStateException("Visual Paradigm IModelElementFactory is unavailable");
          }

          IProjectTransaction tx = project.startProjectTransaction();
          try {
            populateOrderProcessingFixture(diagramManager, factory);
          } finally {
            if (tx != null) {
              tx.endTransaction();
            }
          }

          boolean saved;
          if (outputPath != null) {
            File targetFile = outputPath.toAbsolutePath().normalize().toFile();
            File parentDir = targetFile.getParentFile();
            if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
              throw new IllegalStateException(
                  "Failed to create parent directory for fixture: " + parentDir);
            }
            saved = projectManager.saveProjectAs(targetFile);
          } else {
            saved = projectManager.saveProject();
          }
          if (!saved) {
            throw new IllegalStateException("Visual Paradigm failed to save fixture project");
          }
          return null;
        });
  }

  private void populateOrderProcessingFixture(
      DiagramManager diagramManager, FixtureElementFactory factory) {
    // Package hierarchy: core -> domain
    IPackage corePackage = factory.createPackage();
    corePackage.setName("core");
    IPackage domainPackage = factory.createPackage();
    domainPackage.setName("domain");
    corePackage.addChild(domainPackage);

    // Diagram 1: Class Diagram "Core Domain"
    IDiagramUIModel classDiagram =
        diagramManager.createDiagram(IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM);
    classDiagram.setName("Core Domain");

    IClass notifier = factory.createClass();
    notifier.setName("Notifier");
    notifier.addStereotype("interface");
    domainPackage.addChild(notifier);

    IOperation sendOp = factory.createOperation();
    sendOp.setName("send");
    sendOp.setVisibility(IOperation.VISIBILITY_PUBLIC);
    sendOp.setReturnType("boolean");
    sendOp.addParameter(createParameter(factory, "recipient", "String"));
    sendOp.addParameter(createParameter(factory, "message", "String"));
    notifier.addOperation(sendOp);

    IClass orderService = factory.createClass();
    orderService.setName("OrderService");
    orderService.addStereotype("service");
    orderService.setDocumentation("Coordinates order placement.");
    orderService.setHTMLDocumentation("");
    domainPackage.addChild(orderService);

    ITaggedValueContainer taggedValues = factory.createTaggedValueContainer();
    orderService.setTaggedValues(taggedValues);
    addStringTaggedValue(taggedValues, "owner", "platform");
    addStringTaggedValue(taggedValues, "tier", "critical");

    IAttribute maxRetries = factory.createAttribute();
    maxRetries.setName("maxRetries");
    maxRetries.setVisibility(IAttribute.VISIBILITY_PRIVATE);
    maxRetries.setType("int");
    maxRetries.setInitialValue("3");
    maxRetries.setMultiplicity("1");
    orderService.addAttribute(maxRetries);

    IOperation placeOrderOp = factory.createOperation();
    placeOrderOp.setName("placeOrder");
    placeOrderOp.setVisibility(IOperation.VISIBILITY_PUBLIC);
    placeOrderOp.setReturnType("boolean");
    placeOrderOp.addParameter(createParameter(factory, "orderId", "String"));
    placeOrderOp.addParameter(createParameter(factory, "amount", "double"));
    orderService.addOperation(placeOrderOp);

    IClass emailNotifier = factory.createClass();
    emailNotifier.setName("EmailNotifier");
    domainPackage.addChild(emailNotifier);

    IDiagramElement orderServiceShape =
        createShape(diagramManager, classDiagram, orderService, 60, 80, 260, 120);
    IDiagramElement notifierShape =
        createShape(diagramManager, classDiagram, notifier, 440, 80, 260, 100);
    IDiagramElement emailNotifierShape =
        createShape(diagramManager, classDiagram, emailNotifier, 440, 260, 260, 90);

    IRealization realization = factory.createRealization();
    attachEndpoints(realization, emailNotifier, notifier);
    diagramManager.createConnector(
        classDiagram, realization, emailNotifierShape, notifierShape, null);

    IAssociation notifierAssoc = factory.createAssociation();
    notifierAssoc.setName("notifier");
    attachEndpoints(notifierAssoc, orderService, notifier);
    diagramManager.createConnector(
        classDiagram, notifierAssoc, orderServiceShape, notifierShape, null);

    INOTE note = factory.createNOTE();
    note.setName("");
    note.setDescription("Sample fixture note");
    note.setDocumentation("Sample fixture note");
    note.setHTMLDocumentation("");
    createShape(diagramManager, classDiagram, note, 60, 260, 260, 80);

    // Shared actor across Sequence Diagram and Use Case Diagram
    IActor customerActor = factory.createActor();
    customerActor.setName("Customer");

    // Diagram 2: Sequence Diagram "Order Checkout Flow"
    IDiagramUIModel sequenceDiagram =
        diagramManager.createDiagram(IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM);
    sequenceDiagram.setName("Order Checkout Flow");

    IFrame rootFrame =
        sequenceDiagram instanceof IInteractionDiagramUIModel
            ? ((IInteractionDiagramUIModel) sequenceDiagram).getRootFrame(true)
            : null;

    IInteractionActor customerInteractionActor = factory.createInteractionActor();
    customerInteractionActor.setName("Customer");
    customerInteractionActor.setReferencedActor(customerActor);
    if (rootFrame != null) {
      rootFrame.addInteractionActor(customerInteractionActor);
    }
    IDiagramElement customerSeqShape =
        createShape(diagramManager, sequenceDiagram, customerInteractionActor, 60, 40, 80, 420);

    IInteractionLifeLine orderServiceLifeline = factory.createInteractionLifeLine();
    orderServiceLifeline.setName("");
    orderServiceLifeline.setBaseClassifier(orderService);
    if (rootFrame != null) {
      rootFrame.addInteractionLifeLine(orderServiceLifeline);
    }
    IDiagramElement orderServiceSeqShape =
        createShape(diagramManager, sequenceDiagram, orderServiceLifeline, 260, 40, 140, 420);

    IInteractionLifeLine notifierLifeline = factory.createInteractionLifeLine();
    notifierLifeline.setName("notifier");
    notifierLifeline.setBaseClassifier(emailNotifier);
    if (rootFrame != null) {
      rootFrame.addInteractionLifeLine(notifierLifeline);
    }
    IDiagramElement notifierSeqShape =
        createShape(diagramManager, sequenceDiagram, notifierLifeline, 500, 40, 160, 420);

    // Sync Call message: Customer -> : OrderService (y = 140)
    IMessage placeOrderMsg = factory.createMessage();
    placeOrderMsg.setName("placeOrder");
    placeOrderMsg.setAsynchronous(false);
    attachEndpoints(placeOrderMsg, customerInteractionActor, orderServiceLifeline);
    IActionTypeCall callAction = factory.createActionTypeCall();
    callAction.setOperation(placeOrderOp);
    callAction.setAsynchronous(false);
    placeOrderMsg.setActionType(callAction);
    diagramManager.createConnector(
        sequenceDiagram,
        placeOrderMsg,
        customerSeqShape,
        orderServiceSeqShape,
        new Point[] {new Point(100, 140), new Point(330, 140)});

    // CombinedFragment (alt) covering : OrderService and notifier : EmailNotifier
    ICombinedFragment altFragment = factory.createCombinedFragment();
    altFragment.setName("Notify on positive amount");
    altFragment.setInteractionOperator(ICombinedFragment.INTERACTION_OPERATOR_ALT);
    altFragment.addCoveredLifeLine(orderServiceLifeline);
    altFragment.addCoveredLifeLine(notifierLifeline);

    IInteractionOperand positiveOperand = factory.createInteractionOperand();
    positiveOperand.setName("positiveAmount");
    IInteractionConstraint positiveGuard = factory.createInteractionConstraint();
    positiveGuard.setConstraint("amount > 0");
    positiveOperand.setGuard(positiveGuard);
    altFragment.addOperand(positiveOperand);

    IInteractionOperand elseOperand = factory.createInteractionOperand();
    elseOperand.setName("elseBranch");
    IInteractionConstraint elseGuard = factory.createInteractionConstraint();
    elseGuard.setConstraint("else");
    elseOperand.setGuard(elseGuard);
    altFragment.addOperand(elseOperand);

    if (rootFrame != null) {
      rootFrame.addCombinedFragment(altFragment);
    }

    IDiagramElement altFragmentShape =
        createShape(diagramManager, sequenceDiagram, altFragment, 230, 180, 460, 160);
    ensureOperandShape(
        diagramManager, sequenceDiagram, altFragmentShape, positiveOperand, 230, 205, 460, 75);
    ensureOperandShape(
        diagramManager, sequenceDiagram, altFragmentShape, elseOperand, 230, 280, 460, 60);

    // Async message inside operand 1: : OrderService -> notifier : EmailNotifier (y = 240)
    IMessage sendNotificationMsg = factory.createMessage();
    sendNotificationMsg.setName("sendNotification");
    sendNotificationMsg.setAsynchronous(true);
    attachEndpoints(sendNotificationMsg, orderServiceLifeline, notifierLifeline);
    IActionTypeSend sendAction = factory.createActionTypeSend();
    sendAction.setAsynchronous(true);
    sendNotificationMsg.setActionType(sendAction);
    positiveOperand.addMessage(sendNotificationMsg);
    diagramManager.createConnector(
        sequenceDiagram,
        sendNotificationMsg,
        orderServiceSeqShape,
        notifierSeqShape,
        new Point[] {new Point(330, 240), new Point(580, 240)});

    // Reply message: : OrderService -> Customer (y = 380)
    IMessage replyMsg = factory.createMessage();
    replyMsg.setName("confirmed");
    replyMsg.setAsynchronous(false);
    attachEndpoints(replyMsg, orderServiceLifeline, customerInteractionActor);
    IActionTypeReturn returnAction = factory.createActionTypeReturn();
    returnAction.setAsynchronous(false);
    replyMsg.setActionType(returnAction);
    diagramManager.createConnector(
        sequenceDiagram,
        replyMsg,
        orderServiceSeqShape,
        customerSeqShape,
        new Point[] {new Point(330, 380), new Point(100, 380)});

    // Diagram 3: Use Case Diagram "System Use Cases"
    IDiagramUIModel useCaseDiagram =
        diagramManager.createDiagram(IDiagramTypeConstants.DIAGRAM_TYPE_USE_CASE_DIAGRAM);
    useCaseDiagram.setName("System Use Cases");

    IUseCase placeOrderUseCase = factory.createUseCase();
    placeOrderUseCase.setName("Place Order");
    placeOrderUseCase.setPreConditions("Customer is authenticated and cart is non-empty.");
    placeOrderUseCase.setPostConditions("Order is recorded and notification is dispatched.");
    placeOrderUseCase.addSubDiagram(sequenceDiagram);

    IStepContainer mainScenario = factory.createStepContainer();
    mainScenario.setName("Main Success Scenario");
    mainScenario.addStep(
        createStep(factory, "Customer submits order with items and amount.", IStep.TYPE_NORMAL));
    mainScenario.addStep(
        createStep(
            factory,
            "OrderService validates amount and records the order.",
            IStep.TYPE_SYSTEM_RESPONSE));
    mainScenario.addStep(
        createStep(
            factory,
            "EmailNotifier sends order confirmation to Customer.",
            IStep.TYPE_SYSTEM_RESPONSE));
    placeOrderUseCase.addStepContainer(mainScenario);

    IUseCaseDescriptionItemContainer descContainer =
        factory.createUseCaseDescriptionItemContainer();
    IFlowOfEventItemContainer mainFlow = factory.createFlowOfEventItemContainer();
    mainFlow.setName("Main Flow");
    mainFlow.setInputHeader("Customer");
    mainFlow.setResponseHeader("System");
    mainFlow.addFlowOfEventItem(
        createFlowItem(
            factory, 1, IFlowOfEventItem.EVENT_TYPE_INPUT, "Customer submits order request."));
    mainFlow.addFlowOfEventItem(
        createFlowItem(
            factory,
            2,
            IFlowOfEventItem.EVENT_TYPE_RESPONSE,
            "System validates order and dispatches notification."));
    mainFlow.addFlowOfEventItem(
        createFlowItem(
            factory,
            3,
            IFlowOfEventItem.EVENT_TYPE_RESPONSE,
            "System returns order confirmation."));
    descContainer.addFlowOfEventItemContainer(mainFlow);
    placeOrderUseCase.setUseCaseDescription(descContainer);

    IDiagramElement customerUcShape =
        createShape(diagramManager, useCaseDiagram, customerActor, 80, 120, 60, 100);
    IDiagramElement placeOrderUcShape =
        createShape(diagramManager, useCaseDiagram, placeOrderUseCase, 280, 130, 180, 80);

    IAssociation ucAssoc = factory.createAssociation();
    attachEndpoints(ucAssoc, customerActor, placeOrderUseCase);
    diagramManager.createConnector(
        useCaseDiagram, ucAssoc, customerUcShape, placeOrderUcShape, null);
  }

  private static IParameter createParameter(
      FixtureElementFactory factory, String name, String type) {
    IParameter param = factory.createParameter();
    param.setName(name);
    param.setType(type);
    return param;
  }

  private static void addStringTaggedValue(
      ITaggedValueContainer container, String name, String value) {
    ITaggedValue tv = container.createTaggedValue();
    tv.setName(name);
    tv.setType(ITaggedValue.TYPE_STRING);
    tv.setValue(value);
  }

  private static IStep createStep(FixtureElementFactory factory, String text, int type) {
    IStep step = factory.createStep();
    step.setName(text);
    step.setType(type);
    return step;
  }

  private static IFlowOfEventItem createFlowItem(
      FixtureElementFactory factory, int sequenceNumber, int eventType, String value) {
    IFlowOfEventItem item = factory.createFlowOfEventItem();
    item.setSequenceNumber(sequenceNumber);
    item.setEventType(eventType);
    item.setValue(value);
    return item;
  }

  private static IDiagramElement createShape(
      DiagramManager diagramManager,
      IDiagramUIModel diagram,
      IModelElement model,
      int x,
      int y,
      int width,
      int height) {
    IDiagramElement shape = diagramManager.createDiagramElement(diagram, model);
    if (shape != null) {
      shape.setBounds(x, y, width, height);
    }
    return shape;
  }

  private static void ensureOperandShape(
      DiagramManager diagramManager,
      IDiagramUIModel diagram,
      IDiagramElement fragmentShape,
      IInteractionOperand operand,
      int x,
      int y,
      int width,
      int height) {
    IDiagramElement[] existing = operand.getDiagramElements();
    if (existing != null && existing.length > 0) {
      return;
    }
    IDiagramElement operandShape = diagramManager.createDiagramElement(diagram, operand);
    if (operandShape != null) {
      operandShape.setBounds(x, y, width, height);
      if (fragmentShape != null && operandShape instanceof IShapeUIModel) {
        fragmentShape.addChild((IShapeUIModel) operandShape);
      }
    }
  }

  private static void attachEndpoints(
      IRelationship relationship, IModelElement fromElement, IModelElement toElement) {
    relationship.setFrom(fromElement);
    relationship.setTo(toElement);
    if (relationship instanceof IEndRelationship) {
      IEndRelationship endRel = (IEndRelationship) relationship;
      IRelationshipEnd fromEnd = endRel.getFromEnd();
      if (fromEnd != null && fromEnd.getModelElement() == null) {
        fromEnd.setModelElement(fromElement);
      }
      IRelationshipEnd toEnd = endRel.getToEnd();
      if (toEnd != null && toEnd.getModelElement() == null) {
        toEnd.setModelElement(toElement);
      }
    }
  }

  private static FixtureElementFactory wrapVpFactory(IModelElementFactory delegate) {
    if (delegate == null) {
      return null;
    }
    return new FixtureElementFactory() {
      @Override
      public IPackage createPackage() {
        return delegate.createPackage();
      }

      @Override
      public IClass createClass() {
        return delegate.createClass();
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
      public IParameter createParameter() {
        return delegate.createParameter();
      }

      @Override
      public INOTE createNOTE() {
        return delegate.createNOTE();
      }

      @Override
      public IRealization createRealization() {
        return delegate.createRealization();
      }

      @Override
      public IAssociation createAssociation() {
        return delegate.createAssociation();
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
      public IInteractionLifeLine createInteractionLifeLine() {
        return delegate.createInteractionLifeLine();
      }

      @Override
      public IInteractionActor createInteractionActor() {
        return delegate.createInteractionActor();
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
      public IMessage createMessage() {
        return delegate.createMessage();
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
      public IActionTypeSend createActionTypeSend() {
        return delegate.createActionTypeSend();
      }

      @Override
      public ITaggedValueContainer createTaggedValueContainer() {
        return delegate.createTaggedValueContainer();
      }

      @Override
      public IStepContainer createStepContainer() {
        return delegate.createStepContainer();
      }

      @Override
      public IStep createStep() {
        return delegate.createStep();
      }

      @Override
      public IUseCaseDescriptionItemContainer createUseCaseDescriptionItemContainer() {
        return delegate.createUseCaseDescriptionItemContainer();
      }

      @Override
      public IFlowOfEventItemContainer createFlowOfEventItemContainer() {
        return delegate.createFlowOfEventItemContainer();
      }

      @Override
      public IFlowOfEventItem createFlowOfEventItem() {
        return delegate.createFlowOfEventItem();
      }
    };
  }

  interface FixtureElementFactory {
    IPackage createPackage();

    IClass createClass();

    IAttribute createAttribute();

    IOperation createOperation();

    IParameter createParameter();

    INOTE createNOTE();

    IRealization createRealization();

    IAssociation createAssociation();

    IActor createActor();

    IUseCase createUseCase();

    IInteractionLifeLine createInteractionLifeLine();

    IInteractionActor createInteractionActor();

    ICombinedFragment createCombinedFragment();

    IInteractionOperand createInteractionOperand();

    IInteractionConstraint createInteractionConstraint();

    IMessage createMessage();

    IActionTypeCall createActionTypeCall();

    IActionTypeReturn createActionTypeReturn();

    IActionTypeSend createActionTypeSend();

    ITaggedValueContainer createTaggedValueContainer();

    IStepContainer createStepContainer();

    IStep createStep();

    IUseCaseDescriptionItemContainer createUseCaseDescriptionItemContainer();

    IFlowOfEventItemContainer createFlowOfEventItemContainer();

    IFlowOfEventItem createFlowOfEventItem();
  }
}
