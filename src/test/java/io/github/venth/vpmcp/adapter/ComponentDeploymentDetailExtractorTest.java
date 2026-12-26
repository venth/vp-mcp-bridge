package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IConnector;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IInterface;
import com.vp.plugin.model.IModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.IUsage;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ComponentDeploymentDetailExtractorTest {

  private final ComponentDetailExtractor componentExtractor = new ComponentDetailExtractor();
  private final DeploymentDetailExtractor deploymentExtractor = new DeploymentDetailExtractor();

  @Test
  void extractsPortDetailsAndNodeSummary() {
    IComponent owner = stub(IComponent.class, Map.of("getId", "cmp-1", "getName", "Checkout"));
    IInterface iface = stub(IInterface.class, Map.of("getId", "if-1", "getName", "PaymentAPI"));
    IPort port =
        stub(
            IPort.class,
            Map.of(
                "getId",
                "port-1",
                "getParent",
                owner,
                "getTypeAsModel",
                iface,
                "isService",
                true,
                "isBehavior",
                true,
                "isConjugated",
                false,
                "getMultiplicity",
                "1",
                "getVisibility",
                "public"));

    Optional<ComponentDetailsDto> details = componentExtractor.extractDetails(port);
    assertThat(details).isPresent();
    assertThat(details.get().getIsService()).contains(true);
    assertThat(details.get().getIsBehavior()).contains(true);
    assertThat(details.get().getIsConjugated()).contains(false);
    assertThat(details.get().getTypeId()).contains("if-1");
    assertThat(details.get().getTypeName()).contains("PaymentAPI");
    assertThat(details.get().getOwnerId()).contains("cmp-1");
    assertThat(details.get().getMultiplicity()).contains("1");
    assertThat(details.get().getVisibility()).contains("public");

    Optional<ComponentNodeSummaryDto> summary = componentExtractor.extractNodeSummary(port, null);
    assertThat(summary).isPresent();
    assertThat(summary.get().getParentId()).contains("cmp-1");
    assertThat(summary.get().getTypeName()).contains("PaymentAPI");
    assertThat(summary.get().getIsService()).contains(true);
    assertThat(summary.get().getIsBehavior()).contains(true);
    assertThat(summary.get().getIsConjugated()).contains(false);
    assertThat(summary.get().getMultiplicity()).contains("1");
  }

  @Test
  void extractsComponentDetailsOnlyWhenIndirectlyInstantiatedAndEdgeKinds() {
    IComponent defaultComp =
        stub(IComponent.class, Map.of("getId", "cmp-1", "isIndirectlyInstantiated", false));
    assertThat(componentExtractor.extractDetails(defaultComp)).isEmpty();
    assertThat(componentExtractor.extractNodeSummary(defaultComp, null)).isEmpty();

    IComponent outer = stub(IComponent.class, Map.of("getId", "cmp-outer"));
    IComponent nestedIndirect =
        stub(
            IComponent.class,
            Map.of("getId", "cmp-2", "getParent", outer, "isIndirectlyInstantiated", true));
    Optional<ComponentDetailsDto> details = componentExtractor.extractDetails(nestedIndirect);
    assertThat(details).isPresent();
    assertThat(details.get().getIndirectlyInstantiated()).contains(true);

    Optional<ComponentNodeSummaryDto> nodeSummary =
        componentExtractor.extractNodeSummary(nestedIndirect, null);
    assertThat(nodeSummary).isPresent();
    assertThat(nodeSummary.get().getParentId()).contains("cmp-outer");
    assertThat(nodeSummary.get().getIndirectlyInstantiated()).contains(true);

    IConnector connector = stub(IConnector.class, Map.of("getId", "conn-1"));
    IRealization realization = stub(IRealization.class, Map.of("getId", "real-1"));
    IUsage usage = stub(IUsage.class, Map.of("getId", "use-1"));
    IDependency dep = stub(IDependency.class, Map.of("getId", "dep-1"));

    assertThat(componentExtractor.extractEdgeSummary(connector))
        .contains(new ComponentEdgeSummaryDto("connector"));
    assertThat(componentExtractor.extractEdgeSummary(realization))
        .contains(new ComponentEdgeSummaryDto("provided_interface"));
    assertThat(componentExtractor.extractEdgeSummary(usage))
        .contains(new ComponentEdgeSummaryDto("required_interface"));
    assertThat(componentExtractor.extractEdgeSummary(dep)).isEmpty();
  }

  @Test
  void extractsDeploymentDetailsAndManifestationDistinction() {
    INode inactiveNode = stub(INode.class, Map.of("getId", "n-1", "isActive", false));
    assertThat(deploymentExtractor.extractDetails(inactiveNode)).isEmpty();
    assertThat(deploymentExtractor.extractNodeSummary(inactiveNode, null)).isEmpty();

    INode activeNode = stub(INode.class, Map.of("getId", "n-2", "isActive", true));
    assertThat(deploymentExtractor.extractDetails(activeNode))
        .contains(DeploymentDetailsDto.node(true));
    assertThat(deploymentExtractor.extractNodeSummary(activeNode, null))
        .contains(new DeploymentNodeSummaryDto(null, null, null, null, true));

    IArtifact artifact =
        stub(
            IArtifact.class,
            Map.of("getId", "art-1", "getParent", activeNode, "getFileName", "payments.jar"));
    Optional<DeploymentDetailsDto> artDetails = deploymentExtractor.extractDetails(artifact);
    assertThat(artDetails).contains(DeploymentDetailsDto.artifact("payments.jar"));
    Optional<DeploymentNodeSummaryDto> artSummary =
        deploymentExtractor.extractNodeSummary(artifact, null);
    assertThat(artSummary).isPresent();
    assertThat(artSummary.get().getParentId()).contains("n-2");
    assertThat(artSummary.get().getFileName()).contains("payments.jar");

    IDeploymentSpecification spec =
        stub(
            IDeploymentSpecification.class,
            Map.of(
                "getId", "ds-1",
                "getParent", artifact,
                "getFileName", "application.yml",
                "getDeploymentLocation", "/etc/payments",
                "getExecutionLocation", "/opt/payments"));
    Optional<DeploymentDetailsDto> specDetails = deploymentExtractor.extractDetails(spec);
    assertThat(specDetails)
        .contains(
            DeploymentDetailsDto.deploymentSpecification(
                "application.yml", "/etc/payments", "/opt/payments"));

    IDependency manifestDep =
        stubWithStereotype(IDependency.class, "dep-m", new String[] {"manifest"});
    IDependency plainDep = stubWithStereotype(IDependency.class, "dep-p", new String[0]);
    IDependency traceDep = stubWithStereotype(IDependency.class, "dep-t", new String[] {"trace"});

    assertThat(deploymentExtractor.extractDetails(manifestDep))
        .contains(DeploymentDetailsDto.manifestation());
    assertThat(deploymentExtractor.extractEdgeSummary(manifestDep))
        .contains(new DeploymentEdgeSummaryDto(true));

    assertThat(deploymentExtractor.extractDetails(plainDep)).isEmpty();
    assertThat(deploymentExtractor.extractEdgeSummary(plainDep)).isEmpty();
    assertThat(deploymentExtractor.extractDetails(traceDep)).isEmpty();
    assertThat(deploymentExtractor.extractEdgeSummary(traceDep)).isEmpty();
  }

  @Test
  void zeroNoiseOnUnrelatedElementTypes() {
    IClass cls = stub(IClass.class, Map.of("getId", "cls-1", "getName", "Order"));
    assertThat(componentExtractor.extractDetails(cls)).isEmpty();
    assertThat(componentExtractor.extractNodeSummary(cls, null)).isEmpty();
    assertThat(deploymentExtractor.extractDetails(cls)).isEmpty();
    assertThat(deploymentExtractor.extractNodeSummary(cls, null)).isEmpty();

    // Shape fallback parent resolves owner when model parent is absent.
    IComponent owner = stub(IComponent.class, Map.of("getId", "cmp-shape-owner"));
    IShapeUIModel ownerShape = stub(IShapeUIModel.class, Map.of("getModelElement", owner));
    IShapeUIModel portShape = stub(IShapeUIModel.class, Map.of("getParent", ownerShape));
    IPort detachedPort =
        stub(
            IPort.class,
            Map.of(
                "getId", "p-shape",
                "isService", true,
                "isBehavior", false,
                "isConjugated", false,
                "getTypeAsString", "REST"));
    Optional<ComponentNodeSummaryDto> summary =
        componentExtractor.extractNodeSummary(detachedPort, portShape);
    assertThat(summary).isPresent();
    assertThat(summary.get().getParentId()).contains("cmp-shape-owner");
    assertThat(summary.get().getTypeName()).contains("REST");
  }

  @Test
  void ignoresNonClassifierModelParentForPortNodeSummary() {
    IPackage pkg = stub(IPackage.class, Map.of("getId", "pkg-1", "getName", "Components"));
    IPort pkgPort =
        stub(IPort.class, Map.of("getId", "p-pkg", "getParent", pkg, "isService", true));
    assertThat(componentExtractor.extractNodeSummary(pkgPort, null).orElseThrow().getParentId())
        .isEmpty();

    IModel model = stub(IModel.class, Map.of("getId", "mdl-1", "getName", "RootModel"));
    IPort modelPort =
        stub(IPort.class, Map.of("getId", "p-mdl", "getParent", model, "isService", true));
    assertThat(componentExtractor.extractNodeSummary(modelPort, null).orElseThrow().getParentId())
        .isEmpty();
  }

  @SuppressWarnings("unchecked")
  private static <T> T stub(Class<T> iface, Map<String, Object> methods) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              if ("equals".equals(method.getName())) {
                return proxy == args[0];
              }
              if ("hashCode".equals(method.getName())) {
                return System.identityHashCode(proxy);
              }
              if ("toString".equals(method.getName())) {
                return iface.getSimpleName() + "@" + System.identityHashCode(proxy);
              }
              if (methods.containsKey(method.getName())) {
                return methods.get(method.getName());
              }
              Class<?> rt = method.getReturnType();
              if (rt == boolean.class) {
                return false;
              }
              if (rt == int.class) {
                return 0;
              }
              if (rt == IDiagramElement.class || rt == IModelElement.class) {
                return null;
              }
              return null;
            });
  }

  @SuppressWarnings("unchecked")
  private static <T extends IModelElement> T stubWithStereotype(
      Class<T> iface, String id, String[] stereotypes) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "hasStereotype":
                  String target = args != null && args.length > 0 ? String.valueOf(args[0]) : "";
                  for (String st : stereotypes) {
                    if (st.equals(target)) {
                      return true;
                    }
                  }
                  return false;
                case "toStereotypeArray":
                  return stereotypes;
                case "toStereotypeModelArray":
                  return new com.vp.plugin.model.IStereotype[0];
                case "equals":
                  return proxy == args[0];
                case "hashCode":
                  return System.identityHashCode(proxy);
                default:
                  return method.getReturnType() == boolean.class ? false : null;
              }
            });
  }
}
