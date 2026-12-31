package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRequirementDerive;
import com.vp.plugin.model.ISimpleRelationship;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.RelationshipWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactory;
import io.github.venth.vpmcp.adapter.write.VpWriteDtoAssembler;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ModelRelationshipDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Verifies symmetric 4-path normalization of Visual Paradigm 18.1's inverted Open API endpoints for
 * {@link IGeneralization} and {@link IRealization} through {@link VpRelationshipDirection}.
 */
class VpRelationshipDirectionTest {

  @Test
  void helperSwapsGeneralizationAndRealizationAndPreservesOtherTypes() {
    IClass sub = stubElement(IClass.class, "cls-sub", "OnlineOrder", "Class");
    IClass sup = stubElement(IClass.class, "cls-sup", "BaseOrder", "Class");
    IShapeUIModel subShape = stubShape("sh-sub", "Class", sub);
    IShapeUIModel supShape = stubShape("sh-sup", "Class", sup);

    IGeneralization gen = stubRel(IGeneralization.class, "rel-gen", "Generalization", sup, sub);
    IRealization real = stubRel(IRealization.class, "rel-real", "Realization", sup, sub);
    IDependency dep = stubRel(IDependency.class, "rel-dep", "Dependency", sub, sup);
    IRequirementDerive der =
        stubRel(IRequirementDerive.class, "rel-der", "RequirementDerive", sub, sup);

    assertThat(VpRelationshipDirection.hasInvertedVpEndpoints(gen)).isTrue();
    assertThat(VpRelationshipDirection.hasInvertedVpEndpoints(real)).isTrue();
    assertThat(VpRelationshipDirection.hasInvertedVpEndpoints(dep)).isFalse();
    assertThat(VpRelationshipDirection.hasInvertedVpEndpoints(der)).isFalse();

    // Write mapping: logical (sub -> sup) -> VP (from=sup, to=sub) for Generalization/Realization
    assertThat(VpRelationshipDirection.toVpFrom(gen, sub, sup)).isSameAs(sup);
    assertThat(VpRelationshipDirection.toVpTo(gen, sub, sup)).isSameAs(sub);
    assertThat(VpRelationshipDirection.toVpFromShape(gen, subShape, supShape)).isSameAs(supShape);
    assertThat(VpRelationshipDirection.toVpToShape(gen, subShape, supShape)).isSameAs(subShape);

    assertThat(VpRelationshipDirection.toVpFrom(real, sub, sup)).isSameAs(sup);
    assertThat(VpRelationshipDirection.toVpTo(real, sub, sup)).isSameAs(sub);

    // Non-inverted types remain literal
    assertThat(VpRelationshipDirection.toVpFrom(dep, sub, sup)).isSameAs(sub);
    assertThat(VpRelationshipDirection.toVpTo(dep, sub, sup)).isSameAs(sup);
    assertThat(VpRelationshipDirection.toVpFrom(der, sub, sup)).isSameAs(sub);
    assertThat(VpRelationshipDirection.toVpTo(der, sub, sup)).isSameAs(sup);

    // Read mapping: VP (from=sup, to=sub) -> logical (source=sub, target=sup)
    assertThat(VpRelationshipDirection.logicalSource(gen)).isSameAs(sub);
    assertThat(VpRelationshipDirection.logicalTarget(gen)).isSameAs(sup);
    assertThat(VpRelationshipDirection.logicalSource(real)).isSameAs(sub);
    assertThat(VpRelationshipDirection.logicalTarget(real)).isSameAs(sup);
    assertThat(VpRelationshipDirection.logicalSource(dep)).isSameAs(sub);
    assertThat(VpRelationshipDirection.logicalTarget(dep)).isSameAs(sup);

    // Direction inversion on simple relationship arrays
    assertThat(VpRelationshipDirection.logicalDirection(gen, true)).isEqualTo("INCOMING");
    assertThat(VpRelationshipDirection.logicalDirection(gen, false)).isEqualTo("OUTGOING");
    assertThat(VpRelationshipDirection.logicalDirection(dep, true)).isEqualTo("OUTGOING");
    assertThat(VpRelationshipDirection.logicalDirection(dep, false)).isEqualTo("INCOMING");
  }

