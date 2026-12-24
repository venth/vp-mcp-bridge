package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IBPAdHocSubProcess;
import com.vp.plugin.model.IBPEmbeddedSubProcess;
import com.vp.plugin.model.IBPIndependentSubProcess;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPLoopMultiInstance;
import com.vp.plugin.model.IBPLoopStandard;
import com.vp.plugin.model.IBPMIOrderingParallel;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPServiceTask;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IBPTransaction;
import com.vp.plugin.model.IBPUserTask;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayBpmnTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void createsPoolNestedLanesAndTypedTask() {
    Map<String, IModelElement> byId = new LinkedHashMap<>();
    List<IBPLane> poolLanes = new ArrayList<>();
    List<IBPLane> nestedLanes = new ArrayList<>();
    List<IBPTask> laneTasks = new ArrayList<>();

    AtomicReference<String> poolName = new AtomicReference<>("");
    IBPPool pool =
        proxy(
            IBPPool.class,
            (name, args) -> {
              switch (name) {
                case "getId":
                  return "m_pool";
                case "getModelType":
                  return "BPPool";
                case "getName":
                  return poolName.get();
                case "setName":
                  poolName.set((String) args[0]);
                  return null;
                case "addBPLane":
                  poolLanes.add((IBPLane) args[0]);
                  return null;
                case "setBlackBox":
                  throw new RuntimeException("Replaced by IBPPoolUIModel.blackBox");
                default:
                  return defaultReturn(name);
              }
            });

    AtomicReference<String> laneName = new AtomicReference<>("");
    IBPLane lane =
        proxy(
            IBPLane.class,
            (name, args) -> {
              switch (name) {
                case "getId":
                  return "m_lane_1";
                case "getModelType":
                  return "BPLane";
                case "getName":
                  return laneName.get();
                case "setName":
                  laneName.set((String) args[0]);
                  return null;
                case "getParent":
                  return pool;
                case "addBPLane":
                  nestedLanes.add((IBPLane) args[0]);
                  return null;
                default:
                  return defaultReturn(name);
              }
            });

    AtomicReference<String> subLaneName = new AtomicReference<>("");
    IBPLane subLane =
        proxy(
            IBPLane.class,
            (name, args) -> {
              switch (name) {
                case "getId":
                  return "m_lane_2";
                case "getModelType":
                  return "BPLane";
                case "getName":
                  return subLaneName.get();
                case "setName":
                  subLaneName.set((String) args[0]);
                  return null;
                case "getParent":
                  return lane;
                case "addBPTask":
                  laneTasks.add((IBPTask) args[0]);
                  return null;
                default:
                  return defaultReturn(name);
              }
            });

    TaskState taskState = new TaskState("m_task", subLane);
    IBPTask task = taskState.asProxy();
    IBPServiceTask serviceTask = simpleElement(IBPServiceTask.class, "sub_svc", "ServiceTask");
    LoopMiState miState = new LoopMiState("sub_mi");
    IBPLoopMultiInstance miLoop = miState.asProxy();
    IBPMIOrderingParallel parallel =
        simpleElement(IBPMIOrderingParallel.class, "sub_par", "BPMIOrderingParallel");

    AtomicInteger laneCalls = new AtomicInteger();
    Map<String, Supplier<Object>> creators = new LinkedHashMap<>();
    creators.put("createBPPool", () -> pool);
    creators.put("createBPLane", () -> laneCalls.getAndIncrement() == 0 ? lane : subLane);
    creators.put("createBPTask", () -> task);
    creators.put("createBPServiceTask", () -> serviceTask);
    creators.put("createBPLoopMultiInstance", () -> miLoop);
    creators.put("createBPMIOrderingParallel", () -> parallel);

    VpWriteApiGateway gateway = buildGateway(byId, Map.of(), null, proxyFactory(creators));

    ElementDetailsDto createdPool =
        gateway.createElement(new CreateElementRequest("Pool", "Billing", null, null, List.of()));
    byId.put("m_pool", pool);
    assertThat(createdPool.getModelType()).isEqualTo("BPPool");
    assertThat(createdPool.getBpmn()).isPresent();
    assertThat(createdPool.getBpmn().get().getElementKind()).isEqualTo("pool");

    ElementDetailsDto createdLane =
        gateway.createElement(
            new CreateElementRequest("Lane", "Payments", "m_pool", null, List.of()));
    byId.put("m_lane_1", lane);
    assertThat(poolLanes).containsExactly(lane);
    assertThat(createdLane.getBpmn()).isPresent();
    assertThat(createdLane.getBpmn().get().getPoolId()).contains("m_pool");

    ElementDetailsDto createdSubLane =
        gateway.createElement(
            new CreateElementRequest("BPLane", "Card Ops", "m_lane_1", null, List.of()));
    byId.put("m_lane_2", subLane);
    assertThat(nestedLanes).containsExactly(subLane);
    assertThat(createdSubLane.getBpmn()).isPresent();
    assertThat(createdSubLane.getBpmn().get().getPoolId()).contains("m_pool");
    assertThat(createdSubLane.getBpmn().get().getParentLaneId()).contains("m_lane_1");

    ElementDetailsDto createdTask =
        gateway.createElement(
            new CreateElementRequest(
                "Task",
                "Charge Card",
                "m_lane_2",
                null,
                List.of(),
                null,
                null,
                null,
                new BpmnElementSpec("service", null, "mi_parallel", null, null, null, true)));
    assertThat(laneTasks).containsExactly(task);
    assertThat(taskState.taskType).isSameAs(serviceTask);
    assertThat(taskState.loopType).isSameAs(miLoop);
    assertThat(miState.ordering).isSameAs(parallel);
    assertThat(taskState.compensation).isTrue();
    assertThat(createdTask.getBpmn()).isPresent();
    assertThat(createdTask.getBpmn().get().getTaskType()).contains("service");
    assertThat(createdTask.getBpmn().get().getLoopType()).contains("mi_parallel");
    assertThat(createdTask.getBpmn().get().getIsForCompensation()).contains(true);
  }

  @Test
  void updateTaskReplacesAndClearsSubElementsWithoutOrphans() {
    List<String> deleteOrder = new ArrayList<>();
    IBPServiceTask oldService =
        deletableElement(IBPServiceTask.class, "old_svc", "BPServiceTask", deleteOrder);
    IBPMIOrderingParallel oldParallel =
        deletableElement(
            IBPMIOrderingParallel.class, "old_par", "BPMIOrderingParallel", deleteOrder);
    LoopMiState oldMiState = new LoopMiState("old_mi", deleteOrder);
    oldMiState.ordering = oldParallel;
    IBPLoopMultiInstance oldMi = oldMiState.asProxy();

    TaskState taskState = new TaskState("m_task", null);
    taskState.taskType = oldService;
    taskState.loopType = oldMi;
    taskState.compensation = true;
    IBPTask task = taskState.asProxy();

    IBPUserTask userTask =
        deletableElement(IBPUserTask.class, "new_user", "BPUserTask", deleteOrder);
    IBPLoopStandard stdLoop =
        deletableElement(IBPLoopStandard.class, "new_std", "BPLoopStandard", deleteOrder);

    Map<String, Supplier<Object>> creators = new LinkedHashMap<>();
    creators.put("createBPUserTask", () -> userTask);
    creators.put("createBPLoopStandard", () -> stdLoop);

    VpWriteApiGateway gateway =
        buildGateway(Map.of("m_task", task), Map.of(), null, proxyFactory(creators));

    // Replace service+mi_parallel -> user+standard, compensation=false
    ElementDetailsDto updated =
        gateway.updateElement(
            "m_task",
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
                new BpmnElementSpec("user", null, "standard", null, null, null, false)));

    assertThat(deleteOrder).containsExactly("old_svc", "old_par", "old_mi");
    assertThat(taskState.taskType).isSameAs(userTask);
    assertThat(taskState.loopType).isSameAs(stdLoop);
    assertThat(taskState.compensation).isFalse();
    assertThat(updated.getBpmn()).isPresent();
    assertThat(updated.getBpmn().get().getTaskType()).contains("user");
    assertThat(updated.getBpmn().get().getLoopType()).contains("standard");
    assertThat(updated.getBpmn().get().getIsForCompensation()).contains(false);

    // Clear to none+none
    deleteOrder.clear();
    ElementDetailsDto cleared =
        gateway.updateElement(
            "m_task",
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
                new BpmnElementSpec("none", null, "none", null, null, null, null)));

    assertThat(deleteOrder).containsExactly("new_user", "new_std");
    assertThat(taskState.taskType).isNull();
    assertThat(taskState.loopType).isNull();
    assertThat(cleared.getBpmn()).isPresent();
    assertThat(cleared.getBpmn().get().getTaskType()).contains("none");
    assertThat(cleared.getBpmn().get().getLoopType()).contains("none");
  }

  @Test
  void createAndUpdateSubProcessCleansUpAdHocTypeAndTransactionWithoutOrphans() {
    List<String> deleteOrder = new ArrayList<>();
    SubProcessState spState = new SubProcessState("m_sp", null);
    IBPSubProcess sp = spState.asProxy();

    IBPEmbeddedSubProcess embedded =
        deletableElement(
            IBPEmbeddedSubProcess.class, "sub_emb", "BPEmbeddedSubProcess", deleteOrder);
    IBPIndependentSubProcess independent =
        deletableElement(
            IBPIndependentSubProcess.class, "sub_ind", "BPIndependentSubProcess", deleteOrder);
    IBPAdHocSubProcess adHoc =
        deletableElement(IBPAdHocSubProcess.class, "sub_adhoc", "BPAdHocSubProcess", deleteOrder);
    IBPTransaction tx =
        deletableElement(IBPTransaction.class, "sub_tx", "BPTransaction", deleteOrder);

    Map<String, Supplier<Object>> creators = new LinkedHashMap<>();
    creators.put("createBPSubProcess", () -> sp);
    creators.put("createBPEmbeddedSubProcess", () -> embedded);
    creators.put("createBPIndependentSubProcess", () -> independent);
    creators.put("createBPAdHocSubProcess", () -> adHoc);

    Map<String, IModelElement> byId = new LinkedHashMap<>();
    VpWriteApiGateway gateway = buildGateway(byId, Map.of(), null, proxyFactory(creators));

    ElementDetailsDto created =
        gateway.createElement(
            new CreateElementRequest(
                "SubProcess",
                "Fulfill",
                null,
                null,
                List.of(),
                null,
                null,
                null,
                new BpmnElementSpec(null, "embedded", "none", true, false, true, true)));
    byId.put("m_sp", sp);
    spState.transaction = tx; // Simulate VP attaching IBPTransaction when isTransaction=true

    assertThat(created.getBpmn()).isPresent();
    assertThat(created.getBpmn().get().getSubProcessType()).contains("embedded");
    assertThat(created.getBpmn().get().getAdHoc()).contains(true);
    assertThat(created.getBpmn().get().getIsTransaction()).contains(true);
    assertThat(created.getBpmn().get().getIsForCompensation()).contains(true);

    ElementDetailsDto updated =
        gateway.updateElement(
            "m_sp",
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
                new BpmnElementSpec(null, "independent", null, false, true, false, null)));

    assertThat(deleteOrder).containsExactly("sub_emb", "sub_adhoc", "sub_tx");
    assertThat(spState.subProcessType).isSameAs(independent);
    assertThat(spState.adHoc).isNull();
    assertThat(spState.transaction).isNull();
    assertThat(spState.triggeredByEvent).isTrue();
    assertThat(spState.isTransaction).isFalse();
    assertThat(spState.compensation).isTrue(); // unchanged
    assertThat(updated.getBpmn()).isPresent();
    assertThat(updated.getBpmn().get().getSubProcessType()).contains("independent");
    assertThat(updated.getBpmn().get().getAdHoc()).contains(false);
    assertThat(updated.getBpmn().get().getTriggeredByEvent()).contains(true);
    assertThat(updated.getBpmn().get().getIsTransaction()).contains(false);
  }

  @Test
  void addAndUpdateDiagramElementSupportsContainerPlacementCollapsedAndBlackBox() {
    SubProcessState spState = new SubProcessState("m_sp", null);
    IBPSubProcess sp = spState.asProxy();
    IBPPool pool = simpleElement(IBPPool.class, "m_pool", "BPPool");

    List<IShapeUIModel> laneChildren = new ArrayList<>();
    IShapeUIModel laneShape =
        proxy(
            IShapeUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "sh_lane";
              if ("getShapeType".equals(name)) return "BPLane";
              if ("addChild".equals(name)) {
                laneChildren.add((IShapeUIModel) args[0]);
                return true;
              }
              return defaultReturn(name);
            });

    AtomicBoolean expanded = new AtomicBoolean(true);
    AtomicReference<IDiagramElement> spParent = new AtomicReference<>();
    IBPSubProcessUIModel spShape =
        proxy(
            IBPSubProcessUIModel.class,
            (name, args) -> {
              switch (name) {
                case "getId":
                  return "sh_sp";
                case "getShapeType":
                  return "BPSubProcess";
                case "getModelElement":
                  return sp;
                case "getParent":
                  return spParent.get();
                case "isExpanded":
                  return expanded.get();
                case "setExpanded":
                  expanded.set((Boolean) args[0]);
                  return null;
                default:
                  return defaultReturn(name);
              }
            });

    AtomicInteger poolBlackBox = new AtomicInteger(IBPPoolUIModel.BLACK_BOX_NO);
    IBPPoolUIModel poolShape =
        proxy(
            IBPPoolUIModel.class,
            (name, args) -> {
              switch (name) {
                case "getId":
                  return "sh_pool";
                case "getShapeType":
                  return "BPPool";
                case "getModelElement":
                  return pool;
                case "getBlackBox":
                  return poolBlackBox.get();
                case "setBlackBox":
                  poolBlackBox.set((Integer) args[0]);
                  return null;
                default:
                  return defaultReturn(name);
              }
            });

    Map<String, IDiagramElement> shapesById = new LinkedHashMap<>();
    shapesById.put("sh_lane", laneShape);
    shapesById.put("sh_sp", spShape);
    shapesById.put("sh_pool", poolShape);

    IDiagramUIModel diagram =
        proxy(
            IDiagramUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "d_bpmn";
              if ("getDiagramElementById".equals(name)) return shapesById.get(args[0]);
              return defaultReturn(name);
            });

    DiagramManager diagramManager =
        proxy(
            DiagramManager.class,
            (name, args) -> {
              if ("createDiagramElement".equals(name)) {
                if (args[1] == sp) return spShape;
                if (args[1] == pool) return poolShape;
              }
              return defaultReturn(name);
            });

    VpWriteApiGateway gateway =
        buildGateway(
            Map.of("m_sp", sp, "m_pool", pool),
            Map.of("d_bpmn", diagram),
            diagramManager,
            proxyFactory(Map.of()));

    NodeDto addedSp =
        gateway.addDiagramNode(
            "d_bpmn", new AddDiagramNodeRequest("m_sp", 50, 60, 200, 120, "sh_lane", true, null));
    assertThat(laneChildren).containsExactly(spShape);
    assertThat(expanded.get()).isFalse();
    assertThat(addedSp.getParentId()).isEqualTo("sh_lane");
    assertThat(addedSp.getBpmn()).isPresent();
    assertThat(addedSp.getBpmn().get().getCollapsed()).contains(true);

    NodeDto addedPool =
        gateway.addDiagramNode(
            "d_bpmn", new AddDiagramNodeRequest("m_pool", 10, 10, 400, 150, null, null, true));
    assertThat(poolBlackBox.get()).isEqualTo(IBPPoolUIModel.BLACK_BOX_YES);
    assertThat(addedPool.getBpmn()).isPresent();
    assertThat(addedPool.getBpmn().get().getBlackBox()).contains(true);

    // Toggle collapsed=false and blackBox=false via updateDiagramElement without bounds
    NodeDto expandedSp =
        gateway.updateDiagramElement(
            "d_bpmn",
            "sh_sp",
            new UpdateDiagramElementRequest(null, null, null, null, false, null, false, null));
    assertThat(expanded.get()).isTrue();
    assertThat(expandedSp.getBpmn()).isPresent();
    assertThat(expandedSp.getBpmn().get().getCollapsed()).contains(false);

    NodeDto whiteBoxPool =
        gateway.updateDiagramElement(
            "d_bpmn",
            "sh_pool",
            new UpdateDiagramElementRequest(null, null, null, null, false, null, null, false));
    assertThat(poolBlackBox.get()).isEqualTo(IBPPoolUIModel.BLACK_BOX_NO);
    assertThat(whiteBoxPool.getBpmn()).isPresent();
    assertThat(whiteBoxPool.getBpmn().get().getBlackBox()).contains(false);
  }

  @Test
  void rejectsInvalidBpmnRequestsWith400And404() {
    IClass cls = simpleElement(IClass.class, "m_cls", "Class");
    TaskState taskState = new TaskState("m_task", null);
    IBPTask task = taskState.asProxy();
    IShapeUIModel taskShape =
        proxy(
            IShapeUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "sh_task";
              if ("getShapeType".equals(name)) return "BPTask";
              if ("getModelElement".equals(name)) return task;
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
    AtomicBoolean createdAnyShape = new AtomicBoolean(false);
    DiagramManager dm =
        proxy(
            DiagramManager.class,
            (name, args) -> {
              if ("createDiagramElement".equals(name)) {
                createdAnyShape.set(true);
                return taskShape;
              }
              return defaultReturn(name);
            });

    VpWriteApiGateway gateway =
        buildGateway(
            Map.of("m_cls", cls, "m_task", task),
            Map.of("d_bpmn", diagram),
            dm,
            proxyFactory(Map.of()));

    // BPLane without parentId -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("BPLane", "Orphan Lane", null, null, List.of())))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("parentId");

    // BPLane with incompatible parent -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("Lane", "Bad Lane", "m_cls", null, List.of())))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("BPPool or BPLane");

    // bpmn on BPPool -> 400 with view-property hint
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "BPPool",
                        "Pool",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        new BpmnElementSpec("service", null, null, null, null, null, null))))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("black_box");

    // bpmn on Class -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Class",
                        "Cls",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        new BpmnElementSpec("service", null, null, null, null, null, null))))
        .isInstanceOf(VpValidationException.class);

    // subProcessType on BPTask -> 400
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "BPTask",
                        "T",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        new BpmnElementSpec(null, "embedded", null, null, null, null, null))))
        .isInstanceOf(VpValidationException.class);

    // collapsed on BPTask in addDiagramNode -> 400 without creating shape
    assertThatThrownBy(
            () ->
                gateway.addDiagramNode(
                    "d_bpmn",
                    new AddDiagramNodeRequest("m_task", null, null, null, null, null, true, null)))
        .isInstanceOf(VpValidationException.class);
    assertThat(createdAnyShape.get()).isFalse();

    // blackBox on BPTask in updateDiagramElement -> 400
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "d_bpmn",
                    "sh_task",
                    new UpdateDiagramElementRequest(
                        null, null, null, null, false, null, null, true)))
        .isInstanceOf(VpValidationException.class);

    // missing parentDiagramElementId -> 404
    assertThatThrownBy(
            () ->
                gateway.addDiagramNode(
                    "d_bpmn",
                    new AddDiagramNodeRequest(
                        "m_task", null, null, null, null, "sh_missing", null, null)))
        .isInstanceOf(VpNotFoundException.class);
  }

  // --- Helpers ---

  private static VpWriteApiGateway buildGateway(
      Map<String, IModelElement> elementsById,
      Map<String, IDiagramUIModel> diagramsById,
      DiagramManager diagramManager,
      VpWriteApiGateway.ModelElementFactory factory) {
    IProjectTransaction tx = proxy(IProjectTransaction.class, (name, args) -> null);
    IProject project =
        proxy(
            IProject.class,
            (name, args) -> {
              if ("getModelElementById".equals(name)) return elementsById.get(args[0]);
              if ("getDiagramById".equals(name)) return diagramsById.get(args[0]);
              if ("startProjectTransaction".equals(name)) return tx;
              return defaultReturn(name);
            });
    ProjectManager pm =
        proxy(
            ProjectManager.class,
            (name, args) -> "getProject".equals(name) ? project : defaultReturn(name));
    EdtExecutor directEdt = new EdtExecutor();
    return new VpWriteApiGateway(
        directEdt, () -> pm, () -> diagramManager, () -> factory, new TextSanitizer());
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

  private static <T extends IModelElement> T simpleElement(
      Class<T> type, String id, String modelType) {
    return proxy(
        type,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("getModelType".equals(name)) return modelType;
          if ("getName".equals(name)) return "";
          return defaultReturn(name);
        });
  }

  private static <T extends IModelElement> T deletableElement(
      Class<T> type, String id, String modelType, List<String> deleteOrder) {
    return proxy(
        type,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("getModelType".equals(name)) return modelType;
          if ("delete".equals(name)) {
            deleteOrder.add(id);
            return true;
          }
          return defaultReturn(name);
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
              if ("toString".equals(method.getName())) return iface.getSimpleName() + "@proxy";
              if ("hashCode".equals(method.getName())) return System.identityHashCode(p);
              if ("equals".equals(method.getName())) return p == args[0];
              return handler.handle(method.getName(), args);
            });
  }

  private static Object defaultReturn(String methodName) {
    if (methodName.startsWith("is") || methodName.startsWith("has")) return false;
    if (methodName.startsWith("get")
        && (methodName.endsWith("X")
            || methodName.endsWith("Y")
            || methodName.endsWith("Width")
            || methodName.endsWith("Height"))) {
      return 0;
    }
    return null;
  }

  private static final class TaskState {
    final String id;
    final IModelElement parent;
    String name = "";
    IModelElement taskType;
    IModelElement loopType;
    boolean compensation;

    TaskState(String id, IModelElement parent) {
      this.id = id;
      this.parent = parent;
    }

    IBPTask asProxy() {
      return proxy(
          IBPTask.class,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "BPTask";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getParent":
                return parent;
              case "getTaskType":
                return taskType;
              case "setTaskType":
                taskType = (IModelElement) args[0];
                return null;
              case "getLoopType":
                return loopType;
              case "setLoopType":
                loopType = (IModelElement) args[0];
                return null;
              case "isCompensation":
                return compensation;
              case "setCompensation":
                compensation = (Boolean) args[0];
                return null;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class SubProcessState {
    final String id;
    final IModelElement parent;
    String name = "";
    IModelElement subProcessType;
    IModelElement loopType;
    IBPAdHocSubProcess adHoc;
    IBPTransaction transaction;
    boolean triggeredByEvent;
    boolean isTransaction;
    boolean compensation;

    SubProcessState(String id, IModelElement parent) {
      this.id = id;
      this.parent = parent;
    }

    IBPSubProcess asProxy() {
      return proxy(
          IBPSubProcess.class,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "BPSubProcess";
              case "getName":
                return name;
              case "setName":
                name = (String) args[0];
                return null;
              case "getParent":
                return parent;
              case "getSubProcessType":
                return subProcessType;
              case "setSubProcessType":
                subProcessType = (IModelElement) args[0];
                return null;
              case "getLoopType":
                return loopType;
              case "setLoopType":
                loopType = (IModelElement) args[0];
                return null;
              case "getAdHocSubProcess":
                return adHoc;
              case "setAdHocSubProcess":
                adHoc = (IBPAdHocSubProcess) args[0];
                return null;
              case "getTransaction":
                return transaction;
              case "setTransaction":
                transaction = (IBPTransaction) args[0];
                return null;
              case "isTriggeredByEvent":
                return triggeredByEvent;
              case "setTriggeredByEvent":
                triggeredByEvent = (Boolean) args[0];
                return null;
              case "isTransaction":
                return isTransaction;
              case "setIsTransaction":
                isTransaction = (Boolean) args[0];
                return null;
              case "isCompensation":
                return compensation;
              case "setCompensation":
                compensation = (Boolean) args[0];
                return null;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class LoopMiState {
    final String id;
    final List<String> deleteOrder;
    IModelElement ordering;

    LoopMiState(String id) {
      this(id, null);
    }

    LoopMiState(String id, List<String> deleteOrder) {
      this.id = id;
      this.deleteOrder = deleteOrder;
    }

    IBPLoopMultiInstance asProxy() {
      return proxy(
          IBPLoopMultiInstance.class,
          (m, args) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "BPLoopMultiInstance";
              case "getOrdering":
                return ordering;
              case "setOrdering":
                ordering = (IModelElement) args[0];
                return null;
              case "delete":
                if (deleteOrder != null) deleteOrder.add(id);
                return true;
              default:
                return defaultReturn(m);
            }
          });
    }
  }
}
