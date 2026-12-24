package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class BpmnWriteHttpTest {

  @Test
  void parsesBpmnCreateUpdateAndDiagramViewStatePayloads() {
    AtomicReference<CreateElementRequest> capturedCreate = new AtomicReference<>();
    AtomicReference<UpdateElementRequest> capturedUpdate = new AtomicReference<>();
    AtomicReference<AddDiagramNodeRequest> capturedAddNode = new AtomicReference<>();
    AtomicReference<UpdateDiagramElementRequest> capturedUpdateNode = new AtomicReference<>();

    VpWriteGateway gateway =
        (VpWriteGateway)
            Proxy.newProxyInstance(
                VpWriteGateway.class.getClassLoader(),
                new Class<?>[] {VpWriteGateway.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "createElement":
                      capturedCreate.set((CreateElementRequest) args[0]);
                      return new ElementDetailsDto(
                          "m_1", "Task", "BPTask", "", List.of(), List.of(), "");
                    case "updateElement":
                      capturedUpdate.set((UpdateElementRequest) args[1]);
                      return new ElementDetailsDto(
                          "m_1", "Sub", "BPSubProcess", "", List.of(), List.of(), "");
                    case "addDiagramNode":
                      capturedAddNode.set((AddDiagramNodeRequest) args[1]);
                      return new NodeDto(
                          "sh_1",
                          "m_1",
                          "Sub",
                          "BPSubProcess",
                          "BPSubProcess",
                          "sh_lane",
                          List.of(),
                          Optional.empty(),
                          Optional.empty());
                    case "updateDiagramElement":
                      capturedUpdateNode.set((UpdateDiagramElementRequest) args[2]);
                      return new NodeDto(
                          "sh_pool",
                          "m_pool",
                          "Pool",
                          "BPPool",
                          "BPPool",
                          "",
                          List.of(),
                          Optional.empty(),
                          Optional.empty());
                    default:
                      throw new UnsupportedOperationException(method.getName());
                  }
                });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);

    WriteRequestHandler.WriteResponse createResp =
        handler.handleCreateElement(
            "{\"modelType\":\"Task\",\"name\":\"Charge\",\"parentId\":\"m_lane\","
                + "\"bpmn\":{\"taskType\":\"service\",\"loopType\":\"mi_parallel\","
                + "\"isForCompensation\":true}}");
    assertThat(createResp.status).isEqualTo(201);
    assertThat(capturedCreate.get().getBpmn())
        .isEqualTo(new BpmnElementSpec("service", null, "mi_parallel", null, null, null, true));

    WriteRequestHandler.WriteResponse updateResp =
        handler.handleUpdateElement(
            "m_1",
            "{\"bpmn\":{\"subProcessType\":\"embedded\",\"adHoc\":true,"
                + "\"triggeredByEvent\":false,\"isTransaction\":true}}");
    assertThat(updateResp.status).isEqualTo(200);
    assertThat(capturedUpdate.get().getBpmn())
        .isEqualTo(new BpmnElementSpec(null, "embedded", null, true, false, true, null));

    WriteRequestHandler.WriteResponse addNodeResp =
        handler.handleAddDiagramNode(
            "d_bpmn",
            "{\"modelElementId\":\"m_1\",\"parentDiagramElementId\":\"sh_lane\","
                + "\"collapsed\":true}");
    assertThat(addNodeResp.status).isEqualTo(201);
    assertThat(capturedAddNode.get().getParentDiagramElementId()).isEqualTo("sh_lane");
    assertThat(capturedAddNode.get().getCollapsed()).isTrue();
    assertThat(capturedAddNode.get().getBlackBox()).isNull();

    WriteRequestHandler.WriteResponse updateNodeResp =
        handler.handleUpdateDiagramElement("d_bpmn", "sh_pool", "{\"blackBox\":true}");
    assertThat(updateNodeResp.status).isEqualTo(200);
    assertThat(capturedUpdateNode.get().getBlackBox()).isTrue();
    assertThat(capturedUpdateNode.get().getCollapsed()).isNull();
    assertThat(capturedUpdateNode.get().hasAnyMutation()).isTrue();
  }

  @Test
  void rejectsMalformedBpmnAndViewStateJsonFields() {
    VpWriteGateway unused =
        (VpWriteGateway)
            Proxy.newProxyInstance(
                VpWriteGateway.class.getClassLoader(),
                new Class<?>[] {VpWriteGateway.class},
                (proxy, method, args) -> {
                  throw new AssertionError("Gateway should not be called");
                });
    WriteRequestHandler handler = new WriteRequestHandler(unused);

    assertThatThrownBy(
            () -> handler.handleCreateElement("{\"modelType\":\"Task\",\"bpmn\":\"invalid\"}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("bpmn");

    assertThatThrownBy(
            () ->
                handler.handleAddDiagramNode(
                    "d_bpmn", "{\"modelElementId\":\"m_1\",\"collapsed\":\"yes\"}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("collapsed");

    assertThatThrownBy(
            () -> handler.handleUpdateDiagramElement("d_bpmn", "sh_pool", "{\"blackBox\":123}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("blackBox");
  }

  @Test
  void parsesBpmnEventsAndGatewaysCreateAndUpdatePayloads() {
    AtomicReference<CreateElementRequest> capturedCreate = new AtomicReference<>();
    AtomicReference<UpdateElementRequest> capturedUpdate = new AtomicReference<>();

    VpWriteGateway gateway =
        (VpWriteGateway)
            Proxy.newProxyInstance(
                VpWriteGateway.class.getClassLoader(),
                new Class<?>[] {VpWriteGateway.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "createElement":
                      capturedCreate.set((CreateElementRequest) args[0]);
                      return new ElementDetailsDto(
                          "m_ev", "Timeout", "BPIntermediateEvent", "", List.of(), List.of(), "");
                    case "updateElement":
                      capturedUpdate.set((UpdateElementRequest) args[1]);
                      return new ElementDetailsDto(
                          "m_ev", "Timeout", "BPIntermediateEvent", "", List.of(), List.of(), "");
                    default:
                      throw new UnsupportedOperationException(method.getName());
                  }
                });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);

    WriteRequestHandler.WriteResponse createResp =
        handler.handleCreateElement(
            "{\"modelType\":\"IntermediateEvent\",\"name\":\"Timeout\","
                + "\"bpmn\":{\"eventTrigger\":\"timer\",\"interrupting\":false,"
                + "\"attachedToId\":\"m_task\"}}");
    assertThat(createResp.status).isEqualTo(201);
    assertThat(capturedCreate.get().getBpmn())
        .isEqualTo(
            new BpmnElementSpec(
                null, null, null, null, null, null, null, "timer", false, null, "m_task", null,
                null));

    // Preserve explicit empty string attachedToId="" for detach and throwing=false.
    WriteRequestHandler.WriteResponse updateResp =
        handler.handleUpdateElement(
            "m_ev",
            "{\"bpmn\":{\"eventTrigger\":\"signal\",\"throwing\":false,\"attachedToId\":\"\"}}");
    assertThat(updateResp.status).isEqualTo(200);
    assertThat(capturedUpdate.get().getBpmn())
        .isEqualTo(
            new BpmnElementSpec(
                null, null, null, null, null, null, null, "signal", null, false, "", null, null));

    WriteRequestHandler.WriteResponse gwResp =
        handler.handleUpdateElement(
            "m_gw",
            "{\"bpmn\":{\"gatewayType\":\"exclusive\",\"gatewayDirection\":\"diverging\"}}");
    assertThat(gwResp.status).isEqualTo(200);
    assertThat(capturedUpdate.get().getBpmn())
        .isEqualTo(
            new BpmnElementSpec(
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
                "exclusive",
                "diverging"));
  }
}
