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

/** BPMN subset of the Visual Paradigm model element factory abstraction. */
public interface VpBpmnModelElementFactory {

  default IBPPool createBPPool() {
    throw new UnsupportedOperationException("createBPPool");
  }

  default IBPLane createBPLane() {
    throw new UnsupportedOperationException("createBPLane");
  }

  default IBPTask createBPTask() {
    throw new UnsupportedOperationException("createBPTask");
  }

  default IBPSubProcess createBPSubProcess() {
    throw new UnsupportedOperationException("createBPSubProcess");
  }

  default IBPServiceTask createBPServiceTask() {
    throw new UnsupportedOperationException("createBPServiceTask");
  }

  default IBPUserTask createBPUserTask() {
    throw new UnsupportedOperationException("createBPUserTask");
  }

  default IBPScriptTask createBPScriptTask() {
    throw new UnsupportedOperationException("createBPScriptTask");
  }

  default IBPManualTask createBPManualTask() {
    throw new UnsupportedOperationException("createBPManualTask");
  }

  default IBPSendTask createBPSendTask() {
    throw new UnsupportedOperationException("createBPSendTask");
  }

  default IBPReceiveTask createBPReceiveTask() {
    throw new UnsupportedOperationException("createBPReceiveTask");
  }

  default IBPBusinessRuleTask createBPBusinessRuleTask() {
    throw new UnsupportedOperationException("createBPBusinessRuleTask");
  }

  default IBPLoopStandard createBPLoopStandard() {
    throw new UnsupportedOperationException("createBPLoopStandard");
  }

  default IBPLoopMultiInstance createBPLoopMultiInstance() {
    throw new UnsupportedOperationException("createBPLoopMultiInstance");
  }

  default IBPMIOrderingParallel createBPMIOrderingParallel() {
    throw new UnsupportedOperationException("createBPMIOrderingParallel");
  }

  default IBPMIOrderingSequential createBPMIOrderingSequential() {
    throw new UnsupportedOperationException("createBPMIOrderingSequential");
  }

  default IBPEmbeddedSubProcess createBPEmbeddedSubProcess() {
    throw new UnsupportedOperationException("createBPEmbeddedSubProcess");
  }

  default IBPIndependentSubProcess createBPIndependentSubProcess() {
    throw new UnsupportedOperationException("createBPIndependentSubProcess");
  }

  default IBPReferenceSubProcess createBPReferenceSubProcess() {
    throw new UnsupportedOperationException("createBPReferenceSubProcess");
  }

  default IBPAdHocSubProcess createBPAdHocSubProcess() {
    throw new UnsupportedOperationException("createBPAdHocSubProcess");
  }

  default IBPStartEvent createBPStartEvent() {
    throw new UnsupportedOperationException("createBPStartEvent");
  }

  default IBPIntermediateEvent createBPIntermediateEvent() {
    throw new UnsupportedOperationException("createBPIntermediateEvent");
  }

  default IBPEndEvent createBPEndEvent() {
    throw new UnsupportedOperationException("createBPEndEvent");
  }

  default IBPGateway createBPGateway() {
    throw new UnsupportedOperationException("createBPGateway");
  }

  default IBPMessageTrigger createBPMessageTrigger() {
    throw new UnsupportedOperationException("createBPMessageTrigger");
  }

  default IBPTimerTrigger createBPTimerTrigger() {
    throw new UnsupportedOperationException("createBPTimerTrigger");
  }

  default IBPErrorTrigger createBPErrorTrigger() {
    throw new UnsupportedOperationException("createBPErrorTrigger");
  }

  default IBPEscalationTrigger createBPEscalationTrigger() {
    throw new UnsupportedOperationException("createBPEscalationTrigger");
  }

  default IBPCancelTrigger createBPCancelTrigger() {
    throw new UnsupportedOperationException("createBPCancelTrigger");
  }

  default IBPCompensationTrigger createBPCompensationTrigger() {
    throw new UnsupportedOperationException("createBPCompensationTrigger");
  }

  default IBPRuleTrigger createBPRuleTrigger() {
    throw new UnsupportedOperationException("createBPRuleTrigger");
  }

  default IBPLinkTrigger createBPLinkTrigger() {
    throw new UnsupportedOperationException("createBPLinkTrigger");
  }

  default IBPSignalTrigger createBPSignalTrigger() {
    throw new UnsupportedOperationException("createBPSignalTrigger");
  }

  default IBPMultipleTrigger createBPMultipleTrigger() {
    throw new UnsupportedOperationException("createBPMultipleTrigger");
  }

  default IBPParallelMultipleTrigger createBPParallelMultipleTrigger() {
    throw new UnsupportedOperationException("createBPParallelMultipleTrigger");
  }

  default IBPMessageResult createBPMessageResult() {
    throw new UnsupportedOperationException("createBPMessageResult");
  }

  default IBPErrorResult createBPErrorResult() {
    throw new UnsupportedOperationException("createBPErrorResult");
  }

  default IBPEscalationResult createBPEscalationResult() {
    throw new UnsupportedOperationException("createBPEscalationResult");
  }

  default IBPCancelResult createBPCancelResult() {
    throw new UnsupportedOperationException("createBPCancelResult");
  }

  default IBPCompensationResult createBPCompensationResult() {
    throw new UnsupportedOperationException("createBPCompensationResult");
  }

  default IBPLinkResult createBPLinkResult() {
    throw new UnsupportedOperationException("createBPLinkResult");
  }

  default IBPSignalResult createBPSignalResult() {
    throw new UnsupportedOperationException("createBPSignalResult");
  }

  default IBPMultipleResult createBPMultipleResult() {
    throw new UnsupportedOperationException("createBPMultipleResult");
  }

  default IBPTerminateResult createBPTerminateResult() {
    throw new UnsupportedOperationException("createBPTerminateResult");
  }

  default IBPGatewayDataBasedXOR createBPGatewayDataBasedXOR() {
    throw new UnsupportedOperationException("createBPGatewayDataBasedXOR");
  }

  default IBPGatewayAND createBPGatewayAND() {
    throw new UnsupportedOperationException("createBPGatewayAND");
  }

  default IBPGatewayOR createBPGatewayOR() {
    throw new UnsupportedOperationException("createBPGatewayOR");
  }

  default IBPGatewayEventBasedXOR createBPGatewayEventBasedXOR() {
    throw new UnsupportedOperationException("createBPGatewayEventBasedXOR");
  }

  default IBPGatewayComplex createBPGatewayComplex() {
    throw new UnsupportedOperationException("createBPGatewayComplex");
  }

  default IBPSequenceFlow createBPSequenceFlow() {
    throw new UnsupportedOperationException("createBPSequenceFlow");
  }

  default IBPMessageFlow createBPMessageFlow() {
    throw new UnsupportedOperationException("createBPMessageFlow");
  }

  default IBPMessage createBPMessage() {
    throw new UnsupportedOperationException("createBPMessage");
  }
}
