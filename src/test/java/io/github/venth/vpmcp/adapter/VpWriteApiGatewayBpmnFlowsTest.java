package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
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

class VpWriteApiGatewayBpmnFlowsTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void sequenceFlowCreateNestedShapeConnectorAndStateTransitions() {
    IBPGateway gateway = simpleElement(IBPGateway.class, "m_gw", "BPGateway");
    IBPTask task = simpleElement(IBPTask.class, "m_task", "BPTask");
    SequenceFlowState flowState = new SequenceFlowState("m_sf");
    IBPSequenceFlow flow = flowState.asProxy();

    IShapeUIModel gwShape = simpleShape("sh_gw", gateway);
    IShapeUIModel taskShape = simpleShape("sh_task", task);
    IShapeUIModel laneShape = containerShape("sh_lane", gwShape, taskShape);
    IConnectorUIModel connector =
        proxy(
            IConnectorUIModel.class,
            (name, args) -> "getId".equals(name) ? "conn_1" : defaultReturn(name));
    IDiagramUIModel diagram =
        proxy(
            IDiagramUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "d_bpmn";
              if ("getDiagramElementById".equals(name)) return null; // force nested lookup
              if ("toShapeUIModelArray".equals(name)) return new IShapeUIModel[] {laneShape};
              return defaultReturn(name);
            });

    DiagramManager diagramManager =
        proxy(
            DiagramManager.class,
            (name, args) -> {
              if ("createConnector".equals(name)) {
                assertThat(args[0]).isSameAs(diagram);
                assertThat(args[1]).isSameAs(flow);
                assertThat(args[2]).isSameAs(gwShape);
                assertThat(args[3]).isSameAs(taskShape);
                return connector;
              }
              return defaultReturn(name);
            });

    Map<String, IModelElement> byId = new LinkedHashMap<>();
    byId.put("m_gw", gateway);
    byId.put("m_task", task);
    Map<String, Supplier<Object>> creators = Map.of("createBPSequenceFlow", () -> flow);
    VpWriteApiGateway gatewayApi =
        buildGateway(byId, Map.of("d_bpmn", diagram), diagramManager, proxyFactory(creators));

    // Create conditional SequenceFlow using alias and explicit nested shape IDs
    CreatedRelationshipDto created =
        gatewayApi.createRelationship(
            new CreateRelationshipRequest(
                "SequenceFlow",
                "m_gw",
                "m_task",
                "approved",
                null,
                List.of(),
                "d_bpmn",
                "sh_gw",
                "sh_task",
                null,
                null,
                null,
                flowSpec(null, "approved == true", null, null)));
    byId.put("m_sf", flow);

    assertThat(created.getId()).isEqualTo("m_sf");
    assertThat(created.getModelType()).isEqualTo("BPSequenceFlow");
    assertThat(created.getConnectorId()).isEqualTo("conn_1");
    assertThat(created.getBpmn()).isPresent();
    assertThat(created.getBpmn().get().getConditionType()).contains("expression");
    assertThat(created.getBpmn().get().getConditionExpression()).contains("approved == true");
    assertThat(created.getBpmn().get().getIsDefault()).contains(false);

    // Switch to isDefault=true (must clear conditionExpression)
    ElementDetailsDto asDefault =
        gatewayApi.updateElement("m_sf", bpmnUpdate(flowSpec(null, null, Boolean.TRUE, null)));
    assertThat(asDefault.getBpmn().get().getConditionType()).contains("default");
    assertThat(asDefault.getBpmn().get().getConditionExpression()).isEmpty();
    assertThat(asDefault.getBpmn().get().getIsDefault()).contains(true);

    // Reset default via isDefault=false
    ElementDetailsDto clearedDefault =
        gatewayApi.updateElement("m_sf", bpmnUpdate(flowSpec(null, null, Boolean.FALSE, null)));
    assertThat(clearedDefault.getBpmn().get().getConditionType()).contains("none");
    assertThat(clearedDefault.getBpmn().get().getIsDefault()).contains(false);

    // Set expression again, then clear with empty string ""
    ElementDetailsDto withExpr =
        gatewayApi.updateElement("m_sf", bpmnUpdate(flowSpec(null, "priority == 1", null, null)));
    assertThat(withExpr.getBpmn().get().getConditionType()).contains("expression");
    assertThat(withExpr.getBpmn().get().getConditionExpression()).contains("priority == 1");

    ElementDetailsDto clearedExpr =
        gatewayApi.updateElement("m_sf", bpmnUpdate(flowSpec(null, "", null, null)));
    assertThat(clearedExpr.getBpmn().get().getConditionType()).contains("none");
    assertThat(clearedExpr.getBpmn().get().getConditionExpression()).isEmpty();

    // Switch to timeout and back to none
    ElementDetailsDto asTimeout =
        gatewayApi.updateElement("m_sf", bpmnUpdate(flowSpec("timeout", null, null, null)));
    assertThat(asTimeout.getBpmn().get().getConditionType()).contains("timeout");

    ElementDetailsDto asNone =
        gatewayApi.updateElement("m_sf", bpmnUpdate(flowSpec("none", null, null, null)));
    assertThat(asNone.getBpmn().get().getConditionType()).contains("none");
  }

  @Test
  void messageFlowCreateUpdateAndOrphanFreeMessageCleanup() {
    List<String> deletedIds = new ArrayList<>();
    IBPPool customerPool = simpleElement(IBPPool.class, "m_pool", "BPPool");
    IBPStartEvent startEvent = simpleElement(IBPStartEvent.class, "m_start", "BPStartEvent");
    MessageFlowState flowState = new MessageFlowState("m_mf");
    IBPMessageFlow flow = flowState.asProxy();
    MessageState msg1State = new MessageState("m_msg1", deletedIds);
    IBPMessage msg1 = msg1State.asProxy();
    MessageState msg2State = new MessageState("m_msg2", deletedIds);
    IBPMessage msg2 = msg2State.asProxy();
    List<IBPMessage> msgQueue = new ArrayList<>(List.of(msg1, msg2));

    Map<String, IModelElement> byId = new LinkedHashMap<>();
    byId.put("m_pool", customerPool);
    byId.put("m_start", startEvent);
    Map<String, Supplier<Object>> creators =
        Map.of(
            "createBPMessageFlow", () -> flow,
            "createBPMessage", () -> msgQueue.remove(0));
    VpWriteApiGateway gatewayApi = buildGateway(byId, Map.of(), null, proxyFactory(creators));

    CreatedRelationshipDto created =
        gatewayApi.createRelationship(
            new CreateRelationshipRequest(
                "MessageFlow",
                "m_pool",
                "m_start",
                "Submit Order",
                null,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                flowSpec(null, null, null, "Order Request")));
    byId.put("m_mf", flow);

    assertThat(created.getModelType()).isEqualTo("BPMessageFlow");
    assertThat(created.getBpmn()).isPresent();
    assertThat(created.getBpmn().get().getMessageId()).contains("m_msg1");
    assertThat(created.getBpmn().get().getMessageName()).contains("Order Request");

    // Rename in-place (no new IBPMessage created, zero orphans)
    ElementDetailsDto renamed =
        gatewayApi.updateElement("m_mf", bpmnUpdate(flowSpec(null, null, null, "Updated Request")));
    assertThat(renamed.getBpmn().get().getMessageId()).contains("m_msg1");
    assertThat(renamed.getBpmn().get().getMessageName()).contains("Updated Request");
    assertThat(deletedIds).isEmpty();

    // Clear with empty string "" -> detach + delete old IBPMessage
    ElementDetailsDto cleared =
        gatewayApi.updateElement("m_mf", bpmnUpdate(flowSpec(null, null, null, "")));
    assertThat(flowState.message).isNull();
    assertThat(deletedIds).containsExactly("m_msg1");
    assertThat(cleared.getBpmn().get().getMessageId()).isEmpty();
    assertThat(cleared.getBpmn().get().getMessageName()).isEmpty();

    // Re-attach new message after clear
    ElementDetailsDto reattached =
        gatewayApi.updateElement("m_mf", bpmnUpdate(flowSpec(null, null, null, "Retry Request")));
    assertThat(reattached.getBpmn().get().getMessageId()).contains("m_msg2");
    assertThat(reattached.getBpmn().get().getMessageName()).contains("Retry Request");
  }

  @Test
  void rejectsInvalidEndpointsConflictingConditionsAndCrossTypeFields() {
    IBPPool pool = simpleElement(IBPPool.class, "m_pool", "BPPool");
    IBPLane lane = simpleElement(IBPLane.class, "m_lane", "BPLane");
    IBPTask task = simpleElement(IBPTask.class, "m_task", "BPTask");
    IBPGateway gateway = simpleElement(IBPGateway.class, "m_gw", "BPGateway");
    IClass umlClass = simpleElement(IClass.class, "m_cls", "Class");
    SequenceFlowState sfState = new SequenceFlowState("m_sf");
    MessageFlowState mfState = new MessageFlowState("m_mf");

    Map<String, IModelElement> byId = new LinkedHashMap<>();
    byId.put("m_pool", pool);
    byId.put("m_lane", lane);
    byId.put("m_task", task);
    byId.put("m_gw", gateway);
    byId.put("m_cls", umlClass);
    byId.put("m_sf", sfState.asProxy());
    byId.put("m_mf", mfState.asProxy());

    VpWriteApiGateway gatewayApi = buildGateway(byId, Map.of(), null, proxyFactory(Map.of()));

    // Missing endpoint -> 404
    assertThatThrownBy(
            () -> gatewayApi.createRelationship(relReq("SequenceFlow", "missing", "m_task", null)))
        .isInstanceOf(VpNotFoundException.class);

    // SequenceFlow invalid endpoints -> 400
    assertThatThrownBy(
            () -> gatewayApi.createRelationship(relReq("SequenceFlow", "m_pool", "m_task", null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("BPMN flow node");
    assertThatThrownBy(
            () -> gatewayApi.createRelationship(relReq("SequenceFlow", "m_task", "m_lane", null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("BPMN flow node");
    assertThatThrownBy(
            () -> gatewayApi.createRelationship(relReq("SequenceFlow", "m_task", "m_cls", null)))
        .isInstanceOf(VpValidationException.class);

    // MessageFlow invalid endpoints -> 400
    assertThatThrownBy(
            () -> gatewayApi.createRelationship(relReq("MessageFlow", "m_gw", "m_task", null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("message-capable");
    assertThatThrownBy(
            () -> gatewayApi.createRelationship(relReq("MessageFlow", "m_pool", "m_lane", null)))
        .isInstanceOf(VpValidationException.class);

    // Conflicting SequenceFlow condition/default combinations -> 400
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq(
                        "SequenceFlow",
                        "m_gw",
                        "m_task",
                        flowSpec(null, "x > 0", Boolean.TRUE, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq(
                        "SequenceFlow",
                        "m_gw",
                        "m_task",
                        flowSpec("expression", null, null, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq(
                        "SequenceFlow",
                        "m_gw",
                        "m_task",
                        flowSpec("expression", "   ", null, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq(
                        "SequenceFlow",
                        "m_gw",
                        "m_task",
                        flowSpec("default", null, Boolean.FALSE, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq(
                        "SequenceFlow", "m_gw", "m_task", flowSpec("none", "x > 0", null, null))))
        .isInstanceOf(VpValidationException.class);

    // Cross-type guards -> 400
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq("SequenceFlow", "m_gw", "m_task", flowSpec(null, null, null, "Wrong"))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq(
                        "MessageFlow",
                        "m_pool",
                        "m_task",
                        flowSpec("default", null, Boolean.TRUE, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.createRelationship(
                    relReq("Association", "m_cls", "m_cls", flowSpec("none", null, null, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.updateElement(
                    "m_task", bpmnUpdate(flowSpec("default", null, Boolean.TRUE, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gatewayApi.updateElement(
                    "m_sf",
                    bpmnUpdate(new BpmnElementSpec("service", null, null, null, null, null, null))))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () -> gatewayApi.updateElement("m_mf", bpmnUpdate(flowSpec(null, "x > 0", null, null))))
        .isInstanceOf(VpValidationException.class);
  }

  @Test
  void resolveEndpointShapeDeduplicatesDuplicateWrappersByShapeId() {
    IBPTask taskA = simpleElement(IBPTask.class, "m_task_a", "BPTask");
    IBPTask taskB = simpleElement(IBPTask.class, "m_task_b", "BPTask");
    SequenceFlowState flowState = new SequenceFlowState("m_sf_dedup");
    IBPSequenceFlow flow = flowState.asProxy();

    // Two distinct wrapper instances sharing the same shape ID (as VP 18.1 can return
    // from toShapeUIModelArray() and parent.toChildArray()).
    IShapeUIModel taskAShapeTop = simpleShape("sh_task_a", taskA);
    IShapeUIModel taskAShapeNested = simpleShape("sh_task_a", taskA);
    IShapeUIModel taskBShape = simpleShape("sh_task_b", taskB);
    IShapeUIModel laneShape = containerShape("sh_lane", taskAShapeNested, taskBShape);
    IConnectorUIModel connector =
        proxy(
            IConnectorUIModel.class,
            (name, args) -> "getId".equals(name) ? "conn_dedup" : defaultReturn(name));
    IDiagramUIModel diagram =
        proxy(
            IDiagramUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "d_bpmn";
              if ("toShapeUIModelArray".equals(name)) {
                return new IShapeUIModel[] {laneShape, taskAShapeTop};
              }
              return defaultReturn(name);
            });
    DiagramManager diagramManager =
        proxy(
            DiagramManager.class,
            (name, args) -> "createConnector".equals(name) ? connector : defaultReturn(name));

    Map<String, IModelElement> byId = Map.of("m_task_a", taskA, "m_task_b", taskB);
    VpWriteApiGateway gatewayApi =
        buildGateway(
            byId,
            Map.of("d_bpmn", diagram),
            diagramManager,
            proxyFactory(Map.of("createBPSequenceFlow", () -> flow)));

    CreatedRelationshipDto created =
        gatewayApi.createRelationship(
            new CreateRelationshipRequest(
                "SequenceFlow",
                "m_task_a",
                "m_task_b",
                null,
                null,
                List.of(),
                "d_bpmn",
                null,
                null,
                null,
                null,
                null,
                null));
    assertThat(created.getConnectorId()).isEqualTo("conn_dedup");
  }

  private static CreateRelationshipRequest relReq(
      String type, String fromId, String toId, BpmnElementSpec bpmn) {
    return new CreateRelationshipRequest(
        type, fromId, toId, null, null, List.of(), null, null, null, null, null, null, bpmn);
  }

  private static UpdateElementRequest bpmnUpdate(BpmnElementSpec bpmn) {
    return new UpdateElementRequest(
        null, null, List.of(), List.of(), Map.of(), List.of(), null, null, null, bpmn);
  }

  private static BpmnElementSpec flowSpec(
      String conditionType, String conditionExpression, Boolean isDefault, String messageName) {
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
        null,
        null,
        conditionType,
        conditionExpression,
        isDefault,
        messageName);
  }

  private static <T extends IModelElement> T simpleElement(
      Class<T> type, String id, String modelType) {
    return proxy(
        type,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("getName".equals(name)) return id;
          if ("getModelType".equals(name)) return modelType;
          return defaultReturn(name);
        });
  }

  private static IShapeUIModel simpleShape(String id, IModelElement model) {
    return proxy(
        IShapeUIModel.class,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("getModelElement".equals(name)) return model;
          if ("toChildArray".equals(name)) return new IShapeUIModel[0];
          return defaultReturn(name);
        });
  }

  private static IShapeUIModel containerShape(String id, IShapeUIModel... children) {
    return proxy(
        IShapeUIModel.class,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("toChildArray".equals(name)) return children;
          return defaultReturn(name);
        });
  }

  private static final class SequenceFlowState {
    final String id;
    String name = "";
    IModelElement from;
    IModelElement to;
    int conditionType = IBPSequenceFlow.CONDITION_TYPE_NONE;
    String conditionExpression = "";

    SequenceFlowState(String id) {
      this.id = id;
    }

    IBPSequenceFlow asProxy() {
      return proxy(
          IBPSequenceFlow.class,
          (method, args) -> {
            switch (method) {
              case "getId":
                return id;
              case "getModelType":
                return "BPSequenceFlow";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getFrom":
                return from;
              case "setFrom":
                from = (IModelElement) args[0];
                return null;
              case "getTo":
                return to;
              case "setTo":
                to = (IModelElement) args[0];
                return null;
              case "getConditionType":
                return conditionType;
              case "setConditionType":
                conditionType = (Integer) args[0];
                return null;
              case "getConditionExpression":
                return conditionExpression;
              case "setConditionExpression":
                conditionExpression = (String) args[0];
                return null;
              default:
                return defaultReturn(method);
            }
          });
    }
  }

  private static final class MessageFlowState {
    final String id;
    String name = "";
    IModelElement from;
    IModelElement to;
    IBPMessage message;

    MessageFlowState(String id) {
      this.id = id;
    }

    IBPMessageFlow asProxy() {
      return proxy(
          IBPMessageFlow.class,
          (method, args) -> {
            switch (method) {
              case "getId":
                return id;
              case "getModelType":
                return "BPMessageFlow";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getFrom":
                return from;
              case "setFrom":
                from = (IModelElement) args[0];
                return null;
              case "getTo":
                return to;
              case "setTo":
                to = (IModelElement) args[0];
                return null;
              case "getMessage":
                return message;
              case "setMessage":
                message = (IBPMessage) args[0];
                return null;
              default:
                return defaultReturn(method);
            }
          });
    }
  }

  private static final class MessageState {
    final String id;
    final List<String> deletedIds;
    String name = "";

    MessageState(String id, List<String> deletedIds) {
      this.id = id;
      this.deletedIds = deletedIds;
    }

    IBPMessage asProxy() {
      return proxy(
          IBPMessage.class,
          (method, args) -> {
            switch (method) {
              case "getId":
                return id;
              case "getModelType":
                return "BPMessage";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "delete":
                deletedIds.add(id);
                return Boolean.TRUE;
              default:
                return defaultReturn(method);
            }
          });
    }
  }

  private static VpWriteApiGateway buildGateway(
      Map<String, IModelElement> byId,
      Map<String, IDiagramUIModel> diagramsById,
      DiagramManager diagramManager,
      VpWriteApiGateway.ModelElementFactory factory) {
    IProjectTransaction tx = proxy(IProjectTransaction.class, (name, args) -> defaultReturn(name));
    IProject project =
        proxy(
            IProject.class,
            (name, args) -> {
              if ("getModelElementById".equals(name)) {
                return byId.get(args[0]);
              }
              if ("getDiagramById".equals(name)) {
                return diagramsById.get(args[0]);
              }
              if ("startProjectTransaction".equals(name)) {
                return tx;
              }
              if ("allLevelModelElementIterator".equals(name)) {
                return byId.values().iterator();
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

  @FunctionalInterface
  private interface Handler {
    Object handle(String methodName, Object[] args);
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> iface, Handler handler) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, method, args) -> {
              if ("equals".equals(method.getName())) {
                return p == args[0];
              }
              if ("hashCode".equals(method.getName())) {
                return System.identityHashCode(p);
              }
              if ("toString".equals(method.getName())) {
                return iface.getSimpleName() + "@proxy";
              }
              return handler.handle(method.getName(), args);
            });
  }

  private static Object defaultReturn(String methodName) {
    if ("toChildArray".equals(methodName)) return new IModelElement[0];
    if ("toStereotypeArray".equals(methodName)) return new String[0];
    if ("getDiagramElements".equals(methodName)) return new IDiagramElement[0];
    if ("toSubDiagramArray".equals(methodName)) return new IDiagramUIModel[0];
    if ("hasStereotype".equals(methodName)) return Boolean.FALSE;
    if ("isCompensation".equals(methodName)) return Boolean.FALSE;
    if ("delete".equals(methodName)) return Boolean.TRUE;
    return null;
  }
}
