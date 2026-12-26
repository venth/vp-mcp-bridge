package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IBPAdHocSubProcess;
import com.vp.plugin.model.IBPCallActivity;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPLoopMultiInstance;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IBPTransaction;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IPackage;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Consumer;

/** Mutation helpers for BPMN 2.0 tasks, sub-processes, flows, and boundary events. */
public final class BpmnWriteApplier {

  private BpmnWriteApplier() {}

  public static void attachBoundaryEventToHost(IBPIntermediateEvent event, IModelElement host) {
    event.setTarget(host);
    addIntermediateEventToHost(host, event);
  }

  private static void addIntermediateEventToHost(IModelElement host, IBPIntermediateEvent event) {
    if (host instanceof IBPTask) {
      ((IBPTask) host).addBPIntermediateEvent(event);
    } else if (host instanceof IBPSubProcess) {
      ((IBPSubProcess) host).addBPIntermediateEvent(event);
    } else if (host instanceof IBPCallActivity) {
      ((IBPCallActivity) host).addBPIntermediateEvent(event);
    }
  }

  public static void removeIntermediateEventFromHost(
      IModelElement host, IBPIntermediateEvent event) {
    if (host instanceof IBPTask) {
      ((IBPTask) host).removeBPIntermediateEvent(event);
    } else if (host instanceof IBPSubProcess) {
      ((IBPSubProcess) host).removeBPIntermediateEvent(event);
    } else if (host instanceof IBPCallActivity) {
      ((IBPCallActivity) host).removeBPIntermediateEvent(event);
    }
  }

  public static void detachBoundaryEvent(IBPIntermediateEvent event) {
    IModelElement currentHost = event.getTarget();
    IModelElement currentParent = event.getParent();
    if (currentHost == null && BpmnWriteValidator.isBoundaryHost(currentParent)) {
      currentHost = currentParent;
    }
    IModelElement fallbackContainer = findEnclosingBpmnContainer(currentHost);
    event.setTarget(null);
    if (currentHost != null) {
      removeIntermediateEventFromHost(currentHost, event);
    }
    if (fallbackContainer != null && event.getParent() != fallbackContainer) {
      if (fallbackContainer instanceof IBPLane) {
        ((IBPLane) fallbackContainer).addBPIntermediateEvent(event);
      } else if (fallbackContainer instanceof IBPPool) {
        ((IBPPool) fallbackContainer).addBPIntermediateEvent(event);
      } else if (fallbackContainer instanceof IBPSubProcess) {
        ((IBPSubProcess) fallbackContainer).addBPIntermediateEvent(event);
      } else if (fallbackContainer instanceof IPackage) {
        fallbackContainer.addChild(event);
      }
    }
  }

  private static IModelElement findEnclosingBpmnContainer(IModelElement host) {
    if (host == null) {
      return null;
    }
    Set<IModelElement> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    visited.add(host);
    IModelElement cursor = host.getParent();
    while (cursor != null && visited.add(cursor)) {
      if (cursor instanceof IBPLane
          || cursor instanceof IBPPool
          || cursor instanceof IBPSubProcess
          || cursor instanceof IPackage) {
        return cursor;
      }
      cursor = cursor.getParent();
    }
    return null;
  }

  public static void applyBpmnSpec(
      IModelElement element,
      BpmnElementSpec spec,
      VpModelElementFactory factory,
      IModelElement resolvedAttachedHost) {
    if (element instanceof IBPTask) {
      applyBpmnTaskSpec((IBPTask) element, spec, factory);
    } else if (element instanceof IBPSubProcess) {
      applyBpmnSubProcessSpec((IBPSubProcess) element, spec, factory);
    } else if (element instanceof IBPStartEvent) {
      BpmnEventGatewayWriteApplier.applyBpmnStartEventSpec((IBPStartEvent) element, spec, factory);
    } else if (element instanceof IBPIntermediateEvent) {
      BpmnEventGatewayWriteApplier.applyBpmnIntermediateEventSpec(
          (IBPIntermediateEvent) element, spec, factory, resolvedAttachedHost);
    } else if (element instanceof IBPEndEvent) {
      BpmnEventGatewayWriteApplier.applyBpmnEndEventSpec((IBPEndEvent) element, spec, factory);
    } else if (element instanceof IBPGateway) {
      BpmnEventGatewayWriteApplier.applyBpmnGatewaySpec((IBPGateway) element, spec, factory);
    } else if (element instanceof IBPSequenceFlow) {
      applyBpmnSequenceFlowSpec((IBPSequenceFlow) element, spec);
    } else if (element instanceof IBPMessageFlow) {
      applyBpmnMessageFlowSpec((IBPMessageFlow) element, spec, factory);
    }
  }