  @Test
  void writeDelegateSwapsVpModelAndConnectorEndpointsWhileReturningLogicalDto() {
    IClass impl = stubElement(IClass.class, "cls-impl", "StripeGateway", "Class");
    IClass iface = stubElement(IClass.class, "cls-iface", "PaymentGateway", "Class");
    IShapeUIModel implShape = stubShape("sh-impl", "Class", impl);
    IShapeUIModel ifaceShape = stubShape("sh-iface", "Class", iface);

    AtomicReference<IModelElement> recordedVpFrom = new AtomicReference<>();
    AtomicReference<IModelElement> recordedVpTo = new AtomicReference<>();
    IRealization createdRel =
        (IRealization)
            Proxy.newProxyInstance(
                IRealization.class.getClassLoader(),
                new Class<?>[] {IRealization.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "rel-real-1";
                    case "getModelType":
                      return "Realization";
                    case "getName":
                      return "";
                    case "setFrom":
                      recordedVpFrom.set((IModelElement) args[0]);
                      return null;
                    case "setTo":
                      recordedVpTo.set((IModelElement) args[0]);
                      return null;
                    case "getFrom":
                      return recordedVpFrom.get();
                    case "getTo":
                      return recordedVpTo.get();
                    case "toStereotypeModelArray":
                      return new com.vp.plugin.model.IStereotype[0];
                    default:
                      return defaultReturn(method.getReturnType());
                  }
                });

    AtomicReference<IDiagramElement> recordedConnFrom = new AtomicReference<>();
    AtomicReference<IDiagramElement> recordedConnTo = new AtomicReference<>();
    IConnectorUIModel createdConn =
        stubConnector("conn-1", "Realization", createdRel, ifaceShape, implShape);

    IDiagramUIModel diagram =
        stubDiagram(
            "diag-1",
            "ClassDiagram",
            "Order Domain",
            new IShapeUIModel[] {implShape, ifaceShape},
            new IConnectorUIModel[0]);
    Map<String, IModelElement> elements =
        Map.of("cls-impl", impl, "cls-iface", iface, "rel-real-1", createdRel);
    IProject project = stubProject(elements, diagram);

    DiagramManager diagramManager =
        (DiagramManager)
            Proxy.newProxyInstance(
                DiagramManager.class.getClassLoader(),
                new Class<?>[] {DiagramManager.class},
                (proxy, method, args) -> {
                  if ("createConnector".equals(method.getName())) {
                    recordedConnFrom.set((IDiagramElement) args[2]);
                    recordedConnTo.set((IDiagramElement) args[3]);
                    return createdConn;
                  }
                  return defaultReturn(method.getReturnType());
                });

    VpModelElementFactory factory =
        (VpModelElementFactory)
            Proxy.newProxyInstance(
                VpModelElementFactory.class.getClassLoader(),
                new Class<?>[] {VpModelElementFactory.class},
                (proxy, method, args) -> {
                  if ("createRealization".equals(method.getName())) {
                    return createdRel;
                  }
                  return defaultReturn(method.getReturnType());
                });

    TextSanitizer sanitizer = new TextSanitizer();
    VpWriteSupport support = new VpWriteSupport(sanitizer);
    VpWriteDtoAssembler assembler =
        new VpWriteDtoAssembler(
            support,
            new ModelLabelResolver(),
            new SemanticDetailExtractor(sanitizer),
            new BpmnDetailExtractor(sanitizer),
            new ActivityDetailExtractor(sanitizer),
            new StateMachineDetailExtractor(sanitizer),
            new ComponentDetailExtractor(sanitizer),
            new DeploymentDetailExtractor(sanitizer),
            new RequirementDetailExtractor(sanitizer));
    RelationshipWriteDelegate delegate =
        new RelationshipWriteDelegate(
            new EdtExecutor(),
            () -> project,
            () -> diagramManager,
            () -> factory,
            support,
            assembler,
            new BpmnWriteValidator(support));

