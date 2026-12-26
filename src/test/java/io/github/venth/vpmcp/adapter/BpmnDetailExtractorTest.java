package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPCallActivityUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IBPAdHocSubProcess;
import com.vp.plugin.model.IBPBusinessRuleTask;
import com.vp.plugin.model.IBPCallActivity;
import com.vp.plugin.model.IBPEmbeddedSubProcess;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPGatewayAND;
import com.vp.plugin.model.IBPGatewayComplex;
import com.vp.plugin.model.IBPGatewayDataBasedXOR;
import com.vp.plugin.model.IBPGatewayEventBasedXOR;
import com.vp.plugin.model.IBPGatewayOR;
import com.vp.plugin.model.IBPIndependentSubProcess;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPLoopMultiInstance;
import com.vp.plugin.model.IBPLoopStandard;
import com.vp.plugin.model.IBPMIOrderingParallel;
import com.vp.plugin.model.IBPMIOrderingSequential;
import com.vp.plugin.model.IBPManualTask;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPMessageTrigger;
import com.vp.plugin.model.IBPParticipant;
import com.vp.plugin.model.IBPParticipantMultiplicity;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPRuleTrigger;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPServiceTask;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IBPTerminateResult;
import com.vp.plugin.model.IBPTimerTrigger;
import com.vp.plugin.model.IBPUserTask;
import com.vp.plugin.model.IClass;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.BpmnEdgeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.linter.DiagramLinter;
import io.github.venth.vpmcp.domain.linter.DiagramValidationResultDto;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BpmnDetailExtractorTest {

  private final BpmnDetailExtractor extractor = new BpmnDetailExtractor();

  @Test
  void shouldReturnEmptyForNullAndNonBpmnElements() {
    IClass umlClass = stub(IClass.class);
    assertThat(extractor.extractDetails(null)).isEmpty();
    assertThat(extractor.extractDetails(umlClass)).isEmpty();
    assertThat(extractor.extractNodeSummary(null, null)).isEmpty();
    assertThat(extractor.extractNodeSummary(umlClass, null)).isEmpty();
    assertThat(extractor.extractEdgeSummary(null)).isEmpty();
    assertThat(extractor.extractEdgeSummary(umlClass)).isEmpty();
  }

  @Test
  void shouldExtractPoolBlackBoxAndMultiInstance() {
    IBPParticipantMultiplicity multiplicity =
        stub(IBPParticipantMultiplicity.class, Map.of("getMaximum", 3));
    IBPParticipant participant =
        stub(IBPParticipant.class, Map.of("getMultiplicity", multiplicity));
    IBPPool pool = stub(IBPPool.class, Map.of("isBlackBox", true, "getParticipant", participant));

    BpmnDetailsDto details = extractor.extractDetails(pool).orElseThrow();
    assertThat(details.getElementKind()).isEqualTo("pool");
    assertThat(details.getBlackBox()).contains(true);
    assertThat(details.getMultiInstance()).contains(true);

    BpmnNodeSummaryDto summary = extractor.extractNodeSummary(pool, null).orElseThrow();
    assertThat(summary.getElementKind()).isEqualTo("pool");
    assertThat(summary.getBlackBox()).contains(true);

    IBPPoolUIModel blackBoxView =
        stub(IBPPoolUIModel.class, Map.of("getBlackBox", IBPPoolUIModel.BLACK_BOX_YES));
    IBPPoolUIModel whiteBoxView =
        stub(IBPPoolUIModel.class, Map.of("getBlackBox", IBPPoolUIModel.BLACK_BOX_NO));
    IBPPool viewBackedPool =
        stub(IBPPool.class, Map.of("getDiagramElements", new IDiagramElement[] {blackBoxView}));

    assertThat(extractor.extractDetails(viewBackedPool).orElseThrow().getBlackBox()).contains(true);
    assertThat(
            extractor.extractNodeSummary(viewBackedPool, blackBoxView).orElseThrow().getBlackBox())
        .contains(true);
    assertThat(
            extractor.extractNodeSummary(viewBackedPool, whiteBoxView).orElseThrow().getBlackBox())
        .contains(false);
  }

  @Test
  void shouldExtractNestedLaneAncestry() {
    IBPPool pool = stub(IBPPool.class, Map.of("getId", "pool-1"));
    IBPLane outerLane = stub(IBPLane.class, Map.of("getId", "lane-outer", "getParent", pool));
    IBPLane innerLane = stub(IBPLane.class, Map.of("getId", "lane-inner", "getParent", outerLane));

    BpmnDetailsDto outerDetails = extractor.extractDetails(outerLane).orElseThrow();
    assertThat(outerDetails.getPoolId()).contains("pool-1");
    assertThat(outerDetails.getParentLaneId()).isEmpty();

    BpmnDetailsDto innerDetails = extractor.extractDetails(innerLane).orElseThrow();
    assertThat(innerDetails.getPoolId()).contains("pool-1");
    assertThat(innerDetails.getParentLaneId()).contains("lane-outer");

    BpmnNodeSummaryDto laneSummary = extractor.extractNodeSummary(innerLane, null).orElseThrow();
    assertThat(laneSummary.getElementKind()).isEqualTo("lane");
  }

  @Test
  void shouldExtractTaskTypesLoopTypesAndCompensation() {
    IBPLoopMultiInstance miParallel =
        stub(IBPLoopMultiInstance.class, Map.of("getOrdering", stub(IBPMIOrderingParallel.class)));
    IBPTask serviceMiParallel =
        stub(
            IBPTask.class,
            Map.of(
                "getTaskType",
                stub(IBPServiceTask.class),
                "getLoopType",
                miParallel,
                "isCompensation",
                false));

    BpmnDetailsDto d1 = extractor.extractDetails(serviceMiParallel).orElseThrow();
    assertThat(d1.getTaskType()).contains("service");
    assertThat(d1.getLoopType()).contains("mi_parallel");
    assertThat(d1.getIsForCompensation()).contains(false);

    IBPLoopMultiInstance miSeq =
        stub(
            IBPLoopMultiInstance.class, Map.of("getOrdering", stub(IBPMIOrderingSequential.class)));
    IBPTask userMiSeq =
        stub(
            IBPTask.class,
            Map.of(
                "getTaskType",
                stub(IBPUserTask.class),
                "getLoopType",
                miSeq,
                "isCompensation",
                true));

    BpmnDetailsDto d2 = extractor.extractDetails(userMiSeq).orElseThrow();
    assertThat(d2.getTaskType()).contains("user");
    assertThat(d2.getLoopType()).contains("mi_sequential");
    assertThat(d2.getIsForCompensation()).contains(true);

    IBPTask ruleStandard =
        stub(
            IBPTask.class,
            Map.of(
                "getTaskType", stub(IBPBusinessRuleTask.class),
                "getLoopType", stub(IBPLoopStandard.class)));
    assertThat(extractor.extractDetails(ruleStandard).orElseThrow().getTaskType())
        .contains("business_rule");
    assertThat(extractor.extractDetails(ruleStandard).orElseThrow().getLoopType())
        .contains("standard");

    IBPTask manual = stub(IBPTask.class, Map.of("getTaskType", stub(IBPManualTask.class)));
    assertThat(extractor.extractDetails(manual).orElseThrow().getTaskType()).contains("manual");

    IBPTask plainTask = stub(IBPTask.class);
    BpmnDetailsDto plainDetails = extractor.extractDetails(plainTask).orElseThrow();
    assertThat(plainDetails.getTaskType()).contains("none");
    assertThat(plainDetails.getLoopType()).contains("none");
  }

  @Test
  void shouldExtractSubProcessAndCollapsedState() {
    IBPSubProcess sp =
        stub(
            IBPSubProcess.class,
            Map.of(
                "getSubProcessType", stub(IBPEmbeddedSubProcess.class),
                "getAdHocSubProcess", stub(IBPAdHocSubProcess.class),
                "isTriggeredByEvent", false,
                "isTransaction", true,
                "isCompensation", false));

    BpmnDetailsDto details = extractor.extractDetails(sp).orElseThrow();
    assertThat(details.getSubProcessType()).contains("embedded");
    assertThat(details.getAdHoc()).contains(true);
    assertThat(details.getIsTransaction()).contains(true);

    IBPSubProcessUIModel collapsedShape =
        stub(IBPSubProcessUIModel.class, Map.of("isExpanded", false));
    BpmnNodeSummaryDto collapsedSummary =
        extractor.extractNodeSummary(sp, collapsedShape).orElseThrow();
    assertThat(collapsedSummary.getCollapsed()).contains(true);

    IBPSubProcessUIModel expandedShape =
        stub(IBPSubProcessUIModel.class, Map.of("isExpanded", true));
    BpmnNodeSummaryDto expandedSummary =
        extractor.extractNodeSummary(sp, expandedShape).orElseThrow();
    assertThat(expandedSummary.getCollapsed()).contains(false);

    IBPSubProcess independentSp =
        stub(
            IBPSubProcess.class, Map.of("getSubProcessType", stub(IBPIndependentSubProcess.class)));
    assertThat(extractor.extractDetails(independentSp).orElseThrow().getSubProcessType())
        .contains("independent");
  }

  @Test
  void shouldExtractCallActivityAndCollapsedState() {
    IBPSubProcess target =
        stub(IBPSubProcess.class, Map.of("getId", "sp-99", "getName", "External Billing"));
    IBPCallActivity callActivity = stub(IBPCallActivity.class, Map.of("getCalledElement", target));

    BpmnDetailsDto details = extractor.extractDetails(callActivity).orElseThrow();
    assertThat(details.getElementKind()).isEqualTo("call_activity");
    assertThat(details.getCalledElementId()).contains("sp-99");
    assertThat(details.getCalledElementName()).contains("External Billing");

    IBPCallActivityUIModel uiModel =
        stub(IBPCallActivityUIModel.class, Map.of("isExpanded", false));
    BpmnNodeSummaryDto summary = extractor.extractNodeSummary(callActivity, uiModel).orElseThrow();
    assertThat(summary.getCalledElementId()).contains("sp-99");
    assertThat(summary.getCollapsed()).contains(true);
  }

  @Test
  void shouldExtractStartBoundaryRuleAndEndEvents() {
    IBPMessageTrigger msgTrigger = stub(IBPMessageTrigger.class, Map.of("isInterrupting", true));
    IBPStartEvent start = stub(IBPStartEvent.class, Map.of("getTrigger", msgTrigger));

    BpmnDetailsDto startDetails = extractor.extractDetails(start).orElseThrow();
    assertThat(startDetails.getEventPosition()).contains("start");
    assertThat(startDetails.getEventTrigger()).contains("message");
    assertThat(startDetails.getInterrupting()).contains(true);
    assertThat(startDetails.getThrowing()).contains(false);
    assertThat(startDetails.getAttachedToId()).isEmpty();

    IBPTask hostTask = stub(IBPTask.class, Map.of("getId", "task-host"));
    IBPTimerTrigger timerTrigger =
        stub(IBPTimerTrigger.class, Map.of("isInterrupting", true, "isCancelActivity", false));
    IBPIntermediateEvent boundary =
        stub(IBPIntermediateEvent.class, Map.of("getTrigger", timerTrigger, "getTarget", hostTask));

    BpmnDetailsDto bndDetails = extractor.extractDetails(boundary).orElseThrow();
    assertThat(bndDetails.getEventPosition()).contains("intermediate");
    assertThat(bndDetails.getEventTrigger()).contains("timer");
    assertThat(bndDetails.getInterrupting()).contains(false);
    assertThat(bndDetails.getThrowing()).contains(false);
    assertThat(bndDetails.getAttachedToId()).contains("task-host");

    IBPIntermediateEvent shapeParentBoundary =
        stub(IBPIntermediateEvent.class, Map.of("getTrigger", stub(IBPRuleTrigger.class)));
    IShapeUIModel hostShape = stub(IShapeUIModel.class, Map.of("getModelElement", hostTask));
    IShapeUIModel eventShape = stub(IShapeUIModel.class, Map.of("getParent", hostShape));
    BpmnNodeSummaryDto fallbackSummary =
        extractor.extractNodeSummary(shapeParentBoundary, eventShape).orElseThrow();
    assertThat(fallbackSummary.getEventTrigger()).contains("conditional");
    assertThat(fallbackSummary.getAttachedToId()).contains("task-host");

    IBPMessageTrigger throwTrigger =
        stub(
            IBPMessageTrigger.class,
            Map.of("getTriggerType", IBPMessageTrigger.TRIGGER_TYPE_THROWING));
    IBPIntermediateEvent throwMsg =
        stub(IBPIntermediateEvent.class, Map.of("getTrigger", throwTrigger));
    assertThat(extractor.extractDetails(throwMsg).orElseThrow().getThrowing()).contains(true);

    IBPEndEvent endNone = stub(IBPEndEvent.class);
    BpmnDetailsDto endNoneDetails = extractor.extractDetails(endNone).orElseThrow();
    assertThat(endNoneDetails.getEventPosition()).contains("end");
    assertThat(endNoneDetails.getEventTrigger()).contains("none");
    assertThat(endNoneDetails.getThrowing()).isEmpty();

    IBPEndEvent endTerminate =
        stub(IBPEndEvent.class, Map.of("getResult", stub(IBPTerminateResult.class)));
    BpmnDetailsDto endTermDetails = extractor.extractDetails(endTerminate).orElseThrow();
    assertThat(endTermDetails.getEventTrigger()).contains("terminate");
    assertThat(endTermDetails.getThrowing()).contains(true);
  }

  @Test
  void shouldNotTreatInFlowIntermediateEventInsideExpandedSubProcessAsBoundaryEvent() {
    IBPSubProcess subProcess =
        stub(IBPSubProcess.class, Map.of("getId", "sp-1", "getName", "Expanded Sub"));
    IBPSubProcessUIModel subProcessShape =
        stub(IBPSubProcessUIModel.class, Map.of("getModelElement", subProcess, "isExpanded", true));

    // In-flow intermediate event inside expanded SubProcess: getTarget() == null, getParent() == sp
    IBPIntermediateEvent inFlowEvent =
        stub(
            IBPIntermediateEvent.class,
            Map.of(
                "getId",
                "ev-inflow",
                "getParent",
                subProcess,
                "getTrigger",
                stub(IBPTimerTrigger.class)));
    IShapeUIModel inFlowShape = stub(IShapeUIModel.class, Map.of("getParent", subProcessShape));

    BpmnDetailsDto inFlowDetails = extractor.extractDetails(inFlowEvent).orElseThrow();
    assertThat(inFlowDetails.getAttachedToId()).isEmpty();

    BpmnNodeSummaryDto inFlowSummary =
        extractor.extractNodeSummary(inFlowEvent, inFlowShape).orElseThrow();
    assertThat(inFlowSummary.getAttachedToId()).isEmpty();

    // Pipe extracted summary into DiagramLinter to confirm BPMN-008 is NOT falsely triggered.
    DiagramGraph diagram =
        new DiagramGraph(
            "d-sp-inflow",
            "Expanded SubProcess In-Flow Event",
            "BusinessProcessDiagram",
            "",
            List.of(
                new NodeDto(
                    "sh-sp",
                    "sp-1",
                    "Expanded Sub",
                    "BPSubProcess",
                    "BPSubProcess",
                    "",
                    List.of(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(),
                    extractor.extractNodeSummary(subProcess, subProcessShape)),
                new NodeDto(
                    "sh-start",
                    "m-start",
                    "Start",
                    "BPStartEvent",
                    "BPStartEvent",
                    "sh-sp",
                    List.of(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(),
                    Optional.of(BpmnNodeSummaryDto.event("start", "none", null, false, null))),
                new NodeDto(
                    "sh-inflow",
                    "ev-inflow",
                    "Wait 5m",
                    "BPIntermediateEvent",
                    "BPIntermediateEvent",
                    "sh-sp",
                    List.of(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(),
                    Optional.of(inFlowSummary)),
                new NodeDto(
                    "sh-end",
                    "m-end",
                    "End",
                    "BPEndEvent",
                    "BPEndEvent",
                    "sh-sp",
                    List.of(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(),
                    Optional.of(BpmnNodeSummaryDto.event("end", "none", null, null, null)))),
            List.of(
                new EdgeDto(
                    "sf-1",
                    "msf-1",
                    "",
                    "BPSequenceFlow",
                    "BPSequenceFlow",
                    "sh-start",
                    "sh-inflow",
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(BpmnEdgeSummaryDto.sequenceFlow("none", null, false))),
                new EdgeDto(
                    "sf-2",
                    "msf-2",
                    "",
                    "BPSequenceFlow",
                    "BPSequenceFlow",
                    "sh-inflow",
                    "sh-end",
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(BpmnEdgeSummaryDto.sequenceFlow("none", null, false)))));

    DiagramValidationResultDto result = DiagramLinter.validate(diagram);
    assertThat(result.getViolations()).filteredOn(v -> "BPMN-008".equals(v.getRuleId())).isEmpty();

    // Genuine boundary event attached to IBPSubProcess via getTarget() still resolves attachedToId.
    IBPIntermediateEvent subBoundary =
        stub(
            IBPIntermediateEvent.class,
            Map.of(
                "getId",
                "ev-boundary",
                "getTarget",
                subProcess,
                "getParent",
                subProcess,
                "getTrigger",
                stub(IBPTimerTrigger.class, Map.of("isCancelActivity", false))));
    assertThat(extractor.extractDetails(subBoundary).orElseThrow().getAttachedToId())
        .contains("sp-1");
    assertThat(
            extractor.extractNodeSummary(subBoundary, inFlowShape).orElseThrow().getAttachedToId())
        .contains("sp-1");
  }

  @Test
  void shouldExtractGatewaysAndFlows() {
    IBPGateway xor =
        stub(
            IBPGateway.class,
            Map.of(
                "getGatewayType",
                stub(IBPGatewayDataBasedXOR.class),
                "getGatewayDirection",
                IBPGateway.GATEWAY_DIRECTION_DIVERGING));
    BpmnDetailsDto xorDetails = extractor.extractDetails(xor).orElseThrow();
    assertThat(xorDetails.getGatewayType()).contains("exclusive");
    assertThat(xorDetails.getGatewayDirection()).contains("diverging");

    IBPGateway andGw =
        stub(
            IBPGateway.class,
            Map.of(
                "getGatewayType",
                stub(IBPGatewayAND.class),
                "getGatewayDirection",
                IBPGateway.GATEWAY_DIRECTION_CONVERGING));
    assertThat(extractor.extractDetails(andGw).orElseThrow().getGatewayType()).contains("parallel");
    assertThat(extractor.extractDetails(andGw).orElseThrow().getGatewayDirection())
        .contains("converging");

    IBPGateway orGw = stub(IBPGateway.class, Map.of("getGatewayType", stub(IBPGatewayOR.class)));
    assertThat(extractor.extractDetails(orGw).orElseThrow().getGatewayType()).contains("inclusive");

    IBPGateway ebGw =
        stub(IBPGateway.class, Map.of("getGatewayType", stub(IBPGatewayEventBasedXOR.class)));
    assertThat(extractor.extractDetails(ebGw).orElseThrow().getGatewayType())
        .contains("event_based");

    IBPGateway cxGw =
        stub(IBPGateway.class, Map.of("getGatewayType", stub(IBPGatewayComplex.class)));
    assertThat(extractor.extractDetails(cxGw).orElseThrow().getGatewayType()).contains("complex");

    IBPSequenceFlow exprFlow =
        stub(
            IBPSequenceFlow.class,
            Map.of(
                "getConditionType",
                IBPSequenceFlow.CONDITION_TYPE_EXPRESSION,
                "getConditionExpression",
                "inStock == true"));
    BpmnEdgeSummaryDto exprEdge = extractor.extractEdgeSummary(exprFlow).orElseThrow();
    assertThat(exprEdge.getConditionType()).contains("expression");
    assertThat(exprEdge.getConditionExpression()).contains("inStock == true");
    assertThat(exprEdge.getIsDefault()).contains(false);

    IBPSequenceFlow defaultFlow =
        stub(
            IBPSequenceFlow.class,
            Map.of("getConditionType", IBPSequenceFlow.CONDITION_TYPE_DEFAULT));
    BpmnDetailsDto defDetails = extractor.extractDetails(defaultFlow).orElseThrow();
    assertThat(defDetails.getConditionType()).contains("default");
    assertThat(defDetails.getIsDefault()).contains(true);

    IBPMessage msg = stub(IBPMessage.class, Map.of("getId", "msg-1", "getName", "Order Request"));
    IBPMessageFlow msgFlow = stub(IBPMessageFlow.class, Map.of("getMessage", msg));
    BpmnDetailsDto msgDetails = extractor.extractDetails(msgFlow).orElseThrow();
    assertThat(msgDetails.getMessageId()).contains("msg-1");
    assertThat(msgDetails.getMessageName()).contains("Order Request");
    BpmnEdgeSummaryDto msgEdge = extractor.extractEdgeSummary(msgFlow).orElseThrow();
    assertThat(msgEdge.getMessageName()).contains("Order Request");
  }

  private static <T> T stub(Class<T> iface) {
    return stub(iface, Map.of());
  }

  @SuppressWarnings("unchecked")
  private static <T> T stub(Class<T> iface, Map<String, Object> methods) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              String name = method.getName();
              if ("equals".equals(name)) {
                return proxy == args[0];
              }
              if ("hashCode".equals(name)) {
                return System.identityHashCode(proxy);
              }
              if ("toString".equals(name)) {
                return "Stub(" + iface.getSimpleName() + ")";
              }
              if (methods.containsKey(name)) {
                return methods.get(name);
              }
              Class<?> rt = method.getReturnType();
              if (rt == boolean.class) {
                return Boolean.FALSE;
              }
              if (rt == int.class) {
                return 0;
              }
              if (rt == long.class) {
                return 0L;
              }
              return null;
            });
  }
}
