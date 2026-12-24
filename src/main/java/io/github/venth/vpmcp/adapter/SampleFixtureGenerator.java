package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPAdHocSubProcess;
import com.vp.plugin.model.IBPCallActivity;
import com.vp.plugin.model.IBPEmbeddedSubProcess;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPGatewayAND;
import com.vp.plugin.model.IBPGatewayDataBasedXOR;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPLoopMultiInstance;
import com.vp.plugin.model.IBPLoopStandard;
import com.vp.plugin.model.IBPMIOrderingParallel;
import com.vp.plugin.model.IBPManualTask;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPMessageTrigger;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPRuleTrigger;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPServiceTask;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IBPTerminateResult;
import com.vp.plugin.model.IBPTimerTrigger;
import com.vp.plugin.model.IBPUserTask;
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

    // Diagrams 4 & 5: BPMN 2.0 "Order Fulfillment (BPMN)" and linked "Payment Sub-Process (BPMN)"
    populateBpmnOrderFulfillmentFixture(diagramManager, factory);
  }

  private void populateBpmnOrderFulfillmentFixture(
      DiagramManager diagramManager, FixtureElementFactory factory) {
    // Sub-diagram linked to collapsed SubProcess "Process Payment"
    IDiagramUIModel paymentSubDiagram;
    try {
      paymentSubDiagram =
          diagramManager.createDiagram(IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM);
    } catch (UnsupportedOperationException e) {
      System.err.println(
          "[VP MCP Bridge] Skipping BPMN 2.0 sample diagrams (not supported by current Visual"
              + " Paradigm edition): "
              + e.getMessage());
      return;
    }
    if (paymentSubDiagram == null) {
      return;
    }
    paymentSubDiagram.setName("Payment Sub-Process (BPMN)");

    IBPStartEvent payStart = factory.createBPStartEvent();
    payStart.setName("Payment Requested");
    IBPTask chargeCard = factory.createBPTask();
    chargeCard.setName("Charge Card");
    chargeCard.setTaskType(factory.createBPServiceTask());
    IBPEndEvent payEnd = factory.createBPEndEvent();
    payEnd.setName("Payment Settled");

    IDiagramElement payStartShape =
        createShape(diagramManager, paymentSubDiagram, payStart, 60, 120, 36, 36);
    IDiagramElement chargeCardShape =
        createShape(diagramManager, paymentSubDiagram, chargeCard, 180, 108, 130, 60);
    IDiagramElement payEndShape =
        createShape(diagramManager, paymentSubDiagram, payEnd, 390, 120, 36, 36);

    IBPSequenceFlow payFlow1 = factory.createBPSequenceFlow();
    attachEndpoints(payFlow1, payStart, chargeCard);
    diagramManager.createConnector(
        paymentSubDiagram, payFlow1, payStartShape, chargeCardShape, null);

    IBPSequenceFlow payFlow2 = factory.createBPSequenceFlow();
    attachEndpoints(payFlow2, chargeCard, payEnd);
    diagramManager.createConnector(paymentSubDiagram, payFlow2, chargeCardShape, payEndShape, null);

    // Main BPMN 2.0 reference diagram
    IDiagramUIModel bpmnDiagram =
        diagramManager.createDiagram(IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM);
    bpmnDiagram.setName("Order Fulfillment (BPMN)");

    // 1. Pools & Nested Lanes
    IBPPool customerPool = factory.createBPPool();
    customerPool.setName("Customer");
    IDiagramElement customerPoolShape =
        createShape(diagramManager, bpmnDiagram, customerPool, 40, 30, 1180, 90);
    if (customerPoolShape instanceof IBPPoolUIModel) {
      ((IBPPoolUIModel) customerPoolShape).setBlackBox(IBPPoolUIModel.BLACK_BOX_YES);
    }

    IBPPool orderPool = factory.createBPPool();
    orderPool.setName("Order Fulfillment");
    IDiagramElement orderPoolShape =
        createShape(diagramManager, bpmnDiagram, orderPool, 40, 160, 1180, 620);
    if (orderPoolShape instanceof IBPPoolUIModel) {
      ((IBPPoolUIModel) orderPoolShape).setBlackBox(IBPPoolUIModel.BLACK_BOX_NO);
    }

    IBPLane operationsLane = factory.createBPLane();
    operationsLane.setName("Operations");
    orderPool.addBPLane(operationsLane);
    IDiagramElement operationsLaneShape =
        createChildShape(
            diagramManager, bpmnDiagram, orderPoolShape, operationsLane, 70, 160, 1150, 400);

    IBPLane warehouseLane = factory.createBPLane();
    warehouseLane.setName("Warehouse");
    operationsLane.addBPLane(warehouseLane);
    IDiagramElement warehouseLaneShape =
        createChildShape(
            diagramManager, bpmnDiagram, operationsLaneShape, warehouseLane, 100, 360, 1120, 200);

    IBPLane financeLane = factory.createBPLane();
    financeLane.setName("Finance");
    orderPool.addBPLane(financeLane);
    IDiagramElement financeLaneShape =
        createChildShape(
            diagramManager, bpmnDiagram, orderPoolShape, financeLane, 70, 560, 1150, 220);

    // 2. Events in Operations
    IBPStartEvent orderReceived = factory.createBPStartEvent();
    orderReceived.setName("Order Received");
    orderReceived.setTrigger(factory.createBPMessageTrigger());
    operationsLane.addBPStartEvent(orderReceived);
    IDiagramElement orderReceivedShape =
        createChildShape(
            diagramManager, bpmnDiagram, operationsLaneShape, orderReceived, 140, 230, 36, 36);

    IBPEndEvent orderAborted = factory.createBPEndEvent();
    orderAborted.setName("Order Aborted");
    orderAborted.setResult(factory.createBPTerminateResult());
    operationsLane.addBPEndEvent(orderAborted);
    IDiagramElement orderAbortedShape =
        createChildShape(
            diagramManager, bpmnDiagram, operationsLaneShape, orderAborted, 1080, 230, 36, 36);

    // 3. Tasks in Operations
    IBPTask validateOrder = factory.createBPTask();
    validateOrder.setName("Validate Order");
    validateOrder.setTaskType(factory.createBPServiceTask());
    IBPLoopMultiInstance parallelLoop = factory.createBPLoopMultiInstance();
    parallelLoop.setOrdering(factory.createBPMIOrderingParallel());
    validateOrder.setLoopType(parallelLoop);
    operationsLane.addBPTask(validateOrder);
    IDiagramElement validateOrderShape =
        createChildShape(
            diagramManager, bpmnDiagram, operationsLaneShape, validateOrder, 240, 218, 130, 60);

    IBPTask approveManually = factory.createBPTask();
    approveManually.setName("Approve Manually");
    approveManually.setTaskType(factory.createBPUserTask());
    approveManually.setLoopType(factory.createBPLoopStandard());
    operationsLane.addBPTask(approveManually);
    IDiagramElement approveManuallyShape =
        createChildShape(
            diagramManager, bpmnDiagram, operationsLaneShape, approveManually, 640, 218, 140, 60);

    // Boundary Event (non-interrupting Timer) attached to "Approve Manually"
    IBPIntermediateEvent slaTimeout = factory.createBPIntermediateEvent();
    slaTimeout.setName("SLA Timeout");
    IBPTimerTrigger slaTimerTrigger = factory.createBPTimerTrigger();
    slaTimerTrigger.setInterrupting(false);
    slaTimerTrigger.setCancelActivity(false);
    slaTimeout.setTrigger(slaTimerTrigger);
    slaTimeout.setTarget(approveManually);
    approveManually.addBPIntermediateEvent(slaTimeout);
    IDiagramElement slaTimeoutShape =
        createChildShape(
            diagramManager, bpmnDiagram, approveManuallyShape, slaTimeout, 740, 260, 36, 36);

    // 4. Gateways
    IBPGateway inStockGateway = factory.createBPGateway();
    inStockGateway.setName("In Stock?");
    inStockGateway.setGatewayType(factory.createBPGatewayDataBasedXOR());
    inStockGateway.setGatewayDirection(IBPGateway.GATEWAY_DIRECTION_DIVERGING);
    operationsLane.addBPGateway(inStockGateway);
    IDiagramElement inStockGatewayShape =
        createChildShape(
            diagramManager, bpmnDiagram, operationsLaneShape, inStockGateway, 460, 224, 48, 48);

    IBPGateway splitFulfillment = factory.createBPGateway();
    splitFulfillment.setName("Split Fulfillment");
    splitFulfillment.setGatewayType(factory.createBPGatewayAND());
    splitFulfillment.setGatewayDirection(IBPGateway.GATEWAY_DIRECTION_DIVERGING);
    warehouseLane.addBPGateway(splitFulfillment);
    IDiagramElement splitFulfillmentShape =
        createChildShape(
            diagramManager, bpmnDiagram, warehouseLaneShape, splitFulfillment, 240, 430, 48, 48);

    // 5. Warehouse SubProcess (expanded) + nested Task + Conditional Event + End Event
    IBPSubProcess fulfillItems = factory.createBPSubProcess();
    fulfillItems.setName("Fulfill Items");
    fulfillItems.setSubProcessType(factory.createBPEmbeddedSubProcess());
    warehouseLane.addBPSubProcess(fulfillItems);
    IDiagramElement fulfillItemsShape =
        createChildShape(
            diagramManager, bpmnDiagram, warehouseLaneShape, fulfillItems, 420, 390, 260, 140);
    if (fulfillItemsShape instanceof IBPSubProcessUIModel) {
      ((IBPSubProcessUIModel) fulfillItemsShape).setExpanded(true);
    }

    IBPTask packParcel = factory.createBPTask();
    packParcel.setName("Pack Parcel");
    fulfillItems.addBPTask(packParcel);
    createChildShape(diagramManager, bpmnDiagram, fulfillItemsShape, packParcel, 480, 430, 130, 60);

    IBPIntermediateEvent stockReplenished = factory.createBPIntermediateEvent();
    stockReplenished.setName("Stock Replenished");
    stockReplenished.setTrigger(factory.createBPRuleTrigger());
    warehouseLane.addBPIntermediateEvent(stockReplenished);
    createChildShape(
        diagramManager, bpmnDiagram, warehouseLaneShape, stockReplenished, 780, 442, 36, 36);

    IBPEndEvent orderCompleted = factory.createBPEndEvent();
    orderCompleted.setName("Order Completed");
    warehouseLane.addBPEndEvent(orderCompleted);
    IDiagramElement orderCompletedShape =
        createChildShape(
            diagramManager, bpmnDiagram, warehouseLaneShape, orderCompleted, 1080, 442, 36, 36);

    // 6. Finance Lane: Collapsed Ad-Hoc SubProcess + Compensation Task + CallActivity
    IBPSubProcess processPayment = factory.createBPSubProcess();
    processPayment.setName("Process Payment");
    processPayment.setSubProcessType(factory.createBPEmbeddedSubProcess());
    processPayment.setAdHocSubProcess(factory.createBPAdHocSubProcess());
    processPayment.addSubDiagram(paymentSubDiagram);
    financeLane.addBPSubProcess(processPayment);
    IDiagramElement processPaymentShape =
        createChildShape(
            diagramManager, bpmnDiagram, financeLaneShape, processPayment, 240, 630, 160, 80);
    if (processPaymentShape instanceof IBPSubProcessUIModel) {
      ((IBPSubProcessUIModel) processPaymentShape).setExpanded(false);
    }

    IBPTask refundPayment = factory.createBPTask();
    refundPayment.setName("Refund Payment");
    refundPayment.setTaskType(factory.createBPManualTask());
    refundPayment.setCompensation(true);
    financeLane.addBPTask(refundPayment);
    createChildShape(
        diagramManager, bpmnDiagram, financeLaneShape, refundPayment, 480, 640, 140, 60);

    IBPCallActivity runAudit = factory.createBPCallActivity();
    runAudit.setName("Run External Audit");
    runAudit.setCalledElement(processPayment);
    financeLane.addBPCallActivity(runAudit);
    createChildShape(diagramManager, bpmnDiagram, financeLaneShape, runAudit, 700, 640, 160, 60);

    // 7. Sequence Flows & Message Flow
    IBPSequenceFlow startToValidate = factory.createBPSequenceFlow();
    attachEndpoints(startToValidate, orderReceived, validateOrder);
    diagramManager.createConnector(
        bpmnDiagram, startToValidate, orderReceivedShape, validateOrderShape, null);

    IBPSequenceFlow validateToGateway = factory.createBPSequenceFlow();
    attachEndpoints(validateToGateway, validateOrder, inStockGateway);
    diagramManager.createConnector(
        bpmnDiagram, validateToGateway, validateOrderShape, inStockGatewayShape, null);

    IBPSequenceFlow inStockExprFlow = factory.createBPSequenceFlow();
    inStockExprFlow.setName("in stock");
    inStockExprFlow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_EXPRESSION);
    inStockExprFlow.setConditionExpression("inStock == true");
    attachEndpoints(inStockExprFlow, inStockGateway, fulfillItems);
    diagramManager.createConnector(
        bpmnDiagram, inStockExprFlow, inStockGatewayShape, fulfillItemsShape, null);

    IBPSequenceFlow defaultManualFlow = factory.createBPSequenceFlow();
    defaultManualFlow.setName("needs review");
    defaultManualFlow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_DEFAULT);
    attachEndpoints(defaultManualFlow, inStockGateway, approveManually);
    diagramManager.createConnector(
        bpmnDiagram, defaultManualFlow, inStockGatewayShape, approveManuallyShape, null);

    IBPSequenceFlow timeoutToAbort = factory.createBPSequenceFlow();
    attachEndpoints(timeoutToAbort, slaTimeout, orderAborted);
    diagramManager.createConnector(
        bpmnDiagram, timeoutToAbort, slaTimeoutShape, orderAbortedShape, null);

    IBPSequenceFlow splitToFulfill = factory.createBPSequenceFlow();
    attachEndpoints(splitToFulfill, splitFulfillment, fulfillItems);
    diagramManager.createConnector(
        bpmnDiagram, splitToFulfill, splitFulfillmentShape, fulfillItemsShape, null);

    IBPSequenceFlow fulfillToComplete = factory.createBPSequenceFlow();
    attachEndpoints(fulfillToComplete, fulfillItems, orderCompleted);
    diagramManager.createConnector(
        bpmnDiagram, fulfillToComplete, fulfillItemsShape, orderCompletedShape, null);

    IBPMessage orderRequestMsg = factory.createBPMessage();
    orderRequestMsg.setName("Order Request");
    IBPMessageFlow customerMessageFlow = factory.createBPMessageFlow();
    customerMessageFlow.setName("Submit Order");
    customerMessageFlow.setMessage(orderRequestMsg);
    attachEndpoints(customerMessageFlow, customerPool, orderReceived);
    diagramManager.createConnector(
        bpmnDiagram, customerMessageFlow, customerPoolShape, orderReceivedShape, null);
  }

  private static IDiagramElement createChildShape(
      DiagramManager diagramManager,
      IDiagramUIModel diagram,
      IDiagramElement parentShape,
      IModelElement model,
      int x,
      int y,
      int width,
      int height) {
    IDiagramElement shape = createShape(diagramManager, diagram, model, x, y, width, height);
    if (parentShape != null && shape instanceof IShapeUIModel) {
      parentShape.addChild((IShapeUIModel) shape);
    }
    return shape;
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

      @Override
      public IBPPool createBPPool() {
        return delegate.createBPPool();
      }

      @Override
      public IBPLane createBPLane() {
        return delegate.createBPLane();
      }

      @Override
      public IBPTask createBPTask() {
        return delegate.createBPTask();
      }

      @Override
      public IBPServiceTask createBPServiceTask() {
        return delegate.createBPServiceTask();
      }

      @Override
      public IBPUserTask createBPUserTask() {
        return delegate.createBPUserTask();
      }

      @Override
      public IBPManualTask createBPManualTask() {
        return delegate.createBPManualTask();
      }

      @Override
      public IBPLoopStandard createBPLoopStandard() {
        return delegate.createBPLoopStandard();
      }

      @Override
      public IBPLoopMultiInstance createBPLoopMultiInstance() {
        return delegate.createBPLoopMultiInstance();
      }

      @Override
      public IBPMIOrderingParallel createBPMIOrderingParallel() {
        return delegate.createBPMIOrderingParallel();
      }

      @Override
      public IBPSubProcess createBPSubProcess() {
        return delegate.createBPSubProcess();
      }

      @Override
      public IBPEmbeddedSubProcess createBPEmbeddedSubProcess() {
        return delegate.createBPEmbeddedSubProcess();
      }

      @Override
      public IBPAdHocSubProcess createBPAdHocSubProcess() {
        return delegate.createBPAdHocSubProcess();
      }

      @Override
      public IBPCallActivity createBPCallActivity() {
        return delegate.createBPCallActivity();
      }

      @Override
      public IBPStartEvent createBPStartEvent() {
        return delegate.createBPStartEvent();
      }

      @Override
      public IBPIntermediateEvent createBPIntermediateEvent() {
        return delegate.createBPIntermediateEvent();
      }

      @Override
      public IBPEndEvent createBPEndEvent() {
        return delegate.createBPEndEvent();
      }

      @Override
      public IBPMessageTrigger createBPMessageTrigger() {
        return delegate.createBPMessageTrigger();
      }

      @Override
      public IBPTimerTrigger createBPTimerTrigger() {
        return delegate.createBPTimerTrigger();
      }

      @Override
      public IBPRuleTrigger createBPRuleTrigger() {
        return delegate.createBPRuleTrigger();
      }

      @Override
      public IBPTerminateResult createBPTerminateResult() {
        return delegate.createBPTerminateResult();
      }

      @Override
      public IBPGateway createBPGateway() {
        return delegate.createBPGateway();
      }

      @Override
      public IBPGatewayDataBasedXOR createBPGatewayDataBasedXOR() {
        return delegate.createBPGatewayDataBasedXOR();
      }

      @Override
      public IBPGatewayAND createBPGatewayAND() {
        return delegate.createBPGatewayAND();
      }

      @Override
      public IBPSequenceFlow createBPSequenceFlow() {
        return delegate.createBPSequenceFlow();
      }

      @Override
      public IBPMessageFlow createBPMessageFlow() {
        return delegate.createBPMessageFlow();
      }

      @Override
      public IBPMessage createBPMessage() {
        return delegate.createBPMessage();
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

    IBPPool createBPPool();

    IBPLane createBPLane();

    IBPTask createBPTask();

    IBPServiceTask createBPServiceTask();

    IBPUserTask createBPUserTask();

    IBPManualTask createBPManualTask();

    IBPLoopStandard createBPLoopStandard();

    IBPLoopMultiInstance createBPLoopMultiInstance();

    IBPMIOrderingParallel createBPMIOrderingParallel();

    IBPSubProcess createBPSubProcess();

    IBPEmbeddedSubProcess createBPEmbeddedSubProcess();

    IBPAdHocSubProcess createBPAdHocSubProcess();

    IBPCallActivity createBPCallActivity();

    IBPStartEvent createBPStartEvent();

    IBPIntermediateEvent createBPIntermediateEvent();

    IBPEndEvent createBPEndEvent();

    IBPMessageTrigger createBPMessageTrigger();

    IBPTimerTrigger createBPTimerTrigger();

    IBPRuleTrigger createBPRuleTrigger();

    IBPTerminateResult createBPTerminateResult();

    IBPGateway createBPGateway();

    IBPGatewayDataBasedXOR createBPGatewayDataBasedXOR();

    IBPGatewayAND createBPGatewayAND();

    IBPSequenceFlow createBPSequenceFlow();

    IBPMessageFlow createBPMessageFlow();

    IBPMessage createBPMessage();
  }
}
