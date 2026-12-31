package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivation;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INOTE;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.IUseCase;
import java.awt.Point;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SampleFixtureGeneratorTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldPopulateOrderProcessingFixtureAndSaveToTargetPath(@TempDir Path tempDir) {
    RecordingFixtureContext ctx = new RecordingFixtureContext();
    SampleFixtureGenerator generator =
        new SampleFixtureGenerator(
            new EdtExecutor(5, TimeUnit.SECONDS),
            () -> ctx.projectManager,
            () -> ctx.diagramManager,
            () -> ctx.factory);

    Path targetFile = tempDir.resolve("nested/sample.vpp");
    generator.generateAndSave(targetFile);

    assertThat(ctx.transactionStarted.get()).isTrue();
    assertThat(ctx.transactionEnded.get()).isTrue();
    assertThat(ctx.savedAsFile.get()).isEqualTo(targetFile.toAbsolutePath().normalize().toFile());
    assertThat(ctx.savedInPlace.get()).isFalse();

    // 5 diagrams created with expected types and names (3 UML + 2 BPMN 2.0)
    assertThat(ctx.diagrams).hasSize(5);
    assertThat(ctx.diagramTypes)
        .containsExactly(
            IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM,
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            IDiagramTypeConstants.DIAGRAM_TYPE_USE_CASE_DIAGRAM,
            IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM,
            IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM);
    assertThat(ctx.diagrams)
        .extracting(d -> ctx.stateOf(d).get("name"))
        .containsExactly(
            "Core Domain",
            "Order Checkout Flow",
            "System Use Cases",
            "Payment Sub-Process (BPMN)",
            "Order Fulfillment (BPMN)");

    // Package hierarchy: core -> domain
    List<Object> packages = ctx.createdByType.get(IPackage.class);
    assertThat(packages).hasSize(2);
    Object corePkg = packages.get(0);
    Object domainPkg = packages.get(1);
    assertThat(ctx.stateOf(corePkg).get("name")).isEqualTo("core");
    assertThat(ctx.stateOf(domainPkg).get("name")).isEqualTo("domain");
    assertThat(ctx.listOf(corePkg, "children")).containsExactly(domainPkg);

    // Classes in domain: Notifier, OrderService, EmailNotifier
    List<Object> classes = ctx.createdByType.get(IClass.class);
    assertThat(classes).hasSize(3);
    Object notifier = classes.get(0);
    Object orderService = classes.get(1);
    Object emailNotifier = classes.get(2);
    assertThat(ctx.listOf(domainPkg, "children"))
        .containsExactly(notifier, orderService, emailNotifier);

    assertThat(ctx.stateOf(notifier).get("name")).isEqualTo("Notifier");
    assertThat(ctx.listOf(notifier, "stereotypes")).containsExactly("interface");
    assertThat(ctx.listOf(notifier, "operations")).hasSize(1);
    Object sendOp = ctx.listOf(notifier, "operations").get(0);
    assertThat(ctx.stateOf(sendOp).get("name")).isEqualTo("send");
    assertThat(ctx.stateOf(sendOp).get("visibility")).isEqualTo(IOperation.VISIBILITY_PUBLIC);
    assertThat(ctx.stateOf(sendOp).get("returnType")).isEqualTo("boolean");
    assertThat(ctx.listOf(sendOp, "parameters")).hasSize(2);

    assertThat(ctx.stateOf(orderService).get("name")).isEqualTo("OrderService");
    assertThat(ctx.listOf(orderService, "stereotypes")).containsExactly("service");
    assertThat(ctx.stateOf(orderService).get("documentation"))
        .isEqualTo("Coordinates order placement.");
    assertThat(ctx.stateOf(orderService).get("htmlDocumentation")).isEqualTo("");

    // Tagged values on OrderService
    Object tvContainer = ctx.stateOf(orderService).get("taggedValues");
    assertThat(tvContainer).isNotNull();
    List<Object> taggedValues = ctx.listOf(tvContainer, "taggedValues");
    assertThat(taggedValues).hasSize(2);
    assertThat(taggedValues)
        .extracting(tv -> ctx.stateOf(tv).get("name") + "=" + ctx.stateOf(tv).get("value"))
        .containsExactly("owner=platform", "tier=critical");

    // Attribute on OrderService
    List<Object> attrs = ctx.listOf(orderService, "attributes");
    assertThat(attrs).hasSize(1);
    Object maxRetries = attrs.get(0);
    assertThat(ctx.stateOf(maxRetries).get("name")).isEqualTo("maxRetries");
    assertThat(ctx.stateOf(maxRetries).get("visibility")).isEqualTo(IAttribute.VISIBILITY_PRIVATE);
    assertThat(ctx.stateOf(maxRetries).get("type")).isEqualTo("int");
    assertThat(ctx.stateOf(maxRetries).get("initialValue")).isEqualTo("3");
    assertThat(ctx.stateOf(maxRetries).get("multiplicity")).isEqualTo("1");

    // Operation on OrderService
    List<Object> orderOps = ctx.listOf(orderService, "operations");
    assertThat(orderOps).hasSize(1);
    Object placeOrderOp = orderOps.get(0);
    assertThat(ctx.stateOf(placeOrderOp).get("name")).isEqualTo("placeOrder");
    assertThat(ctx.listOf(placeOrderOp, "parameters")).hasSize(2);

    // Unnamed NOTE
    List<Object> notes = ctx.createdByType.get(INOTE.class);
    assertThat(notes).hasSize(1);
    assertThat(ctx.stateOf(notes.get(0)).get("name")).isEqualTo("");
    assertThat(ctx.stateOf(notes.get(0)).get("description")).isEqualTo("Sample fixture note");
    assertThat(ctx.stateOf(notes.get(0)).get("documentation")).isEqualTo("Sample fixture note");

    // Realization & Associations (VP 18.1 stores IRealization inverted: from=interface,
    // to=implementer)
    List<Object> realizations = ctx.createdByType.get(IRealization.class);
    assertThat(realizations).hasSize(1);
    assertThat(ctx.stateOf(realizations.get(0)).get("from")).isSameAs(notifier);
    assertThat(ctx.stateOf(realizations.get(0)).get("to")).isSameAs(emailNotifier);

    List<Object> associations = ctx.createdByType.get(IAssociation.class);
    assertThat(associations).hasSize(2);
    assertThat(ctx.stateOf(associations.get(0)).get("name")).isEqualTo("notifier");
    assertThat(ctx.stateOf(associations.get(0)).get("from")).isSameAs(orderService);
    assertThat(ctx.stateOf(associations.get(0)).get("to")).isSameAs(notifier);

    // Sequence diagram elements & strictly increasing Y message coordinates
    List<Object> interactionActors = ctx.createdByType.get(IInteractionActor.class);
    assertThat(interactionActors).hasSize(1);
    Object customerActor = ctx.createdByType.get(IActor.class).get(0);
    assertThat(ctx.stateOf(interactionActors.get(0)).get("name")).isEqualTo("Customer");
    assertThat(ctx.stateOf(interactionActors.get(0)).get("referencedActor"))
        .isSameAs(customerActor);

    List<Object> lifelines = ctx.createdByType.get(IInteractionLifeLine.class);
    assertThat(lifelines).hasSize(2);
    assertThat(ctx.stateOf(lifelines.get(0)).get("name")).isEqualTo("");
    assertThat(ctx.stateOf(lifelines.get(0)).get("baseClassifier")).isSameAs(orderService);
    assertThat(ctx.stateOf(lifelines.get(1)).get("name")).isEqualTo("notifier");
    assertThat(ctx.stateOf(lifelines.get(1)).get("baseClassifier")).isSameAs(emailNotifier);

    List<Object> activations = ctx.createdByType.get(IActivation.class);
    assertThat(activations).hasSize(4);
    Object customerAct = activations.get(0);
    Object orderServiceAct = activations.get(1);
    Object nestedNotifyAct = activations.get(2);
    Object notifierAct = activations.get(3);
    assertThat(ctx.listOf(lifelines.get(0), "activations")).containsExactly(orderServiceAct);
    assertThat(ctx.listOf(orderServiceAct, "activations")).containsExactly(nestedNotifyAct);
    assertThat(ctx.listOf(lifelines.get(1), "activations")).containsExactly(notifierAct);

    List<Object> fragments = ctx.createdByType.get(ICombinedFragment.class);
    assertThat(fragments).hasSize(1);
    assertThat(ctx.stateOf(fragments.get(0)).get("operator"))
        .isEqualTo(ICombinedFragment.INTERACTION_OPERATOR_ALT);
    assertThat(ctx.listOf(fragments.get(0), "coveredLifeLines"))
        .containsExactly(lifelines.get(0), lifelines.get(1));
    List<Object> operands = ctx.listOf(fragments.get(0), "operands");
    assertThat(operands).hasSize(2);
    assertThat(ctx.stateOf(ctx.stateOf(operands.get(0)).get("guard")).get("constraint"))
        .isEqualTo("amount > 0");
    assertThat(ctx.stateOf(ctx.stateOf(operands.get(1)).get("guard")).get("constraint"))
        .isEqualTo("else");

    List<Object> messages = ctx.createdByType.get(IMessage.class);
    assertThat(messages).hasSize(3);
    assertThat(messages)
        .extracting(m -> ctx.stateOf(m).get("name"))
        .containsExactly("placeOrder", "sendNotification", "confirmed");
    assertThat(ctx.stateOf(ctx.stateOf(messages.get(0)).get("actionType")).get("operation"))
        .isSameAs(placeOrderOp);
    assertThat(ctx.stateOf(messages.get(0)).get("fromActivation")).isSameAs(customerAct);
    assertThat(ctx.stateOf(messages.get(0)).get("toActivation")).isSameAs(orderServiceAct);
    assertThat(ctx.stateOf(messages.get(1)).get("asynchronous")).isEqualTo(Boolean.TRUE);
    assertThat(ctx.stateOf(messages.get(1)).get("fromActivation")).isSameAs(nestedNotifyAct);
    assertThat(ctx.stateOf(messages.get(1)).get("toActivation")).isSameAs(notifierAct);
    assertThat(ctx.stateOf(messages.get(2)).get("fromActivation")).isSameAs(orderServiceAct);
    assertThat(ctx.stateOf(messages.get(2)).get("toActivation")).isSameAs(customerAct);
    assertThat(ctx.listOf(operands.get(0), "messages")).containsExactly(messages.get(1));

    // Verify strictly increasing Y coordinates on sequence message connectors
    List<Integer> messageConnectorYs = new ArrayList<>();
    for (ConnectorCall call : ctx.connectorCalls) {
      if (call.model instanceof IMessage) {
        assertThat(call.points).isNotNull().hasSizeGreaterThanOrEqualTo(2);
        messageConnectorYs.add(call.points[0].y);
      }
    }
    assertThat(messageConnectorYs).hasSize(3);
    assertThat(messageConnectorYs.get(0)).isLessThan(messageConnectorYs.get(1));
    assertThat(messageConnectorYs.get(1)).isLessThan(messageConnectorYs.get(2));

    // Use Case + sub-diagram + scenario steps + Flow of Events
    List<Object> useCases = ctx.createdByType.get(IUseCase.class);
    assertThat(useCases).hasSize(1);
    Object placeOrderUc = useCases.get(0);
    assertThat(ctx.stateOf(placeOrderUc).get("name")).isEqualTo("Place Order");
    assertThat(ctx.listOf(placeOrderUc, "subDiagrams")).containsExactly(ctx.diagrams.get(1));
    List<Object> stepContainers = ctx.listOf(placeOrderUc, "stepContainers");
    assertThat(stepContainers).hasSize(1);
    assertThat(ctx.listOf(stepContainers.get(0), "steps")).hasSize(3);

    Object ucDesc = ctx.stateOf(placeOrderUc).get("useCaseDescription");
    assertThat(ucDesc).isNotNull();
    List<Object> flowContainers = ctx.listOf(ucDesc, "flowContainers");
    assertThat(flowContainers).hasSize(1);
    assertThat(ctx.listOf(flowContainers.get(0), "flowItems")).hasSize(3);
  }

  @Test
  void shouldSaveActiveProjectInPlaceWhenOutputPathIsNull() {
    RecordingFixtureContext ctx = new RecordingFixtureContext();
    SampleFixtureGenerator generator =
        new SampleFixtureGenerator(
            new EdtExecutor(5, TimeUnit.SECONDS),
            () -> ctx.projectManager,
            () -> ctx.diagramManager,
            () -> ctx.factory);

    generator.generateAndSave(null);

    assertThat(ctx.savedInPlace.get()).isTrue();
    assertThat(ctx.savedAsFile.get()).isNull();
  }

  @Test
  void shouldSkipBpmnDiagramsGracefullyWhenEditionDoesNotSupportBpmn() {
    RecordingFixtureContext ctx = new RecordingFixtureContext();
    ctx.rejectBusinessProcessDiagram = true;
    SampleFixtureGenerator generator =
        new SampleFixtureGenerator(
            new EdtExecutor(5, TimeUnit.SECONDS),
            () -> ctx.projectManager,
            () -> ctx.diagramManager,
            () -> ctx.factory);

    generator.generateAndSave(null);

    assertThat(ctx.savedInPlace.get()).isTrue();
    assertThat(ctx.diagrams).hasSize(3);
    assertThat(ctx.diagrams)
        .extracting(d -> ctx.stateOf(d).get("name"))
        .containsExactly("Core Domain", "Order Checkout Flow", "System Use Cases");
  }

  @Test
  void shouldThrowWhenSaveProjectFails() {
    RecordingFixtureContext ctx = new RecordingFixtureContext();
    ctx.saveSucceeds = false;
    SampleFixtureGenerator generator =
        new SampleFixtureGenerator(
            new EdtExecutor(5, TimeUnit.SECONDS),
            () -> ctx.projectManager,
            () -> ctx.diagramManager,
            () -> ctx.factory);

    assertThatThrownBy(() -> generator.generateAndSave(null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("failed to save");
  }

  private static final class ConnectorCall {
    final IDiagramUIModel diagram;
    final IModelElement model;
    final Point[] points;

    ConnectorCall(IDiagramUIModel diagram, IModelElement model, Point[] points) {
      this.diagram = diagram;
      this.model = model;
      this.points = points != null ? Arrays.copyOf(points, points.length) : null;
    }
  }

  private static final class RecordingFixtureContext {
    final IdentityHashMap<Object, Map<String, Object>> states = new IdentityHashMap<>();
    final Map<Class<?>, List<Object>> createdByType = new LinkedHashMap<>();
    final List<IDiagramUIModel> diagrams = new ArrayList<>();
    final List<String> diagramTypes = new ArrayList<>();
    final List<ConnectorCall> connectorCalls = new ArrayList<>();

    final AtomicBoolean transactionStarted = new AtomicBoolean(false);
    final AtomicBoolean transactionEnded = new AtomicBoolean(false);
    final AtomicBoolean savedInPlace = new AtomicBoolean(false);
    final AtomicReference<File> savedAsFile = new AtomicReference<>();
    boolean saveSucceeds = true;
    boolean rejectBusinessProcessDiagram = false;

    final IProjectTransaction tx =
        proxy(
            IProjectTransaction.class,
            (p, method, args) -> {
              if ("endTransaction".equals(method.getName())) {
                transactionEnded.set(true);
              }
              return defaultReturn(method.getReturnType());
            });

    final IProject project =
        proxy(
            IProject.class,
            (p, method, args) -> {
              if ("startProjectTransaction".equals(method.getName())) {
                transactionStarted.set(true);
                return tx;
              }
              return defaultReturn(method.getReturnType());
            });

    final ProjectManager projectManager =
        proxy(
            ProjectManager.class,
            (p, method, args) -> {
              switch (method.getName()) {
                case "getProject":
                  return project;
                case "saveProject":
                  savedInPlace.set(true);
                  return saveSucceeds;
                case "saveProjectAs":
                  if (args != null && args.length == 1 && args[0] instanceof File) {
                    savedAsFile.set((File) args[0]);
                  }
                  return saveSucceeds;
                default:
                  return defaultReturn(method.getReturnType());
              }
            });

    final DiagramManager diagramManager =
        proxy(
            DiagramManager.class,
            (p, method, args) -> {
              switch (method.getName()) {
                case "createDiagram":
                  String type = (String) args[0];
                  if (rejectBusinessProcessDiagram
                      && IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM.equals(type)) {
                    throw new UnsupportedOperationException(
                        "BusinessProcessDiagram is not supported.");
                  }
                  diagramTypes.add(type);
                  Class<?> diagIface =
                      IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(type)
                          ? IInteractionDiagramUIModel.class
                          : IDiagramUIModel.class;
                  IFrame rootFrame = recordingProxy(IFrame.class);
                  IDiagramUIModel diagram =
                      (IDiagramUIModel)
                          Proxy.newProxyInstance(
                              diagIface.getClassLoader(),
                              new Class<?>[] {diagIface},
                              (dp, dm, dargs) -> {
                                if ("getRootFrame".equals(dm.getName())) {
                                  return rootFrame;
                                }
                                return handleRecordingCall(dp, dm.getName(), dargs, dm);
                              });
                  diagrams.add(diagram);
                  return diagram;
                case "createDiagramElement":
                  IShapeUIModel shape = recordingProxy(IShapeUIModel.class);
                  stateOf(shape).put("diagram", args[0]);
                  stateOf(shape).put("modelElement", args[1]);
                  return shape;
                case "createConnector":
                  IDiagramUIModel diag = (IDiagramUIModel) args[0];
                  IModelElement model = (IModelElement) args[1];
                  Point[] pts = (Point[]) args[4];
                  connectorCalls.add(new ConnectorCall(diag, model, pts));
                  return recordingProxy(IDiagramElement.class);
                default:
                  return defaultReturn(method.getReturnType());
              }
            });

    final SampleFixtureGenerator.FixtureElementFactory factory =
        proxy(
            SampleFixtureGenerator.FixtureElementFactory.class,
            (p, method, args) -> recordingProxy(method.getReturnType()));

    Map<String, Object> stateOf(Object proxy) {
      return states.computeIfAbsent(proxy, k -> new LinkedHashMap<>());
    }

    @SuppressWarnings("unchecked")
    List<Object> listOf(Object proxy, String key) {
      return (List<Object>) stateOf(proxy).computeIfAbsent(key, k -> new ArrayList<>());
    }

    @SuppressWarnings("unchecked")
    private <T> T recordingProxy(Class<T> iface) {
      T instance =
          (T)
              Proxy.newProxyInstance(
                  iface.getClassLoader(),
                  new Class<?>[] {iface},
                  (p, method, args) -> handleRecordingCall(p, method.getName(), args, method));
      createdByType.computeIfAbsent(iface, k -> new ArrayList<>()).add(instance);
      return instance;
    }

    private Object handleRecordingCall(
        Object proxy, String name, Object[] args, java.lang.reflect.Method method) {
      switch (name) {
        case "equals":
          return proxy == args[0];
        case "hashCode":
          return System.identityHashCode(proxy);
        case "toString":
          return "RecordingProxy(" + stateOf(proxy).getOrDefault("name", "") + ")";
        case "setName":
          stateOf(proxy).put("name", args[0]);
          return null;
        case "getName":
          return stateOf(proxy).get("name");
        case "setDocumentation":
          stateOf(proxy).put("documentation", args[0]);
          return null;
        case "setHTMLDocumentation":
          stateOf(proxy).put("htmlDocumentation", args[0]);
          return null;
        case "setDescription":
          stateOf(proxy).put("description", args[0]);
          return null;
        case "setVisibility":
          stateOf(proxy).put("visibility", args[0]);
          return null;
        case "setReturnType":
          stateOf(proxy).put("returnType", args[0]);
          return null;
        case "setType":
          stateOf(proxy).put("type", args[0]);
          return null;
        case "setInitialValue":
          stateOf(proxy).put("initialValue", args[0]);
          return null;
        case "setMultiplicity":
          stateOf(proxy).put("multiplicity", args[0]);
          return null;
        case "setValue":
          stateOf(proxy).put("value", args[0]);
          return null;
        case "setFrom":
          stateOf(proxy).put("from", args[0]);
          return null;
        case "setTo":
          stateOf(proxy).put("to", args[0]);
          return null;
        case "setAsynchronous":
          stateOf(proxy).put("asynchronous", args[0]);
          return null;
        case "setActionType":
          stateOf(proxy).put("actionType", args[0]);
          return null;
        case "setFromActivation":
          stateOf(proxy).put("fromActivation", args[0]);
          return null;
        case "setToActivation":
          stateOf(proxy).put("toActivation", args[0]);
          return null;
        case "setOperation":
          stateOf(proxy).put("operation", args[0]);
          return null;
        case "setReferencedActor":
          stateOf(proxy).put("referencedActor", args[0]);
          return null;
        case "setBaseClassifier":
          stateOf(proxy).put("baseClassifier", args[0]);
          return null;
        case "setInteractionOperator":
          stateOf(proxy).put("operator", args[0]);
          return null;
        case "setGuard":
          stateOf(proxy).put("guard", args[0]);
          return null;
        case "setConstraint":
          stateOf(proxy).put("constraint", args[0]);
          return null;
        case "setTaggedValues":
          stateOf(proxy).put("taggedValues", args[0]);
          return null;
        case "setUseCaseDescription":
          stateOf(proxy).put("useCaseDescription", args[0]);
          return null;
        case "setPreConditions":
          stateOf(proxy).put("preConditions", args[0]);
          return null;
        case "setPostConditions":
          stateOf(proxy).put("postConditions", args[0]);
          return null;
        case "addStereotype":
          listOf(proxy, "stereotypes").add(args[0]);
          return null;
        case "addChild":
          listOf(proxy, "children").add(args[0]);
          return method.getReturnType() == boolean.class ? Boolean.TRUE : null;
        case "addAttribute":
          listOf(proxy, "attributes").add(args[0]);
          return null;
        case "addOperation":
          listOf(proxy, "operations").add(args[0]);
          return null;
        case "addParameter":
          listOf(proxy, "parameters").add(args[0]);
          return null;
        case "addCoveredLifeLine":
          listOf(proxy, "coveredLifeLines").add(args[0]);
          return null;
        case "addOperand":
          listOf(proxy, "operands").add(args[0]);
          return null;
        case "addMessage":
          listOf(proxy, "messages").add(args[0]);
          return null;
        case "addActivation":
          listOf(proxy, "activations").add(args[0]);
          return null;
        case "addSubDiagram":
          listOf(proxy, "subDiagrams").add(args[0]);
          return null;
        case "addStepContainer":
          listOf(proxy, "stepContainers").add(args[0]);
          return null;
        case "addStep":
          listOf(proxy, "steps").add(args[0]);
          return null;
        case "addFlowOfEventItemContainer":
          listOf(proxy, "flowContainers").add(args[0]);
          return null;
        case "addFlowOfEventItem":
          listOf(proxy, "flowItems").add(args[0]);
          return null;
        case "createTaggedValue":
          ITaggedValue tv = recordingProxy(ITaggedValue.class);
          listOf(proxy, "taggedValues").add(tv);
          return tv;
        default:
          return defaultReturn(method.getReturnType());
      }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> iface, java.lang.reflect.InvocationHandler handler) {
      return (T) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[] {iface}, handler);
    }

    private static Object defaultReturn(Class<?> returnType) {
      if (returnType == boolean.class) {
        return Boolean.FALSE;
      }
      if (returnType == int.class) {
        return 0;
      }
      if (returnType == long.class) {
        return 0L;
      }
      if (returnType == double.class) {
        return 0.0d;
      }
      return null;
    }
  }
}
