package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IBPCancelTrigger;
import com.vp.plugin.model.IBPCompensationTrigger;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPErrorTrigger;
import com.vp.plugin.model.IBPEscalationTrigger;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLinkTrigger;
import com.vp.plugin.model.IBPMessageTrigger;
import com.vp.plugin.model.IBPMultipleTrigger;
import com.vp.plugin.model.IBPParallelMultipleTrigger;
import com.vp.plugin.model.IBPRuleTrigger;
import com.vp.plugin.model.IBPSignalTrigger;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPTimerTrigger;
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.ports.VpValidationException;

/** Mutation helpers for BPMN 2.0 start/intermediate/end events and gateways. */
public final class BpmnEventGatewayWriteApplier {

  private BpmnEventGatewayWriteApplier() {}

  public static void applyBpmnStartEventSpec(
      IBPStartEvent event, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getEventTrigger() != null) {
      IModelElement oldTrigger = event.getTrigger();
      event.setTrigger(null);
      if (oldTrigger != null) {
        oldTrigger.delete();
      }
      IModelElement newTrigger = instantiateEventTrigger(factory, spec.getEventTrigger());
      if (newTrigger != null) {
        event.setTrigger(newTrigger);
      }
    }
    if (spec.getInterrupting() != null) {
      applyTriggerInterrupting(event.getTrigger(), spec.getInterrupting(), false);
    }
  }

  public static void applyBpmnIntermediateEventSpec(
      IBPIntermediateEvent event,
      BpmnElementSpec spec,
      VpModelElementFactory factory,
      IModelElement resolvedAttachedHost) {
    if (spec.getAttachedToId() != null) {
      if (spec.getAttachedToId().isEmpty()) {
        BpmnWriteApplier.detachBoundaryEvent(event);
      } else if (resolvedAttachedHost != null) {
        IModelElement previousHost = event.getTarget();
        if (previousHost == null && BpmnWriteValidator.isBoundaryHost(event.getParent())) {
          previousHost = event.getParent();
        }
        if (previousHost != null && previousHost != resolvedAttachedHost) {
          BpmnWriteApplier.removeIntermediateEventFromHost(previousHost, event);
        }
        BpmnWriteApplier.attachBoundaryEventToHost(event, resolvedAttachedHost);
      }
    }
    if (spec.getEventTrigger() != null) {
      IModelElement oldTrigger = event.getTrigger();
      event.setTrigger(null);
      if (oldTrigger != null) {
        oldTrigger.delete();
      }
      IModelElement newTrigger = instantiateEventTrigger(factory, spec.getEventTrigger());
      if (newTrigger != null) {
        event.setTrigger(newTrigger);
      }
    }
    if (spec.getInterrupting() != null) {
      applyTriggerInterrupting(event.getTrigger(), spec.getInterrupting(), true);
    }
    if (spec.getThrowing() != null) {
      applyTriggerThrowing(event.getTrigger(), spec.getThrowing());
    }
  }

  public static void applyBpmnEndEventSpec(
      IBPEndEvent event, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getEventTrigger() != null) {
      IModelElement oldResult = event.getResult();
      event.setResult(null);
      if (oldResult != null) {
        oldResult.delete();
      }
      IModelElement newResult = instantiateEventResult(factory, spec.getEventTrigger());
      if (newResult != null) {
        event.setResult(newResult);
      }
    }
  }

  public static void applyBpmnGatewaySpec(
      IBPGateway gateway, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getGatewayType() != null) {
      IModelElement oldGatewayType = gateway.getGatewayType();
      gateway.setGatewayType(null);
      if (oldGatewayType != null) {
        oldGatewayType.delete();
      }
      IModelElement newGatewayType = instantiateGatewayType(factory, spec.getGatewayType());
      if (newGatewayType != null) {
        gateway.setGatewayType(newGatewayType);
      }
    }
    if (spec.getGatewayDirection() != null) {
      gateway.setGatewayDirection(mapGatewayDirection(spec.getGatewayDirection()));
    }
  }

  public static String resolveCurrentTriggerName(IModelElement trigger) {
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

  private static IModelElement instantiateEventTrigger(
      VpModelElementFactory factory, String eventTrigger) {
    switch (eventTrigger) {
      case "none":
        return null;
      case "message":
        return factory.createBPMessageTrigger();
      case "timer":
        return factory.createBPTimerTrigger();
      case "error":
        return factory.createBPErrorTrigger();
      case "escalation":
        return factory.createBPEscalationTrigger();
      case "cancel":
        return factory.createBPCancelTrigger();
      case "compensation":
        return factory.createBPCompensationTrigger();
      case "conditional":
        return factory.createBPRuleTrigger();
      case "link":
        return factory.createBPLinkTrigger();
      case "signal":
        return factory.createBPSignalTrigger();
      case "multiple":
        return factory.createBPMultipleTrigger();
      case "parallel_multiple":
        return factory.createBPParallelMultipleTrigger();
      default:
        throw new VpValidationException("Unsupported bpmn.eventTrigger: " + eventTrigger);
    }
  }

  private static IModelElement instantiateEventResult(
      VpModelElementFactory factory, String eventTrigger) {
    switch (eventTrigger) {
      case "none":
        return null;
      case "message":
        return factory.createBPMessageResult();
      case "error":
        return factory.createBPErrorResult();
      case "escalation":
        return factory.createBPEscalationResult();
      case "cancel":
        return factory.createBPCancelResult();
      case "compensation":
        return factory.createBPCompensationResult();
      case "link":
        return factory.createBPLinkResult();
      case "signal":
        return factory.createBPSignalResult();
      case "multiple":
        return factory.createBPMultipleResult();
      case "terminate":
        return factory.createBPTerminateResult();
      default:
        throw new VpValidationException(
            "Unsupported bpmn.eventTrigger for BPEndEvent: " + eventTrigger);
    }
  }

  private static void applyTriggerInterrupting(
      IModelElement trigger, boolean interrupting, boolean setCancelActivityToo) {
    if (trigger instanceof IBPMessageTrigger) {
      IBPMessageTrigger t = (IBPMessageTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPTimerTrigger) {
      IBPTimerTrigger t = (IBPTimerTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPEscalationTrigger) {
      IBPEscalationTrigger t = (IBPEscalationTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPRuleTrigger) {
      IBPRuleTrigger t = (IBPRuleTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPSignalTrigger) {
      IBPSignalTrigger t = (IBPSignalTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPParallelMultipleTrigger) {
      ((IBPParallelMultipleTrigger) trigger).setInterrupting(interrupting);
      return;
    }
    if (trigger instanceof IBPMultipleTrigger) {
      ((IBPMultipleTrigger) trigger).setInterrupting(interrupting);
      return;
    }
    throw new VpValidationException("Current event trigger does not support interrupting flag");
  }

  private static void applyTriggerThrowing(IModelElement trigger, boolean throwing) {
    if (trigger instanceof IBPMessageTrigger) {
      ((IBPMessageTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPMessageTrigger.TRIGGER_TYPE_THROWING
                  : IBPMessageTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPEscalationTrigger) {
      ((IBPEscalationTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPEscalationTrigger.TRIGGER_TYPE_THROWING
                  : IBPEscalationTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPCompensationTrigger) {
      ((IBPCompensationTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPCompensationTrigger.TRIGGER_TYPE_THROWING
                  : IBPCompensationTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPLinkTrigger) {
      ((IBPLinkTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPLinkTrigger.TRIGGER_TYPE_THROWING
                  : IBPLinkTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPSignalTrigger) {
      ((IBPSignalTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPSignalTrigger.TRIGGER_TYPE_THROWING
                  : IBPSignalTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPMultipleTrigger) {
      ((IBPMultipleTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPMultipleTrigger.TRIGGER_TYPE_THROWING
                  : IBPMultipleTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    throw new VpValidationException("Current event trigger does not support throwing flag");
  }

  private static IModelElement instantiateGatewayType(
      VpModelElementFactory factory, String gatewayType) {
    switch (gatewayType) {
      case "none":
        return null;
      case "exclusive":
        return factory.createBPGatewayDataBasedXOR();
      case "parallel":
        return factory.createBPGatewayAND();
      case "inclusive":
        return factory.createBPGatewayOR();
      case "event_based":
        return factory.createBPGatewayEventBasedXOR();
      case "complex":
        return factory.createBPGatewayComplex();
      default:
        throw new VpValidationException("Unsupported bpmn.gatewayType: " + gatewayType);
    }
  }

  private static int mapGatewayDirection(String direction) {
    switch (direction) {
      case "unspecified":
        return IBPGateway.GATEWAY_DIRECTION_UNSPECIFIED;
      case "converging":
        return IBPGateway.GATEWAY_DIRECTION_CONVERGING;
      case "diverging":
        return IBPGateway.GATEWAY_DIRECTION_DIVERGING;
      case "mixed":
        return IBPGateway.GATEWAY_DIRECTION_MIXED;
      default:
        throw new VpValidationException("Unsupported bpmn.gatewayDirection: " + direction);
    }
  }
}
