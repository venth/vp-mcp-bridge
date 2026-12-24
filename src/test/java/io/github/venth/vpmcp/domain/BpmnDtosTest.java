package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BpmnDtosTest {

  private final Gson gson = new Gson();

  @Test
  void bpmnDtoClassesShouldBeFinal() {
    assertThat(Modifier.isFinal(BpmnDetailsDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(BpmnNodeSummaryDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(BpmnEdgeSummaryDto.class.getModifiers())).isTrue();
  }

  @Test
  void umlDtosShouldOmitBpmnFieldCompletely() {
    NodeDto umlNode =
        new NodeDto(
            "n1",
            "m1",
            "OrderService",
            "Class",
            "Class",
            "",
            List.of("service"),
            Optional.empty(),
            Optional.empty());
    EdgeDto umlEdge =
        new EdgeDto(
            "e1", "me1", "uses", "Association", "Association", "n1", "n2", Optional.empty());
    ElementDetailsDto umlElement =
        new ElementDetailsDto("m1", "OrderService", "Class", "", List.of(), List.of(), "docs");

    assertThat(umlNode.getBpmn()).isEmpty();
    assertThat(umlEdge.getBpmn()).isEmpty();
    assertThat(umlElement.getBpmn()).isEmpty();

    assertThat(JsonParser.parseString(gson.toJson(umlNode)).getAsJsonObject().has("bpmn"))
        .isFalse();
    assertThat(JsonParser.parseString(gson.toJson(umlEdge)).getAsJsonObject().has("bpmn"))
        .isFalse();
    assertThat(JsonParser.parseString(gson.toJson(umlElement)).getAsJsonObject().has("bpmn"))
        .isFalse();
  }

  @Test
  void bpmnDetailsDtoShouldSerializeOnlyRelevantFieldsPerKind() {
    JsonObject poolJson =
        JsonParser.parseString(gson.toJson(BpmnDetailsDto.pool(true, false))).getAsJsonObject();
    assertThat(poolJson.get("elementKind").getAsString()).isEqualTo("pool");
    assertThat(poolJson.get("blackBox").getAsBoolean()).isTrue();
    assertThat(poolJson.get("multiInstance").getAsBoolean()).isFalse();
    assertThat(poolJson.has("taskType")).isFalse();
    assertThat(poolJson.has("poolId")).isFalse();

    JsonObject laneJson =
        JsonParser.parseString(gson.toJson(BpmnDetailsDto.lane("pool-1", ""))).getAsJsonObject();
    assertThat(laneJson.get("elementKind").getAsString()).isEqualTo("lane");
    assertThat(laneJson.get("poolId").getAsString()).isEqualTo("pool-1");
    assertThat(laneJson.has("parentLaneId")).isFalse();

    JsonObject nestedLaneJson =
        JsonParser.parseString(gson.toJson(BpmnDetailsDto.lane("pool-1", "lane-1")))
            .getAsJsonObject();
    assertThat(nestedLaneJson.get("parentLaneId").getAsString()).isEqualTo("lane-1");

    JsonObject taskJson =
        JsonParser.parseString(gson.toJson(BpmnDetailsDto.task("service", "mi_parallel", false)))
            .getAsJsonObject();
    assertThat(taskJson.get("elementKind").getAsString()).isEqualTo("task");
    assertThat(taskJson.get("taskType").getAsString()).isEqualTo("service");
    assertThat(taskJson.get("loopType").getAsString()).isEqualTo("mi_parallel");
    assertThat(taskJson.get("isForCompensation").getAsBoolean()).isFalse();
    assertThat(taskJson.has("subProcessType")).isFalse();

    JsonObject spJson =
        JsonParser.parseString(
                gson.toJson(
                    BpmnDetailsDto.subProcess("embedded", "none", true, false, false, false)))
            .getAsJsonObject();
    assertThat(spJson.get("elementKind").getAsString()).isEqualTo("sub_process");
    assertThat(spJson.get("subProcessType").getAsString()).isEqualTo("embedded");
    assertThat(spJson.get("adHoc").getAsBoolean()).isTrue();
    assertThat(spJson.get("triggeredByEvent").getAsBoolean()).isFalse();
    assertThat(spJson.get("isTransaction").getAsBoolean()).isFalse();
    assertThat(spJson.get("isForCompensation").getAsBoolean()).isFalse();

    JsonObject callJson =
        JsonParser.parseString(gson.toJson(BpmnDetailsDto.callActivity("sp-1", "External Billing")))
            .getAsJsonObject();
    assertThat(callJson.get("elementKind").getAsString()).isEqualTo("call_activity");
    assertThat(callJson.get("calledElementId").getAsString()).isEqualTo("sp-1");
    assertThat(callJson.get("calledElementName").getAsString()).isEqualTo("External Billing");
    assertThat(callJson.has("loopType")).isFalse();

    JsonObject boundaryJson =
        JsonParser.parseString(
                gson.toJson(BpmnDetailsDto.event("intermediate", "timer", false, false, "task-1")))
            .getAsJsonObject();
    assertThat(boundaryJson.get("elementKind").getAsString()).isEqualTo("event");
    assertThat(boundaryJson.get("eventPosition").getAsString()).isEqualTo("intermediate");
    assertThat(boundaryJson.get("eventTrigger").getAsString()).isEqualTo("timer");
    assertThat(boundaryJson.get("interrupting").getAsBoolean()).isFalse();
    assertThat(boundaryJson.get("throwing").getAsBoolean()).isFalse();
    assertThat(boundaryJson.get("attachedToId").getAsString()).isEqualTo("task-1");

    JsonObject gwJson =
        JsonParser.parseString(gson.toJson(BpmnDetailsDto.gateway("exclusive", "diverging")))
            .getAsJsonObject();
    assertThat(gwJson.get("elementKind").getAsString()).isEqualTo("gateway");
    assertThat(gwJson.get("gatewayType").getAsString()).isEqualTo("exclusive");
    assertThat(gwJson.get("gatewayDirection").getAsString()).isEqualTo("diverging");

    JsonObject seqJson =
        JsonParser.parseString(
                gson.toJson(BpmnDetailsDto.sequenceFlow("expression", "inStock == true", false)))
            .getAsJsonObject();
    assertThat(seqJson.get("elementKind").getAsString()).isEqualTo("sequence_flow");
    assertThat(seqJson.get("conditionType").getAsString()).isEqualTo("expression");
    assertThat(seqJson.get("conditionExpression").getAsString()).isEqualTo("inStock == true");
    assertThat(seqJson.get("isDefault").getAsBoolean()).isFalse();

    JsonObject msgJson =
        JsonParser.parseString(gson.toJson(BpmnDetailsDto.messageFlow("msg-1", "Invoice")))
            .getAsJsonObject();
    assertThat(msgJson.get("elementKind").getAsString()).isEqualTo("message_flow");
    assertThat(msgJson.get("messageId").getAsString()).isEqualTo("msg-1");
    assertThat(msgJson.get("messageName").getAsString()).isEqualTo("Invoice");
  }

  @Test
  void nodeAndEdgeShouldSerializeBpmnSummaries() {
    NodeDto subProcessNode =
        new NodeDto(
            "s-sp",
            "m-sp",
            "Process Payment",
            "BPSubProcess",
            "BPSubProcess",
            "s-lane",
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            List.of("d-sub"),
            Optional.of(
                BpmnNodeSummaryDto.subProcess("embedded", "none", true, false, false, true)));
    JsonObject nodeJson = JsonParser.parseString(gson.toJson(subProcessNode)).getAsJsonObject();
    JsonObject nodeBpmn = nodeJson.getAsJsonObject("bpmn");
    assertThat(nodeBpmn.get("elementKind").getAsString()).isEqualTo("sub_process");
    assertThat(nodeBpmn.get("collapsed").getAsBoolean()).isTrue();
    assertThat(nodeBpmn.get("adHoc").getAsBoolean()).isTrue();
    assertThat(nodeBpmn.has("taskType")).isFalse();

    EdgeDto defaultFlow =
        new EdgeDto(
            "c-1",
            "mf-1",
            "default",
            "BPSequenceFlow",
            "BPSequenceFlow",
            "s-gw",
            "s-end",
            Optional.empty(),
            Optional.empty(),
            Optional.of(BpmnEdgeSummaryDto.sequenceFlow("default", null, true)));
    JsonObject edgeJson = JsonParser.parseString(gson.toJson(defaultFlow)).getAsJsonObject();
    JsonObject edgeBpmn = edgeJson.getAsJsonObject("bpmn");
    assertThat(edgeBpmn.get("elementKind").getAsString()).isEqualTo("sequence_flow");
    assertThat(edgeBpmn.get("conditionType").getAsString()).isEqualTo("default");
    assertThat(edgeBpmn.get("isDefault").getAsBoolean()).isTrue();
    assertThat(edgeBpmn.has("conditionExpression")).isFalse();
  }
}
