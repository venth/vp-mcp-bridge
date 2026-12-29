package io.github.venth.vpmcp.adapter.snapshot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAssociationEnd;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IExtend;
import com.vp.plugin.model.IExtensionPoint;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.property.IModelProperty;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramEdgeDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramNodeDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotElementDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotRelationshipDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotWireDto;
import io.github.venth.vpmcp.ports.VpSnapshotLimitExceededException;
import java.awt.Point;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SnapshotExportServiceTest {

  private static final Set<String> FORBIDDEN_GEOMETRY_KEYS =
      Set.of("bounds", "x", "y", "width", "height", "points", "fontSize", "color");

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldExportRelationshipsStereotypesExtendDetailsNoiseFilteringAndZeroGeometry() {
    IModelElement projFormat = basicElement("pf1", "ProjectFormat", "Format", null);
    IModelElement styleContainer = basicElement("sc1", "StyleSetContainer", "Styles", null);
    IModelElement actionType = basicElement("at1", "ActionTypeCall", "Call", null);
    IModelElement constraint = basicElement("ce1", "ConstraintElement", "G", null);
    IModelElement region = basicElement("reg1", "Region", "R", null);

    IPackage rootPkg = pkg("pkg-root", "app", null);
    IModelElement stateInRegion = basicElement("st1", "State2", "Active", region);
    setParent(region, rootPkg);
    IModelElement bpGateway = basicElement("gw1", "BPGateway", "Split", rootPkg);
    IModelElement bpGatewaySub = basicElement("gws1", "BPGatewayDataBasedXOR", "", bpGateway);

    IClass orderCls = simpleClass("cls-order", "Order", rootPkg, null, null);
    IClass customerCls = simpleClass("cls-cust", "Customer", rootPkg, null, null);
    IModelElement unrelatedSibling = basicElement("cls-sib", "Class", "Unrelated", rootPkg);

    IStereotype stereoZ = stereotype("zeta");
    IStereotype stereoA = stereotype("alpha");
    IAssociationEnd fromEnd =
        assocEnd("orders", "0..*", IAssociationEnd.AGGREGATION_KIND_COMPOSITED, 2);
    IAssociationEnd toEnd = assocEnd("customer", "1", IAssociationEnd.AGGREGATION_KIND_NONE, 0);
    IAssociation assoc =
        association(
            "rel-assoc",
            "places",
            orderCls,
            customerCls,
            fromEnd,
            toEnd,
            true,
            new IStereotype[] {stereoZ, stereoA});

    IExtensionPoint ep = extensionPoint("ep-1", "AfterValidation", orderCls);
    IExtend extendRel =
        extendRel("rel-ext", "optional", customerCls, orderCls, "hasCoupon == true", ep);

    IBPPool poolModel =
        proxy(
            IBPPool.class, Map.of("getId", "pool-1", "getModelType", "BPPool", "getName", "Bank"));
    IBPPoolUIModel poolShape = poolShape("sh-pool", poolModel, IBPPoolUIModel.BLACK_BOX_YES);
    IBPSubProcess spModel =
        proxy(
            IBPSubProcess.class,
            Map.of("getId", "sp-1", "getModelType", "BPSubProcess", "getName", "Pay"));
    IBPSubProcessUIModel spShape = subProcessShape("sh-sp", spModel, false);

    IConnectorUIModel assocConn =
        connector("c-assoc", assoc, poolShape, spShape, new Point[] {new Point(10, 20)});
    IDiagramUIModel diag =
        diagram(
            "diag-1",
            IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM,
            "Flow",
            new IShapeUIModel[] {poolShape, spShape},
            new IConnectorUIModel[] {assocConn});

    IProject project =
        project(
            "CleanProject",
            List.of(
                projFormat,
                styleContainer,
                actionType,
                constraint,
                region,
                rootPkg,
                stateInRegion,
                bpGateway,
                bpGatewaySub,
                orderCls,
                customerCls,
                unrelatedSibling,
                assoc,
                extendRel,
                ep,
                poolModel,
                spModel),
            List.of(diag));

    SnapshotExportService service = serviceFor(project, 1000, 1000, 100);
    SnapshotWireDto wire = service.exportProjectSnapshot(true, true);

    assertThat(wire.getWireVersion()).isEqualTo(SnapshotWireDto.WIRE_VERSION);
    assertThat(wire.getScope().getKind()).isEqualTo("project");
    assertThat(wire.getScope().getRootDiagramId()).isNull();
    assertThat(wire.getMetadata().getProjectName()).isEqualTo("CleanProject");
    assertThat(wire.getMetadata().getVpVersion()).isEqualTo("18.1");
    assertThat(wire.getArtifacts()).isEmpty();

    List<String> elementIds =
        wire.getElements().stream().map(SnapshotElementDto::getId).collect(Collectors.toList());
    assertThat(elementIds)
        .contains("pkg-root", "cls-order", "cls-cust", "st1", "gw1", "pool-1", "sp-1")
        .doesNotContain("pf1", "sc1", "at1", "ce1", "reg1", "gws1", "ep-1", "rel-assoc", "rel-ext");

    SnapshotElementDto stateDto =
        wire.getElements().stream().filter(e -> "st1".equals(e.getId())).findFirst().orElseThrow();
    assertThat(stateDto.getParentId()).isEqualTo("pkg-root");

    SnapshotRelationshipDto assocDto =
        wire.getRelationships().stream()
            .filter(r -> "rel-assoc".equals(r.getId()))
            .findFirst()
            .orElseThrow();
    assertThat(assocDto.getStereotypes()).containsExactly("alpha", "zeta");
    assertThat(assocDto.getIsDerived()).isTrue();
    assertThat(assocDto.getFromEnd().getAggregationKind()).isEqualTo("composite");
    assertThat(assocDto.getToEnd().getNavigable()).isTrue();

    SnapshotRelationshipDto extDto =
        wire.getRelationships().stream()
            .filter(r -> "rel-ext".equals(r.getId()))
            .findFirst()
            .orElseThrow();
    assertThat(extDto.getExtend()).isNotNull();
    assertThat(extDto.getExtend().getCondition()).isEqualTo("hasCoupon == true");
    assertThat(extDto.getExtend().getExtensionPointName()).isEqualTo("AfterValidation");

    SnapshotDiagramDto diagDto = wire.getDiagrams().get(0);
    SnapshotDiagramNodeDto poolNode =
        diagDto.getNodes().stream()
            .filter(n -> "sh-pool".equals(n.getNodeId()))
            .findFirst()
            .orElseThrow();
    assertThat(poolNode.getBlackBox()).isTrue();
    SnapshotDiagramNodeDto spNode =
        diagDto.getNodes().stream()
            .filter(n -> "sh-sp".equals(n.getNodeId()))
            .findFirst()
            .orElseThrow();
    assertThat(spNode.getCollapsed()).isTrue();
    assertThat(diagDto.getEdges().get(0).getStereotypes()).containsExactly("alpha", "zeta");

    // Verify serialized JSON contains zero geometry keys and clean metadata
    String json = new Gson().toJson(wire);
    JsonObject root = JsonParser.parseString(json).getAsJsonObject();
    assertNoForbiddenKeys(root);
    assertThat(root.getAsJsonObject("metadata").keySet())
        .containsExactlyInAnyOrder("projectName", "vpVersion", "pluginVersion");
    assertThat(root.getAsJsonObject("artifacts").size()).isZero();
  }

  @Test
  void shouldNotTruncatePastFiftyAndShouldThrowWhenSafetyCeilingExceeded() {
    List<ITaggedValue> taggedValues = new ArrayList<>();
    for (int i = 0; i < 65; i++) {
      taggedValues.add(stringTaggedValue("tag" + i, "val" + i));
    }
    ITaggedValueContainer tvContainer =
        proxy(
            ITaggedValueContainer.class,
            Map.of("toTaggedValueArray", taggedValues.toArray(new ITaggedValue[0])));

    List<IAttribute> attrs = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      attrs.add(attribute("attr-" + i, "field" + i));
    }
    IClass bigClass =
        simpleClass("cls-big", "Big", null, tvContainer, attrs.toArray(new IAttribute[0]));

    List<IModelElement> all = new ArrayList<>();
    all.add(bigClass);
    for (int i = 0; i < 60; i++) {
      IModelElement target = basicElement("t-" + i, "Class", "Target" + i, null);
      all.add(target);
      all.add(simpleRel("r-" + i, "Dependency", "dep" + i, bigClass, target));
    }

    IProject project = project("Large", all, List.of());
    SnapshotExportService service = serviceFor(project, 1000, 1000, 100);
    SnapshotWireDto wire = service.exportProjectSnapshot(true, true);

    SnapshotElementDto bigDto =
        wire.getElements().stream()
            .filter(e -> "cls-big".equals(e.getId()))
            .findFirst()
            .orElseThrow();
    assertThat(bigDto.getTaggedValues()).hasSize(65);
    assertThat(bigDto.getAttributes()).hasSize(60);
    assertThat(wire.getRelationships()).hasSize(60);

    // Safety ceilings fail loudly with VpSnapshotLimitExceededException
    assertThatThrownBy(() -> serviceFor(project, 5, 1000, 100).exportProjectSnapshot(true, true))
        .isInstanceOf(VpSnapshotLimitExceededException.class)
        .hasMessageContaining("element");
    assertThatThrownBy(() -> serviceFor(project, 1000, 5, 100).exportProjectSnapshot(true, true))
        .isInstanceOf(VpSnapshotLimitExceededException.class)
        .hasMessageContaining("relationship");
    IDiagramUIModel d1 =
        diagram("d1", "ClassDiagram", "A", new IShapeUIModel[0], new IConnectorUIModel[0]);
    IDiagramUIModel d2 =
        diagram("d2", "ClassDiagram", "B", new IShapeUIModel[0], new IConnectorUIModel[0]);
    IProject twoDiagProj = project("DiagLimit", List.of(), List.of(d1, d2));
    assertThatThrownBy(() -> serviceFor(twoDiagProj, 100, 100, 1).exportProjectSnapshot(true, true))
        .isInstanceOf(VpSnapshotLimitExceededException.class)
        .hasMessageContaining("diagram");
  }

  @Test
  void shouldTieBreakInteractionMessagesSemanticallyIndependentOfEdgeId() {
    IInteractionActor actor =
        proxy(
            IInteractionActor.class,
            Map.of("getId", "a1", "getModelType", "InteractionActor", "getName", "User"));
    IInteractionLifeLine ll =
        proxy(
            IInteractionLifeLine.class,
            Map.of("getId", "l1", "getModelType", "InteractionLifeLine", "getName", "Svc"));
    IShapeUIModel actorShape = shape("sh-actor", "InteractionActor", actor, null);
    IShapeUIModel llShape = shape("sh-ll", "InteractionLifeLine", ll, null);
    IShapeUIModel modelLessAct = shape("sh-act", "Activation", null, null);

    IMessage msgAlpha =
        message("m1", "alphaCall", actor, ll, proxy(IActionTypeCall.class, Map.of()));
    IMessage msgBeta =
        message("m2", "betaReply", actor, ll, proxy(IActionTypeReturn.class, Map.of()));

    Point samePoint = new Point(50, 100);
    // Run 1: alpha has higher edgeId than beta
    IConnectorUIModel c1a =
        connector("z-edge", msgAlpha, modelLessAct, llShape, new Point[] {samePoint});
    IConnectorUIModel c1b =
        connector("a-edge", msgBeta, modelLessAct, llShape, new Point[] {samePoint});
    IDiagramUIModel diag1 =
        diagram(
            "seq-1",
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            "Seq",
            new IShapeUIModel[] {actorShape, llShape, modelLessAct},
            new IConnectorUIModel[] {c1b, c1a});
    // Run 2: edgeIds swapped completely
    IConnectorUIModel c2a =
        connector("a-edge", msgAlpha, modelLessAct, llShape, new Point[] {samePoint});
    IConnectorUIModel c2b =
        connector("z-edge", msgBeta, modelLessAct, llShape, new Point[] {samePoint});
    IDiagramUIModel diag2 =
        diagram(
            "seq-1",
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            "Seq",
            new IShapeUIModel[] {actorShape, llShape, modelLessAct},
            new IConnectorUIModel[] {c2a, c2b});

    SnapshotWireDto w1 =
        serviceFor(
                project("P", List.of(actor, ll, msgAlpha, msgBeta), List.of(diag1)), 100, 100, 10)
            .exportProjectSnapshot(true, true);
    SnapshotWireDto w2 =
        serviceFor(
                project("P", List.of(actor, ll, msgAlpha, msgBeta), List.of(diag2)), 100, 100, 10)
            .exportProjectSnapshot(true, true);

    List<String> order1 =
        w1.getDiagrams().get(0).getEdges().stream()
            .map(SnapshotDiagramEdgeDto::getName)
            .collect(Collectors.toList());
    List<String> order2 =
        w2.getDiagrams().get(0).getEdges().stream()
            .map(SnapshotDiagramEdgeDto::getName)
            .collect(Collectors.toList());
    assertThat(order1).containsExactly("betaReply", "alphaCall");
    assertThat(order2).isEqualTo(order1);
    assertThat(w1.getDiagrams().get(0).getEdges().get(0).getSequenceIndex()).isEqualTo(0);
    assertThat(w1.getDiagrams().get(0).getEdges().get(1).getSequenceIndex()).isEqualTo(1);

    // Model-less activation preserves elementId == null and resolves parentNodeId via connector
    SnapshotDiagramNodeDto actNode =
        w1.getDiagrams().get(0).getNodes().stream()
            .filter(n -> "sh-act".equals(n.getNodeId()))
            .findFirst()
            .orElseThrow();
    assertThat(actNode.getElementId()).isNull();
    assertThat(actNode.getParentNodeId()).isEqualTo("sh-actor");
  }

  @Test
  void shouldCloseDiagramSnapshotOverParentsAndSemanticReferences() {
    IPackage rootPkg = pkg("p-root", "root", null);
    IPackage subPkg = pkg("p-sub", "sub", rootPkg);
    IModelElement unrelated = basicElement("u-1", "Class", "Unrelated", subPkg);
    IClass targetCls = simpleClass("c-target", "Target", rootPkg, null, null);
    IModelProperty baseClsProp =
        new IModelProperty("baseClassifier", IModelProperty.TYPE_MODEL, null) {
          @Override
          public Object getValue() {
            return targetCls;
          }

          @Override
          public void setValue(Object value) {}

          @Override
          public boolean isAllowModify() {
            return false;
          }
        };
    IInteractionLifeLine ll =
        proxy(
            IInteractionLifeLine.class,
            Map.of(
                "getId",
                "ll-1",
                "getModelType",
                "InteractionLifeLine",
                "getName",
                "",
                "getParent",
                subPkg,
                "getModelPropertyByName",
                baseClsProp));
    IBPIntermediateEvent ev =
        proxy(
            IBPIntermediateEvent.class,
            Map.of("getId", "ev-1", "getModelType", "BPIntermediateEvent", "getName", "T"));

    IShapeUIModel llShape = shape("sh-ll", "InteractionLifeLine", ll, null);
    IDiagramUIModel targetDiag =
        diagram(
            "d-target",
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            "TargetDiag",
            new IShapeUIModel[] {llShape},
            new IConnectorUIModel[0]);

    IProject proj =
        project(
            "Closure", List.of(rootPkg, subPkg, unrelated, targetCls, ll, ev), List.of(targetDiag));
    SnapshotExportService service = serviceFor(proj, 100, 100, 10);

    assertThat(service.exportDiagramSnapshot("missing", true, true)).isEmpty();
    Optional<SnapshotWireDto> result = service.exportDiagramSnapshot("d-target", true, true);
    assertThat(result).isPresent();
    assertThat(result.get().getScope().getKind()).isEqualTo("diagram");
    assertThat(result.get().getScope().getRootDiagramId()).isEqualTo("d-target");
    assertThat(result.get().getElements())
        .extracting(SnapshotElementDto::getId)
        .containsExactlyInAnyOrder("ll-1", "p-sub", "p-root", "c-target");
  }

  private static void assertNoForbiddenKeys(JsonElement element) {
    if (element.isJsonObject()) {
      JsonObject obj = element.getAsJsonObject();
      for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
        assertThat(FORBIDDEN_GEOMETRY_KEYS)
            .as("Forbidden geometry/style key found in snapshot JSON: %s", entry.getKey())
            .doesNotContain(entry.getKey());
        assertNoForbiddenKeys(entry.getValue());
      }
    } else if (element.isJsonArray()) {
      for (JsonElement item : element.getAsJsonArray()) {
        assertNoForbiddenKeys(item);
      }
    }
  }

  private static SnapshotExportService serviceFor(
      IProject project, int maxElements, int maxRels, int maxDiags) {
    ProjectManager pm = proxy(ProjectManager.class, Map.of("getProject", project));
    return new SnapshotExportService(
        new EdtExecutor(), () -> pm, () -> "18.1", maxElements, maxRels, maxDiags);
  }

  private static IProject project(
      String name, List<IModelElement> elements, List<IDiagramUIModel> diagrams) {
    Map<String, IDiagramUIModel> diagById = new HashMap<>();
    for (IDiagramUIModel d : diagrams) {
      diagById.put(d.getId(), d);
    }
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getName":
                  return name;
                case "allLevelModelElementIterator":
                  return elements.iterator();
                case "toModelElementArray":
                  return elements.toArray(new IModelElement[0]);
                case "toDiagramArray":
                  return diagrams.toArray(new IDiagramUIModel[0]);
                case "getDiagramById":
                  return diagById.get(a[0]);
                default:
                  return null;
              }
            });
  }

  private static IDiagramUIModel diagram(
      String id, String type, String name, IShapeUIModel[] shapes, IConnectorUIModel[] connectors) {
    return proxy(
        IDiagramUIModel.class,
        Map.of(
            "getId",
            id,
            "getType",
            type,
            "getName",
            name,
            "toShapeUIModelArray",
            shapes,
            "toConnectorUIModelArray",
            connectors));
  }

  private static IShapeUIModel shape(
      String id, String shapeType, IModelElement model, IShapeUIModel parent) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getShapeType", shapeType);
    map.put("getModelElement", model);
    map.put("getParent", parent);
    return proxy(IShapeUIModel.class, map);
  }

  private static IBPPoolUIModel poolShape(String id, IModelElement model, int blackBox) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getShapeType", "BPPool");
    map.put("getModelElement", model);
    map.put("getBlackBox", blackBox);
    return proxy(IBPPoolUIModel.class, map);
  }

  private static IBPSubProcessUIModel subProcessShape(
      String id, IModelElement model, boolean expanded) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getShapeType", "BPSubProcess");
    map.put("getModelElement", model);
    map.put("isExpanded", expanded);
    return proxy(IBPSubProcessUIModel.class, map);
  }

  private static IConnectorUIModel connector(
      String id, IModelElement model, IShapeUIModel from, IShapeUIModel to, Point[] points) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelElement", model);
    map.put("getFromShape", from);
    map.put("getToShape", to);
    map.put("getPoints", points);
    return proxy(IConnectorUIModel.class, map);
  }

  private static IModelElement basicElement(
      String id, String modelType, String name, IModelElement parent) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", modelType);
    map.put("getName", name);
    map.put("getParent", parent);
    return proxy(IModelElement.class, map);
  }

  private static void setParent(IModelElement element, IModelElement parent) {
    // Recreating proxy isn't needed if parent is stored in mutable backing map.
    PARENT_OVERRIDES.put(element, parent);
  }

  private static final Map<Object, IModelElement> PARENT_OVERRIDES =
      new java.util.IdentityHashMap<>();

  private static IPackage pkg(String id, String name, IModelElement parent) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", "Package");
    map.put("getName", name);
    map.put("getParent", parent);
    return proxy(IPackage.class, map);
  }

  private static IClass simpleClass(
      String id, String name, IModelElement parent, ITaggedValueContainer tv, IAttribute[] attrs) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", "Class");
    map.put("getName", name);
    map.put("getParent", parent);
    map.put("getTaggedValues", tv);
    map.put("toAttributeArray", attrs != null ? attrs : new IAttribute[0]);
    map.put("getVisibility", "public");
    return proxy(IClass.class, map);
  }

  private static IAttribute attribute(String id, String name) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", "Attribute");
    map.put("getName", name);
    map.put("getVisibility", "private");
    map.put("getTypeAsString", "String");
    return proxy(IAttribute.class, map);
  }

  private static ITaggedValue stringTaggedValue(String name, String value) {
    Map<String, Object> map = new HashMap<>();
    map.put("getName", name);
    map.put("getType", ITaggedValue.TYPE_TEXT);
    map.put("getValueAsText", value);
    return proxy(ITaggedValue.class, map);
  }

  private static IStereotype stereotype(String name) {
    return proxy(IStereotype.class, Map.of("getName", name));
  }

  private static IAssociationEnd assocEnd(String name, String mult, String aggKind, int navigable) {
    Map<String, Object> map = new HashMap<>();
    map.put("getName", name);
    map.put("getMultiplicity", mult);
    map.put("getAggregationKind", aggKind);
    map.put("getNavigable", navigable);
    map.put("getVisibility", "public");
    map.put("isLeaf", false);
    return proxy(IAssociationEnd.class, map);
  }

  private static IAssociation association(
      String id,
      String name,
      IModelElement from,
      IModelElement to,
      IAssociationEnd fromEnd,
      IAssociationEnd toEnd,
      boolean derived,
      IStereotype[] stereotypes) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", "Association");
    map.put("getName", name);
    map.put("getFrom", from);
    map.put("getTo", to);
    map.put("getFromEnd", fromEnd);
    map.put("getToEnd", toEnd);
    map.put("isDerived", derived);
    map.put("toStereotypeModelArray", stereotypes);
    return proxy(IAssociation.class, map);
  }

  private static IExtensionPoint extensionPoint(String id, String name, IModelElement owner) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", "ExtensionPoint");
    map.put("getName", name);
    map.put("getParent", owner);
    return proxy(IExtensionPoint.class, map);
  }

  private static IExtend extendRel(
      String id,
      String name,
      IModelElement from,
      IModelElement to,
      String condition,
      IExtensionPoint ep) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", "Extend");
    map.put("getName", name);
    map.put("getFrom", from);
    map.put("getTo", to);
    map.put("getCondition", condition);
    map.put("getExtensionPoint", ep);
    return proxy(IExtend.class, map);
  }

  private static IRelationship simpleRel(
      String id, String modelType, String name, IModelElement from, IModelElement to) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", modelType);
    map.put("getName", name);
    map.put("getFrom", from);
    map.put("getTo", to);
    return proxy(IRelationship.class, map);
  }

  private static IMessage message(
      String id, String name, IModelElement from, IModelElement to, IModelElement actionType) {
    Map<String, Object> map = new HashMap<>();
    map.put("getId", id);
    map.put("getModelType", "Message");
    map.put("getName", name);
    map.put("getFrom", from);
    map.put("getTo", to);
    map.put("getActionType", actionType);
    return proxy(IMessage.class, map);
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> type, Map<String, Object> returns) {
    return (T)
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (p, method, args) -> {
              String m = method.getName();
              if ("toString".equals(m)) {
                return type.getSimpleName() + "@" + returns.getOrDefault("getId", "proxy");
              }
              if ("hashCode".equals(m)) {
                return System.identityHashCode(p);
              }
              if ("equals".equals(m)) {
                return p == args[0];
              }
              if ("getParent".equals(m) && PARENT_OVERRIDES.containsKey(p)) {
                return PARENT_OVERRIDES.get(p);
              }
              if (returns.containsKey(m)) {
                return returns.get(m);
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
