package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConnector;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IDeployment;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import io.github.venth.vpmcp.domain.ModelTreeDto;
import io.github.venth.vpmcp.domain.OrphanAuditResultDto;
import io.github.venth.vpmcp.domain.PackageListDto;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RepositoryNavigationServiceTest {

  private final RepositoryNavigationService service =
      new RepositoryNavigationService(new TextSanitizer());

  @Test
  void getProjectInfoExtractsBasenameOnlyAndAggregatesCounts() {
    IDiagramUIModel d1 = stubDiagram("d-1", "Core", "ClassDiagram");
    IDiagramUIModel d2 = stubDiagram("d-2", "Flow", "BusinessProcessDiagram");
    IDiagramUIModel d3 = stubDiagram("d-3", "Extra", "ClassDiagram");
    StubElem pkg = new StubElem("pkg-1", "Domain", "Package", IPackage.class);
    StubElem cls = new StubElem("cls-1", "Order", "Class", IModelElement.class);
    pkg.addChild(cls);

    IProject project =
        stubProject(
            "ShopProject",
            new File("/some/private/local/dir/shop-model.vpp"),
            true,
            new IDiagramUIModel[] {d1, d2, d3},
            new IModelElement[] {pkg.proxy()},
            List.of(pkg.proxy(), cls.proxy()));

    ProjectInfoDto info = service.getProjectInfo(project, "Visual Paradigm Standard");

    assertThat(info.getProjectName()).isEqualTo("ShopProject");
    assertThat(info.isHasProjectFile()).isTrue();
    assertThat(info.getProjectFileName()).isEqualTo("shop-model.vpp");
    assertThat(info.getProjectFileName()).doesNotContain("/").doesNotContain("\\");
    assertThat(info.isDirty()).isTrue();
    assertThat(info.getDiagramCount()).isEqualTo(3);
    assertThat(info.getDiagramCountsByType())
        .containsEntry("ClassDiagram", 2)
        .containsEntry("BusinessProcessDiagram", 1);
    assertThat(info.getModelElementCount()).isEqualTo(2);
    assertThat(info.getVpEdition()).isEqualTo("Visual Paradigm Standard");
  }

  @Test
  void getProjectInfoOmitsFileNameWhenNoBackingFile() {
    IProject project =
        stubProject(
            "UnsavedProject", null, false, new IDiagramUIModel[0], new IModelElement[0], List.of());

    ProjectInfoDto info = service.getProjectInfo(project, null);

    assertThat(info.isHasProjectFile()).isFalse();
    assertThat(info.getProjectFileName()).isNull();
    assertThat(info.getVpEdition()).isNull();
    assertThat(info.getDiagramCount()).isZero();
    assertThat(info.getModelElementCount()).isZero();
  }

  @Test
  void listPackagesRespectsMaxDepthRootScopeAndCycleGuard() {
    StubElem rootModel = new StubElem("m-1", "Enterprise", "Model", IModel.class);
    StubElem pkgA = new StubElem("p-1", "Core", "Package", IPackage.class);
    StubElem pkgB = new StubElem("p-2", "Orders", "Package", IPackage.class);
    StubElem cls = new StubElem("c-1", "OrderService", "Class", IModelElement.class);
    rootModel.addChild(pkgA);
    pkgA.addChild(pkgB);
    pkgB.addChild(cls);
    // Deliberate cycle: pkgB -> rootModel
    pkgB.children.add(rootModel);

    IProject project =
        stubProject(
            "Shop",
            null,
            false,
            new IDiagramUIModel[0],
            new IModelElement[] {rootModel.proxy()},
            List.of(rootModel.proxy(), pkgA.proxy(), pkgB.proxy(), cls.proxy()));

    PackageListDto depth1 = service.listPackages(project, null, 1);
    assertThat(depth1.isTruncated()).isTrue();
    assertThat(depth1.getPackages()).hasSize(1);
    assertThat(depth1.getPackages().get(0).getId()).isEqualTo("m-1");
    assertThat(depth1.getPackages().get(0).isTruncatedChildren()).isTrue();
    assertThat(depth1.getPackages().get(0).getChildren()).isEmpty();

    PackageListDto full = service.listPackages(project, null, 5);
    assertThat(full.isTruncated()).isFalse();
    assertThat(full.getPackages().get(0).getChildren().get(0).getChildren().get(0).getId())
        .isEqualTo("p-2");

    PackageListDto scoped = service.listPackages(project, "p-1", 5);
    assertThat(scoped.getRootElementId()).isEqualTo("p-1");
    assertThat(scoped.getPackages()).extracting("id").containsExactly("p-2");
  }

  @Test
  void getModelTreeSupportsOffDiagramOnlyAndNodeCaps() {
    IDiagramUIModel diagram = stubDiagram("d-1", "ClassDiag", "ClassDiagram");
    StubElem pkg = new StubElem("p-1", "Domain", "Package", IPackage.class);
    StubElem placed = new StubElem("c-1", "PlacedClass", "Class", IModelElement.class);
    placed.addView(stubView("v-1", diagram));
    StubElem unplaced = new StubElem("c-2", "OffDiagramClass", "Class", IModelElement.class);
    pkg.addChild(placed);
    pkg.addChild(unplaced);

    IProject project =
        stubProject(
            "Shop",
            null,
            false,
            new IDiagramUIModel[] {diagram},
            new IModelElement[] {pkg.proxy()},
            List.of(pkg.proxy(), placed.proxy(), unplaced.proxy()));

    // Filter off_diagram_only + types=[Class]: package is preserved as ancestor context
    // (matches_filter=false) and OffDiagramClass matches (matches_filter=true), PlacedClass omitted
    ModelTreeDto filtered = service.getModelTree(project, null, 3, List.of("Class"), true, 500);
    assertThat(filtered.isTruncated()).isFalse();
    assertThat(filtered.getReturnedNodes()).isEqualTo(2);
    assertThat(filtered.getNodes()).hasSize(1);
    assertThat(filtered.getNodes().get(0).getId()).isEqualTo("p-1");
    assertThat(filtered.getNodes().get(0).getMatchesFilter()).isFalse();
    assertThat(filtered.getNodes().get(0).getChildren()).hasSize(1);
    assertThat(filtered.getNodes().get(0).getChildren().get(0).getId()).isEqualTo("c-2");
    assertThat(filtered.getNodes().get(0).getChildren().get(0).getMatchesFilter()).isTrue();

    // Node cap truncation
    ModelTreeDto capped = service.getModelTree(project, null, 3, List.of(), false, 2);
    assertThat(capped.isTruncated()).isTrue();
    assertThat(capped.getReturnedNodes()).isEqualTo(2);
  }

  @Test
  void findOrphanElementsExcludesStructuralAndRelationshipTypesAndFindsDuplicates() {
    IDiagramUIModel diagram = stubDiagram("d-1", "Main", "ClassDiagram");
    StubElem pkg1 = new StubElem("p-1", "Orders", "Package", IPackage.class);
    StubElem pkg2 = new StubElem("p-2", "Billing", "Package", IPackage.class);

    StubElem placedClass = new StubElem("c-1", "Invoice", "Class", IModelElement.class);
    placedClass.addView(stubView("v-1", diagram));
    StubElem attr = new StubElem("a-1", "amount", "Attribute", IModelElement.class);
    placedClass.addChild(attr);

    StubElem orphanInvoiceSamePkg = new StubElem("c-2", "Invoice", "Class", IModelElement.class);
    StubElem blankOrphan = new StubElem("c-3", "   ", "Class", IModelElement.class);
    StubElem rel = new StubElem("r-1", "uses", "Association", IRelationship.class);
    StubElem bpmnTrigger = new StubElem("t-1", "", "BPTimerTrigger", IModelElement.class);
    StubElem placedBpmnTask = new StubElem("bt-1", "Validate", "BPTask", IModelElement.class);
    placedBpmnTask.addView(stubView("v-2", diagram));

    StubElem invoiceOtherPkg = new StubElem("c-4", "Invoice", "Class", IModelElement.class);
    invoiceOtherPkg.addView(stubView("v-3", diagram));

    pkg1.addChild(placedClass);
    pkg1.addChild(orphanInvoiceSamePkg);
    pkg1.addChild(blankOrphan);
    pkg1.addChild(rel);
    pkg1.addChild(bpmnTrigger);
    pkg1.addChild(placedBpmnTask);
    pkg2.addChild(invoiceOtherPkg);

    List<IModelElement> all =
        List.of(
            pkg1.proxy(),
            pkg2.proxy(),
            placedClass.proxy(),
            attr.proxy(),
            orphanInvoiceSamePkg.proxy(),
            blankOrphan.proxy(),
            rel.proxy(),
            bpmnTrigger.proxy(),
            placedBpmnTask.proxy(),
            invoiceOtherPkg.proxy());
    IProject project =
        stubProject(
            "Shop",
            null,
            false,
            new IDiagramUIModel[] {diagram},
            new IModelElement[] {pkg1.proxy(), pkg2.proxy()},
            all);

    // same_package scope
    OrphanAuditResultDto samePkg =
        service.findOrphanElements(project, null, List.of(), true, "same_package");
    // Scanned: placedClass, orphanInvoiceSamePkg, blankOrphan, placedBpmnTask, invoiceOtherPkg (5)
    assertThat(samePkg.getScannedCount()).isEqualTo(5);
    assertThat(samePkg.getOrphanCount()).isEqualTo(2);
    assertThat(samePkg.getOrphans()).extracting("id").containsExactlyInAnyOrder("c-2", "c-3");
    assertThat(samePkg.getDuplicateGroups()).hasSize(1);
    assertThat(samePkg.getDuplicateGroups().get(0).getName()).isEqualTo("Invoice");
    assertThat(samePkg.getDuplicateGroups().get(0).getScopeKey()).isEqualTo("Orders");
    assertThat(samePkg.getDuplicateGroups().get(0).getElements())
        .extracting("id")
        .containsExactlyInAnyOrder("c-1", "c-2");

    // global scope merges c-1, c-2, and c-4
    OrphanAuditResultDto global =
        service.findOrphanElements(project, null, List.of(), true, "global");
    assertThat(global.getDuplicateGroups()).hasSize(1);
    assertThat(global.getDuplicateGroups().get(0).getScopeKey()).isEqualTo("global");
    assertThat(global.getDuplicateGroups().get(0).getElements()).hasSize(3);

    // include_duplicates=false omits duplicate_groups
    OrphanAuditResultDto noDups =
        service.findOrphanElements(project, null, List.of(), false, "same_package");
    assertThat(noDups.getDuplicateGroups()).isNull();
  }

  @Test
  void findOrphanElementsExcludesVpInternalProjectMetadataAndLookupTrees() {
    StubElem projectFormat =
        new StubElem("pf-1", "ProjectFormat", "ProjectFormat", IModelElement.class);
    StubElem fillColor = new StubElem("fc-1", "", "ProjectFillColorModel", IModelElement.class);
    projectFormat.addChild(fillColor);
    StubElem viewpointLookup =
        new StubElem("vl-1", "Viewpoint Lookup", "ViewpointLookup", IModelElement.class);
    StubElem viewpoint = new StubElem("vp-1", "TOGAF Viewpoint", "Viewpoint", IModelElement.class);
    viewpointLookup.addChild(viewpoint);
    StubElem pmStatusContainer = new StubElem("pm-c", "", "PMStatusContainer", IModelElement.class);
    StubElem pmStatus = new StubElem("pm-1", "Approved", "PMStatus", IModelElement.class);
    pmStatusContainer.addChild(pmStatus);
    StubElem realOrphan = new StubElem("c-real", "RealOrphan", "Class", IModelElement.class);

    List<IModelElement> all =
        List.of(
            projectFormat.proxy(),
            fillColor.proxy(),
            viewpointLookup.proxy(),
            viewpoint.proxy(),
            pmStatusContainer.proxy(),
            pmStatus.proxy(),
            realOrphan.proxy());
    IProject project =
        stubProject(
            "Shop",
            null,
            false,
            new IDiagramUIModel[0],
            new IModelElement[] {
              projectFormat.proxy(),
              viewpointLookup.proxy(),
              pmStatusContainer.proxy(),
              realOrphan.proxy()
            },
            all);

    OrphanAuditResultDto res =
        service.findOrphanElements(project, null, List.of(), true, "same_package");

    assertThat(res.getScannedCount()).isEqualTo(1);
    assertThat(res.getOrphanCount()).isEqualTo(1);
    assertThat(res.getOrphans()).extracting("id").containsExactly("c-real");
  }

  @Test
  void findOrphanElementsTreatsAttachedBehavioralSubElementsAsNonOrphansAndFlagsDetachedOnes() {
    IDiagramUIModel diagram = stubDiagram("d-sm", "OrderSM", "StateDiagram");
    IDiagramElement stateView = stubView("vs-1", diagram);

    IActivity attachedEntry = simpleProxy(IActivity.class, "act-entry", "onEnter()", "Activity");
    IActivity attachedEffect = simpleProxy(IActivity.class, "act-effect", "doEffect()", "Activity");
    ITrigger attachedTrigger = simpleProxy(ITrigger.class, "trig-1", "submit", "Trigger");
    ICompositeValueSpecification attachedSpec =
        simpleProxy(
            ICompositeValueSpecification.class, "spec-1", "", "CompositeValueSpecification");
    IConstraintElement attachedConstraint =
        (IConstraintElement)
            Proxy.newProxyInstance(
                IConstraintElement.class.getClassLoader(),
                new Class<?>[] {IConstraintElement.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "const-1";
                    case "getName":
                      return "x > 0";
                    case "getModelType":
                      return "ConstraintElement";
                    case "getSpecification":
                      return attachedSpec;
                    default:
                      return defaultValue(m.getReturnType());
                  }
                });
    IGuard attachedGuard = simpleProxy(IGuard.class, "guard-1", "", "Guard");

    IState2 placedState =
        (IState2)
            Proxy.newProxyInstance(
                IState2.class.getClassLoader(),
                new Class<?>[] {IState2.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "st-1";
                    case "getName":
                      return "Active";
                    case "getModelType":
                      return "State2";
                    case "getEntry":
                      return attachedEntry;
                    case "getDiagramElements":
                      return new IDiagramElement[] {stateView};
                    default:
                      return defaultValue(m.getReturnType());
                  }
                });

    ITransition2 transition =
        (ITransition2)
            Proxy.newProxyInstance(
                ITransition2.class.getClassLoader(),
                new Class<?>[] {ITransition2.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "tr-1";
                    case "getName":
                      return "";
                    case "getModelType":
                      return "Transition2";
                    case "getGuard":
                      return attachedConstraint;
                    case "getEffect":
                      return attachedEffect;
                    case "toTriggers2Array":
                      return new ITrigger[] {attachedTrigger};
                    default:
                      return defaultValue(m.getReturnType());
                  }
                });

    IObjectFlow objectFlow =
        (IObjectFlow)
            Proxy.newProxyInstance(
                IObjectFlow.class.getClassLoader(),
                new Class<?>[] {IObjectFlow.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "of-1";
                    case "getName":
                      return "";
                    case "getModelType":
                      return "ObjectFlow";
                    case "getGuard":
                      return attachedGuard;
                    default:
                      return defaultValue(m.getReturnType());
                  }
                });

    // Detached/leaked sub-elements that MUST be caught as orphans
    IActivity detachedActivity = simpleProxy(IActivity.class, "act-leaked", "leaked()", "Activity");
    IGuard detachedGuard = simpleProxy(IGuard.class, "guard-leaked", "", "Guard");
    ITrigger detachedTrigger = simpleProxy(ITrigger.class, "trig-leaked", "stale", "Trigger");

    List<IModelElement> all =
        List.of(
            placedState,
            transition,
            objectFlow,
            attachedEntry,
            attachedEffect,
            attachedTrigger,
            attachedConstraint,
            attachedSpec,
            attachedGuard,
            detachedActivity,
            detachedGuard,
            detachedTrigger);
    IProject project =
        stubProject(
            "Shop",
            null,
            false,
            new IDiagramUIModel[] {diagram},
            new IModelElement[] {placedState},
            all);

    OrphanAuditResultDto res =
        service.findOrphanElements(project, null, List.of(), false, "same_package");
    assertThat(res.getOrphans())
        .extracting("id")
        .containsExactlyInAnyOrder("act-leaked", "guard-leaked", "trig-leaked");
  }

  @SuppressWarnings("unchecked")
  private static <T extends IModelElement> T simpleProxy(
      Class<T> iface, String id, String name, String modelType) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return modelType;
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  @Test
  void validationAndNotFoundErrorsAreRaisedCleanly() {
    IProject project =
        stubProject("Shop", null, false, new IDiagramUIModel[0], new IModelElement[0], List.of());

    assertThatThrownBy(() -> service.listPackages(project, null, 0))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(() -> service.listPackages(project, "missing-id", 3))
        .isInstanceOf(VpNotFoundException.class);
    assertThatThrownBy(() -> service.getModelTree(project, null, 11, List.of(), false, 100))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(() -> service.getModelTree(project, null, 3, List.of(), false, 2001))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () -> service.findOrphanElements(project, null, List.of(), true, "invalid_scope"))
        .isInstanceOf(VpValidationException.class);
  }

  @Test
  void findOrphanElementsExcludesConnectorDeploymentAndAttachedStructuralChildren() {
    IDiagramUIModel compDiag = stubDiagram("d-c", "Components", "ComponentDiagram");
    IDiagramUIModel depDiag = stubDiagram("d-d", "Deployment", "DeploymentDiagram");

    IPort attachedPort =
        stubTypedElement("port-att", "httpIn", "Port", IPort.class, null, List.of());
    IPort detachedPort =
        stubTypedElement("port-det", "strayPort", "Port", IPort.class, null, List.of());
    IDeploymentSpecification attachedSpec =
        stubTypedElement(
            "ds-att",
            "prodSpec",
            "DeploymentSpecification",
            IDeploymentSpecification.class,
            null,
            List.of());
    IDeploymentSpecification detachedSpec =
        stubTypedElement(
            "ds-det",
            "straySpec",
            "DeploymentSpecification",
            IDeploymentSpecification.class,
            null,
            List.of());

    IComponent comp =
        (IComponent)
            Proxy.newProxyInstance(
                IComponent.class.getClassLoader(),
                new Class<?>[] {IComponent.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "cmp-1";
                    case "getName":
                      return "Gateway";
                    case "getModelType":
                      return "Component";
                    case "toPortArray":
                      return new IPort[] {attachedPort};
                    case "getDiagramElements":
                      return new IDiagramElement[] {stubView("v-c", compDiag)};
                    case "equals":
                      return p == a[0];
                    case "hashCode":
                      return System.identityHashCode(p);
                    default:
                      return defaultValue(m.getReturnType());
                  }
                });

    IArtifact artifact =
        (IArtifact)
            Proxy.newProxyInstance(
                IArtifact.class.getClassLoader(),
                new Class<?>[] {IArtifact.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getId":
                      return "art-1";
                    case "getName":
                      return "GatewayJar";
                    case "getModelType":
                      return "Artifact";
                    case "toDeploymentSpecificationArray":
                      return new IDeploymentSpecification[] {attachedSpec};
                    case "getDiagramElements":
                      return new IDiagramElement[] {stubView("v-a", depDiag)};
                    case "equals":
                      return p == a[0];
                    case "hashCode":
                      return System.identityHashCode(p);
                    default:
                      return defaultValue(m.getReturnType());
                  }
                });

    INode node =
        stubTypedElement(
            "node-1", "AppHost", "Node", INode.class, null, List.of(stubView("v-n", depDiag)));
    IConnector connector =
        stubTypedElement("conn-1", "wire", "Connector", IConnector.class, null, List.of());
    IDeployment deployment =
        stubTypedElement("dep-1", "deploy", "Deployment", IDeployment.class, null, List.of());

    List<IModelElement> all =
        List.of(
            comp,
            attachedPort,
            detachedPort,
            artifact,
            attachedSpec,
            detachedSpec,
            node,
            connector,
            deployment);
    IProject project =
        stubProject(
            "Struct",
            null,
            false,
            new IDiagramUIModel[] {compDiag, depDiag},
            new IModelElement[] {comp, artifact, node},
            all);

    OrphanAuditResultDto audit = service.findOrphanElements(project, null, List.of(), false, null);
    assertThat(audit.getOrphanCount()).isEqualTo(2);
    assertThat(audit.getOrphans()).extracting("id").containsExactlyInAnyOrder("port-det", "ds-det");
  }

  @SuppressWarnings("unchecked")
  private static <T extends IModelElement> T stubTypedElement(
      String id,
      String name,
      String modelType,
      Class<T> iface,
      IModelElement parent,
      List<IDiagramElement> views) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return modelType;
                case "getParent":
                  return parent;
                case "getDiagramElements":
                  return views.toArray(new IDiagramElement[0]);
                case "equals":
                  return p == a[0];
                case "hashCode":
                  return System.identityHashCode(p);
                default:
                  return defaultValue(m.getReturnType());
              }
            });
  }

  private static IProject stubProject(
      String name,
      File projectFile,
      boolean modified,
      IDiagramUIModel[] diagrams,
      IModelElement[] roots,
      List<IModelElement> allElements) {
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getName":
                  return name;
                case "getProjectFile":
                  return projectFile;
                case "isModified":
                  return modified;
                case "toDiagramArray":
                  return diagrams;
                case "toModelElementArray":
                  return roots;
                case "allLevelModelElementIterator":
                  return allElements.iterator();
                case "getModelElementById":
                  String target = (String) args[0];
                  for (IModelElement el : allElements) {
                    if (target != null && target.equals(el.getId())) {
                      return el;
                    }
                  }
                  return null;
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static IDiagramUIModel stubDiagram(String id, String name, String type) {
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
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static IDiagramElement stubView(String id, IDiagramUIModel diagram) {
    return (IDiagramElement)
        Proxy.newProxyInstance(
            IDiagramElement.class.getClassLoader(),
            new Class<?>[] {IDiagramElement.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getDiagramUIModel":
                  return diagram;
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static final class StubElem {
    final String id;
    final String name;
    final String modelType;
    final Class<?> iface;
    StubElem parent;
    final List<StubElem> children = new ArrayList<>();
    final List<IDiagramElement> views = new ArrayList<>();
    private IModelElement cachedProxy;

    StubElem(String id, String name, String modelType, Class<?> iface) {
      this.id = id;
      this.name = name;
      this.modelType = modelType;
      this.iface = iface;
    }

    void addChild(StubElem child) {
      child.parent = this;
      children.add(child);
    }

    void addView(IDiagramElement view) {
      views.add(view);
    }

    IModelElement proxy() {
      if (cachedProxy == null) {
        Class<?>[] ifaces =
            iface == IModelElement.class
                ? new Class<?>[] {IModelElement.class}
                : new Class<?>[] {IModelElement.class, iface};
        cachedProxy =
            (IModelElement)
                Proxy.newProxyInstance(
                    IModelElement.class.getClassLoader(),
                    ifaces,
                    (proxy, method, args) -> {
                      switch (method.getName()) {
                        case "getId":
                          return id;
                        case "getName":
                          return name;
                        case "getModelType":
                          return modelType;
                        case "getParent":
                          return parent != null ? parent.proxy() : null;
                        case "toChildArray":
                          return children.stream()
                              .map(StubElem::proxy)
                              .toArray(IModelElement[]::new);
                        case "getDiagramElements":
                          return views.toArray(new IDiagramElement[0]);
                        case "toString":
                          return modelType + "(" + id + ")";
                        case "equals":
                          return proxy == args[0];
                        case "hashCode":
                          return System.identityHashCode(proxy);
                        default:
                          return defaultValue(method.getReturnType());
                      }
                    });
      }
      return cachedProxy;
    }
  }

  private static Object defaultValue(Class<?> type) {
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
    if (type.isArray()) {
      return Array.newInstance(type.getComponentType(), 0);
    }
    return null;
  }
}
