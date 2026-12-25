package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRQRefine;
import com.vp.plugin.model.IRQTrace;
import com.vp.plugin.model.IRequirementDerive;
import com.vp.plugin.model.ISatisfy;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ISysMLCopy;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import com.vp.plugin.model.IVerify;
import com.vp.plugin.model.property.IModelProperty;
import com.vp.plugin.model.property.ITransitFromProperty;
import com.vp.plugin.model.property.ITransitToProperty;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementTraceabilityDto;
import io.github.venth.vpmcp.domain.OrphanAuditResultDto;
import io.github.venth.vpmcp.domain.TraceabilityGraphDto;
import io.github.venth.vpmcp.domain.TraceabilityLinkDto;
import io.github.venth.vpmcp.domain.TraceabilityNodeDto;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TraceabilityServiceTest {

  private final TraceabilityService service = new TraceabilityService(new TextSanitizer());

  @Test
  void traversesMultiHopChainAcrossTransitAndTraceWithDirectionAndDepthSemantics() {
    FakeElement pkg = new FakeElement("pkg-1", "Domain", "Package", null);
    FakeElement useCase = new FakeElement("uc-1", "Place Order", "UseCase", pkg);
    FakeElement task = new FakeElement("task-1", "Validate Order", "BPTask", pkg);
    FakeElement cls = new FakeElement("cls-1", "OrderService", "Class", pkg);

    // uc-1 --(transit)--> task-1 --(trace)--> cls-1
    useCase.transitToModels.add(task.proxy);
    task.transitFromModels.add(useCase.proxy);

    IDependency traceDep =
        fakeDependency("rel-trace-1", "implements", task.proxy, cls.proxy, List.of("trace"));
    // Non-trace dependency should be ignored
    IDependency plainDep =
        fakeDependency("rel-plain-1", "uses", task.proxy, cls.proxy, List.of("call"));
    task.fromRelationships.add(traceDep);
    task.fromRelationships.add(plainDep);
    cls.toRelationships.add(traceDep);
    cls.toRelationships.add(plainDep);

    IProject project = fakeProject(pkg, useCase, task, cls);

    // Downstream depth 1 from uc-1 -> reaches task-1, truncated=true (cls-1 lies beyond max_depth)
    TraceabilityGraphDto depth1 =
        service.getTraceability(project, "uc-1", "downstream", 1, List.of(), 200).orElseThrow();
    assertThat(depth1.getRootElementId()).isEqualTo("uc-1");
    assertThat(depth1.getDirection()).isEqualTo("downstream");
    assertThat(depth1.getMaxDepth()).isEqualTo(1);
    assertThat(depth1.isTruncated()).isTrue();
    assertThat(depth1.getNodes())
        .extracting(TraceabilityNodeDto::getId, TraceabilityNodeDto::getDepth)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("uc-1", 0),
            org.assertj.core.groups.Tuple.tuple("task-1", 1));
    assertThat(depth1.getNodes().get(0).getPackagePath()).isEqualTo("Domain");
    assertThat(depth1.getLinks())
        .containsExactly(new TraceabilityLinkDto("transit", "uc-1", "task-1", null, null, null));

    // Downstream depth 2 from uc-1 -> reaches task-1 (1) and cls-1 (2), truncated=false
    TraceabilityGraphDto depth2 =
        service.getTraceability(project, "uc-1", "downstream", 2, List.of(), 200).orElseThrow();
    assertThat(depth2.isTruncated()).isFalse();
    assertThat(depth2.getNodes())
        .extracting(TraceabilityNodeDto::getId, TraceabilityNodeDto::getDepth)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("uc-1", 0),
            org.assertj.core.groups.Tuple.tuple("task-1", 1),
            org.assertj.core.groups.Tuple.tuple("cls-1", 2));
    assertThat(depth2.getLinks())
        .containsExactly(
            new TraceabilityLinkDto(
                "trace", "task-1", "cls-1", "rel-trace-1", "implements", "trace"),
            new TraceabilityLinkDto("transit", "uc-1", "task-1", null, null, null));

    // Upstream depth 2 from cls-1 -> reaches task-1 (1) and uc-1 (2)
    TraceabilityGraphDto upstream =
        service.getTraceability(project, "cls-1", "upstream", 2, List.of(), 200).orElseThrow();
    assertThat(upstream.isTruncated()).isFalse();
    assertThat(upstream.getNodes())
        .extracting(TraceabilityNodeDto::getId, TraceabilityNodeDto::getDepth)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("cls-1", 0),
            org.assertj.core.groups.Tuple.tuple("task-1", 1),
            org.assertj.core.groups.Tuple.tuple("uc-1", 2));

    // Filter link_kinds=["transit"] from task-1 (direction="both") -> only uc-1
    TraceabilityGraphDto transitOnly =
        service
            .getTraceability(project, "task-1", "both", 2, List.of("transit"), 200)
            .orElseThrow();
    assertThat(transitOnly.getNodes())
        .extracting(TraceabilityNodeDto::getId)
        .containsExactly("task-1", "uc-1");
    assertThat(transitOnly.getLinks())
        .containsExactly(new TraceabilityLinkDto("transit", "uc-1", "task-1", null, null, null));

    // Filter link_kinds=["trace"] from task-1 (direction="both") -> only cls-1
    TraceabilityGraphDto traceOnly =
        service.getTraceability(project, "task-1", "both", 2, List.of("trace"), 200).orElseThrow();
    assertThat(traceOnly.getNodes())
        .extracting(TraceabilityNodeDto::getId)
        .containsExactly("task-1", "cls-1");
    assertThat(traceOnly.getLinks())
        .containsExactly(
            new TraceabilityLinkDto(
                "trace", "task-1", "cls-1", "rel-trace-1", "implements", "trace"));
  }

  @Test
  void handlesCyclesAndMaxNodesTruncationSafely() {
    FakeElement a = new FakeElement("a", "A", "Class", null);
    FakeElement b = new FakeElement("b", "B", "Class", null);
    FakeElement c = new FakeElement("c", "C", "Class", null);

    // Cycle A -> B -> A and branch B -> C
    a.transitToModels.add(b.proxy);
    b.transitFromModels.add(a.proxy);
    b.transitToModels.add(a.proxy);
    a.transitFromModels.add(b.proxy);
    b.transitToModels.add(c.proxy);
    c.transitFromModels.add(b.proxy);

    IProject project = fakeProject(a, b, c);

    TraceabilityGraphDto full =
        service.getTraceability(project, "a", "downstream", 5, List.of(), 200).orElseThrow();
    assertThat(full.isTruncated()).isFalse();
    assertThat(full.getNodes())
        .extracting(TraceabilityNodeDto::getId, TraceabilityNodeDto::getDepth)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("a", 0),
            org.assertj.core.groups.Tuple.tuple("b", 1),
            org.assertj.core.groups.Tuple.tuple("c", 2));
    assertThat(full.getLinks()).hasSize(3);

    // Cap max_nodes = 2 -> stops before adding C and marks truncated=true
    TraceabilityGraphDto capped =
        service.getTraceability(project, "a", "downstream", 5, List.of(), 2).orElseThrow();
    assertThat(capped.isTruncated()).isTrue();
    assertThat(capped.getNodes()).extracting(TraceabilityNodeDto::getId).containsExactly("a", "b");
  }

  @Test
  void directTraceabilityOmittedWhenEmptyAndPopulatedWhenLinked() {
    FakeElement unlinked = new FakeElement("u-1", "Standalone", "Class", null);
    FakeElement upstream = new FakeElement("up-1", "ReqUseCase", "UseCase", null);
    FakeElement mid = new FakeElement("mid-1", "CheckoutTask", "BPTask", null);
    FakeElement downstream = new FakeElement("dn-1", "CheckoutService", "Class", null);

    upstream.transitToModels.add(mid.proxy);
    mid.transitFromModels.add(upstream.proxy);
    IRQTrace rqTrace = fakeRqTrace("rq-trace-1", mid.proxy, downstream.proxy);
    mid.fromRelationships.add(rqTrace);
    downstream.toRelationships.add(rqTrace);

    IProject project = fakeProject(unlinked, upstream, mid, downstream);

    Optional<ElementTraceabilityDto> emptySummary =
        service.extractDirectTraceability(project, unlinked.proxy);
    assertThat(emptySummary).isEmpty();

    ElementDetailsDto unlinkedDto =
        new ElementDetailsDto(
            "u-1",
            "Standalone",
            "Class",
            "",
            List.of(),
            List.of(),
            "",
            Optional.empty(),
            false,
            Optional.empty(),
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            false,
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            emptySummary);
    JsonObject unlinkedJson = new Gson().toJsonTree(unlinkedDto).getAsJsonObject();
    assertThat(unlinkedJson.has("traceability")).isFalse();

    ElementTraceabilityDto midSummary =
        service.extractDirectTraceability(project, mid.proxy).orElseThrow();
    assertThat(midSummary.getUpstream()).hasSize(1);
    assertThat(midSummary.getUpstream().get(0).getKind()).isEqualTo("transit");
    assertThat(midSummary.getUpstream().get(0).getElementId()).isEqualTo("up-1");
    assertThat(midSummary.getUpstream().get(0).getRelationshipId()).isNull();

    assertThat(midSummary.getDownstream()).hasSize(1);
    assertThat(midSummary.getDownstream().get(0).getKind()).isEqualTo("trace");
    assertThat(midSummary.getDownstream().get(0).getElementId()).isEqualTo("dn-1");
    assertThat(midSummary.getDownstream().get(0).getRelationshipId()).isEqualTo("rq-trace-1");
  }

  @Test
  void orphanAuditExcludesTraceRelationships() {
    FakeElement clsA = new FakeElement("c-1", "Alpha", "Class", null);
    FakeElement clsB = new FakeElement("c-2", "Beta", "Class", null);
    IDependency traceDep =
        fakeDependency("rel-trace-9", "traces", clsA.proxy, clsB.proxy, List.of("trace"));
    IRQTrace rqTrace = fakeRqTrace("rel-rq-9", clsA.proxy, clsB.proxy);

    IProject project = fakeProjectWithRawElements(clsA.proxy, clsB.proxy, traceDep, rqTrace);
    RepositoryNavigationService nav = new RepositoryNavigationService(new TextSanitizer());
    OrphanAuditResultDto audit = nav.findOrphanElements(project, null, List.of(), false, null);

    assertThat(audit.getOrphans())
        .extracting(o -> o.getId())
        .containsExactlyInAnyOrder("c-1", "c-2")
        .doesNotContain("rel-trace-9", "rel-rq-9");
  }

  @Test
  void validatesInvalidParameters() {
    IProject project = fakeProject();
    assertThatThrownBy(() -> service.getTraceability(project, "a", "sideways", 1, List.of(), 200))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(() -> service.getTraceability(project, "a", "both", 0, List.of(), 200))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(() -> service.getTraceability(project, "a", "both", 6, List.of(), 200))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () -> service.getTraceability(project, "a", "both", 1, List.of("invalid"), 200))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(() -> service.getTraceability(project, "a", "both", 1, List.of(), 1001))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(() -> TraceabilityService.normalizeLinkKind("requirement"))
        .isInstanceOf(VpValidationException.class);
  }

  @Test
  void traversesRequirementRelationshipsAndTestCaseModelLinksWhileKeepingRqTraceAsTrace() {
    FakeElement reqParent = new FakeElement("req-1", "ParentReq", "Requirement", null);
    FakeElement reqChild = new FakeElement("req-2", "DerivedReq", "Requirement", null);
    FakeElement comp = new FakeElement("cmp-1", "AuthComponent", "Component", null);
    FakeElement cls = new FakeElement("cls-1", "AuditClass", "Class", null);

    // req-1 --(RequirementDerive)--> req-2 --(Satisfy)--> cmp-1
    // req-1 --(RQTrace)--> cls-1 (must stay kind="trace")
    // tc-1.getModel() == req-2 (TestCaseModel link: req-2 -> tc-1)
    // tc-2 --(Verify)--> req-2
    IRequirementDerive derive =
        fakeReqRel(
            IRequirementDerive.class,
            "rel-derive",
            "RequirementDerive",
            reqParent.proxy,
            reqChild.proxy);
    ISatisfy satisfy =
        fakeReqRel(ISatisfy.class, "rel-satisfy", "Satisfy", reqChild.proxy, comp.proxy);
    IRQTrace rqTrace = fakeRqTrace("rel-rqtrace", reqParent.proxy, cls.proxy);

    List<ISimpleRelationship> tc2From = new ArrayList<>();
    ITestCase tc1 = fakeTestCase("tc-1", "AttachedTC", reqChild.proxy, List.of(), List.of());
    ITestCase tc2 = fakeTestCase("tc-2", "VerifyTC", null, tc2From, List.of());
    IVerify verify = fakeReqRel(IVerify.class, "rel-verify", "Verify", tc2, reqChild.proxy);
    tc2From.add(verify);

    reqParent.fromRelationships.add(derive);
    reqParent.fromRelationships.add(rqTrace);
    reqChild.toRelationships.add(derive);
    reqChild.toRelationships.add(verify);
    reqChild.fromRelationships.add(satisfy);
    comp.toRelationships.add(satisfy);
    cls.toRelationships.add(rqTrace);

    IProject project =
        fakeProjectWithRawElements(
            reqParent.proxy, reqChild.proxy, comp.proxy, cls.proxy, tc1, tc2);

    // Default traversal (linkKinds empty) includes transit, trace, and requirement
    TraceabilityGraphDto allFromParent =
        service.getTraceability(project, "req-1", "downstream", 2, List.of(), 200).orElseThrow();
    assertThat(allFromParent.getNodes())
        .extracting(TraceabilityNodeDto::getId)
        .containsExactlyInAnyOrder("req-1", "req-2", "cls-1", "cmp-1", "tc-1");
    assertThat(allFromParent.getLinks())
        .contains(
            new TraceabilityLinkDto("trace", "req-1", "cls-1", "rel-rqtrace", null, null, null),
            new TraceabilityLinkDto(
                "requirement", "req-1", "req-2", "rel-derive", null, null, "RequirementDerive"),
            new TraceabilityLinkDto(
                "requirement", "req-2", "cmp-1", "rel-satisfy", null, null, "Satisfy"),
            new TraceabilityLinkDto(
                "requirement", "req-2", "tc-1", null, null, null, "TestCaseModel"));

    // Filter link_kinds=["trace"] excludes requirement links while keeping RQTrace
    TraceabilityGraphDto traceOnly =
        service
            .getTraceability(project, "req-1", "downstream", 2, List.of("trace"), 200)
            .orElseThrow();
    assertThat(traceOnly.getNodes())
        .extracting(TraceabilityNodeDto::getId)
        .containsExactlyInAnyOrder("req-1", "cls-1");
    assertThat(traceOnly.getLinks())
        .containsExactly(
            new TraceabilityLinkDto("trace", "req-1", "cls-1", "rel-rqtrace", null, null, null));

    // Filter link_kinds=["requirement"] excludes RQTrace and reaches Verify + TestCaseModel
    TraceabilityGraphDto reqOnly =
        service
            .getTraceability(project, "req-2", "both", 1, List.of("requirement"), 200)
            .orElseThrow();
    assertThat(reqOnly.getNodes())
        .extracting(TraceabilityNodeDto::getId)
        .containsExactlyInAnyOrder("req-2", "req-1", "cmp-1", "tc-1", "tc-2");
    assertThat(reqOnly.getLinks())
        .extracting(TraceabilityLinkDto::getKind, TraceabilityLinkDto::getRelationshipType)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple("requirement", "RequirementDerive"),
            org.assertj.core.groups.Tuple.tuple("requirement", "Satisfy"),
            org.assertj.core.groups.Tuple.tuple("requirement", "Verify"),
            org.assertj.core.groups.Tuple.tuple("requirement", "TestCaseModel"));

    // Direct 1-hop traceability on tc-1 has upstream req-2 via TestCaseModel
    ElementTraceabilityDto tc1Direct =
        service.extractDirectTraceability(project, tc1).orElseThrow();
    assertThat(tc1Direct.getUpstream())
        .hasSize(1)
        .first()
        .satisfies(
            l -> {
              assertThat(l.getKind()).isEqualTo("requirement");
              assertThat(l.getElementId()).isEqualTo("req-2");
              assertThat(l.getRelationshipType()).isEqualTo("TestCaseModel");
            });
    assertThat(tc1Direct.getDownstream()).isEmpty();
  }

  @Test
  void
      orphanAuditExemptsAttachedAndVerifyLinkedTestCasesAndRequirementRelationshipsWhileFlaggingUnattachedTestCase() {
    FakeElement req = new FakeElement("req-1", "Req", "Requirement", null);
    ITestCase attachedTc =
        fakeTestCase("tc-attached", "AttachedTC", req.proxy, List.of(), List.of());
    List<ISimpleRelationship> verifyTcFrom = new ArrayList<>();
    ITestCase verifyLinkedTc =
        fakeTestCase("tc-verify", "VerifyLinkedTC", null, verifyTcFrom, List.of());
    IVerify verifyLink =
        fakeReqRel(IVerify.class, "r-verify-tc", "Verify", verifyLinkedTc, req.proxy);
    verifyTcFrom.add(verifyLink);
    List<ISimpleRelationship> traceTcFrom = new ArrayList<>();
    ITestCase traceLinkedTc =
        fakeTestCase("tc-trace", "TraceLinkedTC", null, traceTcFrom, List.of());
    IRQTrace traceLink = fakeRqTrace("r-trace-tc", traceLinkedTc, req.proxy);
    traceTcFrom.add(traceLink);
    ITestCase unattachedTc = fakeTestCase("tc-orphan", "UnattachedTC", null, List.of(), List.of());
    ITestCaseStep step = fakeTestCaseStep("step-1", "Step 1");
    IRequirementDerive derive =
        fakeReqRel(IRequirementDerive.class, "r-1", "RequirementDerive", req.proxy, req.proxy);
    IRQRefine refine = fakeReqRel(IRQRefine.class, "r-2", "RQRefine", req.proxy, req.proxy);
    ISatisfy satisfy = fakeReqRel(ISatisfy.class, "r-3", "Satisfy", req.proxy, req.proxy);
    IVerify verify = fakeReqRel(IVerify.class, "r-4", "Verify", req.proxy, req.proxy);
    ISysMLCopy copy = fakeReqRel(ISysMLCopy.class, "r-5", "SysMLCopy", req.proxy, req.proxy);

    IProject project =
        fakeProjectWithRawElements(
            req.proxy,
            attachedTc,
            verifyLinkedTc,
            traceLinkedTc,
            unattachedTc,
            step,
            derive,
            refine,
            satisfy,
            verify,
            copy,
            verifyLink,
            traceLink);
    RepositoryNavigationService nav = new RepositoryNavigationService(new TextSanitizer());
    OrphanAuditResultDto audit = nav.findOrphanElements(project, null, List.of(), false, null);

    assertThat(audit.getOrphans())
        .extracting(o -> o.getId())
        .containsExactlyInAnyOrder("req-1", "tc-orphan")
        .doesNotContain(
            "tc-attached",
            "tc-verify",
            "tc-trace",
            "step-1",
            "r-1",
            "r-2",
            "r-3",
            "r-4",
            "r-5",
            "r-verify-tc",
            "r-trace-tc");
  }

  private static <T extends ISimpleRelationship> T fakeReqRel(
      Class<T> iface, String id, String modelType, IModelElement from, IModelElement to) {
    return iface.cast(
        Proxy.newProxyInstance(
            TraceabilityServiceTest.class.getClassLoader(),
            new Class<?>[] {iface},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return "";
                case "getModelType":
                  return modelType;
                case "getFrom":
                  return from;
                case "getTo":
                  return to;
                case "toStereotypeModelArray":
                  return new IStereotype[0];
                default:
                  return defaultValue(method.getReturnType());
              }
            }));
  }

  private static ITestCase fakeTestCase(
      String id,
      String name,
      IModelElement model,
      List<ISimpleRelationship> fromRels,
      List<ISimpleRelationship> toRels) {
    return (ITestCase)
        Proxy.newProxyInstance(
            TraceabilityServiceTest.class.getClassLoader(),
            new Class<?>[] {ITestCase.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return "TestCase";
                case "getModel":
                  return model;
                case "toFromRelationshipArray":
                  return fromRels.toArray(new ISimpleRelationship[0]);
                case "toToRelationshipArray":
                  return toRels.toArray(new ISimpleRelationship[0]);
                case "toChildArray":
                  return new IModelElement[0];
                case "toStepArray":
                  return new ITestCaseStep[0];
                case "getDiagramElements":
                  return new com.vp.plugin.diagram.IDiagramElement[0];
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static ITestCaseStep fakeTestCaseStep(String id, String name) {
    return (ITestCaseStep)
        Proxy.newProxyInstance(
            TraceabilityServiceTest.class.getClassLoader(),
            new Class<?>[] {ITestCaseStep.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return "TestCaseStep";
                case "toChildArray":
                  return new IModelElement[0];
                case "getDiagramElements":
                  return new com.vp.plugin.diagram.IDiagramElement[0];
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static IProject fakeProject(FakeElement... elements) {
    IModelElement[] raw = new IModelElement[elements.length];
    for (int i = 0; i < elements.length; i++) {
      raw[i] = elements[i].proxy;
    }
    return fakeProjectWithRawElements(raw);
  }

  private static IProject fakeProjectWithRawElements(IModelElement... elements) {
    Map<String, IModelElement> byId = new LinkedHashMap<>();
    for (IModelElement el : elements) {
      byId.put(el.getId(), el);
    }
    return (IProject)
        Proxy.newProxyInstance(
            TraceabilityServiceTest.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getModelElementById":
                  return byId.get(args[0]);
                case "allLevelModelElementIterator":
                  return new ArrayList<>(byId.values()).iterator();
                case "toModelElementArray":
                  return byId.values().toArray(new IModelElement[0]);
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static IDependency fakeDependency(
      String id, String name, IModelElement from, IModelElement to, List<String> stereotypes) {
    IStereotype[] stModels = new IStereotype[stereotypes.size()];
    for (int i = 0; i < stereotypes.size(); i++) {
      String stName = stereotypes.get(i);
      stModels[i] =
          (IStereotype)
              Proxy.newProxyInstance(
                  TraceabilityServiceTest.class.getClassLoader(),
                  new Class<?>[] {IStereotype.class},
                  (p, m, a) ->
                      "getName".equals(m.getName()) ? stName : defaultValue(m.getReturnType()));
    }
    return (IDependency)
        Proxy.newProxyInstance(
            TraceabilityServiceTest.class.getClassLoader(),
            new Class<?>[] {IDependency.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return "Dependency";
                case "getFrom":
                  return from;
                case "getTo":
                  return to;
                case "toStereotypeModelArray":
                  return stModels;
                case "hasStereotype":
                  return stereotypes.contains(args[0]);
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static IRQTrace fakeRqTrace(String id, IModelElement from, IModelElement to) {
    return (IRQTrace)
        Proxy.newProxyInstance(
            TraceabilityServiceTest.class.getClassLoader(),
            new Class<?>[] {IRQTrace.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return "";
                case "getModelType":
                  return "RQTrace";
                case "getFrom":
                  return from;
                case "getTo":
                  return to;
                case "toStereotypeModelArray":
                  return new IStereotype[0];
                default:
                  return defaultValue(method.getReturnType());
              }
            });
  }

  private static final class FakeElement {
    final String id;
    final String name;
    final String modelType;
    final FakeElement parent;
    final List<IModelElement> transitFromModels = new ArrayList<>();
    final List<IModelElement> transitToModels = new ArrayList<>();
    final List<ISimpleRelationship> fromRelationships = new ArrayList<>();
    final List<ISimpleRelationship> toRelationships = new ArrayList<>();
    final IHasChildrenBaseModelElement proxy;
    final Map<String, IModelProperty> properties = new HashMap<>();

    FakeElement(String id, String name, String modelType, FakeElement parent) {
      this.id = id;
      this.name = name;
      this.modelType = modelType;
      this.parent = parent;
      Class<?>[] ifaces =
          "Package".equals(modelType)
              ? new Class<?>[] {IPackage.class}
              : new Class<?>[] {IHasChildrenBaseModelElement.class};
      this.proxy =
          (IHasChildrenBaseModelElement)
              Proxy.newProxyInstance(
                  TraceabilityServiceTest.class.getClassLoader(),
                  ifaces,
                  (p, method, args) -> {
                    switch (method.getName()) {
                      case "getId":
                        return this.id;
                      case "getName":
                        return this.name;
                      case "getModelType":
                        return this.modelType;
                      case "getParent":
                        return this.parent != null ? this.parent.proxy : null;
                      case "toFromRelationshipArray":
                        return fromRelationships.toArray(new ISimpleRelationship[0]);
                      case "toToRelationshipArray":
                        return toRelationships.toArray(new ISimpleRelationship[0]);
                      case "getModelPropertyByName":
                        return properties.get(args[0]);
                      case "toChildArray":
                        return new IModelElement[0];
                      case "getDiagramElements":
                        return new com.vp.plugin.diagram.IDiagramElement[0];
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        return defaultValue(method.getReturnType());
                    }
                  });
      this.properties.put(
          "transitFrom", new StubTransitFromProperty("transitFrom", this.proxy, transitFromModels));
      this.properties.put(
          "transitTo", new StubTransitToProperty("transitTo", this.proxy, transitToModels));
    }
  }

  private static final class StubTransitFromProperty extends ITransitFromProperty {
    private final List<IModelElement> backing;

    StubTransitFromProperty(String name, IModelElement owner, List<IModelElement> backing) {
      super(name, owner);
      this.backing = backing;
    }

    @Override
    public void addValue(IModelElement value) {
      if (!backing.contains(value)) {
        backing.add(value);
      }
    }

    @Override
    public void addValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public void addValue(com.vp.plugin.diagram.IDiagramUIModel value) {}

    @Override
    public void removeValue(IModelElement value) {
      backing.remove(value);
    }

    @Override
    public void removeValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public void removeValue(com.vp.plugin.diagram.IDiagramUIModel value) {}

    @Override
    public void clearValues() {
      backing.clear();
    }

    @Override
    public IModelElement[] getValueAsModelArray() {
      return backing.toArray(new IModelElement[0]);
    }

    @Override
    public Iterator<?> getValueAsIterator() {
      return backing.iterator();
    }

    @Override
    public com.vp.plugin.model.property.IModelElementAndShape[]
        getValueAsModelElementAndShapeArray() {
      return new com.vp.plugin.model.property.IModelElementAndShape[0];
    }

    @Override
    public Iterator<?> getValueAsModelElementAndShapeIterator() {
      return List.of().iterator();
    }

    @Override
    public Object getValue() {
      return getValueAsModelArray();
    }

    @Override
    public boolean isAllowModify() {
      return true;
    }
  }

  private static final class StubTransitToProperty extends ITransitToProperty {
    private final List<IModelElement> backing;

    StubTransitToProperty(String name, IModelElement owner, List<IModelElement> backing) {
      super(name, owner);
      this.backing = backing;
    }

    @Override
    public void addValue(IModelElement value) {
      if (!backing.contains(value)) {
        backing.add(value);
      }
    }

    @Override
    public void addValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public void removeValue(IModelElement value) {
      backing.remove(value);
    }

    @Override
    public void removeValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public IModelElement[] getValueAsModelArray() {
      return backing.toArray(new IModelElement[0]);
    }

    @Override
    public Iterator<?> getValueAsIterator() {
      return backing.iterator();
    }

    @Override
    public com.vp.plugin.model.property.IModelElementAndShape[]
        getValueAsModelElementAndShapeArray() {
      return new com.vp.plugin.model.property.IModelElementAndShape[0];
    }

    @Override
    public Iterator<?> getValueAsModelElementAndShapeIterator() {
      return List.of().iterator();
    }

    @Override
    public Object getValue() {
      return getValueAsModelArray();
    }

    @Override
    public boolean isAllowModify() {
      return true;
    }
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
    return null;
  }
}
