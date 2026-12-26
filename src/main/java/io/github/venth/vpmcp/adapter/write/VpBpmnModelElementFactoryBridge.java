package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IBPAdHocSubProcess;
import com.vp.plugin.model.IBPBusinessRuleTask;
import com.vp.plugin.model.IBPCancelResult;
import com.vp.plugin.model.IBPCancelTrigger;
import com.vp.plugin.model.IBPCompensationResult;
import com.vp.plugin.model.IBPCompensationTrigger;
import com.vp.plugin.model.IBPEmbeddedSubProcess;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPErrorResult;
import com.vp.plugin.model.IBPErrorTrigger;
import com.vp.plugin.model.IBPEscalationResult;
import com.vp.plugin.model.IBPEscalationTrigger;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPGatewayAND;
import com.vp.plugin.model.IBPGatewayComplex;
import com.vp.plugin.model.IBPGatewayDataBasedXOR;
import com.vp.plugin.model.IBPGatewayEventBasedXOR;
import com.vp.plugin.model.IBPGatewayOR;
import com.vp.plugin.model.IBPIndependentSubProcess;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPLinkResult;
import com.vp.plugin.model.IBPLinkTrigger;
import com.vp.plugin.model.IBPLoopMultiInstance;
import com.vp.plugin.model.IBPLoopStandard;
import com.vp.plugin.model.IBPMIOrderingParallel;
import com.vp.plugin.model.IBPMIOrderingSequential;
import com.vp.plugin.model.IBPManualTask;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPMessageResult;
import com.vp.plugin.model.IBPMessageTrigger;
import com.vp.plugin.model.IBPMultipleResult;
import com.vp.plugin.model.IBPMultipleTrigger;
import com.vp.plugin.model.IBPParallelMultipleTrigger;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPReceiveTask;
import com.vp.plugin.model.IBPReferenceSubProcess;
import com.vp.plugin.model.IBPRuleTrigger;
import com.vp.plugin.model.IBPScriptTask;
import com.vp.plugin.model.IBPSendTask;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPServiceTask;
import com.vp.plugin.model.IBPSignalResult;
import com.vp.plugin.model.IBPSignalTrigger;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IBPTerminateResult;
import com.vp.plugin.model.IBPTimerTrigger;
import com.vp.plugin.model.IBPUserTask;
import com.vp.plugin.model.factory.IModelElementFactory;
import java.util.Objects;

/** BPMN delegation base for {@link VpModelElementFactoryBridge}. */
abstract class VpBpmnModelElementFactoryBridge implements VpBpmnModelElementFactory {

  protected final IModelElementFactory delegate;

  protected VpBpmnModelElementFactoryBridge(IModelElementFactory delegate) {
    this.delegate = Objects.requireNonNull(delegate, "delegate must not be null");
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
  public IBPSubProcess createBPSubProcess() {
    return delegate.createBPSubProcess();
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
  public IBPScriptTask createBPScriptTask() {
    return delegate.createBPScriptTask();
  }

  @Override
  public IBPManualTask createBPManualTask() {
    return delegate.createBPManualTask();
  }

  @Override
  public IBPSendTask createBPSendTask() {
    return delegate.createBPSendTask();
  }

  @Override
  public IBPReceiveTask createBPReceiveTask() {
    return delegate.createBPReceiveTask();
  }

  @Override
  public IBPBusinessRuleTask createBPBusinessRuleTask() {
    return delegate.createBPBusinessRuleTask();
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
  public IBPMIOrderingSequential createBPMIOrderingSequential() {
    return delegate.createBPMIOrderingSequential();
  }

  @Override
  public IBPEmbeddedSubProcess createBPEmbeddedSubProcess() {
    return delegate.createBPEmbeddedSubProcess();
  }

  @Override
  public IBPIndependentSubProcess createBPIndependentSubProcess() {
    return delegate.createBPIndependentSubProcess();
  }

  @Override
  public IBPReferenceSubProcess createBPReferenceSubProcess() {
    return delegate.createBPReferenceSubProcess();
  }

  @Override
  public IBPAdHocSubProcess createBPAdHocSubProcess() {
    return delegate.createBPAdHocSubProcess();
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
  public IBPGateway createBPGateway() {
    return delegate.createBPGateway();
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
  public IBPErrorTrigger createBPErrorTrigger() {
    return delegate.createBPErrorTrigger();
  }

  @Override
  public IBPEscalationTrigger createBPEscalationTrigger() {
    return delegate.createBPEscalationTrigger();
  }

  @Override
  public IBPCancelTrigger createBPCancelTrigger() {
    return delegate.createBPCancelTrigger();
  }

  @Override
  public IBPCompensationTrigger createBPCompensationTrigger() {
    return delegate.createBPCompensationTrigger();
  }

  @Override
  public IBPRuleTrigger createBPRuleTrigger() {
    return delegate.createBPRuleTrigger();
  }

  @Override
  public IBPLinkTrigger createBPLinkTrigger() {
    return delegate.createBPLinkTrigger();
  }

  @Override
  public IBPSignalTrigger createBPSignalTrigger() {
    return delegate.createBPSignalTrigger();
  }

  @Override
  public IBPMultipleTrigger createBPMultipleTrigger() {
    return delegate.createBPMultipleTrigger();
  }

  @Override
  public IBPParallelMultipleTrigger createBPParallelMultipleTrigger() {
    return delegate.createBPParallelMultipleTrigger();
  }

  @Override
  public IBPMessageResult createBPMessageResult() {
    return delegate.createBPMessageResult();
  }

  @Override
  public IBPErrorResult createBPErrorResult() {
    return delegate.createBPErrorResult();
  }

  @Override
  public IBPEscalationResult createBPEscalationResult() {
    return delegate.createBPEscalationResult();
  }

  @Override
  public IBPCancelResult createBPCancelResult() {
    return delegate.createBPCancelResult();
  }

  @Override
  public IBPCompensationResult createBPCompensationResult() {
    return delegate.createBPCompensationResult();
  }

  @Override
  public IBPLinkResult createBPLinkResult() {
    return delegate.createBPLinkResult();
  }

  @Override
  public IBPSignalResult createBPSignalResult() {
    return delegate.createBPSignalResult();
  }

  @Override
  public IBPMultipleResult createBPMultipleResult() {
    return delegate.createBPMultipleResult();
  }

  @Override
  public IBPTerminateResult createBPTerminateResult() {
    return delegate.createBPTerminateResult();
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
  public IBPGatewayOR createBPGatewayOR() {
    return delegate.createBPGatewayOR();
  }

  @Override
  public IBPGatewayEventBasedXOR createBPGatewayEventBasedXOR() {
    return delegate.createBPGatewayEventBasedXOR();
  }

  @Override
  public IBPGatewayComplex createBPGatewayComplex() {
    return delegate.createBPGatewayComplex();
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
}
