package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPErrorResult;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPGatewayAND;
import com.vp.plugin.model.IBPGatewayDataBasedXOR;
import com.vp.plugin.model.IBPGatewayEventBasedXOR;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPMessageTrigger;
import com.vp.plugin.model.IBPRuleTrigger;
import com.vp.plugin.model.IBPSignalTrigger;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IBPTerminateResult;
import com.vp.plugin.model.IBPTimerTrigger;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayBpmnEventsGatewaysTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void startEventCreateInPlaceInterruptingSwapAndClearWithoutOrphans() {
    List<String> deletedIds = new ArrayList<>();
    List<IBPStartEvent> laneStartEvents = new ArrayList<>();
    IBPLane lane =
        proxy(
            IBPLane.class,
            (name, args) -> {
              if ("getId".equals(name)) return "m_lane";
              if ("getModelType".equals(name)) return "BPLane";
              if ("addBPStartEvent".equals(name)) {
                laneStartEvents.add((IBPStartEvent) args[0]);
                return null;
              }
              return defaultReturn(name);
            });

    StartEventState startState = new StartEventState("m_start", lane);
    IBPStartEvent startEvent = startState.asProxy();
    TriggerState msgState = new TriggerState("sub_msg", deletedIds);
    IBPMessageTrigger msgTrigger = msgState.asProxy(IBPMessageTrigger.class);
    TriggerState ruleState = new TriggerState("sub_rule", deletedIds);
    IBPRuleTrigger ruleTrigger = ruleState.asProxy(IBPRuleTrigger.class);

    Map<String, Supplier<Object>> creators = new LinkedHashMap<>();
    creators.put("createBPStartEvent", () -> startEvent);
    creators.put("createBPMessageTrigger", () -> msgTrigger);
    creators.put("createBPRuleTrigger", () -> ruleTrigger);

    Map<String, IModelElement> byId = new LinkedHashMap<>();
    byId.put("m_lane", lane);
    VpWriteApiGateway gateway = buildGateway(byId, Map.of(), null, proxyFactory(creators));

    ElementDetailsDto created =
        gateway.createElement(
            new CreateElementRequest(
                "StartEvent",
                "Order Received",
                "m_lane",
                null,
                List.of(),
                null,
                null,
                null,
                eventSpec("message", false, null, null)));
    byId.put("m_start", startEvent);

    assertThat(laneStartEvents).containsExactly(startEvent);
    assertThat(startState.trigger).isSameAs(msgTrigger);
    assertThat(msgState.interrupting).isFalse();
    assertThat(created.getBpmn()).isPresent();
    assertThat(created.getBpmn().get().getEventTrigger()).contains("message");
    assertThat(created.getBpmn().get().getInterrupting()).contains(false);

    // Update interrupting in-place without specifying eventTrigger
    ElementDetailsDto updatedFlag =
        gateway.updateElement(
            "m_start",
            new UpdateElementRequest(
                null,
                null,
                List.of(),
                List.of(),
                Map.of(),
                List.of(),
                null,
                null,
                null,
                eventSpec(null, true, null, null)));
    assertThat(deletedIds).isEmpty();
    assertThat(msgState.interrupting).isTrue();
    assertThat(updatedFlag.getBpmn().get().getInterrupting()).contains(true);

    // Swap trigger to conditional (IBPRuleTrigger) -> old message trigger deleted
    ElementDetailsDto swapped =
        gateway.updateElement(
            "m_start",
            new UpdateElementRequest(
                null,
                null,
                List.of(),
                List.of(),
                Map.of(),
                List.of(),
                null,
                null,
                null,
                eventSpec("conditional", null, null, null)));
    assertThat(deletedIds).containsExactly("sub_msg");
    assertThat(startState.trigger).isSameAs(ruleTrigger);
    assertThat(swapped.getBpmn().get().getEventTrigger()).contains("conditional");

    // Clear trigger to none -> rule trigger deleted
    deletedIds.clear();
    ElementDetailsDto cleared =
        gateway.updateElement(
            "m_start",
            new UpdateElementRequest(
                null,
                null,
                List.of(),
                List.of(),
                Map.of(),
                List.of(),
                null,
                null,
                null,
                eventSpec("none", null, null, null)));
    assertThat(deletedIds).containsExactly("sub_rule");
    assertThat(startState.trigger).isNull();
    assertThat(cleared.getBpmn().get().getEventTrigger()).contains("none");
  }

  @Test
  void intermediateEventThrowingFlipAndBoundaryAttachReattachDetachAndViewPlacement() {
    List<String> deletedIds = new ArrayList<>();
    List<IBPIntermediateEvent> laneEvents = new ArrayList<>();
    IBPLane lane =
        proxy(
            IBPLane.class,
            (name, args) -> {
              if ("getId".equals(name)) return "m_lane";
              if ("getModelType".equals(name)) return "BPLane";
              if ("addBPIntermediateEvent".equals(name)) {
                laneEvents.add((IBPIntermediateEvent) args[0]);
                return null;
              }
              return defaultReturn(name);
            });

    List<IBPIntermediateEvent> taskEvents = new ArrayList<>();
    IBPTask task =
        proxy(
            IBPTask.class,
            (name, args) -> {
              if ("getId".equals(name)) return "m_task";
              if ("getModelType".equals(name)) return "BPTask";
              if ("getParent".equals(name)) return lane;
              if ("addBPIntermediateEvent".equals(name)) {
                taskEvents.add((IBPIntermediateEvent) args[0]);
                return null;
              }
              if ("removeBPIntermediateEvent".equals(name)) {
                taskEvents.remove((IBPIntermediateEvent) args[0]);
                return null;
              }
              return defaultReturn(name);
            });

    List<IBPIntermediateEvent> spEvents = new ArrayList<>();
    IBPSubProcess subProcess =
        proxy(
            IBPSubProcess.class,
            (name, args) -> {
              if ("getId".equals(name)) return "m_sp";
              if ("getModelType".equals(name)) return "BPSubProcess";
              if ("getParent".equals(name)) return lane;
              if ("addBPIntermediateEvent".equals(name)) {
                spEvents.add((IBPIntermediateEvent) args[0]);
                return null;
              }
              if ("removeBPIntermediateEvent".equals(name)) {
                spEvents.remove((IBPIntermediateEvent) args[0]);
                return null;
              }
              return defaultReturn(name);
            });

    IntermediateEventState evState = new IntermediateEventState("m_ev");
    IBPIntermediateEvent ev = evState.asProxy();
    TriggerState timerState = new TriggerState("sub_timer", deletedIds);
    IBPTimerTrigger timerTrigger = timerState.asProxy(IBPTimerTrigger.class);
    TriggerState signalState = new TriggerState("sub_sig", deletedIds);
    IBPSignalTrigger signalTrigger = signalState.asProxy(IBPSignalTrigger.class);

    Map<String, Supplier<Object>> creators = new LinkedHashMap<>();
    creators.put("createBPIntermediateEvent", () -> ev);
    creators.put("createBPTimerTrigger", () -> timerTrigger);
    creators.put("createBPSignalTrigger", () -> signalTrigger);

    // Diagram setup for Boundary Event placement onto Task shape
    List<IShapeUIModel> taskShapeChildren = new ArrayList<>();
    IShapeUIModel taskShape =
        proxy(
            IShapeUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "sh_task";
              if ("getShapeType".equals(name)) return "BPTask";
              if ("getModelElement".equals(name)) return task;
              if ("addChild".equals(name)) {
                taskShapeChildren.add((IShapeUIModel) args[0]);
                return true;
              }
              return defaultReturn(name);
            });
    IShapeUIModel evShape =
        proxy(
            IShapeUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "sh_ev";
              if ("getShapeType".equals(name)) return "BPIntermediateEvent";
              if ("getModelElement".equals(name)) return ev;
              if ("getParent".equals(name)) return taskShapeChildren.isEmpty() ? null : taskShape;
              if ("getX".equals(name)) return 10;
              if ("getY".equals(name)) return 20;
              if ("getWidth".equals(name)) return 30;
              if ("getHeight".equals(name)) return 30;
              return defaultReturn(name);
            });
    IDiagramUIModel diagram =
        proxy(
            IDiagramUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "d_bpmn";
              if ("getDiagramElementById".equals(name)) {
                return "sh_task".equals(args[0]) ? taskShape : null;
              }
              return defaultReturn(name);
            });
    DiagramManager dm =
        proxy(
            DiagramManager.class,
            (name, args) -> {
              if ("createDiagramElement".equals(name) && args[1] == ev) return evShape;
              return defaultReturn(name);
            });

    Map<String, IModelElement> byId = new LinkedHashMap<>();
    byId.put("m_lane", lane);
    byId.put("m_task", task);
    byId.put("m_sp", subProcess);

    VpWriteApiGateway gateway =
        buildGateway(byId, Map.of("d_bpmn", diagram), dm, proxyFactory(creators));

    // 1. Create Boundary Event attached to Task
    ElementDetailsDto created =
        gateway.createElement(
            new CreateElementRequest(
                "IntermediateEvent",
                "SLA Timer",
                null,
                null,
                List.of(),
                null,
                null,
                null,
                eventSpec("timer", false, null, "m_task")));
    byId.put("m_ev", ev);
    evState.parent = task;

    assertThat(taskEvents).containsExactly(ev);
    assertThat(evState.target).isSameAs(task);
    assertThat(timerState.cancelActivity).isFalse();
    assertThat(timerState.interrupting).isFalse();
    assertThat(created.getBpmn().get().getAttachedToId()).contains("m_task");
    assertThat(created.getBpmn().get().getInterrupting()).contains(false);

    // 2. Place Boundary Event onto Task shape via parent_diagram_element_id
    NodeDto placed =
        gateway.addDiagramNode(
            "d_bpmn", new AddDiagramNodeRequest("m_ev", 10, 20, 30, 30, "sh_task", null, null));
    assertThat(taskShapeChildren).containsExactly(evShape);
    assertThat(placed.getParentId()).isEqualTo("sh_task");

    // 3. Reattach Boundary Event to SubProcess
    gateway.updateElement(
        "m_ev",
        new UpdateElementRequest(
            null,
            null,
            List.of(),
            List.of(),
            Map.of(),
            List.of(),
            null,
            null,
            null,
            eventSpec(null, null, null, "m_sp")));
    evState.parent = subProcess;
    assertThat(taskEvents).isEmpty();
    assertThat(spEvents).containsExactly(ev);
    assertThat(evState.target).isSameAs(subProcess);

    // 4. Detach Boundary Event with attachedToId="" -> moved to enclosing lane, not deleted
    gateway.updateElement(
        "m_ev",
        new UpdateElementRequest(
            null,
            null,
            List.of(),
            List.of(),
            Map.of(),
            List.of(),
            null,
            null,
            null,
            eventSpec("signal", null, true, "")));
    assertThat(evState.target).isNull();
    assertThat(spEvents).isEmpty();
    assertThat(laneEvents).containsExactly(ev);
    assertThat(deletedIds).containsExactly("sub_timer");
    assertThat(signalState.triggerType).isEqualTo(IBPSignalTrigger.TRIGGER_TYPE_THROWING);

    // 5. In-place flip throwing=false
    ElementDetailsDto flipped =
        gateway.updateElement(
            "m_ev",
            new UpdateElementRequest(
                null,
                null,
                List.of(),
                List.of(),
                Map.of(),
                List.of(),
                null,
                null,
                null,
                eventSpec(null, null, false, null)));
    assertThat(signalState.triggerType).isEqualTo(IBPSignalTrigger.TRIGGER_TYPE_CATCHING);
    assertThat(flipped.getBpmn().get().getThrowing()).contains(false);
  }

  @Test
  void endEventAndGatewayCreateUpdateAndClearWithoutOrphans() {
    List<String> deletedIds = new ArrayList<>();
    EndEventState endState = new EndEventState("m_end");
    IBPEndEvent endEvent = endState.asProxy();
    IBPTerminateResult termResult =
        deletableElement(IBPTerminateResult.class, "res_term", "BPTerminateResult", deletedIds);
    IBPErrorResult errResult =
        deletableElement(IBPErrorResult.class, "res_err", "BPErrorResult", deletedIds);

    GatewayState gwState = new GatewayState("m_gw");
    IBPGateway gw = gwState.asProxy();
    IBPGatewayDataBasedXOR xorType =
        deletableElement(
            IBPGatewayDataBasedXOR.class, "gw_xor", "BPGatewayDataBasedXOR", deletedIds);
    IBPGatewayAND andType =
        deletableElement(IBPGatewayAND.class, "gw_and", "BPGatewayAND", deletedIds);
    IBPGatewayEventBasedXOR ebType =
        deletableElement(
            IBPGatewayEventBasedXOR.class, "gw_eb", "BPGatewayEventBasedXOR", deletedIds);

    Map<String, Supplier<Object>> creators = new LinkedHashMap<>();
    creators.put("createBPEndEvent", () -> endEvent);
    creators.put("createBPTerminateResult", () -> termResult);
    creators.put("createBPErrorResult", () -> errResult);
    creators.put("createBPGateway", () -> gw);
    creators.put("createBPGatewayDataBasedXOR", () -> xorType);
    creators.put("createBPGatewayAND", () -> andType);
    creators.put("createBPGatewayEventBasedXOR", () -> ebType);

    Map<String, IModelElement> byId = new LinkedHashMap<>();
    VpWriteApiGateway gateway = buildGateway(byId, Map.of(), null, proxyFactory(creators));

    ElementDetailsDto createdEnd =
        gateway.createElement(
            new CreateElementRequest(
                "EndEvent",
                "Abort",
                null,
                null,
                List.of(),
                null,
                null,
                null,
                eventSpec("terminate", null, null, null)));
    byId.put("m_end", endEvent);
    assertThat(createdEnd.getBpmn().get().getEventTrigger()).contains("terminate");
    assertThat(createdEnd.getBpmn().get().getThrowing()).contains(true);

    gateway.updateElement(
        "m_end",
        new UpdateElementRequest(
            null,
            null,
            List.of(),
            List.of(),
            Map.of(),
            List.of(),
            null,
            null,
            null,
            eventSpec("error", null, null, null)));
    assertThat(deletedIds).containsExactly("res_term");

    deletedIds.clear();
    ElementDetailsDto clearedEnd =
        gateway.updateElement(
            "m_end",
            new UpdateElementRequest(
                null,
                null,
                List.of(),
                List.of(),
                Map.of(),
                List.of(),
                null,
                null,
                null,
                eventSpec("none", null, null, null)));
    assertThat(deletedIds).containsExactly("res_err");
    assertThat(clearedEnd.getBpmn().get().getEventTrigger()).contains("none");

    // Gateway lifecycle
    deletedIds.clear();
    ElementDetailsDto createdGw =
        gateway.createElement(
            new CreateElementRequest(
                "Gateway",
                "Check",
                null,
                null,
                List.of(),
                null,
                null,
                null,
                gatewaySpec("exclusive", "diverging")));
    byId.put("m_gw", gw);
    assertThat(createdGw.getBpmn().get().getGatewayType()).contains("exclusive");
    assertThat(createdGw.getBpmn().get().getGatewayDirection()).contains("diverging");

    gateway.updateElement(
        "m_gw",
        new UpdateElementRequest(
            null,
            null,
            List.of(),
            List.of(),
            Map.of(),
            List.of(),
            null,
            null,
            null,
            gatewaySpec("parallel", "converging")));
    assertThat(deletedIds).containsExactly("gw_xor");
    assertThat(gwState.direction).isEqualTo(IBPGateway.GATEWAY_DIRECTION_CONVERGING);

    deletedIds.clear();
    gateway.updateElement(
        "m_gw",
        new UpdateElementRequest(
            null,
            null,
            List.of(),
            List.of(),
            Map.of(),
            List.of(),
            null,
            null,
            null,
            gatewaySpec("event_based", null)));
    assertThat(deletedIds).containsExactly("gw_and");

    deletedIds.clear();
    ElementDetailsDto clearedGw =
        gateway.updateElement(
            "m_gw",
            new UpdateElementRequest(
                null,
                null,
                List.of(),
                List.of(),
                Map.of(),
                List.of(),
                null,
                null,
                null,
                gatewaySpec("none", null)));
    assertThat(deletedIds).containsExactly("gw_eb");
    assertThat(clearedGw.getBpmn().get().getGatewayType()).contains("none");
  }

  @Test
  void rejectsInvalidEventAndGatewayCombinationsWith400And404() {
    IBPLane lane = simpleElement(IBPLane.class, "m_lane", "BPLane");
    IBPTask task = simpleElement(IBPTask.class, "m_task", "BPTask");
    StartEventState emptyStartState = new StartEventState("m_start_empty", lane);
    IBPStartEvent emptyStart = emptyStartState.asProxy();

    Map<String, IModelElement> byId =
        Map.of("m_lane", lane, "m_task", task, "m_start_empty", emptyStart);
    VpWriteApiGateway gateway = buildGateway(byId, Map.of(), null, proxyFactory(Map.of()));

    // terminate on StartEvent -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "StartEvent",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("terminate", null, null, null))))
        .isInstanceOf(VpValidationException.class);

    // interrupting on EndEvent -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "EndEvent",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("error", false, null, null))))
        .isInstanceOf(VpValidationException.class);

    // throwing on StartEvent -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "StartEvent",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("message", null, true, null))))
        .isInstanceOf(VpValidationException.class);

    // throwing on IntermediateEvent with timer -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "IntermediateEvent",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("timer", null, true, null))))
        .isInstanceOf(VpValidationException.class);

    // attachedToId on StartEvent -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "StartEvent",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("message", null, null, "m_task"))))
        .isInstanceOf(VpValidationException.class);

    // conflicting parentId and attachedToId -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "IntermediateEvent",
                        "Bad",
                        "m_lane",
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("timer", null, null, "m_task"))))
        .isInstanceOf(VpValidationException.class);

    // missing attachedToId -> 404
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "IntermediateEvent",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("timer", null, null, "m_missing"))))
        .isInstanceOf(VpNotFoundException.class);

    // attachedToId pointing to BPLane -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "IntermediateEvent",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec("timer", null, null, "m_lane"))))
        .isInstanceOf(VpValidationException.class);

    // gatewayType on BPTask -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "BPTask",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        gatewaySpec("exclusive", null))))
        .isInstanceOf(VpValidationException.class);

    // in-place interrupting on StartEvent with no trigger -> 400
    assertThatThrownBy(
            () ->
                gateway.updateElement(
                    "m_start_empty",
                    new UpdateElementRequest(
                        null,
                        null,
                        List.of(),
                        List.of(),
                        Map.of(),
                        List.of(),
                        null,
                        null,
                        null,
                        eventSpec(null, false, null, null))))
        .isInstanceOf(VpValidationException.class);
  }

  private static BpmnElementSpec eventSpec(
      String trigger, Boolean interrupting, Boolean throwing, String attachedToId) {
    return new BpmnElementSpec(
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        trigger,
        interrupting,
        throwing,
        attachedToId,
        null,
        null);
  }

  private static BpmnElementSpec gatewaySpec(String gatewayType, String gatewayDirection) {
    return new BpmnElementSpec(
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        gatewayType,
        gatewayDirection);
  }

  private static final class StartEventState {
    final String id;
    final IModelElement parent;
    String name = "";
    IModelElement trigger;

    StartEventState(String id, IModelElement parent) {
      this.id = id;
      this.parent = parent;
    }

    IBPStartEvent asProxy() {
      return proxy(
          IBPStartEvent.class,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "BPStartEvent";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getParent":
                return parent;
              case "getTrigger":
                return trigger;
              case "setTrigger":
                trigger = (IModelElement) args[0];
                return null;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class IntermediateEventState {
    final String id;
    String name = "";
    IModelElement parent;
    IModelElement target;
    IModelElement trigger;

    IntermediateEventState(String id) {
      this.id = id;
    }

    IBPIntermediateEvent asProxy() {
      return proxy(
          IBPIntermediateEvent.class,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "BPIntermediateEvent";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getParent":
                return parent;
              case "getTarget":
                return target;
              case "setTarget":
                target = (IModelElement) args[0];
                return null;
              case "getTrigger":
                return trigger;
              case "setTrigger":
                trigger = (IModelElement) args[0];
                return null;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class EndEventState {
    final String id;
    String name = "";
    IModelElement result;

    EndEventState(String id) {
      this.id = id;
    }

    IBPEndEvent asProxy() {
      return proxy(
          IBPEndEvent.class,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "BPEndEvent";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getResult":
                return result;
              case "setResult":
                result = (IModelElement) args[0];
                return null;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class GatewayState {
    final String id;
    String name = "";
    IModelElement gatewayType;
    int direction = IBPGateway.GATEWAY_DIRECTION_UNSPECIFIED;

    GatewayState(String id) {
      this.id = id;
    }

    IBPGateway asProxy() {
      return proxy(
          IBPGateway.class,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "BPGateway";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getGatewayType":
                return gatewayType;
              case "setGatewayType":
                gatewayType = (IModelElement) args[0];
                return null;
              case "getGatewayDirection":
                return direction;
              case "setGatewayDirection":
                direction = (Integer) args[0];
                return null;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class TriggerState {
    final String id;
    final List<String> deletedIds;
    boolean interrupting = true;
    boolean cancelActivity = true;
    int triggerType = 0;

    TriggerState(String id, List<String> deletedIds) {
      this.id = id;
      this.deletedIds = deletedIds;
    }

    <T> T asProxy(Class<T> iface) {
      return proxy(
          iface,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "isInterrupting":
                return interrupting;
              case "setInterrupting":
                interrupting = (Boolean) args[0];
                return null;
              case "isCancelActivity":
                return cancelActivity;
              case "setCancelActivity":
                cancelActivity = (Boolean) args[0];
                return null;
              case "getTriggerType":
                return triggerType;
              case "setTriggerType":
                triggerType = (Integer) args[0];
                return null;
              case "delete":
                deletedIds.add(id);
                return true;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static VpWriteApiGateway buildGateway(
      Map<String, IModelElement> elementsById,
      Map<String, IDiagramUIModel> diagramsById,
      DiagramManager diagramManager,
      VpWriteApiGateway.ModelElementFactory factory) {
    IProjectTransaction tx = proxy(IProjectTransaction.class, (m, a) -> defaultReturn(m));
    IProject project =
        proxy(
            IProject.class,
            (name, args) -> {
              if ("getModelElementById".equals(name)) {
                return elementsById.get(args[0]);
              }
              if ("getDiagramById".equals(name)) {
                return diagramsById.get(args[0]);
              }
              if ("startProjectTransaction".equals(name)) {
                return tx;
              }
              return defaultReturn(name);
            });
    ProjectManager pm =
        proxy(
            ProjectManager.class,
            (name, args) -> "getProject".equals(name) ? project : defaultReturn(name));
    return new VpWriteApiGateway(
        new EdtExecutor(), () -> pm, () -> diagramManager, () -> factory, new TextSanitizer());
  }

  private static VpWriteApiGateway.ModelElementFactory proxyFactory(
      Map<String, Supplier<Object>> creators) {
    return proxy(
        VpWriteApiGateway.ModelElementFactory.class,
        (name, args) -> {
          Supplier<Object> supplier = creators.get(name);
          if (supplier != null) {
            return supplier.get();
          }
          throw new UnsupportedOperationException("Unexpected factory call: " + name);
        });
  }

  private static <T> T simpleElement(Class<T> iface, String id, String modelType) {
    return proxy(
        iface,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("getModelType".equals(name)) return modelType;
          return defaultReturn(name);
        });
  }

  private static <T> T deletableElement(
      Class<T> iface, String id, String modelType, List<String> deletedIds) {
    return proxy(
        iface,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("getModelType".equals(name)) return modelType;
          if ("delete".equals(name)) {
            deletedIds.add(id);
            return true;
          }
          return defaultReturn(name);
        });
  }

  @FunctionalInterface
  private interface Handler {
    Object invoke(String methodName, Object[] args);
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> iface, Handler handler) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, method, args) -> {
              if (method.getDeclaringClass() == Object.class) {
                if ("equals".equals(method.getName())) return p == args[0];
                if ("hashCode".equals(method.getName())) return System.identityHashCode(p);
                if ("toString".equals(method.getName())) return iface.getSimpleName() + "@proxy";
              }
              return handler.invoke(method.getName(), args);
            });
  }

  private static Object defaultReturn(String methodName) {
    if (methodName.startsWith("is") || methodName.startsWith("has")) {
      return false;
    }
    if (methodName.startsWith("get")
        && (methodName.endsWith("X")
            || methodName.endsWith("Y")
            || methodName.endsWith("Width")
            || methodName.endsWith("Height")
            || methodName.endsWith("Index")
            || methodName.endsWith("Count"))) {
      return 0;
    }
    return null;
  }
}
