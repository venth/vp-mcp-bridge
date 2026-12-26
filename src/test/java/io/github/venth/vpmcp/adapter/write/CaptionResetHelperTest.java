package io.github.venth.vpmcp.adapter.write;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPLaneUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRequirement;
import io.github.venth.vpmcp.adapter.ActivityDetailExtractor;
import io.github.venth.vpmcp.adapter.BpmnDetailExtractor;
import io.github.venth.vpmcp.adapter.ComponentDetailExtractor;
import io.github.venth.vpmcp.adapter.DeploymentDetailExtractor;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.adapter.ModelLabelResolver;
import io.github.venth.vpmcp.adapter.RequirementDetailExtractor;
import io.github.venth.vpmcp.adapter.SemanticDetailExtractor;
import io.github.venth.vpmcp.adapter.StateMachineDetailExtractor;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CaptionResetHelperTest {

  @Test
  void resetsCaptionAndRequestFlagsOnStandardShapeAndConnector() {
    List<String> shapeCalls = new ArrayList<>();
    IShapeUIModel shape = recordingElement(IShapeUIModel.class, "sh-1", "BPTask", null, shapeCalls);

    CaptionResetHelper.resetCaption(shape);

    assertThat(shapeCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");

    List<String> connCalls = new ArrayList<>();
    IConnectorUIModel connector =
        recordingElement(IConnectorUIModel.class, "conn-1", "BPSequenceFlow", null, connCalls);

    CaptionResetHelper.resetCaption(connector);

    assertThat(connCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");
  }

  @Test
  void skipsBpmnPoolAndLaneShapesToPreserveVerticalHeaders() {
    List<String> poolCalls = new ArrayList<>();
    IBPPoolUIModel pool =
        recordingElement(IBPPoolUIModel.class, "pool-1", "BPPool", null, poolCalls);

    List<String> laneCalls = new ArrayList<>();
    IBPLaneUIModel lane =
        recordingElement(IBPLaneUIModel.class, "lane-1", "BPLane", null, laneCalls);

    CaptionResetHelper.resetCaption(pool);
    CaptionResetHelper.resetCaption(lane);
    CaptionResetHelper.resetCaption(null);

    assertThat(poolCalls).isEmpty();
    assertThat(laneCalls).isEmpty();
  }

  @Test
  void resetsCaptionsForAllNonPoolLaneViewsOfModelElement() {
    List<String> view1Calls = new ArrayList<>();
    List<String> poolCalls = new ArrayList<>();
    IDiagramElement view1 =
        recordingElement(IShapeUIModel.class, "sh-1", "BPTask", null, view1Calls);
    IDiagramElement poolView =
        recordingElement(IBPPoolUIModel.class, "sh-pool", "BPPool", null, poolCalls);

    IModelElement model =
        modelProxy(
            IBPTask.class,
            "el-1",
            "Task A",
            "BPTask",
            new IDiagramElement[] {view1, null, poolView});

    CaptionResetHelper.resetCaptionsForModelElement(model);
    CaptionResetHelper.resetCaptionsForModelElement(null);

    assertThat(view1Calls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");
    assertThat(poolCalls).isEmpty();
  }

  @Test
  void resetsCaptionsOnDiagramSkipsPoolAndLane() {
    List<String> taskCalls = new ArrayList<>();
    List<String> flowCalls = new ArrayList<>();
    List<String> poolCalls = new ArrayList<>();
    IDiagramElement taskShape =
        recordingElement(IShapeUIModel.class, "sh-1", "BPTask", null, taskCalls);
    IDiagramElement flowConn =
        recordingElement(IConnectorUIModel.class, "conn-1", "BPSequenceFlow", null, flowCalls);
    IDiagramElement poolShape =
        recordingElement(IBPPoolUIModel.class, "sh-pool", "BPPool", null, poolCalls);

    IDiagramUIModel diagram =
        diagramProxy("diag-1", "BusinessProcessDiagram", List.of(taskShape, flowConn, poolShape));

    CaptionResetHelper.resetCaptionsOnDiagram(diagram);
    CaptionResetHelper.resetCaptionsOnDiagram(null);

    assertThat(taskCalls).hasSize(4);
    assertThat(flowCalls).hasSize(4);
    assertThat(poolCalls).isEmpty();
  }

  @Test
  void addDiagramNodeResetsCaptionAppliesRequirementMinHeightAndSkipsPool() {
    TextSanitizer sanitizer = new TextSanitizer();
    VpWriteSupport support = new VpWriteSupport(sanitizer);
    VpWriteDtoAssembler assembler = newDtoAssembler(sanitizer, support);

    IRequirement reqModel =
        modelProxy(IRequirement.class, "req-1", "MFA Req", "Requirement", new IDiagramElement[0]);
    IBPPool poolModel =
        modelProxy(IBPPool.class, "pool-1", "Main Pool", "BPPool", new IDiagramElement[0]);

    List<String> reqShapeCalls = new ArrayList<>();
    int[] reqBounds = new int[] {0, 0, 180, 120};
    IShapeUIModel reqShape =
        boundsRecordingShape(
            IShapeUIModel.class, "sh-req", "Requirement", reqModel, reqShapeCalls, reqBounds);

    List<String> poolShapeCalls = new ArrayList<>();
    int[] poolBounds = new int[] {0, 0, 400, 200};
    IBPPoolUIModel poolShape =
        boundsRecordingShape(
            IBPPoolUIModel.class, "sh-pool", "BPPool", poolModel, poolShapeCalls, poolBounds);

    IDiagramUIModel diagram = diagramProxy("diag-1", "RequirementDiagram", List.of());
    IProject project =
        projectProxy(Map.of("diag-1", diagram), Map.of("req-1", reqModel, "pool-1", poolModel));
    DiagramManager diagramManager =
        diagramManagerProxy(Map.of("req-1", reqShape, "pool-1", poolShape), null);

    DiagramNodeWriteDelegate delegate =
        new DiagramNodeWriteDelegate(
            new EdtExecutor(), () -> project, () -> diagramManager, support, assembler);

    // Omitting height on Requirement enforces >= 240px default height and resets caption
    NodeDto reqNode =
        delegate.addDiagramNode(
            "diag-1", new AddDiagramNodeRequest("req-1", 50, 60, 260, null, null, null, null));
    assertThat(reqNode.getBounds().orElseThrow().getHeight()).isEqualTo(240);
    assertThat(reqBounds[3]).isEqualTo(240);
    assertThat(reqShapeCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");

    // Explicit height on Requirement is respected verbatim
    reqShapeCalls.clear();
    NodeDto customHeightNode =
        delegate.addDiagramNode(
            "diag-1", new AddDiagramNodeRequest("req-1", 50, 60, 260, 310, null, null, null));
    assertThat(customHeightNode.getBounds().orElseThrow().getHeight()).isEqualTo(310);
    assertThat(reqBounds[3]).isEqualTo(310);

    // Pool shape skips caption reset to preserve vertical header
    delegate.addDiagramNode(
        "diag-1", new AddDiagramNodeRequest("pool-1", 10, 10, 600, 300, null, null, null));
    assertThat(poolShapeCalls).isEmpty();
  }

  @Test
  void updateDiagramElementResetsCaptionOnUpdatedShape() {
    TextSanitizer sanitizer = new TextSanitizer();
    VpWriteSupport support = new VpWriteSupport(sanitizer);
    VpWriteDtoAssembler assembler = newDtoAssembler(sanitizer, support);

    IBPTask taskModel =
        modelProxy(IBPTask.class, "el-1", "Review Order", "BPTask", new IDiagramElement[0]);
    List<String> shapeCalls = new ArrayList<>();
    int[] bounds = new int[] {10, 20, 140, 60};
    IShapeUIModel shape =
        boundsRecordingShape(IShapeUIModel.class, "sh-1", "BPTask", taskModel, shapeCalls, bounds);

    IDiagramUIModel diagram = diagramProxy("diag-1", "BusinessProcessDiagram", List.of(shape));
    IProject project = projectProxy(Map.of("diag-1", diagram), Map.of("el-1", taskModel));
    DiagramManager diagramManager = diagramManagerProxy(Map.of(), null);

    DiagramNodeWriteDelegate delegate =
        new DiagramNodeWriteDelegate(
            new EdtExecutor(), () -> project, () -> diagramManager, support, assembler);

    delegate.updateDiagramElement(
        "diag-1", "sh-1", UpdateDiagramElementRequest.boundsOnly(100, 120, 180, 80));

    assertThat(shapeCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");
  }

  @Test
  void createRelationshipResetsCaptionOnCreatedConnector() {
    TextSanitizer sanitizer = new TextSanitizer();
    VpWriteSupport support = new VpWriteSupport(sanitizer);
    VpWriteDtoAssembler assembler = newDtoAssembler(sanitizer, support);
    BpmnWriteValidator bpmnWriteValidator = new BpmnWriteValidator(support);

    IBPTask fromTask =
        modelProxy(IBPTask.class, "el-1", "Task 1", "BPTask", new IDiagramElement[0]);
    IBPTask toTask = modelProxy(IBPTask.class, "el-2", "Task 2", "BPTask", new IDiagramElement[0]);
    IShapeUIModel fromShape =
        recordingElement(IShapeUIModel.class, "sh-1", "BPTask", fromTask, new ArrayList<>());
    IShapeUIModel toShape =
        recordingElement(IShapeUIModel.class, "sh-2", "BPTask", toTask, new ArrayList<>());

    List<String> connectorCalls = new ArrayList<>();
    IConnectorUIModel connector =
        recordingElement(IConnectorUIModel.class, "conn-1", "BPSequenceFlow", null, connectorCalls);

    IDiagramUIModel diagram =
        diagramProxy("diag-1", "BusinessProcessDiagram", List.of(fromShape, toShape));
    IProject project =
        projectProxy(Map.of("diag-1", diagram), Map.of("el-1", fromTask, "el-2", toTask));
    DiagramManager diagramManager = diagramManagerProxy(Map.of(), connector);

    IBPSequenceFlow flowRel =
        simpleRelationshipProxy(IBPSequenceFlow.class, "rel-1", "BPSequenceFlow");
    VpModelElementFactory factory =
        (VpModelElementFactory)
            Proxy.newProxyInstance(
                VpModelElementFactory.class.getClassLoader(),
                new Class<?>[] {VpModelElementFactory.class},
                (p, m, a) -> {
                  if ("createBPSequenceFlow".equals(m.getName())) {
                    return flowRel;
                  }
                  return defaultValue(m.getReturnType());
                });

    RelationshipWriteDelegate delegate =
        new RelationshipWriteDelegate(
            new EdtExecutor(),
            () -> project,
            () -> diagramManager,
            () -> factory,
            support,
            assembler,
            bpmnWriteValidator);

    delegate.createRelationship(
        new CreateRelationshipRequest(
            "BPSequenceFlow", "el-1", "el-2", "Yes", null, List.of(), "diag-1", "sh-1", "sh-2"));

    assertThat(connectorCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");
  }

  @Test
  void updateElementResetsCaptionsOnlyWhenNameChanges() {
    TextSanitizer sanitizer = new TextSanitizer();
    VpWriteSupport support = new VpWriteSupport(sanitizer);
    VpWriteDtoAssembler assembler = newDtoAssembler(sanitizer, support);
    ModelLabelResolver labelResolver = new ModelLabelResolver();

    List<String> viewCalls = new ArrayList<>();
    IDiagramElement view = recordingElement(IShapeUIModel.class, "sh-1", "BPTask", null, viewCalls);
    IBPTask task =
        modelProxy(IBPTask.class, "el-1", "Old Name", "BPTask", new IDiagramElement[] {view});

    IProject project = projectProxy(Map.of(), Map.of("el-1", task));
    ElementWriteDelegate delegate =
        new ElementWriteDelegate(
            new EdtExecutor(),
            () -> project,
            () -> null,
            support,
            assembler,
            labelResolver,
            new BpmnWriteValidator(support),
            new ActivityStateWriteDelegate(support),
            new ComponentDeploymentWriteDelegate(support),
            new RequirementWriteDelegate(support),
            new RichUmlWriteDelegate(support));

    // Documentation-only update does not reset captions
    delegate.updateElement(
        "el-1",
        new UpdateElementRequest(null, "Updated doc", List.of(), List.of(), Map.of(), List.of()));
    assertThat(viewCalls).isEmpty();

    // Name update resets captions on all existing diagram views
    delegate.updateElement(
        "el-1",
        new UpdateElementRequest("New Name", null, List.of(), List.of(), Map.of(), List.of()));
    assertThat(viewCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");
  }

  @Test
  void updateElementResetsCaptionsOnceForStereotypesAndBaseClassifierUpdates() {
    TextSanitizer sanitizer = new TextSanitizer();
    VpWriteSupport support = new VpWriteSupport(sanitizer);
    VpWriteDtoAssembler assembler = newDtoAssembler(sanitizer, support);
    ModelLabelResolver labelResolver = new ModelLabelResolver();

    List<String> lifelineViewCalls = new ArrayList<>();
    IDiagramElement lifelineView =
        recordingElement(
            IShapeUIModel.class, "sh-ll", "InteractionLifeLine", null, lifelineViewCalls);
    IInteractionLifeLine lifeline =
        modelProxy(
            IInteractionLifeLine.class,
            "ll-1",
            "orderService",
            "InteractionLifeLine",
            new IDiagramElement[] {lifelineView});
    IClass classifier =
        modelProxy(IClass.class, "cls-1", "OrderService", "Class", new IDiagramElement[0]);

    IProject project = projectProxy(Map.of(), Map.of("ll-1", lifeline, "cls-1", classifier));
    ElementWriteDelegate delegate =
        new ElementWriteDelegate(
            new EdtExecutor(),
            () -> project,
            () -> null,
            support,
            assembler,
            labelResolver,
            new BpmnWriteValidator(support),
            new ActivityStateWriteDelegate(support),
            new ComponentDeploymentWriteDelegate(support),
            new RequirementWriteDelegate(support),
            new RichUmlWriteDelegate(support));

    // Stereotype-only addition resets captions once
    delegate.updateElement(
        "ll-1",
        new UpdateElementRequest(null, null, List.of("service"), List.of(), Map.of(), List.of()));
    assertThat(lifelineViewCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");

    // Adding an already-present stereotype is a no-op and does not reset captions
    lifelineViewCalls.clear();
    delegate.updateElement(
        "ll-1",
        new UpdateElementRequest(null, null, List.of("service"), List.of(), Map.of(), List.of()));
    assertThat(lifelineViewCalls).isEmpty();

    // Stereotype-only removal resets captions once
    delegate.updateElement(
        "ll-1",
        new UpdateElementRequest(null, null, List.of(), List.of("service"), Map.of(), List.of()));
    assertThat(lifelineViewCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");

    // baseClassifierId-only update resets captions once
    lifelineViewCalls.clear();
    delegate.updateElement(
        "ll-1",
        new UpdateElementRequest(
            null, null, List.of(), List.of(), Map.of(), List.of(), null, null, "cls-1"));
    assertThat(lifelineViewCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");

    // Combined name + stereotype + baseClassifierId update resets captions only once
    lifelineViewCalls.clear();
    delegate.updateElement(
        "ll-1",
        new UpdateElementRequest(
            "renamedLifeline",
            null,
            List.of("boundary"),
            List.of(),
            Map.of(),
            List.of(),
            null,
            null,
            ""));
    assertThat(lifelineViewCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");
  }

  @Test
  void layoutDiagramResetsCaptionsAfterLayoutAndSkipsPool() {
    TextSanitizer sanitizer = new TextSanitizer();
    VpWriteSupport support = new VpWriteSupport(sanitizer);

    List<String> taskCalls = new ArrayList<>();
    List<String> poolCalls = new ArrayList<>();
    IShapeUIModel taskShape =
        recordingElement(IShapeUIModel.class, "sh-1", "BPTask", null, taskCalls);
    IBPPoolUIModel poolShape =
        recordingElement(IBPPoolUIModel.class, "sh-pool", "BPPool", null, poolCalls);

    IDiagramUIModel diagram =
        diagramProxy("diag-1", "BusinessProcessDiagram", List.of(taskShape, poolShape));
    IProject project = projectProxy(Map.of("diag-1", diagram), Map.of());
    DiagramManager diagramManager = diagramManagerProxy(Map.of(), null);

    DiagramWriteDelegate delegate =
        new DiagramWriteDelegate(new EdtExecutor(), () -> project, () -> diagramManager, support);

    delegate.layoutDiagram("diag-1", new LayoutDiagramRequest("auto", null));

    assertThat(taskCalls)
        .containsExactly(
            "resetCaption",
            "resetCaptionSize",
            "setRequestResetCaption(true)",
            "setRequestResetCaptionSize(true)");
    assertThat(poolCalls).isEmpty();
  }

  private static VpWriteDtoAssembler newDtoAssembler(
      TextSanitizer sanitizer, VpWriteSupport support) {
    return new VpWriteDtoAssembler(
        support,
        new ModelLabelResolver(),
        new SemanticDetailExtractor(sanitizer),
        new BpmnDetailExtractor(sanitizer),
        new ActivityDetailExtractor(sanitizer),
        new StateMachineDetailExtractor(sanitizer),
        new ComponentDetailExtractor(sanitizer),
        new DeploymentDetailExtractor(sanitizer),
        new RequirementDetailExtractor(sanitizer));
  }

  @SuppressWarnings("unchecked")
  private static <T extends IDiagramElement> T recordingElement(
      Class<T> iface, String id, String shapeType, IModelElement model, List<String> calls) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getShapeType":
                  return shapeType;
                case "getModelElement":
                  return model;
                case "resetCaption":
                  calls.add("resetCaption");
                  return null;
                case "resetCaptionSize":
                  calls.add("resetCaptionSize");
                  return null;
                case "setRequestResetCaption":
                  calls.add("setRequestResetCaption(" + a[0] + ")");
                  return null;
                case "setRequestResetCaptionSize":
                  calls.add("setRequestResetCaptionSize(" + a[0] + ")");
                  return null;
                case "toChildArray":
                  return new IShapeUIModel[0];
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  @SuppressWarnings("unchecked")
  private static <T extends IShapeUIModel> T boundsRecordingShape(
      Class<T> iface,
      String id,
      String shapeType,
      IModelElement model,
      List<String> calls,
      int[] bounds) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getShapeType":
                  return shapeType;
                case "getModelElement":
                  return model;
                case "getX":
                  return bounds[0];
                case "getY":
                  return bounds[1];
                case "getWidth":
                  return bounds[2];
                case "getHeight":
                  return bounds[3];
                case "setBounds":
                  bounds[0] = (Integer) a[0];
                  bounds[1] = (Integer) a[1];
                  bounds[2] = (Integer) a[2];
                  bounds[3] = (Integer) a[3];
                  return null;
                case "resetCaption":
                  calls.add("resetCaption");
                  return null;
                case "resetCaptionSize":
                  calls.add("resetCaptionSize");
                  return null;
                case "setRequestResetCaption":
                  calls.add("setRequestResetCaption(" + a[0] + ")");
                  return null;
                case "setRequestResetCaptionSize":
                  calls.add("setRequestResetCaptionSize(" + a[0] + ")");
                  return null;
                case "toChildArray":
                  return new IShapeUIModel[0];
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  @SuppressWarnings("unchecked")
  private static <T extends IModelElement> T modelProxy(
      Class<T> iface, String id, String initialName, String modelType, IDiagramElement[] views) {
    String[] nameHolder = new String[] {initialName};
    Set<String> stereotypes = new LinkedHashSet<>();
    Object[] baseClassifier = new Object[1];
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return nameHolder[0];
                case "setName":
                  nameHolder[0] = (String) a[0];
                  return null;
                case "getModelType":
                  return modelType;
                case "getDiagramElements":
                  return views;
                case "hasStereotype":
                  return stereotypes.contains(a[0]);
                case "addStereotype":
                  stereotypes.add((String) a[0]);
                  return null;
                case "removeStereotype":
                  stereotypes.remove(a[0]);
                  return null;
                case "setBaseClassifier":
                  baseClassifier[0] = a[0];
                  return null;
                case "getBaseClassifier":
                  return baseClassifier[0] instanceof String ? baseClassifier[0] : null;
                case "getBaseClassifierAsModel":
                  return baseClassifier[0] instanceof IModelElement ? baseClassifier[0] : null;
                case "toChildArray":
                  return new IModelElement[0];
                case "toStereotypeModelArray":
                  return new com.vp.plugin.model.IStereotype[0];
                case "toSubDiagramArray":
                  return new IDiagramUIModel[0];
                case "toFromRelationshipArray":
                case "toToRelationshipArray":
                  return new com.vp.plugin.model.ISimpleRelationship[0];
                case "toFromRelationshipEndArray":
                case "toToRelationshipEndArray":
                  return new com.vp.plugin.model.IRelationshipEnd[0];
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  @SuppressWarnings("unchecked")
  private static <T extends com.vp.plugin.model.ISimpleRelationship> T simpleRelationshipProxy(
      Class<T> iface, String id, String modelType) {
    IModelElement[] endpoints = new IModelElement[2];
    String[] name = new String[] {""};
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getModelType":
                  return modelType;
                case "getName":
                  return name[0];
                case "setName":
                  name[0] = (String) a[0];
                  return null;
                case "setFrom":
                  endpoints[0] = (IModelElement) a[0];
                  return null;
                case "setTo":
                  endpoints[1] = (IModelElement) a[0];
                  return null;
                case "getFrom":
                  return endpoints[0];
                case "getTo":
                  return endpoints[1];
                case "toStereotypeModelArray":
                  return new com.vp.plugin.model.IStereotype[0];
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  private static IDiagramUIModel diagramProxy(
      String id, String type, List<IDiagramElement> elements) {
    Map<String, IDiagramElement> byId = new LinkedHashMap<>();
    List<IShapeUIModel> shapes = new ArrayList<>();
    for (IDiagramElement el : elements) {
      byId.put(el.getId(), el);
      if (el instanceof IShapeUIModel) {
        shapes.add((IShapeUIModel) el);
      }
    }
    return (IDiagramUIModel)
        Proxy.newProxyInstance(
            IDiagramUIModel.class.getClassLoader(),
            new Class<?>[] {IDiagramUIModel.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getType":
                  return type;
                case "getDiagramElementById":
                  return byId.get(a[0]);
                case "toDiagramElementArray":
                  return elements.toArray(new IDiagramElement[0]);
                case "toShapeUIModelArray":
                  return shapes.toArray(new IShapeUIModel[0]);
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  private static IProject projectProxy(
      Map<String, IDiagramUIModel> diagrams, Map<String, IModelElement> elements) {
    IProjectTransaction tx =
        (IProjectTransaction)
            Proxy.newProxyInstance(
                IProjectTransaction.class.getClassLoader(),
                new Class<?>[] {IProjectTransaction.class},
                (p, m, a) -> null);
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "startProjectTransaction":
                  return tx;
                case "getDiagramById":
                  return diagrams.get(a[0]);
                case "getModelElementById":
                  return elements.get(a[0]);
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  private static DiagramManager diagramManagerProxy(
      Map<String, IShapeUIModel> createdShapesByModelId, IConnectorUIModel createdConnector) {
    return (DiagramManager)
        Proxy.newProxyInstance(
            DiagramManager.class.getClassLoader(),
            new Class<?>[] {DiagramManager.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "createDiagramElement":
                  IModelElement model = (IModelElement) a[1];
                  return model != null ? createdShapesByModelId.get(model.getId()) : null;
                case "createConnector":
                  return createdConnector;
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  private static Object defaultValue(Class<?> returnType) {
    if (returnType == boolean.class) {
      return false;
    }
    if (returnType == int.class) {
      return 0;
    }
    if (returnType == long.class) {
      return 0L;
    }
    if (returnType == double.class) {
      return 0.0;
    }
    if (returnType == float.class) {
      return 0.0f;
    }
    return null;
  }
}