  public static void applyBpmnSequenceFlowSpec(IBPSequenceFlow flow, BpmnElementSpec spec) {
    String condType = spec.getConditionType();
    String condExpr = spec.getConditionExpression();
    Boolean isDefault = spec.getIsDefault();

    if (Boolean.TRUE.equals(isDefault) || "default".equals(condType)) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_DEFAULT);
      flow.setConditionExpression("");
      return;
    }
    if (condExpr != null && !condExpr.isEmpty()) {
      if ("timeout".equals(condType)) {
        flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_TIMEOUT);
      } else {
        flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_EXPRESSION);
      }
      flow.setConditionExpression(condExpr);
      return;
    }
    if ("none".equals(condType) || (condExpr != null && condExpr.isEmpty())) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_NONE);
      flow.setConditionExpression("");
      return;
    }
    if ("timeout".equals(condType)) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_TIMEOUT);
      flow.setConditionExpression("");
      return;
    }
    if (Boolean.FALSE.equals(isDefault)
        && flow.getConditionType() == IBPSequenceFlow.CONDITION_TYPE_DEFAULT) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_NONE);
      flow.setConditionExpression("");
    }
  }

  public static void applyBpmnMessageFlowSpec(
      IBPMessageFlow flow, BpmnElementSpec spec, VpModelElementFactory factory) {
    String messageName = spec.getMessageName();
    if (messageName == null) {
      return;
    }
    if (messageName.isEmpty()) {
      IBPMessage oldMessage = flow.getMessage();
      flow.setMessage(null);
      if (oldMessage != null) {
        oldMessage.delete();
      }
      return;
    }
    IBPMessage existing = flow.getMessage();
    if (existing != null) {
      existing.setName(messageName);
    } else {
      IBPMessage message = factory.createBPMessage();
      message.setName(messageName);
      flow.setMessage(message);
    }
  }

  private static void applyBpmnTaskSpec(
      IBPTask task, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getTaskType() != null) {
      IModelElement oldTaskType = task.getTaskType();
      task.setTaskType(null);
      if (oldTaskType != null) {
        oldTaskType.delete();
      }
      IModelElement newTaskType = instantiateBpmnTaskType(factory, spec.getTaskType());
      if (newTaskType != null) {
        task.setTaskType(newTaskType);
      }
    }
    if (spec.getLoopType() != null) {
      applyBpmnLoopType(task.getLoopType(), task::setLoopType, spec.getLoopType(), factory);
    }
    if (spec.getIsForCompensation() != null) {
      task.setCompensation(spec.getIsForCompensation());
    }
  }

  private static void applyBpmnSubProcessSpec(
      IBPSubProcess subProcess, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getSubProcessType() != null) {
      IModelElement oldSpType = subProcess.getSubProcessType();
      subProcess.setSubProcessType(null);
      if (oldSpType != null) {
        oldSpType.delete();
      }
      IModelElement newSpType = instantiateBpmnSubProcessType(factory, spec.getSubProcessType());
      if (newSpType != null) {
        subProcess.setSubProcessType(newSpType);
      }
    }
    if (spec.getLoopType() != null) {
      applyBpmnLoopType(
          subProcess.getLoopType(), subProcess::setLoopType, spec.getLoopType(), factory);
    }
    if (spec.getAdHoc() != null) {
      IBPAdHocSubProcess oldAdHoc = subProcess.getAdHocSubProcess();
      if (Boolean.TRUE.equals(spec.getAdHoc())) {
        if (oldAdHoc == null) {
          subProcess.setAdHocSubProcess(factory.createBPAdHocSubProcess());
        }
      } else if (oldAdHoc != null) {
        subProcess.setAdHocSubProcess(null);
        oldAdHoc.delete();
      }
    }
    if (spec.getTriggeredByEvent() != null) {
      subProcess.setTriggeredByEvent(spec.getTriggeredByEvent());
    }
    if (spec.getIsTransaction() != null) {
      subProcess.setIsTransaction(spec.getIsTransaction());
      if (Boolean.FALSE.equals(spec.getIsTransaction())) {
        IBPTransaction oldTx = subProcess.getTransaction();
        if (oldTx != null) {
          subProcess.setTransaction(null);
          oldTx.delete();
        }
      }
    }
    if (spec.getIsForCompensation() != null) {
      subProcess.setCompensation(spec.getIsForCompensation());
    }
  }

  private static void applyBpmnLoopType(
      IModelElement oldLoop,
      Consumer<IModelElement> loopSetter,
      String loopType,
      VpModelElementFactory factory) {
    loopSetter.accept(null);
    if (oldLoop != null) {
      if (oldLoop instanceof IBPLoopMultiInstance) {
        IBPLoopMultiInstance oldMi = (IBPLoopMultiInstance) oldLoop;
        IModelElement oldOrdering = oldMi.getOrdering();
        oldMi.setOrdering(null);
        if (oldOrdering != null) {
          oldOrdering.delete();
        }
      }
      oldLoop.delete();
    }
    switch (loopType) {
      case "none":
        break;
      case "standard":
        loopSetter.accept(factory.createBPLoopStandard());
        break;
      case "mi_parallel":
        {
          IBPLoopMultiInstance mi = factory.createBPLoopMultiInstance();
          mi.setOrdering(factory.createBPMIOrderingParallel());
          loopSetter.accept(mi);
          break;
        }
      case "mi_sequential":
        {
          IBPLoopMultiInstance mi = factory.createBPLoopMultiInstance();
          mi.setOrdering(factory.createBPMIOrderingSequential());
          loopSetter.accept(mi);
          break;
        }
      default:
        throw new VpValidationException("Unsupported bpmn.loopType: " + loopType);
    }
  }

  private static IModelElement instantiateBpmnTaskType(
      VpModelElementFactory factory, String taskType) {
    switch (taskType) {
      case "none":
        return null;
      case "service":
        return factory.createBPServiceTask();
      case "user":
        return factory.createBPUserTask();
      case "script":
        return factory.createBPScriptTask();
      case "manual":
        return factory.createBPManualTask();
      case "send":
        return factory.createBPSendTask();
      case "receive":
        return factory.createBPReceiveTask();
      case "business_rule":
        return factory.createBPBusinessRuleTask();
      default:
        throw new VpValidationException("Unsupported bpmn.taskType: " + taskType);
    }
  }

  private static IModelElement instantiateBpmnSubProcessType(
      VpModelElementFactory factory, String subProcessType) {
    switch (subProcessType) {
      case "none":
        return null;
      case "embedded":
        return factory.createBPEmbeddedSubProcess();
      case "independent":
        return factory.createBPIndependentSubProcess();
      case "reference":
        return factory.createBPReferenceSubProcess();
      default:
        throw new VpValidationException("Unsupported bpmn.subProcessType: " + subProcessType);
    }
  }
}
