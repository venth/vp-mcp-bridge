package io.github.venth.vpmcp.adapter;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActivation;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IOperation;
import java.awt.Point;

final class SampleSequenceFixtureBuilder {

  private SampleSequenceFixtureBuilder() {}

  static IDiagramUIModel build(
      DiagramManager diagramManager,
      SampleFixtureGenerator.FixtureElementFactory factory,
      IActor customerActor,
      IClass orderService,
      IOperation placeOrderOp,
      IClass emailNotifier) {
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
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, customerInteractionActor, 60, 40, 80, 420);

    IInteractionLifeLine orderServiceLifeline = factory.createInteractionLifeLine();
    orderServiceLifeline.setName("");
    orderServiceLifeline.setBaseClassifier(orderService);
    if (rootFrame != null) {
      rootFrame.addInteractionLifeLine(orderServiceLifeline);
    }
    IDiagramElement orderServiceSeqShape =
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, orderServiceLifeline, 260, 40, 140, 420);

    IInteractionLifeLine notifierLifeline = factory.createInteractionLifeLine();
    notifierLifeline.setName("notifier");
    notifierLifeline.setBaseClassifier(emailNotifier);
    if (rootFrame != null) {
      rootFrame.addInteractionLifeLine(notifierLifeline);
    }
    IDiagramElement notifierSeqShape =
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, notifierLifeline, 500, 40, 160, 420);

    // Activations: actor (via IMessage links), lifeline, nested lifeline activation, callee
    IActivation customerActivation = factory.createActivation();
    IDiagramElement customerActShape =
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, customerActivation, 96, 130, 8, 260);

    IActivation orderServiceActivation = factory.createActivation();
    orderServiceLifeline.addActivation(orderServiceActivation);
    IDiagramElement orderServiceActShape =
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, orderServiceActivation, 326, 140, 8, 245);

    IActivation nestedNotifyActivation = factory.createActivation();
    orderServiceActivation.addActivation(nestedNotifyActivation);
    IDiagramElement nestedNotifyActShape =
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, nestedNotifyActivation, 330, 225, 8, 40);

    IActivation notifierActivation = factory.createActivation();
    notifierLifeline.addActivation(notifierActivation);
    IDiagramElement notifierActShape =
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, notifierActivation, 576, 240, 8, 40);

    // Sync Call message: Customer -> : OrderService (y = 140)
    IMessage placeOrderMsg = factory.createMessage();
    placeOrderMsg.setName("placeOrder");
    placeOrderMsg.setAsynchronous(false);
    SampleFixtureGenerator.attachEndpoints(
        placeOrderMsg, customerInteractionActor, orderServiceLifeline);
    placeOrderMsg.setFromActivation(customerActivation);
    placeOrderMsg.setToActivation(orderServiceActivation);
    IActionTypeCall callAction = factory.createActionTypeCall();
    callAction.setOperation(placeOrderOp);
    callAction.setAsynchronous(false);
    placeOrderMsg.setActionType(callAction);
    diagramManager.createConnector(
        sequenceDiagram,
        placeOrderMsg,
        customerActShape != null ? customerActShape : customerSeqShape,
        orderServiceActShape != null ? orderServiceActShape : orderServiceSeqShape,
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
        SampleFixtureGenerator.createShape(
            diagramManager, sequenceDiagram, altFragment, 230, 180, 460, 160);
    ensureOperandShape(
        diagramManager, sequenceDiagram, altFragmentShape, positiveOperand, 230, 205, 460, 75);
    ensureOperandShape(
        diagramManager, sequenceDiagram, altFragmentShape, elseOperand, 230, 280, 460, 60);

    // Async message inside operand 1: : OrderService -> notifier : EmailNotifier (y = 240)
    IMessage sendNotificationMsg = factory.createMessage();
    sendNotificationMsg.setName("sendNotification");
    sendNotificationMsg.setAsynchronous(true);
    SampleFixtureGenerator.attachEndpoints(
        sendNotificationMsg, orderServiceLifeline, notifierLifeline);
    sendNotificationMsg.setFromActivation(nestedNotifyActivation);
    sendNotificationMsg.setToActivation(notifierActivation);
    IActionTypeSend sendAction = factory.createActionTypeSend();
    sendAction.setAsynchronous(true);
    sendNotificationMsg.setActionType(sendAction);
    positiveOperand.addMessage(sendNotificationMsg);
    diagramManager.createConnector(
        sequenceDiagram,
        sendNotificationMsg,
        nestedNotifyActShape != null ? nestedNotifyActShape : orderServiceSeqShape,
        notifierActShape != null ? notifierActShape : notifierSeqShape,
        new Point[] {new Point(330, 240), new Point(580, 240)});

    // Reply message: : OrderService -> Customer (y = 380)
    IMessage replyMsg = factory.createMessage();
    replyMsg.setName("confirmed");
    replyMsg.setAsynchronous(false);
    SampleFixtureGenerator.attachEndpoints(
        replyMsg, orderServiceLifeline, customerInteractionActor);
    replyMsg.setFromActivation(orderServiceActivation);
    replyMsg.setToActivation(customerActivation);
    IActionTypeReturn returnAction = factory.createActionTypeReturn();
    returnAction.setAsynchronous(false);
    replyMsg.setActionType(returnAction);
    diagramManager.createConnector(
        sequenceDiagram,
        replyMsg,
        orderServiceActShape != null ? orderServiceActShape : orderServiceSeqShape,
        customerActShape != null ? customerActShape : customerSeqShape,
        new Point[] {new Point(330, 380), new Point(100, 380)});

    return sequenceDiagram;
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
}
