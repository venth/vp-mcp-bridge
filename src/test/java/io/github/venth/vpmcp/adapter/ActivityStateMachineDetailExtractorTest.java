package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IActivityAction;
import com.vp.plugin.model.IActivityFinalNode;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IChoice;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IDecisionNode;
import com.vp.plugin.model.IDeepHistory;
import com.vp.plugin.model.IFinalState2;
import com.vp.plugin.model.IFlowFinalNode;
import com.vp.plugin.model.IFork;
import com.vp.plugin.model.IForkNode;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IInitialNode;
import com.vp.plugin.model.IInitialPseudoState;
import com.vp.plugin.model.IJoin;
import com.vp.plugin.model.IJoinNode;
import com.vp.plugin.model.IJunction;
import com.vp.plugin.model.IMergeNode;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IObjectNode;
import com.vp.plugin.model.IRegion;
import com.vp.plugin.model.IShallowHistory;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITerminate;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.ActivityEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineEdgeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ActivityStateMachineDetailExtractorTest {

  private final ActivityDetailExtractor activityExtractor = new ActivityDetailExtractor();
  private final StateMachineDetailExtractor smExtractor = new StateMachineDetailExtractor();

  @Test
  void activityExtractorHandlesNodesPartitionsAndFlowsWithZeroNoise() {
    IActivityAction standaloneAction = stub(IActivityAction.class, Map.of("getId", "act-1"));
    assertThat(activityExtractor.extractDetails(standaloneAction, null)).isEmpty();
    assertThat(activityExtractor.extractNodeSummary(standaloneAction, null))
        .contains(new ActivityNodeSummaryDto("action"));

    IActivityPartition partition =
        stub(
            IActivityPartition.class,
            Map.of(
                "getId",
                "part-1",
                "toContainedElementArray",
                new IModelElement[] {standaloneAction}));
    IActivityAction actionInPartition =
        stub(IActivityAction.class, Map.of("getId", "act-2", "getParent", partition));
    Optional<ActivityDetailsDto> inPartDetails =
        activityExtractor.extractDetails(actionInPartition, null);
    assertThat(inPartDetails).isPresent();
    assertThat(inPartDetails.get().getPartitionId()).contains("part-1");

    Optional<ActivityDetailsDto> partDetails = activityExtractor.extractDetails(partition, null);
    assertThat(partDetails).isPresent();
    assertThat(partDetails.get().getContainedElementIds()).containsExactly("act-1");

    assertThat(activityExtractor.extractNodeSummary(stub(IInitialNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("initial"));
    assertThat(activityExtractor.extractNodeSummary(stub(IActivityFinalNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("activity_final"));
    assertThat(activityExtractor.extractNodeSummary(stub(IFlowFinalNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("flow_final"));
    assertThat(activityExtractor.extractNodeSummary(stub(IDecisionNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("decision"));
    assertThat(activityExtractor.extractNodeSummary(stub(IMergeNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("merge"));
    assertThat(activityExtractor.extractNodeSummary(stub(IForkNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("fork"));
    assertThat(activityExtractor.extractNodeSummary(stub(IJoinNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("join"));
    assertThat(activityExtractor.extractNodeSummary(stub(IObjectNode.class, Map.of()), null))
        .contains(new ActivityNodeSummaryDto("object"));
    assertThat(activityExtractor.extractNodeSummary(partition, null))
        .contains(new ActivityNodeSummaryDto("partition"));

    IControlFlow cf = stub(IControlFlow.class, Map.of("getGuard", "approved == true"));
    assertThat(activityExtractor.extractDetails(cf, null).get().getGuard())
        .contains("approved == true");
    assertThat(activityExtractor.extractEdgeSummary(cf))
        .contains(new ActivityEdgeSummaryDto("approved == true"));

    IControlFlow emptyCf = stub(IControlFlow.class, Map.of("getGuard", ""));
    assertThat(activityExtractor.extractDetails(emptyCf, null)).isEmpty();
    assertThat(activityExtractor.extractEdgeSummary(emptyCf)).isEmpty();

    IGuard guard = stub(IGuard.class, Map.of("getExpression", "payload != null"));
    IObjectFlow of = stub(IObjectFlow.class, Map.of("getGuard", guard));
    assertThat(activityExtractor.extractDetails(of, null).get().getGuard())
        .contains("payload != null");
    assertThat(activityExtractor.extractEdgeSummary(of))
        .contains(new ActivityEdgeSummaryDto("payload != null"));

    IActivityObjectFlow aof = stub(IActivityObjectFlow.class, Map.of("getGuard", "ready"));
    assertThat(activityExtractor.extractEdgeSummary(aof))
        .contains(new ActivityEdgeSummaryDto("ready"));

    // Zero noise on non-Activity types
    IClass cls = stub(IClass.class, Map.of("getId", "cls-1"));
    assertThat(activityExtractor.extractDetails(cls, null)).isEmpty();
    assertThat(activityExtractor.extractNodeSummary(cls, null)).isEmpty();
    assertThat(activityExtractor.extractEdgeSummary(cls)).isEmpty();
  }

  @Test
  void stateMachineExtractorHandlesStatesPseudoStatesAndTransitionsWithZeroNoise() {
    IActivity entry = stub(IActivity.class, Map.of("getName", "openDoor()"));
    IActivity doAct = stub(IActivity.class, Map.of("getName", "blinkLed()"));
    IActivity exit = stub(IActivity.class, Map.of("getName", "closeDoor()"));
    IRegion region = stub(IRegion.class, Map.of("getId", "reg-1"));

    IState2 compositeState =
        stub(
            IState2.class,
            Map.of(
                "getEntry",
                entry,
                "getDoActivity",
                doAct,
                "getExit",
                exit,
                "toRegionArray",
                new IRegion[] {region}));

    Optional<StateMachineDetailsDto> stateDetails = smExtractor.extractDetails(compositeState);
    assertThat(stateDetails).isPresent();
    assertThat(stateDetails.get().getEntry()).contains("openDoor()");
    assertThat(stateDetails.get().getDoActivity()).contains("blinkLed()");
    assertThat(stateDetails.get().getExit()).contains("closeDoor()");
    assertThat(stateDetails.get().getIsComposite()).contains(true);

    Optional<StateMachineNodeSummaryDto> nodeSummary =
        smExtractor.extractNodeSummary(compositeState, null);
    assertThat(nodeSummary).isPresent();
    assertThat(nodeSummary.get().getIsComposite()).contains(true);
    assertThat(nodeSummary.get().getEntry()).contains("openDoor()");

    IState2 simpleState = stub(IState2.class, Map.of("toRegionArray", new IRegion[0]));
    IShapeUIModel childShape = stub(IShapeUIModel.class, Map.of("getId", "child-shape"));
    IShapeUIModel parentShape =
        stub(IShapeUIModel.class, Map.of("toChildArray", new IShapeUIModel[] {childShape}));
    assertThat(smExtractor.extractDetails(simpleState).get().getIsComposite()).contains(false);
    assertThat(smExtractor.extractNodeSummary(simpleState, parentShape).get().getIsComposite())
        .contains(true);

    // Pseudo-states
    assertThat(
            smExtractor
                .extractDetails(stub(IInitialPseudoState.class, Map.of()))
                .get()
                .getPseudoStateKind())
        .contains("initial");
    assertThat(
            smExtractor
                .extractDetails(stub(IFinalState2.class, Map.of()))
                .get()
                .getPseudoStateKind())
        .contains("final");
    assertThat(smExtractor.extractDetails(stub(IChoice.class, Map.of())).get().getPseudoStateKind())
        .contains("choice");
    assertThat(
            smExtractor.extractDetails(stub(IJunction.class, Map.of())).get().getPseudoStateKind())
        .contains("junction");
    assertThat(
            smExtractor
                .extractDetails(stub(IShallowHistory.class, Map.of()))
                .get()
                .getPseudoStateKind())
        .contains("shallow_history");
    assertThat(
            smExtractor
                .extractDetails(stub(IDeepHistory.class, Map.of()))
                .get()
                .getPseudoStateKind())
        .contains("deep_history");
    assertThat(
            smExtractor.extractDetails(stub(ITerminate.class, Map.of())).get().getPseudoStateKind())
        .contains("terminate");
    assertThat(smExtractor.extractDetails(stub(IFork.class, Map.of())).get().getPseudoStateKind())
        .contains("fork");
    assertThat(smExtractor.extractDetails(stub(IJoin.class, Map.of())).get().getPseudoStateKind())
        .contains("join");

    // Transitions
    ITrigger trigger = stub(ITrigger.class, Map.of("getName", "timeout"));
    ICompositeValueSpecification spec =
        stub(ICompositeValueSpecification.class, Map.of("getValueAsString", "retries < 3"));
    IConstraintElement guard = stub(IConstraintElement.class, Map.of("getSpecification", spec));
    IActivity effect = stub(IActivity.class, Map.of("getName", "retry()"));

    ITransition2 externalTransition =
        stub(
            ITransition2.class,
            Map.of(
                "getKind",
                ITransition2.KIND_EXTERNAL,
                "toTriggers2Array",
                new ITrigger[] {trigger},
                "getGuard",
                guard,
                "getEffect",
                effect));

    StateMachineDetailsDto trDetails = smExtractor.extractDetails(externalTransition).orElseThrow();
    assertThat(trDetails.getTrigger()).contains("timeout");
    assertThat(trDetails.getGuard()).contains("retries < 3");
    assertThat(trDetails.getEffect()).contains("retry()");
    assertThat(trDetails.getKind()).contains("external");

    // Edge summary omits default "external" kind
    StateMachineEdgeSummaryDto extEdge =
        smExtractor.extractEdgeSummary(externalTransition).orElseThrow();
    assertThat(extEdge.getTrigger()).contains("timeout");
    assertThat(extEdge.getGuard()).contains("retries < 3");
    assertThat(extEdge.getEffect()).contains("retry()");
    assertThat(extEdge.getKind()).isEmpty();

    // Non-default kind ("local") is emitted on edge summary
    ITransition2 localTransition =
        stub(ITransition2.class, Map.of("getKind", ITransition2.KIND_LOCAL));
    StateMachineEdgeSummaryDto localEdge =
        smExtractor.extractEdgeSummary(localTransition).orElseThrow();
    assertThat(localEdge.getKind()).contains("local");

    // Plain external transition without trigger/guard/effect produces empty edge summary
    ITransition2 plainTransition =
        stub(ITransition2.class, Map.of("getKind", ITransition2.KIND_EXTERNAL));
    assertThat(smExtractor.extractEdgeSummary(plainTransition)).isEmpty();

    // Zero noise on Class
    IClass cls = stub(IClass.class, Map.of("getId", "cls-1"));
    assertThat(smExtractor.extractDetails(cls)).isEmpty();
    assertThat(smExtractor.extractNodeSummary(cls, null)).isEmpty();
    assertThat(smExtractor.extractEdgeSummary(cls)).isEmpty();
  }

  @SuppressWarnings("unchecked")
  private static <T> T stub(Class<T> iface, Map<String, Object> values) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              if (values.containsKey(method.getName())) {
                return values.get(method.getName());
              }
              Class<?> ret = method.getReturnType();
              if (ret == boolean.class) {
                return false;
              }
              if (ret == int.class) {
                return 0;
              }
              return null;
            });
  }
}
