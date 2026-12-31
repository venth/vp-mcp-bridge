package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.ExportDiagramAsImageOption;
import com.vp.plugin.ExportDiagramAsImageResult;
import com.vp.plugin.ModelConvertionManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActivation;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStep;
import com.vp.plugin.model.IStepContainer;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.IUseCase;
import com.vp.plugin.model.property.IModelProperty;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramImageExportDto;
import io.github.venth.vpmcp.domain.DiagramRefDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.ElementChildSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ExportDiagramImageRequest;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.ModelRelationshipDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.UseCaseDetailsDto;
import io.github.venth.vpmcp.http.LoopbackHttpServer;
import io.github.venth.vpmcp.ports.VpPayloadTooLargeException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.awt.Point;
import java.io.File;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VpApiGatewayTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldReadAndSanitizeProjectNameOnSwingEdt() {
    AtomicBoolean readOnEdt = new AtomicBoolean(false);
    IProject project =
        new ProjectStubBuilder()
            .nameSupplier(
                () -> {
                  readOnEdt.set(SwingUtilities.isEventDispatchThread());
                  return "Core\u0000Banking\uD83DModel";
                })
            .build();
    ProjectManager pm = stubProjectManager(project);
    VpApiGateway gateway = new VpApiGateway(new EdtExecutor(), () -> pm, new TextSanitizer());

    HealthStatus status = gateway.getHealth();

    assertThat(readOnEdt.get()).isTrue();
    assertThat(status.getStatus()).isEqualTo("ok");
    assertThat(status.isProjectLoaded()).isTrue();
    assertThat(status.getProjectName()).isEqualTo("CoreBankingModel");
  }

  @Test
  void shouldConvertNullProjectNameToEmptyString() {
    IProject project = new ProjectStubBuilder().nameSupplier(() -> null).build();
    ProjectManager pm = stubProjectManager(project);
    VpApiGateway gateway = new VpApiGateway(new EdtExecutor(), () -> pm, new TextSanitizer());

    HealthStatus status = gateway.getHealth();

    assertThat(status.isProjectLoaded()).isTrue();
    assertThat(status.getProjectName()).isEmpty();
  }

  @Test
  void shouldReturnUnloadedProjectWhenProjectOrManagerIsNull() {
    VpApiGateway noProjectGateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(null), new TextSanitizer());
    VpApiGateway noManagerGateway =
        new VpApiGateway(new EdtExecutor(), () -> null, new TextSanitizer());

    io.github.venth.vpmcp.domain.CapabilitiesDto unknownCaps =
        new VpCapabilitiesResolver().resolveFromNames(null, null);
    HealthStatus expected =
        new HealthStatus(
            "ok",
            false,
            "",
            null,
            io.github.venth.vpmcp.domain.PluginMetadata.getPluginVersion(),
            null,
            unknownCaps);

    assertThat(noProjectGateway.getHealth()).isEqualTo(expected);
    assertThat(noManagerGateway.getHealth()).isEqualTo(expected);
  }

  @Test
  void
      shouldIncludeProjectFileBasenameSandboxFlagAndMatchingCapabilitiesAcrossHealthAndProjectInfo() {
    IProject project =
        new ProjectStubBuilder()
            .nameSupplier(() -> "SandboxModel")
            .projectFileSupplier(() -> new File("/tmp/private-dir/sandbox.vpp"))
            .projectPropertiesSupplier(() -> stubProjectProperties("vp-mcp-bridge:sandbox\nNotes"))
            .build();
    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(project),
            () -> null,
            () -> null,
            new VpProductMetadata(
                () -> "Visual Paradigm Enterprise",
                () -> "Visual Paradigm Enterprise",
                () -> "18.1",
                () -> "20260914"),
            new TextSanitizer(),
            VpApiGateway.MAX_EXPORT_IMAGE_BYTES);

    HealthStatus health = gateway.getHealth();
    io.github.venth.vpmcp.domain.ProjectInfoDto info = gateway.getProjectInfo();

    assertThat(health.getProjectFileName()).isEqualTo("sandbox.vpp");
    assertThat(health.isSandbox()).isTrue();
    assertThat(health.getCapabilities()).isNotNull();
    assertThat(health.getCapabilities().getEditionTier()).isEqualTo("enterprise");
    assertThat(health.getCapabilities().getDiagramTypes())
        .contains("BusinessProcessDiagram", "RequirementDiagram");
    assertThat(health.getCapabilities().getExportFormats())
        .containsExactly("bpmn_xml", "png", "svg");
    assertThat(info.getCapabilities()).isEqualTo(health.getCapabilities());
    assertThat(info.getProjectFileName()).isEqualTo("sandbox.vpp");
  }

  @Test
  void shouldIncludePluginVersionAndSanitizedVpVersionInHealth() {
    IProject project = new ProjectStubBuilder().nameSupplier(() -> "Demo").build();
    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(project),
            () -> null,
            () -> null,
            new VpProductMetadata(() -> "Standard", () -> "18.1\u0000"),
            new TextSanitizer(),
            VpApiGateway.MAX_EXPORT_IMAGE_BYTES);

    HealthStatus status = gateway.getHealth();

    assertThat(status.getPluginVersion())
        .isEqualTo(io.github.venth.vpmcp.domain.PluginMetadata.getPluginVersion());
    assertThat(status.getVpVersion()).isEqualTo("18.1");
    assertThat(status.isSandbox()).isFalse();
  }

  private static com.vp.plugin.model.IProjectProperties stubProjectProperties(String description) {
    return (com.vp.plugin.model.IProjectProperties)
        Proxy.newProxyInstance(
            com.vp.plugin.model.IProjectProperties.class.getClassLoader(),
            new Class<?>[] {com.vp.plugin.model.IProjectProperties.class},
            (proxy, method, args) -> {
              if ("getDescription".equals(method.getName())) {
                return description;
              }
              if ("getProperty".equals(method.getName())) {
                return description;
              }
              return handleObjectMethods(proxy, method.getName(), args);
            });
  }

  @Test
  void shouldOmitVpVersionInHealthWhenProductInfoThrowsOrIsBlank() {
    VpApiGateway failingGateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(null),
            () -> null,
            () -> null,
            new VpProductMetadata(
                () -> {
                  throw new IllegalStateException("unavailable");
                },
                () -> {
                  throw new IllegalStateException("unavailable");
                }),
            new TextSanitizer(),
            VpApiGateway.MAX_EXPORT_IMAGE_BYTES);

    HealthStatus status = failingGateway.getHealth();

    assertThat(status.getStatus()).isEqualTo("ok");
    assertThat(status.getPluginVersion())
        .isEqualTo(io.github.venth.vpmcp.domain.PluginMetadata.getPluginVersion());
    assertThat(status.getVpVersion()).isNull();
  }

  @Test
  void shouldListDiagramsOnSwingEdtWithSanitizationAndNullDefense() {
    AtomicBoolean listedOnEdt = new AtomicBoolean(false);
    IDiagramUIModel d1 =
        new DiagramStubBuilder()
            .id("diag-1")
            .name("Checkout\u0000 Flow")
            .type("ActivityDiagram")
            .build();
    IDiagramUIModel d2NullFields = new DiagramStubBuilder().id("diag-2").build();

    IProject project =
        new ProjectStubBuilder()
            .diagramsSupplier(
                () -> {
                  listedOnEdt.set(SwingUtilities.isEventDispatchThread());
                  return new IDiagramUIModel[] {d1, null, d2NullFields};
                })
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    List<DiagramSummary> diagrams = gateway.listDiagrams();

    assertThat(listedOnEdt.get()).isTrue();
    assertThat(diagrams)
        .containsExactly(
            new DiagramSummary("diag-1", "Checkout Flow", "ActivityDiagram"),
            new DiagramSummary("diag-2", "", ""));

    VpApiGateway emptyGateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(null), new TextSanitizer());
    assertThat(emptyGateway.listDiagrams()).isEmpty();
  }

  @Test
  void shouldReadDiagramGraphCompactAndFullWithContainersDeduplicationAndConnectorsOnEdt() {
    AtomicBoolean readOnEdt = new AtomicBoolean(false);

    IModelElement pkgModel =
        new ModelElementStubBuilder().id("m-pkg").name("orders").modelType("Package").build();
    IModelElement serviceModel =
        new ModelElementStubBuilder()
            .id("m-svc")
            .name("Order\u0000Service")
            .modelType("Class")
            .stereotypes(stubStereotype("service"), null, stubStereotype(""))
            .documentation("<html><body><p>Handles &amp; validates orders</p></body></html>")
            .build();

    IShapeUIModel childViaArrayOnly =
        new ShapeStubBuilder()
            .id("s-note")
            .shapeType("Note")
            .customText("Custom\u0000 caption")
            .bounds(50, 60, 100, 40)
            .build();

    ShapeStubBuilder pkgShapeBuilder =
        new ShapeStubBuilder()
            .id("s-pkg")
            .shapeType("Package")
            .modelElement(pkgModel)
            .bounds(0, 0, 500, 400);

    IShapeUIModel pkgShape = pkgShapeBuilder.build();

    IShapeUIModel serviceShape =
        new ShapeStubBuilder()
            .id("s-svc")
            .shapeType("Class")
            .modelElement(serviceModel)
            .parent(pkgShape)
            .bounds(20, 30, 160, 90)
            .build();

    pkgShapeBuilder.children(serviceShape, childViaArrayOnly);

    IModelElement assocModel =
        new ModelElementStubBuilder()
            .id("m-rel-1")
            .name("publishes")
            .modelType("Association")
            .htmlDocumentation("<div>Async<br/>event</div>")
            .build();

    IConnectorUIModel mainConnector =
        new ConnectorStubBuilder()
            .id("c-1")
            .shapeType("Association")
            .modelElement(assocModel)
            .fromShape(serviceShape)
            .toShape(pkgShape)
            .build();

    IConnectorUIModel anchorConnector =
        new ConnectorStubBuilder()
            .id("c-2")
            .shapeType("Anchor")
            .fromConnector(mainConnector)
            .toShape(childViaArrayOnly)
            .build();

    IDiagramUIModel diagram =
        new DiagramStubBuilder()
            .id("d-orders")
            .name("Orders Overview")
            .type("ClassDiagram")
            .htmlDocumentation("<p>Top-level <b>diagram</b> docs</p>")
            .shapes(pkgShape, serviceShape, null)
            .connectors(mainConnector, null, anchorConnector)
            .build();

    IProject project =
        new ProjectStubBuilder()
            .onGetDiagram(
                id -> {
                  readOnEdt.set(SwingUtilities.isEventDispatchThread());
                  return "d-orders".equals(id) ? diagram : null;
                })
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    Optional<DiagramGraph> compactOpt = gateway.getDiagram("d-orders", false, false);
    assertThat(readOnEdt.get()).isTrue();
    assertThat(compactOpt).isPresent();
    DiagramGraph compact = compactOpt.get();
    assertThat(compact.getId()).isEqualTo("d-orders");
    assertThat(compact.getDocumentation()).isEmpty();
    assertThat(compact.getNodes()).hasSize(3);
    assertThat(compact.getNodes())
        .extracting(NodeDto::getId)
        .containsExactly("s-pkg", "s-svc", "s-note");
    assertThat(compact.getNodes()).allMatch(n -> n.getBounds().isEmpty());
    assertThat(compact.getNodes()).allMatch(n -> n.getDocumentation().isEmpty());

    NodeDto svcNodeCompact = compact.getNodes().get(1);
    assertThat(svcNodeCompact.getModelElementId()).isEqualTo("m-svc");
    assertThat(svcNodeCompact.getName()).isEqualTo("OrderService");
    assertThat(svcNodeCompact.getParentId()).isEqualTo("s-pkg");
    assertThat(svcNodeCompact.getStereotypes()).containsExactly("service");

    NodeDto noteNodeCompact = compact.getNodes().get(2);
    assertThat(noteNodeCompact.getName()).isEqualTo("Custom caption");
    assertThat(noteNodeCompact.getParentId()).isEqualTo("s-pkg");

    assertThat(compact.getEdges()).hasSize(2);
    EdgeDto anchorEdge = compact.getEdges().get(1);
    assertThat(anchorEdge.getSourceId()).isEqualTo("c-1");
    assertThat(anchorEdge.getTargetId()).isEqualTo("s-note");
    assertThat(anchorEdge.getDocumentation()).isEmpty();

    Optional<DiagramGraph> fullOpt = gateway.getDiagram("d-orders", true, true);
    assertThat(fullOpt).isPresent();
    DiagramGraph full = fullOpt.get();
    assertThat(full.getDocumentation()).isEqualTo("Top-level diagram docs");
    assertThat(full.getNodes().get(1).getBounds()).contains(new BoundsDto(20, 30, 160, 90));
    assertThat(full.getNodes().get(1).getDocumentation()).contains("Handles & validates orders");
    assertThat(full.getEdges().get(0).getDocumentation()).contains("Async\nevent");
    assertThat(full.getEdges().get(1).getDocumentation()).contains("");

    assertThat(gateway.getDiagram("missing", false, false)).isEmpty();
  }

  @Test
  void shouldReadElementDetailsOnSwingEdtWithHtmlSanitizationAndNullDefense() {
    AtomicBoolean readOnEdt = new AtomicBoolean(false);
    IModelElement parent = new ModelElementStubBuilder().id("pkg-root").name("root").build();
    IModelElement child1 = new ModelElementStubBuilder().id("attr-1").name("id").build();
    IModelElement child2 = new ModelElementStubBuilder().id("op-1").name("save").build();

    IModelElement element =
        new ModelElementStubBuilder()
            .id("cls-order")
            .name("Order\u0000Aggregate")
            .modelType("Class")
            .parent(parent)
            .children(child1, null, child2)
            .stereotypes(stubStereotype("aggregate"), stubStereotype("persistent"))
            .documentation("")
            .htmlDocumentation(
                "<html><head><style>body{}</style></head><body><p>Line 1 &lt;ok&gt;</p><p>Line 2</p></body></html>")
            .build();

    IProject project =
        new ProjectStubBuilder()
            .onGetModelElement(
                id -> {
                  readOnEdt.set(SwingUtilities.isEventDispatchThread());
                  return "cls-order".equals(id) ? element : null;
                })
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    Optional<ElementDetailsDto> result = gateway.getElement("cls-order");
    assertThat(readOnEdt.get()).isTrue();
    assertThat(result).isPresent();

    ElementDetailsDto dto = result.get();
    assertThat(dto.getId()).isEqualTo("cls-order");
    assertThat(dto.getName()).isEqualTo("OrderAggregate");
    assertThat(dto.getModelType()).isEqualTo("Class");
    assertThat(dto.getParentId()).isEqualTo("pkg-root");
    assertThat(dto.getChildIds()).containsExactly("attr-1", "op-1");
    assertThat(dto.getStereotypes()).containsExactly("aggregate", "persistent");
    assertThat(dto.getDocumentation()).isEqualTo("Line 1 <ok>\nLine 2");

    assertThat(gateway.getElement("non-existent")).isEmpty();
  }

  @Test
  void shouldReadActiveDiagramOnSwingEdtAndReturnEmptyWhenNoneOpen() {
    AtomicBoolean readOnEdt = new AtomicBoolean(false);
    IDiagramUIModel activeDiagram =
        new DiagramStubBuilder()
            .id("diag-seq-1")
            .name("Active Sequence")
            .type("InteractionDiagram")
            .build();

    DiagramManager diagramManager =
        stubDiagramManager(
            () -> {
              readOnEdt.set(SwingUtilities.isEventDispatchThread());
              return activeDiagram;
            });

    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(null),
            () -> diagramManager,
            new TextSanitizer());

    Optional<DiagramGraph> result = gateway.getActiveDiagram(false, false);
    assertThat(readOnEdt.get()).isTrue();
    assertThat(result).isPresent();
    assertThat(result.get().getId()).isEqualTo("diag-seq-1");
    assertThat(result.get().getName()).isEqualTo("Active Sequence");
    assertThat(result.get().getType()).isEqualTo("InteractionDiagram");

    VpApiGateway noActiveGateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(null),
            () -> stubDiagramManager(() -> null),
            new TextSanitizer());
    assertThat(noActiveGateway.getActiveDiagram(false, false)).isEmpty();

    VpApiGateway noManagerGateway =
        new VpApiGateway(
            new EdtExecutor(), () -> stubProjectManager(null), () -> null, new TextSanitizer());
    assertThat(noManagerGateway.getActiveDiagram(false, false)).isEmpty();
  }

  @Test
  void shouldSortEdgesDeterministicallyAndExtractSequenceModelParentsOperatorsAndGuards() {
    IModelElement offDiagramPkg =
        new ModelElementStubBuilder().id("m-pkg-off").name("hidden").modelType("Package").build();
    IModelElement lifelineModel =
        new ModelElementStubBuilder()
            .id("m-ll-1")
            .name("Client")
            .modelType("InteractionLifeLine")
            .parent(offDiagramPkg)
            .build();
    ICombinedFragment fragmentModel =
        stubCombinedFragment("m-frag-1", "CheckAuth", "CombinedFragment", "alt", null);
    IInteractionOperand operandWithGuard =
        stubInteractionOperand(
            "m-op-1", "Authorized", "InteractionOperand", fragmentModel, "token\u0000 != null");
    IInteractionOperand operandNoGuard =
        stubInteractionOperand("m-op-2", "Else", "InteractionOperand", fragmentModel, "");

    IShapeUIModel lifelineShape =
        new ShapeStubBuilder()
            .id("s-ll-1")
            .shapeType("InteractionLifeLine")
            .modelElement(lifelineModel)
            .build();
    IShapeUIModel fragmentShape =
        new ShapeStubBuilder()
            .id("s-frag-1")
            .shapeType("CombinedFragment")
            .modelElement(fragmentModel)
            .build();
    // UI parent intentionally null -> should resolve via model.getParent() to s-frag-1
    IShapeUIModel operand1Shape =
        new ShapeStubBuilder()
            .id("s-op-1")
            .shapeType("InteractionOperand")
            .modelElement(operandWithGuard)
            .build();
    IShapeUIModel operand2Shape =
        new ShapeStubBuilder()
            .id("s-op-2")
            .shapeType("InteractionOperand")
            .modelElement(operandNoGuard)
            .build();

    // Intentionally unsorted connectors:
    // msg-late: y=300, x=50
    // msg-tie-b: y=100, x=80
    // msg-tie-a: y=100, x=80 (same y,x -> sort by id: msg-tie-a before msg-tie-b)
    // msg-tie-left: y=100, x=20 (same y, smaller x -> before msg-tie-a)
    // msg-nopoints-b: no points
    // msg-nopoints-a: empty points
    IConnectorUIModel cLate =
        new ConnectorStubBuilder()
            .id("msg-late")
            .shapeType("Message")
            .fromShape(lifelineShape)
            .toShape(lifelineShape)
            .points(new Point(50, 300), new Point(200, 300))
            .build();
    IConnectorUIModel cTieB =
        new ConnectorStubBuilder()
            .id("msg-tie-b")
            .shapeType("Message")
            .fromShape(lifelineShape)
            .toShape(lifelineShape)
            .points(new Point(80, 100))
            .build();
    IConnectorUIModel cTieA =
        new ConnectorStubBuilder()
            .id("msg-tie-a")
            .shapeType("Message")
            .fromShape(lifelineShape)
            .toShape(lifelineShape)
            .points(new Point(80, 100))
            .build();
    IConnectorUIModel cTieLeft =
        new ConnectorStubBuilder()
            .id("msg-tie-left")
            .shapeType("Message")
            .fromShape(lifelineShape)
            .toShape(lifelineShape)
            .points(new Point(20, 100))
            .build();
    IConnectorUIModel cNoPointsB =
        new ConnectorStubBuilder()
            .id("msg-nopoints-b")
            .shapeType("Message")
            .fromShape(lifelineShape)
            .toShape(lifelineShape)
            .build();
    IConnectorUIModel cNoPointsA =
        new ConnectorStubBuilder()
            .id("msg-nopoints-a")
            .shapeType("Message")
            .fromShape(lifelineShape)
            .toShape(lifelineShape)
            .points(new Point[0])
            .build();

    IDiagramUIModel diagram =
        new DiagramStubBuilder()
            .id("d-seq")
            .name("Auth Flow")
            .type("InteractionDiagram")
            .shapes(lifelineShape, fragmentShape, operand1Shape, operand2Shape)
            .connectors(cNoPointsB, cLate, cTieB, cNoPointsA, cTieA, cTieLeft)
            .build();

    IProject project =
        new ProjectStubBuilder().onGetDiagram(id -> "d-seq".equals(id) ? diagram : null).build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    DiagramGraph graph = gateway.getDiagram("d-seq", false, false).orElseThrow();

    assertThat(graph.getEdges())
        .extracting(EdgeDto::getId)
        .containsExactly(
            "msg-tie-left",
            "msg-tie-a",
            "msg-tie-b",
            "msg-late",
            "msg-nopoints-a",
            "msg-nopoints-b");

    Map<String, NodeDto> nodesById = new HashMap<>();
    for (NodeDto node : graph.getNodes()) {
      nodesById.put(node.getId(), node);
    }
    assertThat(nodesById.get("s-ll-1").getParentId()).isEmpty();
    assertThat(nodesById.get("s-frag-1").getOperator()).contains("alt");
    assertThat(nodesById.get("s-frag-1").getGuard()).isEmpty();
    assertThat(nodesById.get("s-op-1").getParentId()).isEqualTo("s-frag-1");
    assertThat(nodesById.get("s-op-1").getGuard()).contains("token != null");
    assertThat(nodesById.get("s-op-1").getOperator()).isEmpty();
    assertThat(nodesById.get("s-op-2").getParentId()).isEqualTo("s-frag-1");
    assertThat(nodesById.get("s-op-2").getGuard()).isEmpty();
  }

  @Test
  void shouldResolveInteractionActivationParentIdsAcrossLifelineNestedAndActorFallbacks() {
    IModelElement hiddenFrame =
        new ModelElementStubBuilder().id("m-frame").name("Frame").modelType("Frame").build();
    IActivation innerAct =
        (IActivation)
            Proxy.newProxyInstance(
                IActivation.class.getClassLoader(),
                new Class<?>[] {IActivation.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "m-act-inner";
                    case "getModelType":
                      return "Activation";
                    case "getParent":
                      return hiddenFrame;
                    case "toActivationArray":
                      return null;
                    default:
                      return stubDefault(p, m.getName(), a, m.getReturnType());
                  }
                });
    IActivation outerAct =
        (IActivation)
            Proxy.newProxyInstance(
                IActivation.class.getClassLoader(),
                new Class<?>[] {IActivation.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "m-act-outer";
                    case "getModelType":
                      return "Activation";
                    case "getParent":
                      return hiddenFrame;
                    case "toActivationArray":
                      return new IActivation[] {innerAct};
                    default:
                      return stubDefault(p, m.getName(), a, m.getReturnType());
                  }
                });
    IActivation actorAct =
        (IActivation)
            Proxy.newProxyInstance(
                IActivation.class.getClassLoader(),
                new Class<?>[] {IActivation.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "m-act-actor";
                    case "getModelType":
                      return "Activation";
                    case "toActivationArray":
                      return null;
                    default:
                      return stubDefault(p, m.getName(), a, m.getReturnType());
                  }
                });
    IInteractionLifeLine lifeline =
        (IInteractionLifeLine)
            Proxy.newProxyInstance(
                IInteractionLifeLine.class.getClassLoader(),
                new Class<?>[] {IInteractionLifeLine.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "m-ll-svc";
                    case "getName":
                      return "service";
                    case "getModelType":
                      return "InteractionLifeLine";
                    case "toActivationArray":
                      return new IActivation[] {outerAct, innerAct};
                    default:
                      return stubDefault(p, m.getName(), a, m.getReturnType());
                  }
                });
    IModelElement actor =
        new ModelElementStubBuilder()
            .id("m-actor")
            .name("Customer")
            .modelType("InteractionActor")
            .build();
    IMessage msg =
        (IMessage)
            Proxy.newProxyInstance(
                IMessage.class.getClassLoader(),
                new Class<?>[] {IMessage.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "m-msg-1";
                    case "getName":
                      return "placeOrder";
                    case "getModelType":
                      return "Message";
                    case "getFrom":
                      return actor;
                    case "getTo":
                      return lifeline;
                    case "getFromActivation":
                      return actorAct;
                    case "getToActivation":
                      return outerAct;
                    default:
                      return stubDefault(p, m.getName(), a, m.getReturnType());
                  }
                });

    IShapeUIModel actorShape =
        new ShapeStubBuilder()
            .id("s-actor")
            .shapeType("InteractionActor")
            .modelElement(actor)
            .build();
    IShapeUIModel llShape =
        new ShapeStubBuilder()
            .id("s-ll-svc")
            .shapeType("InteractionLifeLine")
            .modelElement(lifeline)
            .build();
    IShapeUIModel actorActShape =
        new ShapeStubBuilder()
            .id("s-act-actor")
            .shapeType("Activation")
            .modelElement(actorAct)
            .build();
    IShapeUIModel outerActShape =
        new ShapeStubBuilder()
            .id("s-act-outer")
            .shapeType("Activation")
            .modelElement(outerAct)
            .build();
    IShapeUIModel innerActShape =
        new ShapeStubBuilder()
            .id("s-act-inner")
            .shapeType("Activation")
            .modelElement(innerAct)
            .build();
    IConnectorUIModel msgConnector =
        new ConnectorStubBuilder()
            .id("c-msg-1")
            .shapeType("Message")
            .modelElement(msg)
            .fromShape(actorActShape)
            .toShape(outerActShape)
            .build();
    IDiagramUIModel diagram =
        new DiagramStubBuilder()
            .id("d-seq-act")
            .name("Activation Flow")
            .type("InteractionDiagram")
            .shapes(actorShape, llShape, actorActShape, outerActShape, innerActShape)
            .connectors(msgConnector)
            .build();
    IProject project =
        new ProjectStubBuilder()
            .onGetDiagram(id -> "d-seq-act".equals(id) ? diagram : null)
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());
    DiagramGraph graph = gateway.getDiagram("d-seq-act", false, false).orElseThrow();

    Map<String, NodeDto> byId = new HashMap<>();
    for (NodeDto n : graph.getNodes()) {
      byId.put(n.getId(), n);
    }
    assertThat(byId.get("s-act-outer").getParentId()).isEqualTo("s-ll-svc");
    assertThat(byId.get("s-act-inner").getParentId()).isEqualTo("s-act-outer");
    assertThat(byId.get("s-act-actor").getParentId()).isEqualTo("s-actor");
  }

  @Test
  void shouldIncludeDirectChildrenSummariesWith50ItemCapAndTruncationFlag() {
    IModelElement[] manyChildren = new IModelElement[55];
    for (int i = 0; i < 55; i++) {
      manyChildren[i] =
          new ModelElementStubBuilder()
              .id("ch-" + i)
              .name("field_" + i)
              .modelType("Attribute")
              .stereotypes(stubStereotype("column"))
              .build();
    }
    IModelElement bigElement =
        new ModelElementStubBuilder()
            .id("cls-big")
            .name("BigEntity")
            .modelType("Class")
            .children(manyChildren)
            .build();

    IModelElement smallChild =
        new ModelElementStubBuilder()
            .id("op-1")
            .name("execute")
            .modelType("Operation")
            .stereotypes(stubStereotype("public"))
            .build();
    IModelElement smallElement =
        new ModelElementStubBuilder()
            .id("cls-small")
            .name("SmallService")
            .modelType("Class")
            .children(smallChild)
            .build();

    IProject project =
        new ProjectStubBuilder()
            .onGetModelElement(
                id -> {
                  if ("cls-big".equals(id)) {
                    return bigElement;
                  }
                  if ("cls-small".equals(id)) {
                    return smallElement;
                  }
                  return null;
                })
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    ElementDetailsDto defaultBig = gateway.getElement("cls-big", false).orElseThrow();
    assertThat(defaultBig.getChildIds()).hasSize(55);
    assertThat(defaultBig.getChildren()).isEmpty();
    assertThat(defaultBig.isChildrenTruncated()).isFalse();

    ElementDetailsDto truncatedBig = gateway.getElement("cls-big", true).orElseThrow();
    assertThat(truncatedBig.getChildIds()).hasSize(55);
    assertThat(truncatedBig.getChildren()).isPresent();
    assertThat(truncatedBig.getChildren().get()).hasSize(50);
    assertThat(truncatedBig.getChildren().get().get(0))
        .isEqualTo(new ElementChildSummary("ch-0", "field_0", "Attribute", List.of("column")));
    assertThat(truncatedBig.isChildrenTruncated()).isTrue();

    ElementDetailsDto smallWithChildren = gateway.getElement("cls-small", true).orElseThrow();
    assertThat(smallWithChildren.getChildren()).isPresent();
    assertThat(smallWithChildren.getChildren().get())
        .containsExactly(
            new ElementChildSummary("op-1", "execute", "Operation", List.of("public")));
    assertThat(smallWithChildren.isChildrenTruncated()).isFalse();
  }

  @Test
  void shouldResolveClassifierLabelsForNodesElementDetailsAndChildSummaries() {
    IModelElement eventBus = new ModelElementStubBuilder().id("cls-bus").name("EventBus").build();
    IModelElement uuidType = new ModelElementStubBuilder().id("cls-uuid").name("UUID").build();

    IModelElement lifeline =
        new ModelElementStubBuilder()
            .id("m-ll-bus")
            .name("")
            .modelType("InteractionLifeLine")
            .property("baseClassifier", eventBus)
            .build();
    IShapeUIModel lifelineShape =
        new ShapeStubBuilder()
            .id("s-ll-bus")
            .shapeType("InteractionLifeLine")
            .modelElement(lifeline)
            .build();

    IModelElement typedAttr =
        new ModelElementStubBuilder()
            .id("attr-id")
            .name("orderId")
            .modelType("Attribute")
            .property("type", uuidType)
            .build();
    IModelElement typedParent =
        new ModelElementStubBuilder()
            .id("m-parent")
            .name("bus")
            .modelType("InteractionLifeLine")
            .property("baseClassifier", "EventBus")
            .children(typedAttr)
            .build();

    IDiagramUIModel diagram =
        new DiagramStubBuilder()
            .id("d-labels")
            .name("Labels")
            .type("InteractionDiagram")
            .shapes(lifelineShape)
            .build();

    IProject project =
        new ProjectStubBuilder()
            .onGetDiagram(id -> "d-labels".equals(id) ? diagram : null)
            .onGetModelElement(id -> "m-parent".equals(id) ? typedParent : null)
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    DiagramGraph graph = gateway.getDiagram("d-labels", false, false).orElseThrow();
    assertThat(graph.getNodes()).hasSize(1);
    assertThat(graph.getNodes().get(0).getName()).isEqualTo(": EventBus");
    assertThat(graph.getNodes().get(0).getClassifierId()).contains("cls-bus");

    ElementDetailsDto details = gateway.getElement("m-parent", true).orElseThrow();
    assertThat(details.getName()).isEqualTo("bus : EventBus");
    assertThat(details.getClassifierId()).isEmpty();
    assertThat(details.getChildren()).isPresent();
    assertThat(details.getChildren().get())
        .containsExactly(
            new ElementChildSummary(
                "attr-id", "orderId : UUID", "Attribute", List.of(), Optional.of("cls-uuid")));

    IModelElement modelTypedParent =
        new ModelElementStubBuilder()
            .id("m-ll-op")
            .name("Operator")
            .modelType("InteractionLifeLine")
            .property(
                "baseClassifier",
                new ModelElementStubBuilder().id("cls-op").name("Operator").build())
            .build();
    IProject opProject =
        new ProjectStubBuilder()
            .onGetModelElement(id -> "m-ll-op".equals(id) ? modelTypedParent : null)
            .build();
    VpApiGateway opGateway =
        new VpApiGateway(
            new EdtExecutor(), () -> stubProjectManager(opProject), new TextSanitizer());
    ElementDetailsDto opDetails = opGateway.getElement("m-ll-op", false).orElseThrow();
    assertThat(opDetails.getName()).isEqualTo("Operator");
    assertThat(opDetails.getClassifierId()).contains("cls-op");
  }

  @Test
  void shouldServeDiagramsAndElementsEndToEndOverLoopbackHttp() throws Exception {
    IModelElement model =
        new ModelElementStubBuilder()
            .id("el-1")
            .name("PaymentGateway")
            .modelType("Component")
            .stereotypes(stubStereotype("external"))
            .documentation("<p>Processes card payments</p>")
            .build();
    IShapeUIModel shape =
        new ShapeStubBuilder()
            .id("sh-1")
            .shapeType("Component")
            .modelElement(model)
            .bounds(10, 20, 200, 80)
            .build();
    IDiagramUIModel diagram =
        new DiagramStubBuilder()
            .id("diag-pay")
            .name("Payments")
            .type("ComponentDiagram")
            .shapes(shape)
            .build();
    IProject project =
        new ProjectStubBuilder()
            .nameSupplier(() -> "FinTech")
            .diagramsSupplier(() -> new IDiagramUIModel[] {diagram})
            .onGetDiagram(id -> "diag-pay".equals(id) ? diagram : null)
            .onGetModelElement(id -> "el-1".equals(id) ? model : null)
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    try (LoopbackHttpServer server = new LoopbackHttpServer(gateway, 0)) {
      server.start();
      HttpClient client = HttpClient.newHttpClient();
      String baseUrl = "http://127.0.0.1:" + server.getPort();

      HttpResponse<String> listResp =
          client.send(
              HttpRequest.newBuilder(URI.create(baseUrl + "/diagrams")).GET().build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(listResp.statusCode()).isEqualTo(200);
      JsonArray listJson = JsonParser.parseString(listResp.body()).getAsJsonArray();
      assertThat(listJson).hasSize(1);

      HttpResponse<String> diagResp =
          client.send(
              HttpRequest.newBuilder(URI.create(baseUrl + "/diagrams/diag-pay")).GET().build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(diagResp.statusCode()).isEqualTo(200);
      JsonObject diagJson = JsonParser.parseString(diagResp.body()).getAsJsonObject();
      JsonObject nodeJson = diagJson.getAsJsonArray("nodes").get(0).getAsJsonObject();
      assertThat(nodeJson.get("name").getAsString()).isEqualTo("PaymentGateway");
      assertThat(nodeJson.has("bounds")).isFalse();
      assertThat(nodeJson.has("documentation")).isFalse();

      HttpResponse<String> elemResp =
          client.send(
              HttpRequest.newBuilder(URI.create(baseUrl + "/elements/el-1")).GET().build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(elemResp.statusCode()).isEqualTo(200);
      JsonObject elemJson = JsonParser.parseString(elemResp.body()).getAsJsonObject();
      assertThat(elemJson.get("documentation").getAsString()).isEqualTo("Processes card payments");
    }
  }

  @Test
  void shouldReturnHttp503EndToEndWhenSwingEdtTimesOut() throws Exception {
    IProject project = new ProjectStubBuilder().nameSupplier(() -> "Demo").build();
    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(100, TimeUnit.MILLISECONDS),
            () -> stubProjectManager(project),
            new TextSanitizer());

    CountDownLatch edtBlocked = new CountDownLatch(1);
    CountDownLatch releaseEdt = new CountDownLatch(1);
    SwingUtilities.invokeLater(
        () -> {
          edtBlocked.countDown();
          try {
            releaseEdt.await(5, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });

    try (LoopbackHttpServer server = new LoopbackHttpServer(gateway, 0)) {
      server.start();
      assertThat(edtBlocked.await(2, TimeUnit.SECONDS)).isTrue();

      HttpClient client = HttpClient.newHttpClient();
      HttpResponse<String> response =
          client.send(
              HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.getPort() + "/health"))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());

      assertThat(response.statusCode()).isEqualTo(503);
    } finally {
      releaseEdt.countDown();
    }
  }

  @Test
  void shouldExtractSimpleEndAndTransitRelationshipsWithDeduplicationAnd50ItemCap() {
    IModelElement paymentCls =
        new ModelElementStubBuilder()
            .id("cls-pay")
            .name("PaymentService")
            .modelType("Class")
            .build();
    IModelElement typedTarget =
        new ModelElementStubBuilder()
            .id("ll-bus")
            .name("")
            .modelType("InteractionLifeLine")
            .property(
                "baseClassifier",
                new ModelElementStubBuilder().id("cls-bus").name("EventBus").build())
            .build();
    IModelElement callerCls =
        new ModelElementStubBuilder()
            .id("cls-api")
            .name("OrderController")
            .modelType("Class")
            .build();
    IModelElement itemCls =
        new ModelElementStubBuilder().id("cls-item").name("OrderItem").modelType("Class").build();
    IModelElement customerCls =
        new ModelElementStubBuilder().id("cls-cust").name("Customer").modelType("Class").build();
    IModelElement reqFrom =
        new ModelElementStubBuilder()
            .id("req-1")
            .name("Checkout Requirement")
            .modelType("Requirement")
            .build();
    IModelElement ucTo =
        new ModelElementStubBuilder().id("uc-1").name("Place Order").modelType("UseCase").build();

    ISimpleRelationship outDep =
        stubSimpleRelationship(
            "rel-dep-1", "Dependency", "charges", null, paymentCls, stubStereotype("sync"));
    // Duplicate of outDep with same (id, direction, otherEndId)
    ISimpleRelationship outDepDup =
        stubSimpleRelationship("rel-dep-1", "Dependency", "charges", null, paymentCls);
    ISimpleRelationship outTyped =
        stubSimpleRelationship("rel-dep-2", "Dependency", "", null, typedTarget);
    ISimpleRelationship inDep =
        stubSimpleRelationship("rel-dep-3", "Realization", "implements", callerCls, null);

    IEndRelationship outAssoc =
        stubEndRelationship(
            "rel-assoc-1", "Association", "items", null, itemCls, stubStereotype("composition"));
    IRelationshipEnd outAssocEnd =
        stubRelationshipEnd(outAssoc, stubRelationshipEnd(outAssoc, null, itemCls), null);

    IEndRelationship inAssoc =
        stubEndRelationship("rel-assoc-2", "Association", "places", customerCls, null);
    // Opposite end returns null -> fallback to endRelationship.getFrom()
    IRelationshipEnd inAssocEnd = stubRelationshipEnd(inAssoc, null, null);

    IHasChildrenBaseModelElement orderElement =
        new ModelElementStubBuilder()
            .id("cls-order")
            .name("Order")
            .modelType("Class")
            .fromRelationships(outDep, outDepDup, outTyped, null)
            .toRelationships(inDep)
            .fromRelationshipEnds(outAssocEnd)
            .toRelationshipEnds(inAssocEnd)
            .transitFrom("req-1")
            .transitTo("uc-1, missing-transit")
            .buildHasChildren();

    IProject project =
        new ProjectStubBuilder()
            .onGetModelElement(
                id -> {
                  switch (id) {
                    case "cls-order":
                      return orderElement;
                    case "req-1":
                      return reqFrom;
                    case "uc-1":
                      return ucTo;
                    default:
                      return null;
                  }
                })
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    // Default flags false -> relationships omitted
    ElementDetailsDto defaultDto =
        gateway.getElement("cls-order", false, false, false).orElseThrow();
    assertThat(defaultDto.getRelationships()).isEmpty();
    assertThat(defaultDto.isRelationshipsTruncated()).isFalse();

    // includeRelationships=true
    ElementDetailsDto withRels = gateway.getElement("cls-order", false, true, false).orElseThrow();
    assertThat(withRels.isRelationshipsTruncated()).isFalse();
    assertThat(withRels.getRelationships()).isPresent();
    assertThat(withRels.getRelationships().get())
        .containsExactly(
            new ModelRelationshipDto(
                "rel-dep-1",
                "Dependency",
                "charges",
                "OUTGOING",
                "cls-pay",
                "PaymentService",
                "Class",
                List.of("sync")),
            new ModelRelationshipDto(
                "rel-dep-2",
                "Dependency",
                "",
                "OUTGOING",
                "ll-bus",
                ": EventBus",
                "InteractionLifeLine",
                List.of()),
            new ModelRelationshipDto(
                "rel-dep-3",
                "Realization",
                "implements",
                "INCOMING",
                "cls-api",
                "OrderController",
                "Class",
                List.of()),
            new ModelRelationshipDto(
                "rel-assoc-1",
                "Association",
                "items",
                "OUTGOING",
                "cls-item",
                "OrderItem",
                "Class",
                List.of("composition")),
            new ModelRelationshipDto(
                "rel-assoc-2",
                "Association",
                "places",
                "INCOMING",
                "cls-cust",
                "Customer",
                "Class",
                List.of()),
            new ModelRelationshipDto(
                "",
                "Transit",
                "",
                "TRANSIT_FROM",
                "req-1",
                "Checkout Requirement",
                "Requirement",
                List.of()),
            new ModelRelationshipDto(
                "", "Transit", "", "TRANSIT_TO", "uc-1", "Place Order", "UseCase", List.of()),
            new ModelRelationshipDto(
                "", "Transit", "", "TRANSIT_TO", "missing-transit", "", "", List.of()));

    // Verify 50-item cap and truncation flag
    ISimpleRelationship[] manyRels = new ISimpleRelationship[55];
    for (int i = 0; i < 55; i++) {
      IModelElement target =
          new ModelElementStubBuilder().id("t-" + i).name("Target" + i).modelType("Class").build();
      manyRels[i] = stubSimpleRelationship("r-" + i, "Dependency", "", null, target);
    }
    IModelElement busyElement =
        new ModelElementStubBuilder()
            .id("cls-busy")
            .name("Busy")
            .modelType("Class")
            .fromRelationships(manyRels)
            .build();
    IProject busyProject =
        new ProjectStubBuilder()
            .onGetModelElement(id -> "cls-busy".equals(id) ? busyElement : null)
            .build();
    VpApiGateway busyGateway =
        new VpApiGateway(
            new EdtExecutor(), () -> stubProjectManager(busyProject), new TextSanitizer());

    ElementDetailsDto capped = busyGateway.getElement("cls-busy", false, true, false).orElseThrow();
    assertThat(capped.getRelationships()).isPresent();
    assertThat(capped.getRelationships().get()).hasSize(50);
    assertThat(capped.isRelationshipsTruncated()).isTrue();
  }

  @Test
  void shouldExtractWhereUsedDiagramsSubDiagramsWithDeduplicationCapAndNodeSubDiagramIds() {
    IDiagramUIModel dOverview =
        new DiagramStubBuilder().id("d-1").name("Overview").type("ClassDiagram").build();
    IDiagramUIModel dCheckout =
        new DiagramStubBuilder().id("d-2").name("Checkout").type("InteractionDiagram").build();
    IDiagramUIModel subFlow1 =
        new DiagramStubBuilder()
            .id("sub-1")
            .name("Fulfillment")
            .type("BusinessProcessDiagram")
            .build();
    IDiagramUIModel subFlow2 =
        new DiagramStubBuilder().id("sub-2").name("Refunds").type("ActivityDiagram").build();

    IDiagramElement view1 = stubDiagramElement(dOverview);
    IDiagramElement view1Dup = stubDiagramElement(dOverview);
    IDiagramElement view2 = stubDiagramElement(dCheckout);
    IDiagramElement viewNullDiagram = stubDiagramElement(null);

    IModelElement processElement =
        new ModelElementStubBuilder()
            .id("bp-order")
            .name("Process Order")
            .modelType("BPSubProcess")
            .diagramElements(view1, view1Dup, viewNullDiagram, null, view2)
            .subDiagrams(subFlow1, null, subFlow1, subFlow2)
            .build();

    IShapeUIModel processShape =
        new ShapeStubBuilder()
            .id("sh-bp")
            .shapeType("BPSubProcess")
            .modelElement(processElement)
            .build();
    IDiagramUIModel parentDiagram =
        new DiagramStubBuilder()
            .id("d-parent")
            .name("Main Process")
            .type("BusinessProcessDiagram")
            .shapes(processShape)
            .build();

    IProject project =
        new ProjectStubBuilder()
            .onGetDiagram(id -> "d-parent".equals(id) ? parentDiagram : null)
            .onGetModelElement(id -> "bp-order".equals(id) ? processElement : null)
            .build();

    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    // NodeDto should include deduplicated subDiagramIds
    DiagramGraph graph = gateway.getDiagram("d-parent", false, false).orElseThrow();
    assertThat(graph.getNodes()).hasSize(1);
    assertThat(graph.getNodes().get(0).getSubDiagramIds()).containsExactly("sub-1", "sub-2");

    // Default includeDiagrams=false -> omitted
    ElementDetailsDto defaultDetails =
        gateway.getElement("bp-order", false, false, false).orElseThrow();
    assertThat(defaultDetails.getDiagrams()).isEmpty();
    assertThat(defaultDetails.isDiagramsTruncated()).isFalse();
    assertThat(defaultDetails.getSubDiagrams()).isEmpty();
    assertThat(defaultDetails.isSubDiagramsTruncated()).isFalse();

    // includeDiagrams=true -> deduplicated diagrams & subDiagrams
    ElementDetailsDto withDiagrams =
        gateway.getElement("bp-order", false, false, true).orElseThrow();
    assertThat(withDiagrams.getDiagrams()).isPresent();
    assertThat(withDiagrams.getDiagrams().get())
        .containsExactly(
            new DiagramRefDto("d-1", "Overview", "ClassDiagram"),
            new DiagramRefDto("d-2", "Checkout", "InteractionDiagram"));
    assertThat(withDiagrams.isDiagramsTruncated()).isFalse();
    assertThat(withDiagrams.getSubDiagrams()).isPresent();
    assertThat(withDiagrams.getSubDiagrams().get())
        .containsExactly(
            new DiagramRefDto("sub-1", "Fulfillment", "BusinessProcessDiagram"),
            new DiagramRefDto("sub-2", "Refunds", "ActivityDiagram"));
    assertThat(withDiagrams.isSubDiagramsTruncated()).isFalse();

    // Verify 50-item cap on diagrams and subDiagrams
    IDiagramElement[] manyViews = new IDiagramElement[53];
    IDiagramUIModel[] manySubs = new IDiagramUIModel[52];
    for (int i = 0; i < 53; i++) {
      manyViews[i] =
          stubDiagramElement(
              new DiagramStubBuilder().id("vd-" + i).name("D" + i).type("ClassDiagram").build());
    }
    for (int i = 0; i < 52; i++) {
      manySubs[i] =
          new DiagramStubBuilder().id("sd-" + i).name("S" + i).type("ActivityDiagram").build();
    }
    IModelElement hugeElement =
        new ModelElementStubBuilder()
            .id("el-huge")
            .name("Huge")
            .modelType("Package")
            .diagramElements(manyViews)
            .subDiagrams(manySubs)
            .build();
    IProject hugeProject =
        new ProjectStubBuilder()
            .onGetModelElement(id -> "el-huge".equals(id) ? hugeElement : null)
            .build();
    VpApiGateway hugeGateway =
        new VpApiGateway(
            new EdtExecutor(), () -> stubProjectManager(hugeProject), new TextSanitizer());

    ElementDetailsDto capped = hugeGateway.getElement("el-huge", false, false, true).orElseThrow();
    assertThat(capped.getDiagrams()).isPresent();
    assertThat(capped.getDiagrams().get()).hasSize(50);
    assertThat(capped.isDiagramsTruncated()).isTrue();
    assertThat(capped.getSubDiagrams()).isPresent();
    assertThat(capped.getSubDiagrams().get()).hasSize(50);
    assertThat(capped.isSubDiagramsTruncated()).isTrue();
  }

  private static DiagramManager stubDiagramManager(Supplier<IDiagramUIModel> activeSupplier) {
    return (DiagramManager)
        Proxy.newProxyInstance(
            DiagramManager.class.getClassLoader(),
            new Class<?>[] {DiagramManager.class},
            (proxy, method, args) -> {
              if ("getActiveDiagram".equals(method.getName())) {
                return activeSupplier.get();
              }
              return handleObjectMethods(proxy, method.getName(), args);
            });
  }

  private static ICombinedFragment stubCombinedFragment(
      String id, String name, String modelType, String operator, IModelElement parent) {
    return (ICombinedFragment)
        Proxy.newProxyInstance(
            ICombinedFragment.class.getClassLoader(),
            new Class<?>[] {ICombinedFragment.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return modelType;
                case "getInteractionOperator":
                  return operator;
                case "getParent":
                  return parent;
                case "getModelPropertyByName":
                case "toStereotypeModelArray":
                case "toSubDiagramArray":
                case "getDocumentation":
                case "getHTMLDocumentation":
                  return null;
                default:
                  return handleObjectMethods(proxy, method.getName(), args);
              }
            });
  }

  private static IInteractionOperand stubInteractionOperand(
      String id, String name, String modelType, IModelElement parent, String guardConstraint) {
    IInteractionConstraint guard =
        guardConstraint == null
            ? null
            : (IInteractionConstraint)
                Proxy.newProxyInstance(
                    IInteractionConstraint.class.getClassLoader(),
                    new Class<?>[] {IInteractionConstraint.class},
                    (proxy, method, args) -> {
                      if ("getConstraint".equals(method.getName())) {
                        return guardConstraint;
                      }
                      return handleObjectMethods(proxy, method.getName(), args);
                    });
    return (IInteractionOperand)
        Proxy.newProxyInstance(
            IInteractionOperand.class.getClassLoader(),
            new Class<?>[] {IInteractionOperand.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return modelType;
                case "getParent":
                  return parent;
                case "getGuard":
                  return guard;
                case "getModelPropertyByName":
                case "toStereotypeModelArray":
                case "toSubDiagramArray":
                case "getDocumentation":
                case "getHTMLDocumentation":
                  return null;
                default:
                  return handleObjectMethods(proxy, method.getName(), args);
              }
            });
  }

  @Test
  void shouldPopulateOperationAttributeAndMessageDetailsAutomaticallyInGetElement() {
    IModelElement returnType =
        new ModelElementStubBuilder().id("cls-bool").name("boolean").modelType("Class").build();
    IParameter param =
        (IParameter)
            Proxy.newProxyInstance(
                IParameter.class.getClassLoader(),
                new Class<?>[] {IParameter.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getName":
                      return "orderId";
                    case "getTypeAsText":
                      return "String";
                    case "getTypeAsElement":
                    case "getTypeAsModel":
                    case "getTypeAsString":
                    case "getTypeModifier":
                    case "getMultiplicity":
                    case "getDefaultValueAsText":
                    case "getDefaultValueAsString":
                      return null;
                    case "getDirection":
                      return "in";
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });
    IOperation operation =
        (IOperation)
            Proxy.newProxyInstance(
                IOperation.class.getClassLoader(),
                new Class<?>[] {IOperation.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "op-1";
                    case "getName":
                      return "validate";
                    case "getModelType":
                      return "Operation";
                    case "getVisibility":
                      return "public";
                    case "getReturnTypeAsElement":
                      return returnType;
                    case "getReturnTypeAsText":
                      return "boolean";
                    case "toParameterArray":
                      return new IParameter[] {param};
                    case "isAbstract":
                    case "isStatic":
                    case "isLeaf":
                      return false;
                    case "isQuery":
                      return true;
                    case "getScope":
                      return "instance";
                    case "getParent":
                    case "toChildArray":
                    case "toStereotypeModelArray":
                    case "getDocumentation":
                    case "getHTMLDocumentation":
                    case "getModelPropertyByName":
                    case "getReturnTypeAsModel":
                    case "getReturnTypeAsString":
                    case "getTypeModifier":
                      return null;
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });

    IAttribute attribute =
        (IAttribute)
            Proxy.newProxyInstance(
                IAttribute.class.getClassLoader(),
                new Class<?>[] {IAttribute.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "attr-1";
                    case "getName":
                      return "total";
                    case "getModelType":
                      return "Attribute";
                    case "getVisibility":
                      return "private";
                    case "getTypeAsText":
                      return "Money";
                    case "getMultiplicity":
                      return "1";
                    case "getScope":
                      return "instance";
                    case "isReadOnly":
                      return true;
                    case "isDerived":
                      return false;
                    case "getParent":
                    case "toChildArray":
                    case "toStereotypeModelArray":
                    case "getDocumentation":
                    case "getHTMLDocumentation":
                    case "getModelPropertyByName":
                    case "getTypeAsElement":
                    case "getTypeAsModel":
                    case "getTypeAsString":
                    case "getTypeModifier":
                    case "getInitialValueAsText":
                    case "getInitialValueAsString":
                    case "getInitialValue":
                      return null;
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });

    IActionTypeCall callAction =
        (IActionTypeCall)
            Proxy.newProxyInstance(
                IActionTypeCall.class.getClassLoader(),
                new Class<?>[] {IActionTypeCall.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getOperation":
                      return operation;
                    case "getRecurrenceCondition":
                      return "[valid]";
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });
    IMessage message =
        (IMessage)
            Proxy.newProxyInstance(
                IMessage.class.getClassLoader(),
                new Class<?>[] {IMessage.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "msg-1";
                    case "getName":
                      return "validate(orderId)";
                    case "getModelType":
                      return "Message";
                    case "getActionType":
                      return callAction;
                    case "getSequenceNumber":
                      return "1.1";
                    case "isAsynchronous":
                      return false;
                    case "getType":
                      return IMessage.TYPE_MESSAGE;
                    case "getParent":
                    case "toChildArray":
                    case "toStereotypeModelArray":
                    case "getDocumentation":
                    case "getHTMLDocumentation":
                    case "getModelPropertyByName":
                      return null;
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });

    IProject project =
        new ProjectStubBuilder()
            .onGetModelElement(
                id -> {
                  if ("op-1".equals(id)) {
                    return operation;
                  }
                  if ("attr-1".equals(id)) {
                    return attribute;
                  }
                  if ("msg-1".equals(id)) {
                    return message;
                  }
                  return null;
                })
            .build();
    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    ElementDetailsDto opDto = gateway.getElement("op-1").orElseThrow();
    assertThat(opDto.getOperation()).isPresent();
    OperationDetailsDto opDetails = opDto.getOperation().get();
    assertThat(opDetails.getVisibility()).hasValue("public");
    assertThat(opDetails.getReturnType()).hasValue("boolean");
    assertThat(opDetails.getReturnTypeElementId()).hasValue("cls-bool");
    assertThat(opDetails.isQuery()).isTrue();
    assertThat(opDetails.getParameters()).hasSize(1);
    assertThat(opDto.getAttribute()).isEmpty();
    assertThat(opDto.getMessage()).isEmpty();

    ElementDetailsDto attrDto = gateway.getElement("attr-1").orElseThrow();
    assertThat(attrDto.getAttribute()).isPresent();
    AttributeDetailsDto attrDetails = attrDto.getAttribute().get();
    assertThat(attrDetails.getType()).hasValue("Money");
    assertThat(attrDetails.isReadOnly()).isTrue();
    assertThat(attrDto.getOperation()).isEmpty();

    ElementDetailsDto msgDto = gateway.getElement("msg-1").orElseThrow();
    assertThat(msgDto.getMessage()).isPresent();
    MessageDetailsDto msgDetails = msgDto.getMessage().get();
    assertThat(msgDetails.getMessageKind()).hasValue("synch");
    assertThat(msgDetails.getSequenceNumber()).hasValue("1.1");
    assertThat(msgDetails.getGuard()).hasValue("[valid]");
    assertThat(msgDetails.getOperationId()).hasValue("op-1");
    assertThat(msgDetails.getOperationName()).hasValue("validate");
  }

  @Test
  void shouldExtractTaggedValuesAndUseCaseScenariosOnlyWhenRequested() {
    ITaggedValue[] taggedValues = new ITaggedValue[SemanticDetailExtractor.MAX_TAGGED_VALUES + 1];
    for (int i = 0; i < taggedValues.length; i++) {
      final int idx = i;
      taggedValues[i] =
          (ITaggedValue)
              Proxy.newProxyInstance(
                  ITaggedValue.class.getClassLoader(),
                  new Class<?>[] {ITaggedValue.class},
                  (proxy, method, args) -> {
                    switch (method.getName()) {
                      case "getName":
                        return "tag-" + idx;
                      case "getType":
                        return ITaggedValue.TYPE_STRING;
                      case "getValueAsText":
                        return "val-" + idx;
                      case "getValueAsElement":
                      case "getValueAsModel":
                      case "getTagDefinitionStereotype":
                      case "getValueAsString":
                      case "getHtmlValue":
                      case "getValue":
                        return null;
                      default:
                        return handleObjectMethods(proxy, method.getName(), args);
                    }
                  });
    }
    ITaggedValueContainer tvContainer =
        (ITaggedValueContainer)
            Proxy.newProxyInstance(
                ITaggedValueContainer.class.getClassLoader(),
                new Class<?>[] {ITaggedValueContainer.class},
                (proxy, method, args) -> {
                  if ("toTaggedValueArray".equals(method.getName())) {
                    return taggedValues;
                  }
                  return handleObjectMethods(proxy, method.getName(), args);
                });

    IStep step =
        (IStep)
            Proxy.newProxyInstance(
                IStep.class.getClassLoader(),
                new Class<?>[] {IStep.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "step-1";
                    case "getStepWithReferencedModels":
                      return "User submits checkout";
                    case "getName":
                      return "User submits checkout";
                    case "getType":
                      return IStep.TYPE_NORMAL;
                    case "toStepArray":
                    case "toExtensionArray":
                      return null;
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });
    IStepContainer scenario =
        (IStepContainer)
            Proxy.newProxyInstance(
                IStepContainer.class.getClassLoader(),
                new Class<?>[] {IStepContainer.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "sc-1";
                    case "getName":
                      return "Main Success Scenario";
                    case "toStepArray":
                      return new IStep[] {step};
                    case "toExtensionArray":
                    case "getActivityDiagramId":
                    case "getSequenceDiagramId":
                      return null;
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });
    IUseCase useCase =
        (IUseCase)
            Proxy.newProxyInstance(
                IUseCase.class.getClassLoader(),
                new Class<?>[] {IUseCase.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "uc-1";
                    case "getName":
                      return "Checkout";
                    case "getModelType":
                      return "UseCase";
                    case "getTaggedValues":
                      return tvContainer;
                    case "getPreConditions":
                      return "Cart is non-empty";
                    case "getPostConditions":
                      return "Order created";
                    case "toStepContainerArray":
                      return new IStepContainer[] {scenario};
                    case "getUseCaseDescription":
                    case "toAlternativeUseCaseDescriptionArray":
                    case "getParent":
                    case "toChildArray":
                    case "toStereotypeModelArray":
                    case "getDocumentation":
                    case "getHTMLDocumentation":
                    case "getModelPropertyByName":
                      return null;
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });

    IProject project =
        new ProjectStubBuilder()
            .onGetModelElement(id -> "uc-1".equals(id) ? useCase : null)
            .build();
    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    ElementDetailsDto withoutFlags =
        gateway.getElement("uc-1", false, false, false, false, false).orElseThrow();
    assertThat(withoutFlags.getTaggedValues()).isEmpty();
    assertThat(withoutFlags.isTaggedValuesTruncated()).isFalse();
    assertThat(withoutFlags.getUseCase()).isEmpty();

    ElementDetailsDto withFlags =
        gateway.getElement("uc-1", false, false, false, true, true).orElseThrow();
    assertThat(withFlags.getTaggedValues()).isPresent();
    assertThat(withFlags.getTaggedValues().get())
        .hasSize(SemanticDetailExtractor.MAX_TAGGED_VALUES);
    assertThat(withFlags.isTaggedValuesTruncated()).isTrue();
    assertThat(withFlags.getUseCase()).isPresent();
    UseCaseDetailsDto ucDetails = withFlags.getUseCase().get();
    assertThat(ucDetails.getPreConditions()).hasValue("Cart is non-empty");
    assertThat(ucDetails.getPostConditions()).hasValue("Order created");
    assertThat(ucDetails.getScenarios()).hasSize(1);
    assertThat(ucDetails.getScenarios().get(0).getSteps()).hasSize(1);
  }

  @Test
  void shouldPopulateMessageDetailsOnDiagramEdges() {
    IMessage asyncMessage =
        (IMessage)
            Proxy.newProxyInstance(
                IMessage.class.getClassLoader(),
                new Class<?>[] {IMessage.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getId":
                      return "m-msg-1";
                    case "getName":
                      return "emitEvent";
                    case "getModelType":
                      return "Message";
                    case "getActionType":
                      return null;
                    case "getSequenceNumber":
                      return "2";
                    case "isAsynchronous":
                      return true;
                    case "getType":
                      return IMessage.TYPE_MESSAGE;
                    default:
                      return handleObjectMethods(proxy, method.getName(), args);
                  }
                });
    IModelElement plainRel =
        new ModelElementStubBuilder().id("m-rel-1").name("uses").modelType("Dependency").build();

    IConnectorUIModel msgConnector =
        new ConnectorStubBuilder()
            .id("c-msg")
            .shapeType("Message")
            .modelElement(asyncMessage)
            .points(new Point(10, 10))
            .build();
    IConnectorUIModel relConnector =
        new ConnectorStubBuilder()
            .id("c-rel")
            .shapeType("Dependency")
            .modelElement(plainRel)
            .points(new Point(10, 20))
            .build();

    IDiagramUIModel diagram =
        new DiagramStubBuilder()
            .id("d-seq")
            .name("Flow")
            .type("InteractionDiagram")
            .connectors(msgConnector, relConnector)
            .build();
    IProject project =
        new ProjectStubBuilder().onGetDiagram(id -> "d-seq".equals(id) ? diagram : null).build();
    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    DiagramGraph graph = gateway.getDiagram("d-seq", false, false).orElseThrow();
    assertThat(graph.getEdges()).hasSize(2);
    EdgeDto msgEdge = graph.getEdges().get(0);
    assertThat(msgEdge.message()).isPresent();
    assertThat(msgEdge.message().get().getMessageKind()).hasValue("asynch");
    assertThat(msgEdge.message().get().getSequenceNumber()).hasValue("2");
    EdgeDto relEdge = graph.getEdges().get(1);
    assertThat(relEdge.message()).isEmpty();
  }

  @Test
  void shouldSearchElementsOnSwingEdtWithFiltersPaginationAndNullProjectHandling() {
    AtomicBoolean searchedOnEdt = new AtomicBoolean(false);
    IModelElement orderSvc =
        new ModelElementStubBuilder()
            .id("e-1")
            .name("OrderService")
            .modelType("Class")
            .stereotypes(stubStereotype("service"))
            .build();
    IModelElement orderRepo =
        new ModelElementStubBuilder()
            .id("e-2")
            .name("OrderRepository")
            .modelType("Interface")
            .stereotypes(stubStereotype("repository"))
            .build();

    IProject project =
        new ProjectStubBuilder()
            .allElementsSupplier(
                () -> {
                  searchedOnEdt.set(SwingUtilities.isEventDispatchThread());
                  return List.of(orderSvc, orderRepo).iterator();
                })
            .build();
    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    ElementSearchResultDto result = gateway.searchElements("order", "Class", "service", 50, 0);

    assertThat(searchedOnEdt.get()).isTrue();
    assertThat(result.getTotal()).isEqualTo(1);
    assertThat(result.getItems()).hasSize(1);
    assertThat(result.getItems().get(0).getId()).isEqualTo("e-1");
    assertThat(result.isHasMore()).isFalse();

    VpApiGateway emptyGateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(null), new TextSanitizer());
    ElementSearchResultDto emptyResult = emptyGateway.searchElements("order", null, null, 50, 0);
    assertThat(emptyResult.getTotal()).isZero();
    assertThat(emptyResult.getItems()).isEmpty();
  }

  @Test
  void shouldFallbackToChildSubtreeWhenGetModelElementByIdReturnsNull() {
    IModelElement attrChild =
        new ModelElementStubBuilder()
            .id("attr-1")
            .name("maxRetries")
            .modelType("Attribute")
            .build();
    IModelElement ownerClass =
        new ModelElementStubBuilder()
            .id("cls-1")
            .name("OrderService")
            .modelType("Class")
            .children(attrChild)
            .build();

    IProject project =
        new ProjectStubBuilder()
            .onGetModelElement(id -> "cls-1".equals(id) ? ownerClass : null)
            .allElementsSupplier(() -> List.of(ownerClass).iterator())
            .build();
    VpApiGateway gateway =
        new VpApiGateway(new EdtExecutor(), () -> stubProjectManager(project), new TextSanitizer());

    Optional<ElementDetailsDto> found =
        gateway.getElement("attr-1", false, false, false, false, false);
    assertThat(found).isPresent();
    assertThat(found.get().getId()).isEqualTo("attr-1");
    assertThat(found.get().getName()).isEqualTo("maxRetries");
    assertThat(found.get().getModelType()).isEqualTo("Attribute");
  }

  private static ProjectManager stubProjectManager(IProject project) {
    return (ProjectManager)
        Proxy.newProxyInstance(
            ProjectManager.class.getClassLoader(),
            new Class<?>[] {ProjectManager.class},
            (proxy, method, args) -> {
              if ("getProject".equals(method.getName())) {
                return project;
              }
              return handleObjectMethods(proxy, method.getName(), args);
            });
  }

  private static IStereotype stubStereotype(String name) {
    return (IStereotype)
        Proxy.newProxyInstance(
            IStereotype.class.getClassLoader(),
            new Class<?>[] {IStereotype.class},
            (proxy, method, args) -> {
              if ("getName".equals(method.getName())) {
                return name;
              }
              return handleObjectMethods(proxy, method.getName(), args);
            });
  }

  private static ISimpleRelationship stubSimpleRelationship(
      String id,
      String modelType,
      String name,
      IModelElement from,
      IModelElement to,
      IStereotype... stereotypes) {
    return (ISimpleRelationship)
        Proxy.newProxyInstance(
            ISimpleRelationship.class.getClassLoader(),
            new Class<?>[] {ISimpleRelationship.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getModelType":
                  return modelType;
                case "getName":
                  return name;
                case "getFrom":
                  return from;
                case "getTo":
                  return to;
                case "toStereotypeModelArray":
                  return stereotypes;
                default:
                  return handleObjectMethods(proxy, method.getName(), args);
              }
            });
  }

  private static IEndRelationship stubEndRelationship(
      String id,
      String modelType,
      String name,
      IModelElement from,
      IModelElement to,
      IStereotype... stereotypes) {
    return (IEndRelationship)
        Proxy.newProxyInstance(
            IEndRelationship.class.getClassLoader(),
            new Class<?>[] {IEndRelationship.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getModelType":
                  return modelType;
                case "getName":
                  return name;
                case "getFrom":
                  return from;
                case "getTo":
                  return to;
                case "toStereotypeModelArray":
                  return stereotypes;
                default:
                  return handleObjectMethods(proxy, method.getName(), args);
              }
            });
  }

  private static IRelationshipEnd stubRelationshipEnd(
      IEndRelationship endRelationship, IRelationshipEnd oppositeEnd, IModelElement modelElement) {
    return (IRelationshipEnd)
        Proxy.newProxyInstance(
            IRelationshipEnd.class.getClassLoader(),
            new Class<?>[] {IRelationshipEnd.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getEndRelationship":
                  return endRelationship;
                case "getOppositeEnd":
                  return oppositeEnd;
                case "getModelElement":
                  return modelElement;
                default:
                  return handleObjectMethods(proxy, method.getName(), args);
              }
            });
  }

  @Test
  void shouldExportDiagramAsPngAndSvgOnEdtAndCleanUpTempFiles() {
    AtomicBoolean exportedOnEdt = new AtomicBoolean(false);
    AtomicReference<File> capturedTempFile = new AtomicReference<>();
    AtomicReference<ExportDiagramAsImageOption> capturedOption = new AtomicReference<>();
    byte[] fakePngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A};
    String fakeSvgContent = "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect/></svg>";

    IDiagramUIModel diagram =
        new DiagramStubBuilder().id("diag-exp-1").name("Checkout").type("ClassDiagram").build();
    IProject project =
        new ProjectStubBuilder()
            .onGetDiagram(id -> "diag-exp-1".equals(id) ? diagram : null)
            .build();

    ModelConvertionManager mcm =
        (ModelConvertionManager)
            Proxy.newProxyInstance(
                ModelConvertionManager.class.getClassLoader(),
                new Class<?>[] {ModelConvertionManager.class},
                (proxy, method, args) -> {
                  if ("exportDiagramAsImage".equals(method.getName()) && args.length == 3) {
                    exportedOnEdt.set(SwingUtilities.isEventDispatchThread());
                    File target = (File) args[1];
                    ExportDiagramAsImageOption option = (ExportDiagramAsImageOption) args[2];
                    capturedTempFile.set(target);
                    capturedOption.set(option);
                    if (option.getImageType() == ExportDiagramAsImageOption.IMAGE_TYPE_SVG) {
                      Files.writeString(target.toPath(), fakeSvgContent, StandardCharsets.UTF_8);
                      option.setResult(stubExportResult(800, 600, 0, 0));
                    } else {
                      Files.write(target.toPath(), fakePngBytes);
                      option.setResult(stubExportResult(800, 600, 1600, 1200));
                    }
                  }
                  return null;
                });

    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(project),
            () -> null,
            () -> mcm,
            new TextSanitizer());

    Optional<DiagramImageExportDto> pngOpt =
        gateway.exportDiagramImage("diag-exp-1", new ExportDiagramImageRequest("png", 2.0));
    assertThat(exportedOnEdt.get()).isTrue();
    assertThat(pngOpt).isPresent();
    DiagramImageExportDto png = pngOpt.get();
    assertThat(png.getDiagramId()).isEqualTo("diag-exp-1");
    assertThat(png.getFormat()).isEqualTo("png");
    assertThat(png.getMimeType()).isEqualTo("image/png");
    assertThat(png.getWidth()).isEqualTo(1600);
    assertThat(png.getHeight()).isEqualTo(1200);
    assertThat(png.getDataBase64()).isEqualTo(Base64.getEncoder().encodeToString(fakePngBytes));
    assertThat(png.getSvg()).isNull();
    assertThat(capturedOption.get().getImageType())
        .isEqualTo(ExportDiagramAsImageOption.IMAGE_TYPE_PNG);
    assertThat(capturedOption.get().getScale()).isEqualTo(2.0f);
    assertThat(capturedTempFile.get().exists()).isFalse();

    Optional<DiagramImageExportDto> svgOpt =
        gateway.exportDiagramImage("diag-exp-1", new ExportDiagramImageRequest("svg", 1.5));
    assertThat(svgOpt).isPresent();
    DiagramImageExportDto svg = svgOpt.get();
    assertThat(svg.getFormat()).isEqualTo("svg");
    assertThat(svg.getMimeType()).isEqualTo("image/svg+xml");
    assertThat(svg.getWidth()).isEqualTo(800);
    assertThat(svg.getHeight()).isEqualTo(600);
    assertThat(svg.getSvg()).isEqualTo(fakeSvgContent);
    assertThat(svg.getDataBase64()).isNull();
    assertThat(capturedOption.get().getImageType())
        .isEqualTo(ExportDiagramAsImageOption.IMAGE_TYPE_SVG);
    assertThat(capturedTempFile.get().exists()).isFalse();
  }

  @Test
  void shouldValidateAndHandleEdgeCasesForExportDiagramImage() {
    IDiagramUIModel diagram =
        new DiagramStubBuilder().id("diag-empty").name("Empty").type("ClassDiagram").build();
    IProject project =
        new ProjectStubBuilder()
            .onGetDiagram(id -> "diag-empty".equals(id) ? diagram : null)
            .build();

    AtomicReference<File> emptyTempFile = new AtomicReference<>();
    ModelConvertionManager emptyMcm =
        (ModelConvertionManager)
            Proxy.newProxyInstance(
                ModelConvertionManager.class.getClassLoader(),
                new Class<?>[] {ModelConvertionManager.class},
                (proxy, method, args) -> {
                  if ("exportDiagramAsImage".equals(method.getName()) && args.length == 3) {
                    emptyTempFile.set((File) args[1]);
                  }
                  return null;
                });

    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(project),
            () -> null,
            () -> emptyMcm,
            new TextSanitizer());

    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> gateway.exportDiagramImage("../bad", null))
        .isInstanceOf(VpValidationException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                gateway.exportDiagramImage("diag-empty", new ExportDiagramImageRequest("gif", 1.0)))
        .isInstanceOf(VpValidationException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                gateway.exportDiagramImage("diag-empty", new ExportDiagramImageRequest("png", 0.1)))
        .isInstanceOf(VpValidationException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                gateway.exportDiagramImage("diag-empty", new ExportDiagramImageRequest("png", 5.0)))
        .isInstanceOf(VpValidationException.class);

    assertThat(gateway.exportDiagramImage("missing-diag", null)).isEmpty();

    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> gateway.exportDiagramImage("diag-empty", null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("empty image export");
    assertThat(emptyTempFile.get()).isNotNull();
    assertThat(emptyTempFile.get().exists()).isFalse();

    VpApiGateway noManagerGateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(project),
            () -> null,
            () -> null,
            new TextSanitizer());
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> noManagerGateway.exportDiagramImage("diag-empty", null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ModelConvertionManager is unavailable");

    VpApiGateway noProjectGateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(null),
            () -> null,
            () -> emptyMcm,
            new TextSanitizer());
    assertThat(noProjectGateway.exportDiagramImage("diag-empty", null)).isEmpty();
  }

  @Test
  void shouldRejectOversizedExportImageAndCleanUpTempFile() {
    IDiagramUIModel diagram =
        new DiagramStubBuilder().id("diag-big").name("Big").type("ClassDiagram").build();
    IProject project =
        new ProjectStubBuilder().onGetDiagram(id -> "diag-big".equals(id) ? diagram : null).build();

    AtomicReference<File> oversizedTempFile = new AtomicReference<>();
    ModelConvertionManager oversizedMcm =
        (ModelConvertionManager)
            Proxy.newProxyInstance(
                ModelConvertionManager.class.getClassLoader(),
                new Class<?>[] {ModelConvertionManager.class},
                (proxy, method, args) -> {
                  if ("exportDiagramAsImage".equals(method.getName()) && args.length == 3) {
                    File outFile = (File) args[1];
                    oversizedTempFile.set(outFile);
                    java.nio.file.Files.write(outFile.toPath(), new byte[128]);
                  }
                  return null;
                });

    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(),
            () -> stubProjectManager(project),
            () -> null,
            () -> oversizedMcm,
            new TextSanitizer(),
            64L);

    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> gateway.exportDiagramImage("diag-big", new ExportDiagramImageRequest("png", 1.0)))
        .isInstanceOf(VpPayloadTooLargeException.class)
        .hasMessageContaining("64 bytes")
        .hasMessageContaining("128 bytes");
    assertThat(oversizedTempFile.get()).isNotNull();
    assertThat(oversizedTempFile.get().exists()).isFalse();
  }

  private static ExportDiagramAsImageResult stubExportResult(
      int origW, int origH, int scaledW, int scaledH) {
    return (ExportDiagramAsImageResult)
        Proxy.newProxyInstance(
            ExportDiagramAsImageResult.class.getClassLoader(),
            new Class<?>[] {ExportDiagramAsImageResult.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getOriginalWidth":
                  return origW;
                case "getOriginalHeight":
                  return origH;
                case "getScaledWidth":
                  return scaledW;
                case "getScaledHeight":
                  return scaledH;
                default:
                  return handleObjectMethods(proxy, method.getName(), args);
              }
            });
  }

  private static IDiagramElement stubDiagramElement(IDiagramUIModel diagram) {
    return (IDiagramElement)
        Proxy.newProxyInstance(
            IDiagramElement.class.getClassLoader(),
            new Class<?>[] {IDiagramElement.class},
            (proxy, method, args) -> {
              if ("getDiagramUIModel".equals(method.getName())) {
                return diagram;
              }
              return handleObjectMethods(proxy, method.getName(), args);
            });
  }

  private static Object stubDefault(
      Object proxy, String methodName, Object[] args, Class<?> returnType) {
    if ("equals".equals(methodName)
        || "hashCode".equals(methodName)
        || "toString".equals(methodName)) {
      return handleObjectMethods(proxy, methodName, args);
    }
    if (returnType == boolean.class) {
      return false;
    }
    if (returnType == int.class) {
      return 0;
    }
    return null;
  }

  private static Object handleObjectMethods(Object proxy, String methodName, Object[] args) {
    if ("equals".equals(methodName)) {
      return proxy == (args != null && args.length > 0 ? args[0] : null);
    }
    if ("hashCode".equals(methodName)) {
      return System.identityHashCode(proxy);
    }
    if ("toString".equals(methodName)) {
      return "VpStub@" + Integer.toHexString(System.identityHashCode(proxy));
    }
    throw new UnsupportedOperationException("Unexpected call: " + methodName);
  }

  private static final class ProjectStubBuilder {
    private Supplier<String> nameSupplier = () -> "";
    private Supplier<File> projectFileSupplier = () -> null;
    private Supplier<com.vp.plugin.model.IProjectProperties> projectPropertiesSupplier = () -> null;
    private Supplier<IDiagramUIModel[]> diagramsSupplier = () -> null;
    private java.util.function.Function<String, IDiagramUIModel> getDiagramFn = id -> null;
    private java.util.function.Function<String, IModelElement> getElementFn = id -> null;
    private Supplier<java.util.Iterator<?>> allElementsSupplier = () -> List.of().iterator();

    ProjectStubBuilder nameSupplier(Supplier<String> supplier) {
      this.nameSupplier = supplier;
      return this;
    }

    ProjectStubBuilder projectFileSupplier(Supplier<File> supplier) {
      this.projectFileSupplier = supplier;
      return this;
    }

    ProjectStubBuilder projectPropertiesSupplier(
        Supplier<com.vp.plugin.model.IProjectProperties> supplier) {
      this.projectPropertiesSupplier = supplier;
      return this;
    }

    ProjectStubBuilder diagramsSupplier(Supplier<IDiagramUIModel[]> supplier) {
      this.diagramsSupplier = supplier;
      return this;
    }

    ProjectStubBuilder onGetDiagram(java.util.function.Function<String, IDiagramUIModel> fn) {
      this.getDiagramFn = fn;
      return this;
    }

    ProjectStubBuilder onGetModelElement(java.util.function.Function<String, IModelElement> fn) {
      this.getElementFn = fn;
      return this;
    }

    ProjectStubBuilder allElementsSupplier(Supplier<java.util.Iterator<?>> supplier) {
      this.allElementsSupplier = supplier;
      return this;
    }

    IProject build() {
      return (IProject)
          Proxy.newProxyInstance(
              IProject.class.getClassLoader(),
              new Class<?>[] {IProject.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getName":
                    return nameSupplier.get();
                  case "getProjectFile":
                    return projectFileSupplier.get();
                  case "getProjectProperties":
                    return projectPropertiesSupplier.get();
                  case "isModified":
                    return false;
                  case "toDiagramArray":
                    return diagramsSupplier.get();
                  case "getDiagramById":
                    return getDiagramFn.apply((String) args[0]);
                  case "getModelElementById":
                    return getElementFn.apply((String) args[0]);
                  case "allLevelModelElementIterator":
                    return allElementsSupplier.get();
                  case "toModelElementArray":
                    return new IModelElement[0];
                  default:
                    return handleObjectMethods(proxy, method.getName(), args);
                }
              });
    }
  }

  private static final class DiagramStubBuilder {
    private String id;
    private String name;
    private String type;
    private String documentation;
    private String htmlDocumentation;
    private IShapeUIModel[] shapes;
    private IConnectorUIModel[] connectors;

    DiagramStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    DiagramStubBuilder name(String name) {
      this.name = name;
      return this;
    }

    DiagramStubBuilder type(String type) {
      this.type = type;
      return this;
    }

    DiagramStubBuilder htmlDocumentation(String htmlDocumentation) {
      this.htmlDocumentation = htmlDocumentation;
      return this;
    }

    DiagramStubBuilder shapes(IShapeUIModel... shapes) {
      this.shapes = shapes;
      return this;
    }

    DiagramStubBuilder connectors(IConnectorUIModel... connectors) {
      this.connectors = connectors;
      return this;
    }

    IDiagramUIModel build() {
      return (IDiagramUIModel)
          Proxy.newProxyInstance(
              IDiagramUIModel.class.getClassLoader(),
              new Class<?>[] {IDiagramUIModel.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getId":
                    return id;
                  case "getName":
                    return name;
                  case "getType":
                    return type;
                  case "getDocumentation":
                    return documentation;
                  case "getHtmlDocumentation":
                    return htmlDocumentation;
                  case "toShapeUIModelArray":
                    return shapes;
                  case "toConnectorUIModelArray":
                    return connectors;
                  default:
                    return handleObjectMethods(proxy, method.getName(), args);
                }
              });
    }
  }

  private static final class ShapeStubBuilder {
    private String id;
    private String shapeType;
    private String customText;
    private IModelElement modelElement;
    private IDiagramElement parent;
    private IDiagramElement groupParent;
    private IShapeUIModel[] children;
    private int x;
    private int y;
    private int width;
    private int height;

    ShapeStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    ShapeStubBuilder shapeType(String shapeType) {
      this.shapeType = shapeType;
      return this;
    }

    ShapeStubBuilder customText(String customText) {
      this.customText = customText;
      return this;
    }

    ShapeStubBuilder modelElement(IModelElement modelElement) {
      this.modelElement = modelElement;
      return this;
    }

    ShapeStubBuilder parent(IDiagramElement parent) {
      this.parent = parent;
      return this;
    }

    ShapeStubBuilder children(IShapeUIModel... children) {
      this.children = children;
      return this;
    }

    ShapeStubBuilder bounds(int x, int y, int width, int height) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      return this;
    }

    IShapeUIModel build() {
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
                  case "getCustomText":
                    return customText;
                  case "getModelElement":
                    return modelElement;
                  case "getParent":
                    return parent;
                  case "getGroupParent":
                    return groupParent;
                  case "toChildArray":
                    return children;
                  case "getX":
                    return x;
                  case "getY":
                    return y;
                  case "getWidth":
                    return width;
                  case "getHeight":
                    return height;
                  default:
                    return handleObjectMethods(proxy, method.getName(), args);
                }
              });
    }
  }

  private static final class ConnectorStubBuilder {
    private String id;
    private String shapeType;
    private IModelElement modelElement;
    private IShapeUIModel fromShape;
    private IShapeUIModel toShape;
    private IConnectorUIModel fromConnector;
    private IConnectorUIModel toConnector;
    private Point[] points;

    ConnectorStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    ConnectorStubBuilder points(Point... points) {
      this.points = points;
      return this;
    }

    ConnectorStubBuilder shapeType(String shapeType) {
      this.shapeType = shapeType;
      return this;
    }

    ConnectorStubBuilder modelElement(IModelElement modelElement) {
      this.modelElement = modelElement;
      return this;
    }

    ConnectorStubBuilder fromShape(IShapeUIModel fromShape) {
      this.fromShape = fromShape;
      return this;
    }

    ConnectorStubBuilder toShape(IShapeUIModel toShape) {
      this.toShape = toShape;
      return this;
    }

    ConnectorStubBuilder fromConnector(IConnectorUIModel fromConnector) {
      this.fromConnector = fromConnector;
      return this;
    }

    IConnectorUIModel build() {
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
                    return modelElement;
                  case "getFromShape":
                    return fromShape;
                  case "getToShape":
                    return toShape;
                  case "getFromConnector":
                    return fromConnector;
                  case "getToConnector":
                    return toConnector;
                  case "getPoints":
                    return points;
                  default:
                    return handleObjectMethods(proxy, method.getName(), args);
                }
              });
    }
  }

  private static final class ModelElementStubBuilder {
    private final Map<String, Object> values = new HashMap<>();
    private final Map<String, Object> properties = new HashMap<>();

    ModelElementStubBuilder id(String id) {
      values.put("getId", id);
      return this;
    }

    ModelElementStubBuilder property(String propName, Object value) {
      properties.put(propName, value);
      return this;
    }

    ModelElementStubBuilder name(String name) {
      values.put("getName", name);
      return this;
    }

    ModelElementStubBuilder modelType(String modelType) {
      values.put("getModelType", modelType);
      return this;
    }

    ModelElementStubBuilder parent(IModelElement parent) {
      values.put("getParent", parent);
      return this;
    }

    ModelElementStubBuilder children(IModelElement... children) {
      values.put("toChildArray", children);
      return this;
    }

    ModelElementStubBuilder stereotypes(IStereotype... stereotypes) {
      values.put("toStereotypeModelArray", stereotypes);
      return this;
    }

    ModelElementStubBuilder documentation(String documentation) {
      values.put("getDocumentation", documentation);
      return this;
    }

    ModelElementStubBuilder htmlDocumentation(String htmlDocumentation) {
      values.put("getHTMLDocumentation", htmlDocumentation);
      return this;
    }

    ModelElementStubBuilder fromRelationships(ISimpleRelationship... rels) {
      values.put("toFromRelationshipArray", rels);
      return this;
    }

    ModelElementStubBuilder toRelationships(ISimpleRelationship... rels) {
      values.put("toToRelationshipArray", rels);
      return this;
    }

    ModelElementStubBuilder fromRelationshipEnds(IRelationshipEnd... ends) {
      values.put("toFromRelationshipEndArray", ends);
      return this;
    }

    ModelElementStubBuilder toRelationshipEnds(IRelationshipEnd... ends) {
      values.put("toToRelationshipEndArray", ends);
      return this;
    }

    ModelElementStubBuilder diagramElements(IDiagramElement... elements) {
      values.put("getDiagramElements", elements);
      return this;
    }

    ModelElementStubBuilder subDiagrams(IDiagramUIModel... diagrams) {
      values.put("toSubDiagramArray", diagrams);
      return this;
    }

    ModelElementStubBuilder transitFrom(String transitFrom) {
      values.put("getTransitFrom", transitFrom);
      return this;
    }

    ModelElementStubBuilder transitTo(String transitTo) {
      values.put("getTransitTo", transitTo);
      return this;
    }

    IModelElement build() {
      return buildProxy(IModelElement.class);
    }

    IHasChildrenBaseModelElement buildHasChildren() {
      return buildProxy(IHasChildrenBaseModelElement.class);
    }

    @SuppressWarnings("unchecked")
    private <T extends IModelElement> T buildProxy(Class<T> iface) {
      return (T)
          Proxy.newProxyInstance(
              iface.getClassLoader(),
              new Class<?>[] {iface},
              (proxy, method, args) -> {
                String name = method.getName();
                if ("getModelPropertyByName".equals(name)) {
                  String propName = (String) args[0];
                  if (!properties.containsKey(propName)) {
                    return null;
                  }
                  Object val = properties.get(propName);
                  return new IModelProperty(propName, IModelProperty.TYPE_STRING, null) {
                    @Override
                    public void setValue(Object v) {
                      throw new UnsupportedOperationException();
                    }

                    @Override
                    public Object getValue() {
                      return val;
                    }

                    @Override
                    public boolean isAllowModify() {
                      return false;
                    }
                  };
                }
                if (values.containsKey(name)
                    || "getId".equals(name)
                    || "getName".equals(name)
                    || "getModelType".equals(name)
                    || "getParent".equals(name)
                    || "toChildArray".equals(name)
                    || "toStereotypeModelArray".equals(name)
                    || "getDocumentation".equals(name)
                    || "getHTMLDocumentation".equals(name)
                    || "toFromRelationshipArray".equals(name)
                    || "toToRelationshipArray".equals(name)
                    || "toFromRelationshipEndArray".equals(name)
                    || "toToRelationshipEndArray".equals(name)
                    || "getDiagramElements".equals(name)
                    || "toSubDiagramArray".equals(name)
                    || "getTransitFrom".equals(name)
                    || "getTransitTo".equals(name)) {
                  return values.get(name);
                }
                return handleObjectMethods(proxy, name, args);
              });
    }
  }
}
