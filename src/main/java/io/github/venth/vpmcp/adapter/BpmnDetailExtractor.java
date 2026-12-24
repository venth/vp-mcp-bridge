package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPCallActivityUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IBPBusinessRuleTask;
import com.vp.plugin.model.IBPCallActivity;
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
import com.vp.plugin.model.IBPParticipant;
import com.vp.plugin.model.IBPParticipantMultiplicity;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPReceiveTask;
import com.vp.plugin.model.IBPReferenceSubProcess;
import com.vp.plugin.model.IBPReferenceTask;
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
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.BpmnEdgeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class BpmnDetailExtractor {

  private final TextSanitizer textSanitizer;

  public BpmnDetailExtractor() {
    this(new TextSanitizer());
  }

  public BpmnDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public Optional<BpmnDetailsDto> extractDetails(IModelElement element) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IBPPool) {
      IBPPool pool = (IBPPool) element;
      return Optional.of(
          BpmnDetailsDto.pool(resolvePoolBlackBox(pool, null), isPoolMultiInstance(pool)));
    }
    if (element instanceof IBPLane) {
      IBPLane lane = (IBPLane) element;
      LaneAncestry ancestry = resolveLaneAncestry(lane);
      return Optional.of(BpmnDetailsDto.lane(ancestry.poolId, ancestry.parentLaneId));
    }
    if (element instanceof IBPTask) {
      IBPTask task = (IBPTask) element;
      return Optional.of(
          BpmnDetailsDto.task(
              resolveTaskType(task.getTaskType()),
              resolveLoopType(task.getLoopType()),
              task.isCompensation()));
    }
    if (element instanceof IBPSubProcess) {
      IBPSubProcess sp = (IBPSubProcess) element;
      return Optional.of(
          BpmnDetailsDto.subProcess(
              resolveSubProcessType(sp.getSubProcessType()),
              resolveLoopType(sp.getLoopType()),
              sp.getAdHocSubProcess() != null,
              sp.isTriggeredByEvent(),
              sp.isTransaction(),
              sp.isCompensation()));
    }
    if (element instanceof IBPCallActivity) {
      IBPCallActivity callActivity = (IBPCallActivity) element;
      IModelElement called = callActivity.getCalledElement();
      String calledId = called != null ? sanitizePlain(called.getId()) : null;
      String calledName = called != null ? sanitizePlain(called.getName()) : null;
      return Optional.of(BpmnDetailsDto.callActivity(calledId, calledName));
    }
    if (element instanceof IBPStartEvent) {
      IBPStartEvent startEvent = (IBPStartEvent) element;
      IModelElement trigger = startEvent.getTrigger();
      return Optional.of(
          BpmnDetailsDto.event(
              "start",
              resolveEventTrigger(trigger),
              resolveInterrupting(trigger, false).orElse(null),
              Boolean.FALSE,
              null));
    }
    if (element instanceof IBPIntermediateEvent) {
      IBPIntermediateEvent intermediateEvent = (IBPIntermediateEvent) element;
      IModelElement trigger = intermediateEvent.getTrigger();
      String attachedToId = resolveAttachedToId(intermediateEvent, null);
      return Optional.of(
          BpmnDetailsDto.event(
              "intermediate",
              resolveEventTrigger(trigger),
              resolveInterrupting(trigger, attachedToId != null).orElse(null),
              resolveIntermediateThrowing(trigger).orElse(null),
              attachedToId));
    }
    if (element instanceof IBPEndEvent) {
      IBPEndEvent endEvent = (IBPEndEvent) element;
      IModelElement result = endEvent.getResult();
      return Optional.of(
          BpmnDetailsDto.event(
              "end", resolveEventResult(result), null, result != null ? Boolean.TRUE : null, null));
    }
    if (element instanceof IBPGateway) {
      IBPGateway gateway = (IBPGateway) element;
      return Optional.of(
          BpmnDetailsDto.gateway(
              resolveGatewayType(gateway.getGatewayType()),
              resolveGatewayDirection(gateway.getGatewayDirection())));
    }
    if (element instanceof IBPSequenceFlow) {
      IBPSequenceFlow flow = (IBPSequenceFlow) element;
      int condType = flow.getConditionType();
      return Optional.of(
          BpmnDetailsDto.sequenceFlow(
              resolveConditionType(condType),
              sanitizePlain(flow.getConditionExpression()),
              condType == IBPSequenceFlow.CONDITION_TYPE_DEFAULT));
    }
    if (element instanceof IBPMessageFlow) {
      IBPMessageFlow flow = (IBPMessageFlow) element;
      IBPMessage msg = flow.getMessage();
      String msgId = msg != null ? sanitizePlain(msg.getId()) : null;
      String msgName = msg != null ? sanitizePlain(msg.getName()) : null;
      return Optional.of(BpmnDetailsDto.messageFlow(msgId, msgName));
    }
    return Optional.empty();
  }

  public Optional<BpmnNodeSummaryDto> extractNodeSummary(
      IModelElement element, IShapeUIModel shape) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IBPPool) {
      return Optional.of(BpmnNodeSummaryDto.pool(resolvePoolBlackBox((IBPPool) element, shape)));
    }
    if (element instanceof IBPLane) {
      return Optional.of(BpmnNodeSummaryDto.lane());
    }
    if (element instanceof IBPTask) {
      IBPTask task = (IBPTask) element;
      return Optional.of(
          BpmnNodeSummaryDto.task(
              resolveTaskType(task.getTaskType()),
              resolveLoopType(task.getLoopType()),
              task.isCompensation()));
    }
    if (element instanceof IBPSubProcess) {
      IBPSubProcess sp = (IBPSubProcess) element;
      Boolean collapsed =
          shape instanceof IBPSubProcessUIModel
              ? Boolean.valueOf(!((IBPSubProcessUIModel) shape).isExpanded())
              : null;
      return Optional.of(
          BpmnNodeSummaryDto.subProcess(
              resolveSubProcessType(sp.getSubProcessType()),
              resolveLoopType(sp.getLoopType()),
              sp.getAdHocSubProcess() != null,
              sp.isTriggeredByEvent(),
              sp.isCompensation(),
              collapsed));
    }
    if (element instanceof IBPCallActivity) {
      IBPCallActivity callActivity = (IBPCallActivity) element;
      IModelElement called = callActivity.getCalledElement();
      String calledId = called != null ? sanitizePlain(called.getId()) : null;
      Boolean collapsed =
          shape instanceof IBPCallActivityUIModel
              ? Boolean.valueOf(!((IBPCallActivityUIModel) shape).isExpanded())
              : null;
      return Optional.of(BpmnNodeSummaryDto.callActivity(calledId, collapsed));
    }
    if (element instanceof IBPStartEvent) {
      IBPStartEvent startEvent = (IBPStartEvent) element;
      IModelElement trigger = startEvent.getTrigger();
      return Optional.of(
          BpmnNodeSummaryDto.event(
              "start",
              resolveEventTrigger(trigger),
              resolveInterrupting(trigger, false).orElse(null),
              Boolean.FALSE,
              null));
    }
    if (element instanceof IBPIntermediateEvent) {
      IBPIntermediateEvent intermediateEvent = (IBPIntermediateEvent) element;
      IModelElement trigger = intermediateEvent.getTrigger();
      String attachedToId = resolveAttachedToId(intermediateEvent, shape);
      return Optional.of(
          BpmnNodeSummaryDto.event(
              "intermediate",
              resolveEventTrigger(trigger),
              resolveInterrupting(trigger, attachedToId != null).orElse(null),
              resolveIntermediateThrowing(trigger).orElse(null),
              attachedToId));
    }
    if (element instanceof IBPEndEvent) {
      IBPEndEvent endEvent = (IBPEndEvent) element;
      IModelElement result = endEvent.getResult();
      return Optional.of(
          BpmnNodeSummaryDto.event(
              "end", resolveEventResult(result), null, result != null ? Boolean.TRUE : null, null));
    }
    if (element instanceof IBPGateway) {
      IBPGateway gateway = (IBPGateway) element;
      return Optional.of(BpmnNodeSummaryDto.gateway(resolveGatewayType(gateway.getGatewayType())));
    }
    return Optional.empty();
  }

  public Optional<BpmnEdgeSummaryDto> extractEdgeSummary(IModelElement element) {
    if (element instanceof IBPSequenceFlow) {
      IBPSequenceFlow flow = (IBPSequenceFlow) element;
      int condType = flow.getConditionType();
      return Optional.of(
          BpmnEdgeSummaryDto.sequenceFlow(
              resolveConditionType(condType),
              sanitizePlain(flow.getConditionExpression()),
              condType == IBPSequenceFlow.CONDITION_TYPE_DEFAULT));
    }
    if (element instanceof IBPMessageFlow) {
      IBPMessageFlow flow = (IBPMessageFlow) element;
      IBPMessage msg = flow.getMessage();
      String msgName = msg != null ? sanitizePlain(msg.getName()) : null;
      return Optional.of(BpmnEdgeSummaryDto.messageFlow(msgName));
    }
    return Optional.empty();
  }

  private static boolean resolvePoolBlackBox(IBPPool pool, IShapeUIModel shape) {
    if (shape instanceof IBPPoolUIModel) {
      int blackBox = ((IBPPoolUIModel) shape).getBlackBox();
      if (blackBox == IBPPoolUIModel.BLACK_BOX_YES) {
        return true;
      }
      if (blackBox == IBPPoolUIModel.BLACK_BOX_NO) {
        return false;
      }
    } else {
      IDiagramElement[] views = pool.getDiagramElements();
      if (views != null) {
        for (IDiagramElement view : views) {
          if (view instanceof IBPPoolUIModel) {
            int blackBox = ((IBPPoolUIModel) view).getBlackBox();
            if (blackBox == IBPPoolUIModel.BLACK_BOX_YES) {
              return true;
            }
            if (blackBox == IBPPoolUIModel.BLACK_BOX_NO) {
              return false;
            }
          }
        }
      }
    }
    try {
      return pool.isBlackBox();
    } catch (RuntimeException ignored) {
      return false;
    }
  }

  private static boolean isPoolMultiInstance(IBPPool pool) {
    IBPParticipant participant = pool.getParticipant();
    if (participant == null) {
      return false;
    }
    IBPParticipantMultiplicity multiplicity = participant.getMultiplicity();
    if (multiplicity == null) {
      return false;
    }
    return multiplicity.getMaximum() > 1 || multiplicity.getMinimum() > 1;
  }

  private LaneAncestry resolveLaneAncestry(IBPLane lane) {
    String parentLaneId = null;
    String poolId = null;
    Set<IModelElement> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    visited.add(lane);
    IModelElement current = lane.getParent();
    boolean firstParent = true;
    while (current != null && visited.add(current)) {
      if (firstParent && current instanceof IBPLane) {
        parentLaneId = sanitizePlain(current.getId());
      }
      firstParent = false;
      if (current instanceof IBPPool) {
        poolId = sanitizePlain(current.getId());
        break;
      }
      current = current.getParent();
    }
    return new LaneAncestry(poolId, parentLaneId);
  }

  private String resolveAttachedToId(IBPIntermediateEvent event, IShapeUIModel shape) {
    IModelElement target = event.getTarget();
    if (target != null) {
      String targetId = sanitizePlain(target.getId());
      if (!targetId.isEmpty()) {
        return targetId;
      }
    }
    IModelElement modelParent = event.getParent();
    if (isBoundaryHost(modelParent)) {
      String parentId = sanitizePlain(modelParent.getId());
      if (!parentId.isEmpty()) {
        return parentId;
      }
    }
    if (shape != null) {
      IDiagramElement shapeParent = shape.getParent();
      if (shapeParent != null) {
        IModelElement shapeParentModel = shapeParent.getModelElement();
        if (isBoundaryHost(shapeParentModel)) {
          String hostId = sanitizePlain(shapeParentModel.getId());
          if (!hostId.isEmpty()) {
            return hostId;
          }
        }
      }
    }
    return null;
  }

  private static boolean isBoundaryHost(IModelElement candidate) {
    return candidate instanceof IBPTask
        || candidate instanceof IBPSubProcess
        || candidate instanceof IBPCallActivity;
  }

  private static String resolveTaskType(IModelElement taskType) {
    if (taskType == null) {
      return "none";
    }
    if (taskType instanceof IBPServiceTask) {
      return "service";
    }
    if (taskType instanceof IBPUserTask) {
      return "user";
    }
    if (taskType instanceof IBPScriptTask) {
      return "script";
    }
    if (taskType instanceof IBPManualTask) {
      return "manual";
    }
    if (taskType instanceof IBPSendTask) {
      return "send";
    }
    if (taskType instanceof IBPReceiveTask) {
      return "receive";
    }
    if (taskType instanceof IBPBusinessRuleTask) {
      return "business_rule";
    }
    if (taskType instanceof IBPReferenceTask) {
      return "reference";
    }
    return "none";
  }

  private static String resolveSubProcessType(IModelElement subProcessType) {
    if (subProcessType == null) {
      return "none";
    }
    if (subProcessType instanceof IBPEmbeddedSubProcess) {
      return "embedded";
    }
    if (subProcessType instanceof IBPIndependentSubProcess) {
      return "independent";
    }
    if (subProcessType instanceof IBPReferenceSubProcess) {
      return "reference";
    }
    return "none";
  }

  private static String resolveLoopType(IModelElement loopType) {
    if (loopType == null) {
      return "none";
    }
    if (loopType instanceof IBPLoopStandard) {
      return "standard";
    }
    if (loopType instanceof IBPLoopMultiInstance) {
      IModelElement ordering = ((IBPLoopMultiInstance) loopType).getOrdering();
      if (ordering instanceof IBPMIOrderingSequential) {
        return "mi_sequential";
      }
      if (ordering instanceof IBPMIOrderingParallel) {
        return "mi_parallel";
      }
      return "mi_parallel";
    }
    return "none";
  }

  private static String resolveEventTrigger(IModelElement trigger) {
    if (trigger == null) {
      return "none";
    }
    if (trigger instanceof IBPMessageTrigger) {
      return "message";
    }
    if (trigger instanceof IBPTimerTrigger) {
      return "timer";
    }
    if (trigger instanceof IBPErrorTrigger) {
      return "error";
    }
    if (trigger instanceof IBPEscalationTrigger) {
      return "escalation";
    }
    if (trigger instanceof IBPCancelTrigger) {
      return "cancel";
    }
    if (trigger instanceof IBPCompensationTrigger) {
      return "compensation";
    }
    if (trigger instanceof IBPRuleTrigger) {
      return "conditional";
    }
    if (trigger instanceof IBPLinkTrigger) {
      return "link";
    }
    if (trigger instanceof IBPSignalTrigger) {
      return "signal";
    }
    if (trigger instanceof IBPParallelMultipleTrigger) {
      return "parallel_multiple";
    }
    if (trigger instanceof IBPMultipleTrigger) {
      return "multiple";
    }
    return "none";
  }

  private static String resolveEventResult(IModelElement result) {
    if (result == null) {
      return "none";
    }
    if (result instanceof IBPMessageResult) {
      return "message";
    }
    if (result instanceof IBPErrorResult) {
      return "error";
    }
    if (result instanceof IBPEscalationResult) {
      return "escalation";
    }
    if (result instanceof IBPCancelResult) {
      return "cancel";
    }
    if (result instanceof IBPCompensationResult) {
      return "compensation";
    }
    if (result instanceof IBPLinkResult) {
      return "link";
    }
    if (result instanceof IBPSignalResult) {
      return "signal";
    }
    if (result instanceof IBPTerminateResult) {
      return "terminate";
    }
    if (result instanceof IBPMultipleResult) {
      return "multiple";
    }
    return "none";
  }

  private static Optional<Boolean> resolveInterrupting(IModelElement trigger, boolean boundary) {
    if (trigger == null) {
      return Optional.empty();
    }
    if (trigger instanceof IBPTimerTrigger) {
      IBPTimerTrigger t = (IBPTimerTrigger) trigger;
      return Optional.of(boundary ? t.isCancelActivity() : t.isInterrupting());
    }
    if (trigger instanceof IBPMessageTrigger) {
      IBPMessageTrigger t = (IBPMessageTrigger) trigger;
      return Optional.of(boundary ? t.isCancelActivity() : t.isInterrupting());
    }
    if (trigger instanceof IBPEscalationTrigger) {
      IBPEscalationTrigger t = (IBPEscalationTrigger) trigger;
      return Optional.of(boundary ? t.isCancelActivity() : t.isInterrupting());
    }
    if (trigger instanceof IBPRuleTrigger) {
      IBPRuleTrigger t = (IBPRuleTrigger) trigger;
      return Optional.of(boundary ? t.isCancelActivity() : t.isInterrupting());
    }
    if (trigger instanceof IBPSignalTrigger) {
      IBPSignalTrigger t = (IBPSignalTrigger) trigger;
      return Optional.of(boundary ? t.isCancelActivity() : t.isInterrupting());
    }
    if (trigger instanceof IBPParallelMultipleTrigger) {
      return Optional.of(((IBPParallelMultipleTrigger) trigger).isInterrupting());
    }
    if (trigger instanceof IBPMultipleTrigger) {
      return Optional.of(((IBPMultipleTrigger) trigger).isInterrupting());
    }
    return Optional.empty();
  }

  private static Optional<Boolean> resolveIntermediateThrowing(IModelElement trigger) {
    if (trigger == null) {
      return Optional.empty();
    }
    if (trigger instanceof IBPMessageTrigger) {
      return Optional.of(
          ((IBPMessageTrigger) trigger).getTriggerType()
              == IBPMessageTrigger.TRIGGER_TYPE_THROWING);
    }
    if (trigger instanceof IBPEscalationTrigger) {
      return Optional.of(
          ((IBPEscalationTrigger) trigger).getTriggerType()
              == IBPEscalationTrigger.TRIGGER_TYPE_THROWING);
    }
    if (trigger instanceof IBPCompensationTrigger) {
      return Optional.of(
          ((IBPCompensationTrigger) trigger).getTriggerType()
              == IBPCompensationTrigger.TRIGGER_TYPE_THROWING);
    }
    if (trigger instanceof IBPLinkTrigger) {
      return Optional.of(
          ((IBPLinkTrigger) trigger).getTriggerType() == IBPLinkTrigger.TRIGGER_TYPE_THROWING);
    }
    if (trigger instanceof IBPSignalTrigger) {
      return Optional.of(
          ((IBPSignalTrigger) trigger).getTriggerType() == IBPSignalTrigger.TRIGGER_TYPE_THROWING);
    }
    if (trigger instanceof IBPMultipleTrigger) {
      return Optional.of(
          ((IBPMultipleTrigger) trigger).getTriggerType()
              == IBPMultipleTrigger.TRIGGER_TYPE_THROWING);
    }
    if (trigger instanceof IBPTimerTrigger
        || trigger instanceof IBPErrorTrigger
        || trigger instanceof IBPCancelTrigger
        || trigger instanceof IBPRuleTrigger
        || trigger instanceof IBPParallelMultipleTrigger) {
      return Optional.of(Boolean.FALSE);
    }
    return Optional.empty();
  }

  private static String resolveGatewayType(IModelElement gatewayType) {
    if (gatewayType == null) {
      return "none";
    }
    if (gatewayType instanceof IBPGatewayDataBasedXOR) {
      return "exclusive";
    }
    if (gatewayType instanceof IBPGatewayAND) {
      return "parallel";
    }
    if (gatewayType instanceof IBPGatewayOR) {
      return "inclusive";
    }
    if (gatewayType instanceof IBPGatewayEventBasedXOR) {
      return "event_based";
    }
    if (gatewayType instanceof IBPGatewayComplex) {
      return "complex";
    }
    return "none";
  }

  private static String resolveGatewayDirection(int direction) {
    switch (direction) {
      case IBPGateway.GATEWAY_DIRECTION_CONVERGING:
        return "converging";
      case IBPGateway.GATEWAY_DIRECTION_DIVERGING:
        return "diverging";
      case IBPGateway.GATEWAY_DIRECTION_MIXED:
        return "mixed";
      case IBPGateway.GATEWAY_DIRECTION_UNSPECIFIED:
      default:
        return "unspecified";
    }
  }

  private static String resolveConditionType(int conditionType) {
    switch (conditionType) {
      case IBPSequenceFlow.CONDITION_TYPE_EXPRESSION:
        return "expression";
      case IBPSequenceFlow.CONDITION_TYPE_DEFAULT:
        return "default";
      case IBPSequenceFlow.CONDITION_TYPE_TIMEOUT:
        return "timeout";
      case IBPSequenceFlow.CONDITION_TYPE_NONE:
      default:
        return "none";
    }
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }

  private static final class LaneAncestry {
    final String poolId;
    final String parentLaneId;

    LaneAncestry(String poolId, String parentLaneId) {
      this.poolId = poolId;
      this.parentLaneId = parentLaneId;
    }
  }
}
