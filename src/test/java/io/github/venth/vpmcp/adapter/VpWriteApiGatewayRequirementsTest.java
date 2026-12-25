package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRQRefine;
import com.vp.plugin.model.IRQTrace;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.IRequirementDerive;
import com.vp.plugin.model.ISatisfy;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ISysMLCopy;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import com.vp.plugin.model.IUseCase;
import com.vp.plugin.model.IVerify;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayRequirementsTest {

  @Test
  void createsAndUpdatesRequirementWithNestingUnderRequirementAndUseCase() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();

    DiagramSummary diagram =
        gateway.createDiagram(new CreateDiagramRequest("RequirementDiagram", "Req Overview", null));
    assertThat(diagram.getType()).isEqualTo(IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM);

    ElementDetailsDto parentReq =
        gateway.createElement(
            new CreateElementRequest(
                "Requirement",
                "Security",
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
                null,
                new RequirementElementSpec(
                    "REQ-1", "Protect data", "Compliance", "Security", "Test", "High"),
                null));
    assertThat(parentReq.getRequirement()).isPresent();
    assertThat(parentReq.getRequirement().get().getRequirementId()).contains("REQ-1");
    assertThat(parentReq.getRequirement().get().getRisk()).contains("High");

    // Nested under Requirement via addRequirement
    ElementDetailsDto childReq =
        gateway.createElement(
            new CreateElementRequest(
                "Requirement",
                "TLS",
                parentReq.getId(),
                null,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new RequirementElementSpec("REQ-1.1", "Use TLS 1.3", null, null, null, null),
                null));
    assertThat(childReq.getParentId()).isEqualTo(parentReq.getId());
    assertThat(childReq.getRequirement()).isPresent();
    assertThat(childReq.getRequirement().get().getParentRequirementId())
        .contains(parentReq.getId());
    assertThat(env.addedRequirementsOnRequirement).contains(childReq.getId());

    // Nested under UseCase via IUseCase.addRequirement
    ElementDetailsDto uc =
        gateway.createElement(new CreateElementRequest("UseCase", "Login", null, null, List.of()));
    ElementDetailsDto ucReq =
        gateway.createElement(
            new CreateElementRequest("Requirement", "LoginReq", uc.getId(), null, List.of()));
    assertThat(env.addedRequirementsOnUseCase).contains(ucReq.getId());

    // Update & clear requirement properties
    ElementDetailsDto updated =
        gateway.updateElement(
            parentReq.getId(),
            new UpdateElementRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new RequirementElementSpec("REQ-1A", "", "", "", "", ""),
                null));
    assertThat(updated.getRequirement()).isPresent();
    assertThat(updated.getRequirement().get().getRequirementId()).contains("REQ-1A");
    assertThat(updated.getRequirement().get().getText()).isEmpty();
    assertThat(updated.getRequirement().get().getRisk()).isEmpty();
  }

  @Test
  void managesTestCaseStepsRecursivelyAndDeletesRemovedStepsWithoutLeaks() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();

    ElementDetailsDto req =
        gateway.createElement(
            new CreateElementRequest("Requirement", "AuthReq", null, null, List.of()));

    ElementDetailsDto tc =
        gateway.createElement(
            new CreateElementRequest(
                "TestCase",
                "AuthTest",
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
                null,
                null,
                new TestCaseElementSpec(
                    req.getId(),
                    List.of(
                        new TestCaseStepSpec(
                            "Step 1",
                            "Submit creds",
                            "Challenge sent",
                            List.of(new TestCaseStepSpec("Sub 1.1", "Enter OTP", "Logged in")))))));

    assertThat(tc.getTestCase()).isPresent();
    assertThat(tc.getTestCase().get().getModelId()).contains(req.getId());
    assertThat(tc.getTestCase().get().getSteps()).hasSize(1);
    assertThat(tc.getTestCase().get().getSteps().get(0).getSteps()).hasSize(1);
    assertThat(env.liveSteps()).hasSize(2);

    // Updating only name/modelId preserves existing steps when steps is omitted
    ElementDetailsDto preserved =
        gateway.updateElement(
            tc.getId(),
            new UpdateElementRequest(
                "AuthTestRenamed",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new TestCaseElementSpec("", null)));
    assertThat(preserved.getTestCase()).isPresent();
    assertThat(preserved.getTestCase().get().getModelId()).isEmpty();
    assertThat(preserved.getTestCase().get().getSteps()).hasSize(1);
    assertThat(env.liveSteps()).hasSize(2);

    // Replacing steps recursively deletes old parent & child steps
    ElementDetailsDto replaced =
        gateway.updateElement(
            tc.getId(),
            new UpdateElementRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new TestCaseElementSpec(
                    req.getId(), List.of(new TestCaseStepSpec("OnlyStep", "Run", "Pass")))));
    assertThat(replaced.getTestCase().get().getSteps()).hasSize(1);
    assertThat(replaced.getTestCase().get().getSteps().get(0).getName()).contains("OnlyStep");
    assertThat(env.liveSteps()).hasSize(1);

    // Clearing steps with [] deletes remaining steps
    ElementDetailsDto cleared =
        gateway.updateElement(
            tc.getId(),
            new UpdateElementRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new TestCaseElementSpec(null, List.of())));
    assertThat(cleared.getTestCase().get().getSteps()).isEmpty();
    assertThat(env.liveSteps()).isEmpty();

    // Recreate nested steps then delete TestCase -> zero leaked steps
    gateway.updateElement(
        tc.getId(),
        new UpdateElementRequest(
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            new TestCaseElementSpec(
                null,
                List.of(
                    new TestCaseStepSpec(
                        "Outer", "P", "E", List.of(new TestCaseStepSpec("Inner", "P2", "E2")))))));
    assertThat(env.liveSteps()).hasSize(2);

    gateway.deleteElement(tc.getId(), true);
    assertThat(env.liveSteps()).isEmpty();
  }

  @Test
  void createsAllSixRequirementRelationshipsAndDeleteTraceNeverDeletesNonTraceRequirementLinks() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();

    ElementDetailsDto req1 =
        gateway.createElement(new CreateElementRequest("Requirement", "R1", null, null, List.of()));
    ElementDetailsDto req2 =
        gateway.createElement(new CreateElementRequest("Requirement", "R2", null, null, List.of()));

    for (String relType :
        List.of("RequirementDerive", "RQTrace", "RQRefine", "Satisfy", "Verify", "SysMLCopy")) {
      CreatedRelationshipDto created =
          gateway.createRelationship(
              new CreateRelationshipRequest(
                  relType, req1.getId(), req2.getId(), null, null, List.of(), null, null, null));
      assertThat(created.getModelType()).isEqualTo(relType);
    }

    // Reject TestCaseStep as top-level model_type and Containment as relationship_type
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("TestCaseStep", "Bad", null, null, List.of())))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Containment",
                        req1.getId(),
                        req2.getId(),
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null)))
        .isInstanceOf(VpValidationException.class);

    // Deleting kind="trace" deletes ONLY RQTrace (not
    // RequirementDerive/RQRefine/Satisfy/Verify/SysMLCopy)
    DeleteTraceabilityLinkResultDto deleted =
        gateway.deleteTraceabilityLink(
            new DeleteTraceabilityLinkRequest(req1.getId(), req2.getId(), "trace", null));
    assertThat(deleted.isDeleted()).isTrue();
    assertThat(env.liveRelationshipsByType("RQTrace")).isEmpty();
    assertThat(env.liveRelationshipsByType("RequirementDerive")).hasSize(1);
    assertThat(env.liveRelationshipsByType("RQRefine")).hasSize(1);
    assertThat(env.liveRelationshipsByType("Satisfy")).hasSize(1);
    assertThat(env.liveRelationshipsByType("Verify")).hasSize(1);
    assertThat(env.liveRelationshipsByType("SysMLCopy")).hasSize(1);
  }

  @Test
  void batchMutateSupportsRefChainingDryRunAndRecursiveStepRollback() {
    FakeEnv env = new FakeEnv();
    VpWriteApiGateway gateway = env.gateway();

    List<BatchOperationRequest> validOps =
        List.of(
            new BatchOperationRequest(
                "create_element",
                "parent_req",
                Map.of(
                    "model_type",
                    "Requirement",
                    "name",
                    "TopReq",
                    "requirement",
                    Map.of("requirement_id", "REQ-100", "text", "System availability"))),
            new BatchOperationRequest(
                "create_element",
                "child_req",
                Map.of(
                    "model_type", "Requirement", "name", "SubReq", "parent_id", "$ref:parent_req")),
            new BatchOperationRequest(
                "create_element",
                "tc",
                Map.of(
                    "model_type",
                    "TestCase",
                    "name",
                    "AvailTC",
                    "test_case",
                    Map.of(
                        "model_id",
                        "$ref:child_req",
                        "steps",
                        List.of(
                            Map.of(
                                "name",
                                "Check health",
                                "procedure",
                                "GET /health",
                                "expected_results",
                                "200 OK",
                                "steps",
                                List.of(
                                    Map.of(
                                        "name",
                                        "Verify JSON",
                                        "procedure",
                                        "Parse status",
                                        "expected_results",
                                        "ok"))))))),
            new BatchOperationRequest(
                "create_relationship",
                "verify_rel",
                Map.of(
                    "relationship_type",
                    "Verify",
                    "from_id",
                    "$ref:tc",
                    "to_id",
                    "$ref:child_req")));

    // Dry run creates nothing
    BatchMutateResultDto dryResult = gateway.batchMutate(new BatchMutateRequest(true, validOps));
    assertThat(dryResult.isDryRun()).isTrue();
    assertThat(dryResult.getExecutedCount()).isEqualTo(0);
    assertThat(env.elementsById).isEmpty();
    assertThat(env.liveSteps()).isEmpty();

    // Live batch succeeds
    BatchMutateResultDto liveResult = gateway.batchMutate(new BatchMutateRequest(false, validOps));
    assertThat(liveResult.getExecutedCount()).isEqualTo(4);
    assertThat(env.liveSteps()).hasSize(2);

    // Forced mid-batch runtime failure rolls back created TestCase AND recursively deletes its
    // steps
    env.failNextRelationshipCreate = true;
    assertThatThrownBy(() -> gateway.batchMutate(new BatchMutateRequest(false, validOps)))
        .isInstanceOf(VpBatchExecutionException.class)
        .satisfies(
            ex -> {
              VpBatchExecutionException batchEx = (VpBatchExecutionException) ex;
              assertThat(batchEx.getErrorResponse().isRolledBack()).isTrue();
              assertThat(batchEx.getErrorResponse().getRollbackWarnings()).isNullOrEmpty();
            });
    // Still only the 2 steps from the earlier succeeded batch; 0 leaked from the rolled-back batch!
    assertThat(env.liveSteps()).hasSize(2);
  }

  private static final class FakeEnv {
    final AtomicInteger idSeq = new AtomicInteger(1);
    final Map<String, FakeModel> elementsById = new LinkedHashMap<>();
    final Map<String, FakeRel> relsById = new LinkedHashMap<>();
    final List<FakeStep> allSteps = new ArrayList<>();
    final List<String> addedRequirementsOnRequirement = new ArrayList<>();
    final List<String> addedRequirementsOnUseCase = new ArrayList<>();
    boolean failNextRelationshipCreate = false;

    List<FakeStep> liveSteps() {
      List<FakeStep> live = new ArrayList<>();
      for (FakeStep step : allSteps) {
        if (!step.deleted) {
          live.add(step);
        }
      }
      return live;
    }

    List<FakeRel> liveRelationshipsByType(String type) {
      List<FakeRel> out = new ArrayList<>();
      for (FakeRel rel : relsById.values()) {
        if (!rel.deleted && type.equals(rel.modelType)) {
          out.add(rel);
        }
      }
      return out;
    }

    VpWriteApiGateway gateway() {
      IProject project =
          (IProject)
              Proxy.newProxyInstance(
                  FakeEnv.class.getClassLoader(),
                  new Class<?>[] {IProject.class},
                  (proxy, method, args) -> {
                    switch (method.getName()) {
                      case "getModelElementById":
                        FakeModel fm = elementsById.get(args[0]);
                        return (fm != null && !fm.deleted) ? fm.proxy : null;
                      case "allLevelModelElementIterator":
                        List<IModelElement> list = new ArrayList<>();
                        for (FakeModel m : elementsById.values()) {
                          if (!m.deleted) {
                            list.add(m.proxy);
                          }
                        }
                        return list.iterator();
                      case "startProjectTransaction":
                        return Proxy.newProxyInstance(
                            FakeEnv.class.getClassLoader(),
                            new Class<?>[] {IProjectTransaction.class},
                            (p, m, a) -> null);
                      default:
                        return defaultVal(method.getReturnType());
                    }
                  });

      ProjectManager pm =
          (ProjectManager)
              Proxy.newProxyInstance(
                  FakeEnv.class.getClassLoader(),
                  new Class<?>[] {ProjectManager.class},
                  (p, m, a) -> "getProject".equals(m.getName()) ? project : null);

      DiagramManager dm =
          (DiagramManager)
              Proxy.newProxyInstance(
                  FakeEnv.class.getClassLoader(),
                  new Class<?>[] {DiagramManager.class},
                  (p, m, a) -> {
                    if ("createDiagram".equals(m.getName())) {
                      String type = (String) a[0];
                      String id = "diag-" + idSeq.getAndIncrement();
                      final String[] nameHolder = {""};
                      return Proxy.newProxyInstance(
                          FakeEnv.class.getClassLoader(),
                          new Class<?>[] {IDiagramUIModel.class},
                          (dp, dm2, da) -> {
                            switch (dm2.getName()) {
                              case "getId":
                                return id;
                              case "getType":
                                return type;
                              case "getName":
                                return nameHolder[0];
                              case "setName":
                                nameHolder[0] = (String) da[0];
                                return null;
                              default:
                                return defaultVal(dm2.getReturnType());
                            }
                          });
                    }
                    return defaultVal(m.getReturnType());
                  });

      VpWriteApiGateway.ModelElementFactory factory =
          (VpWriteApiGateway.ModelElementFactory)
              Proxy.newProxyInstance(
                  FakeEnv.class.getClassLoader(),
                  new Class<?>[] {VpWriteApiGateway.ModelElementFactory.class},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "createUseCase":
                        return registerModel(IUseCase.class, "UseCase").proxy;
                      case "createRequirement":
                        return registerModel(IRequirement.class, "Requirement").proxy;
                      case "createTestCase":
                        return registerModel(ITestCase.class, "TestCase").proxy;
                      case "createTestCaseStep":
                        FakeStep step = new FakeStep("step-" + idSeq.getAndIncrement());
                        allSteps.add(step);
                        return step.proxy;
                      case "createRequirementDerive":
                        return registerRel(IRequirementDerive.class, "RequirementDerive");
                      case "createRQTrace":
                        return registerRel(IRQTrace.class, "RQTrace");
                      case "createRQRefine":
                        return registerRel(IRQRefine.class, "RQRefine");
                      case "createSatisfy":
                        return registerRel(ISatisfy.class, "Satisfy");
                      case "createVerify":
                        return registerRel(IVerify.class, "Verify");
                      case "createSysMLCopy":
                        return registerRel(ISysMLCopy.class, "SysMLCopy");
                      default:
                        throw new UnsupportedOperationException(m.getName());
                    }
                  });

      return new VpWriteApiGateway(
          new EdtExecutor(), () -> pm, () -> dm, () -> factory, new TextSanitizer());
    }

    FakeModel registerModel(Class<? extends IModelElement> iface, String modelType) {
      String id = modelType.toLowerCase() + "-" + idSeq.getAndIncrement();
      FakeModel m = new FakeModel(this, iface, id, modelType);
      elementsById.put(id, m);
      return m;
    }

    <T extends ISimpleRelationship> T registerRel(Class<T> iface, String modelType) {
      if (failNextRelationshipCreate) {
        failNextRelationshipCreate = false;
        throw new IllegalArgumentException("Simulated VP relationship error");
      }
      String id = "rel-" + idSeq.getAndIncrement();
      FakeRel rel = new FakeRel(this, iface, id, modelType);
      relsById.put(id, rel);
      return iface.cast(rel.proxy);
    }
  }

  private static final class FakeModel {
    final FakeEnv env;
    final String id;
    final String modelType;
    String name = "";
    String documentation = "";
    IModelElement parent;
    final List<IModelElement> children = new ArrayList<>();
    final List<String> stereotypes = new ArrayList<>();
    final List<ISimpleRelationship> fromRels = new ArrayList<>();
    final List<ISimpleRelationship> toRels = new ArrayList<>();
    // Requirement fields
    String requirementId = "";
    String text = "";
    String source = "";
    String kind = "";
    String verifyMethod = "";
    String risk = "";
    // TestCase fields
    IModelElement targetModel;
    final List<ITestCaseStep> steps = new ArrayList<>();
    boolean deleted = false;
    final IModelElement proxy;

    FakeModel(FakeEnv env, Class<? extends IModelElement> iface, String id, String modelType) {
      this.env = env;
      this.id = id;
      this.modelType = modelType;
      this.proxy =
          (IModelElement)
              Proxy.newProxyInstance(
                  FakeEnv.class.getClassLoader(),
                  new Class<?>[] {iface},
                  (p, m, a) -> {
                    if ("equals".equals(m.getName())) {
                      return p == a[0];
                    }
                    if ("hashCode".equals(m.getName())) {
                      return System.identityHashCode(p);
                    }
                    return invoke(m.getName(), m.getReturnType(), a);
                  });
    }

    private Object invoke(String name, Class<?> ret, Object[] args) {
      switch (name) {
        case "getId":
          return id;
        case "getModelType":
          return modelType;
        case "getName":
          return this.name;
        case "setName":
          this.name = (String) args[0];
          return null;
        case "getDocumentation":
          return documentation;
        case "setDocumentation":
          documentation = (String) args[0];
          return null;
        case "setHTMLDocumentation":
          return null;
        case "getParent":
          return parent;
        case "toChildArray":
          return children.toArray(new IModelElement[0]);
        case "addChild":
          IModelElement child = (IModelElement) args[0];
          children.add(child);
          setParentOf(child, proxy);
          return null;
        case "addRequirement":
          IRequirement req = (IRequirement) args[0];
          children.add(req);
          setParentOf(req, proxy);
          if ("Requirement".equals(modelType)) {
            env.addedRequirementsOnRequirement.add(req.getId());
          } else if ("UseCase".equals(modelType)) {
            env.addedRequirementsOnUseCase.add(req.getId());
          }
          return null;
        case "removeRequirement":
          children.remove(args[0]);
          return null;
        case "hasStereotype":
          return stereotypes.contains(args[0]);
        case "addStereotype":
          stereotypes.add(String.valueOf(args[0]));
          return null;
        case "removeStereotype":
          stereotypes.remove(args[0]);
          return null;
        case "toStereotypeArray":
          return stereotypes.toArray(new String[0]);
        case "toStereotypeModelArray":
          return new IStereotype[0];
        case "toFromRelationshipArray":
          return fromRels.stream()
              .filter(r -> !env.relsById.get(r.getId()).deleted)
              .toArray(ISimpleRelationship[]::new);
        case "toToRelationshipArray":
          return toRels.stream()
              .filter(r -> !env.relsById.get(r.getId()).deleted)
              .toArray(ISimpleRelationship[]::new);
        case "getDiagramElements":
          return new IDiagramElement[0];
        case "delete":
          deleted = true;
          return true;
          // Requirement getters/setters
        case "getRequirementId":
          return requirementId;
        case "setRequirementId":
          requirementId = (String) args[0];
          return null;
        case "getText":
          return text;
        case "setText":
          text = (String) args[0];
          return null;
        case "getSource":
          return source;
        case "setSource":
          source = (String) args[0];
          return null;
        case "getKind":
          return kind;
        case "setKind":
          kind = (String) args[0];
          return null;
        case "getVerifyMethod":
          return verifyMethod;
        case "setVerifyMethod":
          verifyMethod = (String) args[0];
          return null;
        case "getRisk":
          return risk;
        case "setRisk":
          risk = (String) args[0];
          return null;
          // TestCase getters/setters
        case "getModel":
          return targetModel;
        case "setModel":
          targetModel = (IModelElement) args[0];
          return null;
        case "addStep":
          steps.add((ITestCaseStep) args[0]);
          return null;
        case "removeStep":
          steps.remove(args[0]);
          return null;
        case "toStepArray":
          return steps.toArray(new ITestCaseStep[0]);
        case "stepCount":
          return steps.size();
        default:
          return defaultVal(ret);
      }
    }

    private void setParentOf(IModelElement child, IModelElement newParent) {
      FakeModel fm = env.elementsById.get(child.getId());
      if (fm != null) {
        fm.parent = newParent;
      }
    }
  }

  private static final class FakeStep {
    final String id;
    String name = "";
    String procedure = "";
    String expectedResults = "";
    final List<ITestCaseStep> subSteps = new ArrayList<>();
    boolean deleted = false;
    final ITestCaseStep proxy;

    FakeStep(String id) {
      this.id = id;
      this.proxy =
          (ITestCaseStep)
              Proxy.newProxyInstance(
                  FakeEnv.class.getClassLoader(),
                  new Class<?>[] {ITestCaseStep.class},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "equals":
                        return p == a[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      case "getId":
                        return id;
                      case "getName":
                        return name;
                      case "setName":
                        name = (String) a[0];
                        return null;
                      case "getProcedure":
                        return procedure;
                      case "setProcedure":
                        procedure = (String) a[0];
                        return null;
                      case "getExpectedResults":
                        return expectedResults;
                      case "setExpectedResults":
                        expectedResults = (String) a[0];
                        return null;
                      case "addStep":
                        subSteps.add((ITestCaseStep) a[0]);
                        return null;
                      case "removeStep":
                        subSteps.remove(a[0]);
                        return null;
                      case "toStepArray":
                        return subSteps.toArray(new ITestCaseStep[0]);
                      case "delete":
                        deleted = true;
                        return true;
                      default:
                        return defaultVal(m.getReturnType());
                    }
                  });
    }
  }

  private static final class FakeRel {
    final FakeEnv env;
    final String id;
    final String modelType;
    String name = "";
    IModelElement from;
    IModelElement to;
    boolean deleted = false;
    final ISimpleRelationship proxy;

    FakeRel(FakeEnv env, Class<? extends ISimpleRelationship> iface, String id, String modelType) {
      this.env = env;
      this.id = id;
      this.modelType = modelType;
      this.proxy =
          (ISimpleRelationship)
              Proxy.newProxyInstance(
                  FakeEnv.class.getClassLoader(),
                  new Class<?>[] {iface},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "equals":
                        return p == a[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      case "getId":
                        return id;
                      case "getModelType":
                        return modelType;
                      case "getName":
                        return name;
                      case "setName":
                        name = (String) a[0];
                        return null;
                      case "getFrom":
                        return from;
                      case "setFrom":
                        from = (IModelElement) a[0];
                        FakeModel fmFrom = env.elementsById.get(from.getId());
                        if (fmFrom != null) {
                          fmFrom.fromRels.add((ISimpleRelationship) p);
                        }
                        return null;
                      case "getTo":
                        return to;
                      case "setTo":
                        to = (IModelElement) a[0];
                        FakeModel fmTo = env.elementsById.get(to.getId());
                        if (fmTo != null) {
                          fmTo.toRels.add((ISimpleRelationship) p);
                        }
                        return null;
                      case "toStereotypeModelArray":
                        return new IStereotype[0];
                      case "delete":
                        deleted = true;
                        return true;
                      default:
                        return defaultVal(m.getReturnType());
                    }
                  });
    }
  }

  private static Object defaultVal(Class<?> ret) {
    if (ret == boolean.class) {
      return false;
    }
    if (ret == int.class) {
      return 0;
    }
    if (ret == long.class) {
      return 0L;
    }
    return null;
  }
}
