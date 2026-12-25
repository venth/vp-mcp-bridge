package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IConnector;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IDeployment;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IInterface;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayComponentDeploymentTest {

  @Test
  void createsUpdatesAndClearsPortAndComponentProperties() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();

    ElementDetailsDto iface =
        gateway.createElement(
            new CreateElementRequest("Interface", "BillingAPI", null, null, List.of()));
    ElementDetailsDto outerComp =
        gateway.createElement(
            new CreateElementRequest(
                "Component",
                "Billing",
                null,
                null,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                ComponentElementSpec.component(true),
                null));
    assertThat(outerComp.getComponent()).isPresent();
    assertThat(outerComp.getComponent().get().getIndirectlyInstantiated()).contains(true);

    ElementDetailsDto nestedComp =
        gateway.createElement(
            new CreateElementRequest("Component", "TaxEngine", outerComp.getId(), null, List.of()));
    assertThat(nestedComp.getParentId()).isEqualTo(outerComp.getId());
    assertThat(nestedComp.getComponent()).isEmpty();

    ElementDetailsDto port =
        gateway.createElement(
            new CreateElementRequest(
                "Port",
                "billingIn",
                outerComp.getId(),
                null,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                ComponentElementSpec.port(iface.getId(), null, true, true, true, "1..*", "public"),
                null));
    assertThat(port.getModelType()).isEqualTo("Port");
    assertThat(port.getParentId()).isEqualTo(outerComp.getId());
    assertThat(port.getComponent()).isPresent();
    assertThat(port.getComponent().get().getIsService()).contains(true);
    assertThat(port.getComponent().get().getIsBehavior()).contains(true);
    assertThat(port.getComponent().get().getIsConjugated()).contains(true);
    assertThat(port.getComponent().get().getTypeId()).contains(iface.getId());
    assertThat(port.getComponent().get().getTypeName()).contains("BillingAPI");
    assertThat(port.getComponent().get().getOwnerId()).contains(outerComp.getId());
    assertThat(port.getComponent().get().getMultiplicity()).contains("1..*");
    assertThat(port.getComponent().get().getVisibility()).contains("public");

    // Update port and clear typeId via empty string ""
    ElementDetailsDto updatedPort =
        gateway.updateElement(
            port.getId(),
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
                null,
                null,
                null,
                ComponentElementSpec.port("", null, false, false, false, "", ""),
                null));
    assertThat(updatedPort.getComponent()).isPresent();
    assertThat(updatedPort.getComponent().get().getTypeId()).isEmpty();
    assertThat(updatedPort.getComponent().get().getTypeName()).isEmpty();
    assertThat(updatedPort.getComponent().get().getIsService()).contains(false);
    assertThat(updatedPort.getComponent().get().getIsBehavior()).contains(false);
    assertThat(updatedPort.getComponent().get().getIsConjugated()).contains(false);
    assertThat(updatedPort.getComponent().get().getMultiplicity()).isEmpty();
    assertThat(updatedPort.getComponent().get().getVisibility()).isEmpty();
  }

  @Test
  void createsAndUpdatesDeploymentElementsAndRelationships() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();

    ElementDetailsDto device =
        gateway.createElement(
            new CreateElementRequest(
                "Node",
                "AppServer",
                null,
                null,
                List.of("device"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DeploymentElementSpec.node(true)));
    assertThat(device.getDeployment()).isPresent();
    assertThat(device.getDeployment().get().getIsActive()).contains(true);

    ElementDetailsDto execEnv =
        gateway.createElement(
            new CreateElementRequest(
                "Node", "JVM", device.getId(), null, List.of("executionEnvironment")));
    assertThat(execEnv.getParentId()).isEqualTo(device.getId());
    assertThat(execEnv.getDeployment()).isEmpty();

    ElementDetailsDto artifact =
        gateway.createElement(
            new CreateElementRequest(
                "Artifact",
                "CheckoutArtifact",
                execEnv.getId(),
                null,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DeploymentElementSpec.artifact("checkout.jar")));
    assertThat(artifact.getParentId()).isEqualTo(execEnv.getId());
    assertThat(artifact.getDeployment()).isPresent();
    assertThat(artifact.getDeployment().get().getFileName()).contains("checkout.jar");

    ElementDetailsDto depSpec =
        gateway.createElement(
            new CreateElementRequest(
                "DeploymentSpecification",
                "ProdSpec",
                artifact.getId(),
                null,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DeploymentElementSpec.deploymentSpecification(
                    "prod.yml", "/etc/checkout", "/opt/checkout")));
    assertThat(depSpec.getParentId()).isEqualTo(artifact.getId());
    assertThat(depSpec.getDeployment()).isPresent();
    assertThat(depSpec.getDeployment().get().getFileName()).contains("prod.yml");
    assertThat(depSpec.getDeployment().get().getDeploymentLocation()).contains("/etc/checkout");
    assertThat(depSpec.getDeployment().get().getExecutionLocation()).contains("/opt/checkout");

    ElementDetailsDto comp =
        gateway.createElement(
            new CreateElementRequest("Component", "CheckoutSvc", null, null, List.of()));

    CreatedRelationshipDto deployment =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Deployment",
                artifact.getId(),
                device.getId(),
                "deploys",
                null,
                List.of(),
                null,
                null,
                null));
    assertThat(deployment.getModelType()).isEqualTo("Deployment");
    assertThat(deployment.getDeployment()).isEmpty();

    CreatedRelationshipDto manifestation =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Manifestation",
                artifact.getId(),
                comp.getId(),
                "manifests",
                null,
                List.of(),
                null,
                null,
                null));
    assertThat(manifestation.getModelType()).isEqualTo("Dependency");
    assertThat(manifestation.getStereotypes()).contains("manifest");
    assertThat(manifestation.getDeployment()).isPresent();
    assertThat(manifestation.getDeployment().get().getIsManifestation()).contains(true);

    CreatedRelationshipDto plainDep =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Dependency",
                artifact.getId(),
                comp.getId(),
                "plain",
                null,
                List.of(),
                null,
                null,
                null));
    assertThat(plainDep.getModelType()).isEqualTo("Dependency");
    assertThat(plainDep.getStereotypes()).doesNotContain("manifest");
    assertThat(plainDep.getDeployment()).isEmpty();

    // Update DeploymentSpecification
    ElementDetailsDto updatedSpec =
        gateway.updateElement(
            depSpec.getId(),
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
                null,
                null,
                null,
                null,
                DeploymentElementSpec.deploymentSpecification(
                    "prod-v2.yml", "/etc/checkout/v2", "/opt/checkout/v2")));
    assertThat(updatedSpec.getDeployment()).isPresent();
    assertThat(updatedSpec.getDeployment().get().getFileName()).contains("prod-v2.yml");
    assertThat(updatedSpec.getDeployment().get().getDeploymentLocation())
        .contains("/etc/checkout/v2");
    assertThat(updatedSpec.getDeployment().get().getExecutionLocation())
        .contains("/opt/checkout/v2");
  }

  @Test
  void diagramParentingSynchronizesModelParentingForPortAndNestedNode() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();
    env.addDiagram("d-comp", "Components", IDiagramTypeConstants.DIAGRAM_TYPE_COMPONENT_DIAGRAM);
    env.addDiagram("d-dep", "Deployment", IDiagramTypeConstants.DIAGRAM_TYPE_DEPLOYMENT_DIAGRAM);

    ElementDetailsDto comp =
        gateway.createElement(
            new CreateElementRequest("Component", "Gateway", null, null, List.of()));
    ElementDetailsDto port =
        gateway.createElement(new CreateElementRequest("Port", "p1", null, null, List.of()));
    assertThat(port.getParentId()).isEmpty();

    NodeDto compShape =
        gateway.addDiagramNode("d-comp", new AddDiagramNodeRequest(comp.getId(), 10, 10, 200, 120));
    NodeDto portShape =
        gateway.addDiagramNode(
            "d-comp",
            new AddDiagramNodeRequest(port.getId(), 10, 20, 20, 20, compShape.getId(), null, null));
    assertThat(portShape.getParentId()).isEqualTo(compShape.getId());
    assertThat(portShape.getComponent()).isPresent();
    assertThat(portShape.getComponent().get().getParentId()).contains(comp.getId());
    assertThat(env.elements.get(port.getId()).parent.id).isEqualTo(comp.getId());

    // Detach port shape -> detaches model parent
    gateway.updateDiagramElement(
        "d-comp",
        portShape.getId(),
        UpdateDiagramElementRequest.detachToRoot(null, null, null, null));
    assertThat(env.elements.get(port.getId()).parent).isNull();

    // Node nesting sync on DeploymentDiagram
    ElementDetailsDto n1 =
        gateway.createElement(new CreateElementRequest("Node", "Host", null, null, List.of()));
    ElementDetailsDto n2 =
        gateway.createElement(new CreateElementRequest("Node", "Docker", null, null, List.of()));
    NodeDto n1Shape =
        gateway.addDiagramNode("d-dep", new AddDiagramNodeRequest(n1.getId(), 10, 10, 300, 200));
    NodeDto n2Shape =
        gateway.addDiagramNode(
            "d-dep",
            new AddDiagramNodeRequest(n2.getId(), 30, 40, 200, 100, n1Shape.getId(), null, null));
    assertThat(n2Shape.getDeployment()).isPresent();
    assertThat(n2Shape.getDeployment().get().getParentId()).contains(n1.getId());
    assertThat(env.elements.get(n2.getId()).parent.id).isEqualTo(n1.getId());
  }

  @Test
  void rejectsInvalidPayloadsAndIncompatiblePortParent() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();
    ElementDetailsDto art =
        gateway.createElement(new CreateElementRequest("Artifact", "App", null, null, List.of()));

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("Port", "bad", art.getId(), null, List.of())))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("Port parent");

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Class",
                        "BadClass",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        ComponentElementSpec.component(true),
                        null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("component payload");

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Node",
                        "BadNode",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        DeploymentElementSpec.artifact("nope.jar"))))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("Node");

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Port",
                        "DualType",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        ComponentElementSpec.port("if-1", "String", null, null, null, null, null),
                        null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("mutually exclusive");
  }

  @Test
  void batchMutateSupportsDryRunRefsAndReverseRollbackForComponentAndDeployment() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();

    List<BatchOperationRequest> ops =
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "diag",
                Map.of("diagram_type", "ComponentDiagram", "name", "BatchComp")),
            new BatchOperationRequest(
                "create_element", "iface", Map.of("model_type", "Interface", "name", "PayAPI")),
            new BatchOperationRequest(
                "create_element",
                "c1",
                Map.of(
                    "model_type", "Component",
                    "name", "Orders",
                    "component", Map.of("indirectly_instantiated", true))),
            new BatchOperationRequest(
                "create_element",
                "p1",
                Map.of(
                    "model_type", "Port",
                    "name", "payOut",
                    "parent_id", "$ref:c1",
                    "component",
                        Map.of(
                            "type_id",
                            "$ref:iface",
                            "is_service",
                            true,
                            "is_behavior",
                            true,
                            "multiplicity",
                            "1"))),
            new BatchOperationRequest(
                "create_element",
                "p2",
                Map.of("model_type", "Port", "name", "payIn", "parent_id", "$ref:c1")),
            new BatchOperationRequest(
                "create_relationship",
                "conn",
                Map.of(
                    "relationship_type", "Connector",
                    "from_id", "$ref:p1",
                    "to_id", "$ref:p2",
                    "name", "wire")),
            new BatchOperationRequest(
                "create_element",
                "art",
                Map.of(
                    "model_type", "Artifact",
                    "name", "OrdersJar",
                    "deployment", Map.of("file_name", "orders.jar"))),
            new BatchOperationRequest(
                "create_relationship",
                "man",
                Map.of(
                    "relationship_type", "Manifestation",
                    "from_id", "$ref:art",
                    "to_id", "$ref:c1")));

    // Dry run validates without mutating
    BatchMutateResultDto dryResult = gateway.batchMutate(new BatchMutateRequest(true, ops));
    assertThat(dryResult.isDryRun()).isTrue();
    assertThat(dryResult.isValidated()).isTrue();
    assertThat(dryResult.getExecutedCount()).isZero();
    assertThat(env.diagrams).isEmpty();
    assertThat(env.elements).isEmpty();

    // Execute batch
    BatchMutateResultDto execResult = gateway.batchMutate(new BatchMutateRequest(false, ops));
    assertThat(execResult.getExecutedCount()).isEqualTo(ops.size());
    assertThat(execResult.getAliases())
        .containsKeys("diag", "iface", "c1", "p1", "p2", "conn", "art", "man");
    assertThat(env.elements.get(execResult.getAliases().get("p1")).typeModel.id)
        .isEqualTo(execResult.getAliases().get("iface"));

    // Mid-batch failure triggers full reverse-order rollback
    env.failNextRelationship = true;
    List<BatchOperationRequest> failingOps =
        List.of(
            new BatchOperationRequest(
                "create_diagram",
                "d2",
                Map.of("diagram_type", "DeploymentDiagram", "name", "RollbackDep")),
            new BatchOperationRequest(
                "create_element",
                "n1",
                Map.of(
                    "model_type", "Node",
                    "name", "K8s",
                    "deployment", Map.of("is_active", true))),
            new BatchOperationRequest(
                "create_element",
                "a1",
                Map.of(
                    "model_type", "Artifact",
                    "name", "SvcJar",
                    "parent_id", "$ref:n1",
                    "deployment", Map.of("file_name", "svc.jar"))),
            new BatchOperationRequest(
                "create_relationship",
                "dep_rel",
                Map.of(
                    "relationship_type", "Deployment",
                    "from_id", "$ref:a1",
                    "to_id", "$ref:n1")));

    int diagramsBefore = env.diagrams.size();
    int elementsBefore = env.elements.size();
    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, failingOps)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException be = (VpBatchExecutionException) ex;
              assertThat(be.getErrorResponse().isRolledBack()).isTrue();
              assertThat(be.getErrorResponse().getFailedStepIndex()).isEqualTo(3);
            });
    assertThat(env.diagrams).hasSize(diagramsBefore);
    assertThat(env.elements).hasSize(elementsBefore);
  }

  // ---- Minimal In-Memory VP Stub Environment ----

  private static final class FakeEnv {
    final AtomicInteger idSeq = new AtomicInteger(1);
    final Map<String, FakeDiagram> diagrams = new LinkedHashMap<>();
    final Map<String, FakeElement> elements = new LinkedHashMap<>();
    boolean failNextRelationship = false;

    VpWriteApiGateway gateway() {
      IProject project = buildProject();
      ProjectManager pm =
          proxy(
              ProjectManager.class,
              (m, a) -> "getProject".equals(m) ? project : defaultValue(null));
      DiagramManager dm = buildDiagramManager();
      VpWriteApiGateway.ModelElementFactory factory = buildFactory();
      return new VpWriteApiGateway(
          new EdtExecutor(), () -> pm, () -> dm, () -> factory, new TextSanitizer());
    }

    FakeDiagram addDiagram(String id, String name, String type) {
      FakeDiagram d = new FakeDiagram(id, name, type, this);
      diagrams.put(id, d);
      return d;
    }

    private IProject buildProject() {
      IProjectTransaction tx = proxy(IProjectTransaction.class, (m, a) -> null);
      return (IProject)
          Proxy.newProxyInstance(
              IProject.class.getClassLoader(),
              new Class<?>[] {IProject.class},
              (p, method, args) -> {
                switch (method.getName()) {
                  case "startProjectTransaction":
                    return tx;
                  case "getDiagramById":
                    FakeDiagram d = diagrams.get(args[0]);
                    return d != null ? d.proxy : null;
                  case "toDiagramArray":
                    return diagrams.values().stream()
                        .map(fd -> fd.proxy)
                        .toArray(IDiagramUIModel[]::new);
                  case "getModelElementById":
                    FakeElement e = elements.get(args[0]);
                    return e != null ? e.proxy : null;
                  case "allLevelModelElementIterator":
                    return elements.values().stream().map(fe -> fe.proxy).iterator();
                  case "toModelElementArray":
                    return elements.values().stream()
                        .filter(fe -> fe.parent == null)
                        .map(fe -> fe.proxy)
                        .toArray(IModelElement[]::new);
                  default:
                    return defaultValue(method.getReturnType());
                }
              });
    }

    private DiagramManager buildDiagramManager() {
      return (DiagramManager)
          Proxy.newProxyInstance(
              DiagramManager.class.getClassLoader(),
              new Class<?>[] {DiagramManager.class},
              (p, method, args) -> {
                if ("createDiagram".equals(method.getName())) {
                  String type = (String) args[0];
                  String id = "diag-" + idSeq.getAndIncrement();
                  FakeDiagram d = new FakeDiagram(id, "", type, this);
                  diagrams.put(id, d);
                  return d.proxy;
                }
                if ("createDiagramElement".equals(method.getName())) {
                  IDiagramUIModel dProxy = (IDiagramUIModel) args[0];
                  IModelElement mProxy = (IModelElement) args[1];
                  FakeDiagram d = diagrams.get(dProxy.getId());
                  FakeElement e = elements.get(mProxy.getId());
                  FakeShape s = new FakeShape("sh-" + idSeq.getAndIncrement(), d, e);
                  d.shapes.add(s);
                  e.views.add(s);
                  return s.proxy;
                }
                if ("createConnector".equals(method.getName())) {
                  IDiagramUIModel dProxy = (IDiagramUIModel) args[0];
                  IModelElement relProxy = (IModelElement) args[1];
                  FakeDiagram d = diagrams.get(dProxy.getId());
                  FakeElement rel = elements.get(relProxy.getId());
                  IConnectorUIModel conn =
                      (IConnectorUIModel)
                          Proxy.newProxyInstance(
                              IConnectorUIModel.class.getClassLoader(),
                              new Class<?>[] {IConnectorUIModel.class},
                              (cp, cm, ca) -> {
                                if ("getId".equals(cm.getName())) return "conn-" + rel.id;
                                if ("getModelElement".equals(cm.getName())) return rel.proxy;
                                return defaultValue(cm.getReturnType());
                              });
                  d.connectors.add(conn);
                  return conn;
                }
                return defaultValue(method.getReturnType());
              });
    }

    private VpWriteApiGateway.ModelElementFactory buildFactory() {
      return (VpWriteApiGateway.ModelElementFactory)
          Proxy.newProxyInstance(
              VpWriteApiGateway.ModelElementFactory.class.getClassLoader(),
              new Class<?>[] {VpWriteApiGateway.ModelElementFactory.class},
              (p, method, args) -> {
                switch (method.getName()) {
                  case "createComponent":
                    return newElement("Component", IComponent.class);
                  case "createInterface":
                    return newElement("Interface", IInterface.class);
                  case "createClass":
                    return newElement("Class", IClass.class);
                  case "createPort":
                    return newElement("Port", IPort.class);
                  case "createNode":
                    return newElement("Node", INode.class);
                  case "createArtifact":
                    return newElement("Artifact", IArtifact.class);
                  case "createDeploymentSpecification":
                    return newElement("DeploymentSpecification", IDeploymentSpecification.class);
                  case "createConnector":
                    return newRelationship("Connector", IConnector.class);
                  case "createDeployment":
                    return newRelationship("Deployment", IDeployment.class);
                  case "createDependency":
                    return newRelationship("Dependency", IDependency.class);
                  default:
                    throw new UnsupportedOperationException(method.getName());
                }
              });
    }

    private IModelElement newElement(String type, Class<?> iface) {
      String id = "el-" + idSeq.getAndIncrement();
      FakeElement fe = new FakeElement(id, type, iface, this);
      elements.put(id, fe);
      return fe.proxy;
    }

    private IModelElement newRelationship(String type, Class<?> iface) {
      if (failNextRelationship) {
        failNextRelationship = false;
        throw new IllegalArgumentException("Simulated VP endpoint rejection");
      }
      return newElement(type, iface);
    }
  }

  private static final class FakeDiagram {
    final String id;
    String name;
    final String type;
    final FakeEnv env;
    final List<FakeShape> shapes = new ArrayList<>();
    final List<IConnectorUIModel> connectors = new ArrayList<>();
    final IDiagramUIModel proxy;

    FakeDiagram(String id, String name, String type, FakeEnv env) {
      this.id = id;
      this.name = name;
      this.type = type;
      this.env = env;
      this.proxy =
          (IDiagramUIModel)
              Proxy.newProxyInstance(
                  IDiagramUIModel.class.getClassLoader(),
                  new Class<?>[] {IDiagramUIModel.class},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getName":
                        return this.name;
                      case "setName":
                        this.name = (String) a[0];
                        return null;
                      case "getType":
                        return this.type;
                      case "toShapeUIModelArray":
                        return shapes.stream().map(s -> s.proxy).toArray(IShapeUIModel[]::new);
                      case "toConnectorUIModelArray":
                        return connectors.toArray(new IConnectorUIModel[0]);
                      case "delete":
                        env.diagrams.remove(this.id);
                        return null;
                      default:
                        return defaultValue(m.getReturnType());
                    }
                  });
    }
  }

  private static final class FakeShape {
    final String id;
    final FakeDiagram diagram;
    final FakeElement model;
    FakeShape parent;
    final List<FakeShape> children = new ArrayList<>();
    int x, y, w, h;
    final IShapeUIModel proxy;

    FakeShape(String id, FakeDiagram diagram, FakeElement model) {
      this.id = id;
      this.diagram = diagram;
      this.model = model;
      this.proxy =
          (IShapeUIModel)
              Proxy.newProxyInstance(
                  IShapeUIModel.class.getClassLoader(),
                  new Class<?>[] {IShapeUIModel.class},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getShapeType":
                        return this.model.modelType;
                      case "getModelElement":
                        return this.model.proxy;
                      case "getDiagramUIModel":
                        return this.diagram.proxy;
                      case "getParent":
                        return this.parent != null ? this.parent.proxy : null;
                      case "addChild":
                        IShapeUIModel childProxy = (IShapeUIModel) a[0];
                        FakeShape child =
                            diagram.shapes.stream()
                                .filter(s -> s.id.equals(childProxy.getId()))
                                .findFirst()
                                .orElse(null);
                        if (child != null) {
                          child.parent = this;
                          if (!children.contains(child)) children.add(child);
                        }
                        return m.getReturnType() == boolean.class ? Boolean.TRUE : null;
                      case "removeChild":
                        IDiagramElement remProxy = (IDiagramElement) a[0];
                        children.removeIf(
                            c -> {
                              if (c.id.equals(remProxy.getId())) {
                                c.parent = null;
                                return true;
                              }
                              return false;
                            });
                        return m.getReturnType() == boolean.class ? Boolean.TRUE : null;
                      case "toChildArray":
                        return children.stream().map(c -> c.proxy).toArray(IShapeUIModel[]::new);
                      case "setBounds":
                        this.x = (Integer) a[0];
                        this.y = (Integer) a[1];
                        this.w = (Integer) a[2];
                        this.h = (Integer) a[3];
                        return null;
                      case "getX":
                        return x;
                      case "getY":
                        return y;
                      case "getWidth":
                        return w;
                      case "getHeight":
                        return h;
                      case "deleteViewOnly":
                        diagram.shapes.remove(this);
                        model.views.remove(this);
                        return null;
                      case "equals":
                        return p == a[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        return defaultValue(m.getReturnType());
                    }
                  });
    }
  }

  private static final class FakeElement {
    final String id;
    final String modelType;
    final FakeEnv env;
    String name = "";
    String documentation = "";
    FakeElement parent;
    final List<FakeElement> children = new ArrayList<>();
    final Set<String> stereotypes = new LinkedHashSet<>();
    final List<FakeShape> views = new ArrayList<>();
    boolean isService;
    boolean isBehavior;
    boolean isConjugated;
    FakeElement typeModel;
    String typeStr = "";
    String multiplicity = "";
    String visibility = "";
    boolean indirectlyInstantiated;
    boolean isActive;
    String fileName = "";
    String deploymentLocation = "";
    String executionLocation = "";
    IModelElement from;
    IModelElement to;
    final IModelElement proxy;

    FakeElement(String id, String modelType, Class<?> iface, FakeEnv env) {
      this.id = id;
      this.modelType = modelType;
      this.env = env;
      IRelationshipEnd fromEnd =
          (IRelationshipEnd)
              Proxy.newProxyInstance(
                  IRelationshipEnd.class.getClassLoader(),
                  new Class<?>[] {IRelationshipEnd.class},
                  (p, m, a) -> {
                    if ("getModelElement".equals(m.getName())) return from;
                    if ("setModelElement".equals(m.getName())) {
                      from = (IModelElement) a[0];
                      return null;
                    }
                    return defaultValue(m.getReturnType());
                  });
      IRelationshipEnd toEnd =
          (IRelationshipEnd)
              Proxy.newProxyInstance(
                  IRelationshipEnd.class.getClassLoader(),
                  new Class<?>[] {IRelationshipEnd.class},
                  (p, m, a) -> {
                    if ("getModelElement".equals(m.getName())) return to;
                    if ("setModelElement".equals(m.getName())) {
                      to = (IModelElement) a[0];
                      return null;
                    }
                    return defaultValue(m.getReturnType());
                  });
      this.proxy =
          (IModelElement)
              Proxy.newProxyInstance(
                  IModelElement.class.getClassLoader(),
                  new Class<?>[] {iface},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getModelType":
                        return this.modelType;
                      case "getName":
                        return this.name;
                      case "setName":
                        this.name = a[0] != null ? (String) a[0] : "";
                        return null;
                      case "getDocumentation":
                        return this.documentation;
                      case "setDocumentation":
                        this.documentation = a[0] != null ? (String) a[0] : "";
                        return null;
                      case "setHTMLDocumentation":
                        return null;
                      case "getParent":
                        return this.parent != null ? this.parent.proxy : null;
                      case "addChild":
                      case "addPort":
                      case "addComponent":
                      case "addNode":
                      case "addArtifact":
                      case "addDeploymentSpecification":
                        FakeElement child = env.elements.get(((IModelElement) a[0]).getId());
                        if (child != null) {
                          if (child.parent != null) child.parent.children.remove(child);
                          child.parent = this;
                          if (!children.contains(child)) children.add(child);
                        }
                        return null;
                      case "removeChild":
                      case "removePort":
                      case "removeComponent":
                      case "removeNode":
                      case "removeArtifact":
                      case "removeDeploymentSpecification":
                        FakeElement rem = env.elements.get(((IModelElement) a[0]).getId());
                        if (rem != null) {
                          children.remove(rem);
                          if (rem.parent == this) rem.parent = null;
                        }
                        return null;
                      case "toChildArray":
                        return children.stream().map(c -> c.proxy).toArray(IModelElement[]::new);
                      case "toPortArray":
                        return children.stream()
                            .filter(c -> c.proxy instanceof IPort)
                            .map(c -> (IPort) c.proxy)
                            .toArray(IPort[]::new);
                      case "toDeploymentSpecificationArray":
                        return children.stream()
                            .filter(c -> c.proxy instanceof IDeploymentSpecification)
                            .map(c -> (IDeploymentSpecification) c.proxy)
                            .toArray(IDeploymentSpecification[]::new);
                      case "hasStereotype":
                        return stereotypes.contains(a[0]);
                      case "addStereotype":
                        stereotypes.add((String) a[0]);
                        return null;
                      case "removeStereotype":
                        stereotypes.remove(a[0]);
                        return null;
                      case "toStereotypeModelArray":
                        return stereotypes.stream()
                            .map(
                                stName ->
                                    (IStereotype)
                                        Proxy.newProxyInstance(
                                            IStereotype.class.getClassLoader(),
                                            new Class<?>[] {IStereotype.class},
                                            (sp, sm, sa) ->
                                                "getName".equals(sm.getName())
                                                    ? stName
                                                    : defaultValue(sm.getReturnType())))
                            .toArray(IStereotype[]::new);
                      case "setService":
                        this.isService = (Boolean) a[0];
                        return null;
                      case "isService":
                        return this.isService;
                      case "setBehavior":
                        this.isBehavior = (Boolean) a[0];
                        return null;
                      case "isBehavior":
                        return this.isBehavior;
                      case "setConjugated":
                        this.isConjugated = (Boolean) a[0];
                        return null;
                      case "isConjugated":
                        return this.isConjugated;
                      case "setType":
                        if (a[0] == null) {
                          this.typeModel = null;
                        } else if (a[0] instanceof IModelElement) {
                          this.typeModel = env.elements.get(((IModelElement) a[0]).getId());
                          this.typeStr = "";
                        } else if (a[0] instanceof String) {
                          this.typeStr = (String) a[0];
                        }
                        return null;
                      case "getTypeAsModel":
                      case "getTypeAsElement":
                        return this.typeModel != null ? this.typeModel.proxy : null;
                      case "getTypeAsString":
                      case "getTypeAsText":
                        return this.typeStr;
                      case "setMultiplicity":
                        this.multiplicity = (String) a[0];
                        return null;
                      case "getMultiplicity":
                        return this.multiplicity;
                      case "setVisibility":
                        this.visibility = (String) a[0];
                        return null;
                      case "getVisibility":
                        return this.visibility;
                      case "setIndirectlyInstantiated":
                        this.indirectlyInstantiated = (Boolean) a[0];
                        return null;
                      case "isIndirectlyInstantiated":
                        return this.indirectlyInstantiated;
                      case "setActive":
                        this.isActive = (Boolean) a[0];
                        return null;
                      case "isActive":
                        return this.isActive;
                      case "setFileName":
                        this.fileName = (String) a[0];
                        return null;
                      case "getFileName":
                        return this.fileName;
                      case "setDeploymentLocation":
                        this.deploymentLocation = (String) a[0];
                        return null;
                      case "getDeploymentLocation":
                        return this.deploymentLocation;
                      case "setExecutionLocation":
                        this.executionLocation = (String) a[0];
                        return null;
                      case "getExecutionLocation":
                        return this.executionLocation;
                      case "setFrom":
                        this.from = (IModelElement) a[0];
                        return null;
                      case "getFrom":
                        return this.from;
                      case "setTo":
                        this.to = (IModelElement) a[0];
                        return null;
                      case "getTo":
                        return this.to;
                      case "getFromEnd":
                        return fromEnd;
                      case "getToEnd":
                        return toEnd;
                      case "getDiagramElements":
                        return views.stream().map(v -> v.proxy).toArray(IDiagramElement[]::new);
                      case "delete":
                        if (this.parent != null) {
                          this.parent.children.remove(this);
                          this.parent = null;
                        }
                        for (FakeElement c : new ArrayList<>(this.children)) {
                          env.elements.remove(c.id);
                        }
                        this.children.clear();
                        env.elements.remove(this.id);
                        return null;
                      case "equals":
                        return p == a[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        return defaultValue(m.getReturnType());
                    }
                  });
    }
  }

  @FunctionalInterface
  private interface SimpleHandler {
    Object handle(String method, Object[] args);
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> iface, SimpleHandler h) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(), new Class<?>[] {iface}, (p, m, a) -> h.handle(m.getName(), a));
  }

  private static Object defaultValue(Class<?> type) {
    if (type == null || type == void.class) return null;
    if (type == boolean.class) return false;
    if (type == int.class) return 0;
    if (type == long.class) return 0L;
    if (type.isArray()) return Array.newInstance(type.getComponentType(), 0);
    return null;
  }
}