    CreatedRelationshipDto dto =
        delegate.createRelationship(
            new CreateRelationshipRequest(
                "Realization",
                "cls-impl",
                "cls-iface",
                null,
                null,
                List.of(),
                "diag-1",
                "sh-impl",
                "sh-iface"));

    // VP Open API received inverted endpoints (hollow triangle at interface)
    assertThat(recordedVpFrom.get()).isSameAs(iface);
    assertThat(recordedVpTo.get()).isSameAs(impl);
    assertThat(recordedConnFrom.get()).isSameAs(ifaceShape);
    assertThat(recordedConnTo.get()).isSameAs(implShape);

    // Public MCP DTO keeps intuitive UML direction (implementer -> interface)
    assertThat(dto.getFromId()).isEqualTo("cls-impl");
    assertThat(dto.getToId()).isEqualTo("cls-iface");
  }

  @Test
  void readGatewayAndSnapshotNormalizeInvertedVpGeneralizationAndRealization() {
    Map<String, List<ISimpleRelationship>> fromRels = new HashMap<>();
    Map<String, List<ISimpleRelationship>> toRels = new HashMap<>();

    IClass baseOrder = stubElementWithRels("cls-base", "BaseOrder", "Class", fromRels, toRels);
    IClass onlineOrder = stubElementWithRels("cls-sub", "OnlineOrder", "Class", fromRels, toRels);
    IClass iface = stubElementWithRels("cls-iface", "PaymentGateway", "Class", fromRels, toRels);
    IClass stripe = stubElementWithRels("cls-impl", "StripeGateway", "Class", fromRels, toRels);

    // VP 18.1 native storage: from=supertype/interface, to=subtype/implementer
    IGeneralization gen =
        stubRel(IGeneralization.class, "rel-gen", "Generalization", baseOrder, onlineOrder);
    IRealization real = stubRel(IRealization.class, "rel-real", "Realization", iface, stripe);

    fromRels.put("cls-base", List.of(gen));
    toRels.put("cls-sub", List.of(gen));
    fromRels.put("cls-iface", List.of(real));
    toRels.put("cls-impl", List.of(real));

    IShapeUIModel shBase = stubShape("sh-base", "Class", baseOrder);
    IShapeUIModel shSub = stubShape("sh-sub", "Class", onlineOrder);
    IShapeUIModel shIface = stubShape("sh-iface", "Class", iface);
    IShapeUIModel shImpl = stubShape("sh-impl", "Class", stripe);

    // VP 18.1 connector views also store fromShape=supertype/interface, toShape=subtype/implementer
    IConnectorUIModel connGen = stubConnector("c-gen", "Generalization", gen, shBase, shSub);
    IConnectorUIModel connReal = stubConnector("c-real", "Realization", real, shIface, shImpl);

    IDiagramUIModel diagram =
        stubDiagram(
            "diag-cls",
            "ClassDiagram",
            "Order Domain",
            new IShapeUIModel[] {shBase, shSub, shIface, shImpl},
            new IConnectorUIModel[] {connGen, connReal});

    Map<String, IModelElement> all = new LinkedHashMap<>();
    all.put("cls-base", baseOrder);
    all.put("cls-sub", onlineOrder);
    all.put("cls-iface", iface);
    all.put("cls-impl", stripe);
    all.put("rel-gen", gen);
    all.put("rel-real", real);
    IProject project = stubProject(all, diagram);
    ProjectManager pm = stubProjectManager(project);

    TextSanitizer sanitizer = new TextSanitizer();
    VpApiGateway gateway = new VpApiGateway(new EdtExecutor(), () -> pm, sanitizer);

    // 1. Diagram edges return intuitive UML direction (subtype -> supertype, impl -> iface)
    DiagramGraph graph = gateway.getDiagram("diag-cls", false, false).orElseThrow();
    assertThat(graph.getEdges())
        .anySatisfy(
            e -> {
              assertThat(e.getModelType()).isEqualTo("Generalization");
              assertThat(e.getSourceId()).isEqualTo("sh-sub");
              assertThat(e.getTargetId()).isEqualTo("sh-base");
            })
        .anySatisfy(
            e -> {
              assertThat(e.getModelType()).isEqualTo("Realization");
              assertThat(e.getSourceId()).isEqualTo("sh-impl");
              assertThat(e.getTargetId()).isEqualTo("sh-iface");
            });

    // 2. Element relationships return OUTGOING on subtype/impl and INCOMING on supertype/iface
    ElementDetailsDto subDetails = gateway.getElement("cls-sub", false, true, false).orElseThrow();
    assertThat(subDetails.getRelationships().orElseThrow())
        .containsExactly(
            new ModelRelationshipDto(
                "rel-gen",
                "Generalization",
                "",
                "OUTGOING",
                "cls-base",
                "BaseOrder",
                "Class",
                List.of()));

    ElementDetailsDto baseDetails =
        gateway.getElement("cls-base", false, true, false).orElseThrow();
    assertThat(baseDetails.getRelationships().orElseThrow())
        .containsExactly(
            new ModelRelationshipDto(
                "rel-gen",
                "Generalization",
                "",
                "INCOMING",
                "cls-sub",
                "OnlineOrder",
                "Class",
                List.of()));

    ElementDetailsDto implDetails =
        gateway.getElement("cls-impl", false, true, false).orElseThrow();
    assertThat(implDetails.getRelationships().orElseThrow())
        .containsExactly(
            new ModelRelationshipDto(
                "rel-real",
                "Realization",
                "",
                "OUTGOING",
                "cls-iface",
                "PaymentGateway",
                "Class",
                List.of()));
  }

  private static <T extends IModelElement> T stubElement(
      Class<T> iface, String id, String name, String modelType) {
    return stubElementWithRels(iface, id, name, modelType, Map.of(), Map.of());
  }

  private static IClass stubElementWithRels(
      String id,
      String name,
      String modelType,
      Map<String, List<ISimpleRelationship>> fromRels,
      Map<String, List<ISimpleRelationship>> toRels) {
    return stubElementWithRels(IClass.class, id, name, modelType, fromRels, toRels);
  }

  @SuppressWarnings("unchecked")
  private static <T extends IModelElement> T stubElementWithRels(
      Class<T> iface,
      String id,
      String name,
      String modelType,
      Map<String, List<ISimpleRelationship>> fromRels,
      Map<String, List<ISimpleRelationship>> toRels) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return modelType;
                case "toFromRelationshipArray":
                  return fromRels.getOrDefault(id, List.of()).toArray(new ISimpleRelationship[0]);
                case "toToRelationshipArray":
                  return toRels.getOrDefault(id, List.of()).toArray(new ISimpleRelationship[0]);
                case "toChildArray":
                  return new IModelElement[0];
                case "toStereotypeModelArray":
                  return new com.vp.plugin.model.IStereotype[0];
                case "getDiagramElements":
                  return new IDiagramElement[0];
                case "toSubDiagramArray":
                  return new IDiagramUIModel[0];
                case "equals":
                  return proxy == args[0];
                case "hashCode":
                  return System.identityHashCode(proxy);
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  @SuppressWarnings("unchecked")
  private static <T extends IRelationship> T stubRel(
      Class<T> iface, String id, String modelType, IModelElement from, IModelElement to) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getModelType":
                  return modelType;
                case "getName":
                  return "";
                case "getFrom":
                  return from;
                case "getTo":
                  return to;
                case "toStereotypeModelArray":
                  return new com.vp.plugin.model.IStereotype[0];
                case "equals":
                  return proxy == args[0];
                case "hashCode":
                  return System.identityHashCode(proxy);
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static IShapeUIModel stubShape(String id, String shapeType, IModelElement model) {
    return (IShapeUIModel)
        Proxy.newProxyInstance(
            IShapeUIModel.class.getClassLoader(),
            new Class<?>[] {IShapeUIModel.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getShapeType":
                  return shapeType;
                case "getModelElement":
                  return model;
                case "toChildArray":
                  return new IShapeUIModel[0];
                case "equals":
                  return proxy == args[0];
                case "hashCode":
                  return System.identityHashCode(proxy);
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static IConnectorUIModel stubConnector(
      String id,
      String shapeType,
      IModelElement model,
      IShapeUIModel fromShape,
      IShapeUIModel toShape) {
    return (IConnectorUIModel)
        Proxy.newProxyInstance(
            IConnectorUIModel.class.getClassLoader(),
            new Class<?>[] {IConnectorUIModel.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getShapeType":
                  return shapeType;
                case "getModelElement":
                  return model;
                case "getFromShape":
                  return fromShape;
                case "getToShape":
                  return toShape;
                case "equals":
                  return proxy == args[0];
                case "hashCode":
                  return System.identityHashCode(proxy);
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static IDiagramUIModel stubDiagram(
      String id, String type, String name, IShapeUIModel[] shapes, IConnectorUIModel[] connectors) {
    Map<String, IDiagramElement> byId = new HashMap<>();
    for (IShapeUIModel s : shapes) {
      byId.put(s.getId(), s);
    }
    for (IConnectorUIModel c : connectors) {
      byId.put(c.getId(), c);
    }
    List<IDiagramElement> all = new ArrayList<>();
    all.addAll(Arrays.asList(shapes));
    all.addAll(Arrays.asList(connectors));
    return (IDiagramUIModel)
        Proxy.newProxyInstance(
            IDiagramUIModel.class.getClassLoader(),
            new Class<?>[] {IDiagramUIModel.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getType":
                  return type;
                case "getName":
                  return name;
                case "toShapeUIModelArray":
                  return shapes;
                case "toConnectorUIModelArray":
                  return connectors;
                case "toDiagramElementArray":
                  return all.toArray(new IDiagramElement[0]);
                case "getDiagramElementById":
                  return byId.get(args[0]);
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static IProject stubProject(
      Map<String, IModelElement> elements, IDiagramUIModel diagram) {
    IProjectTransaction tx =
        (IProjectTransaction)
            Proxy.newProxyInstance(
                IProjectTransaction.class.getClassLoader(),
                new Class<?>[] {IProjectTransaction.class},
                (p, m, a) -> defaultReturn(m.getReturnType()));
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getName":
                  return "test-project";
                case "getModelElementById":
                  return elements.get(args[0]);
                case "allLevelModelElementIterator":
                  return elements.values().iterator();
                case "getDiagramById":
                  return diagram.getId().equals(args[0]) ? diagram : null;
                case "toDiagramArray":
                  return new IDiagramUIModel[] {diagram};
                case "startProjectTransaction":
                  return tx;
                default:
                  return defaultReturn(method.getReturnType());
              }
            });
  }

  private static ProjectManager stubProjectManager(IProject project) {
    return (ProjectManager)
        Proxy.newProxyInstance(
            ProjectManager.class.getClassLoader(),
            new Class<?>[] {ProjectManager.class},
            (proxy, method, args) ->
                "getProject".equals(method.getName())
                    ? project
                    : defaultReturn(method.getReturnType()));
  }

  private static Object defaultReturn(Class<?> type) {
    if (type == boolean.class) {
      return false;
    }
    if (type == int.class) {
      return 0;
    }
    if (type == long.class) {
      return 0L;
    }
    if (type == double.class) {
      return 0.0;
    }
    if (type == float.class) {
      return 0.0f;
    }
    return null;
  }
}
