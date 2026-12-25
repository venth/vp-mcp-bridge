package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.TestCaseNodeSummaryDto;
import java.lang.reflect.Proxy;
import java.util.List;
import org.junit.jupiter.api.Test;

class RequirementDetailExtractorTest {

  private final RequirementDetailExtractor extractor = new RequirementDetailExtractor();

  @Test
  void extractsRequirementDetailsAndNodeSummaryIncludingParentRequirementId() {
    IRequirement parent =
        fakeRequirement(
            "req-parent",
            "ParentReq",
            "REQ-1",
            "Parent text",
            "Biz",
            "Functional",
            "Test",
            "Medium",
            null);
    IRequirement child =
        fakeRequirement(
            "req-child",
            "ChildReq",
            "REQ-1.1",
            "Child text",
            "Arch",
            "Performance",
            "Analysis",
            "High",
            parent);

    RequirementDetailsDto details = extractor.extractRequirementDetails(child).orElseThrow();
    assertThat(details.getRequirementId()).contains("REQ-1.1");
    assertThat(details.getText()).contains("Child text");
    assertThat(details.getSource()).contains("Arch");
    assertThat(details.getKind()).contains("Performance");
    assertThat(details.getVerifyMethod()).contains("Analysis");
    assertThat(details.getRisk()).contains("High");
    assertThat(details.getParentRequirementId()).contains("req-parent");

    RequirementNodeSummaryDto summary =
        extractor.extractRequirementNodeSummary(child, null).orElseThrow();
    assertThat(summary.getParentId()).contains("req-parent");
    assertThat(summary.getRequirementId()).contains("REQ-1.1");
    assertThat(summary.getText()).contains("Child text");
    assertThat(summary.getKind()).contains("Performance");
    assertThat(summary.getVerifyMethod()).contains("Analysis");
    assertThat(summary.getRisk()).contains("High");
  }

  @Test
  void omitsEmptyRequirementDetailsAndNonRequirementElements() {
    IRequirement emptyReq = fakeRequirement("req-e", "Bare", "", "", "", "", "", "", null);
    assertThat(extractor.extractRequirementDetails(emptyReq)).isEmpty();
    assertThat(extractor.extractRequirementNodeSummary(emptyReq, null)).isEmpty();

    IClass cls = fakeClass("cls-1", "Order");
    assertThat(extractor.extractRequirementDetails(cls)).isEmpty();
    assertThat(extractor.extractTestCaseDetails(cls)).isEmpty();
    assertThat(extractor.extractRequirementNodeSummary(cls, null)).isEmpty();
    assertThat(extractor.extractTestCaseNodeSummary(cls)).isEmpty();
  }

  @Test
  void extractsNestedTestCaseStepTreeAndStepCount() {
    IRequirement target =
        fakeRequirement("req-1", "AuthReq", "REQ-1", "Must login", "", "", "", "", null);
    ITestCaseStep subStep = fakeStep("Sub 1.1", "Enter OTP", "Session active", List.of());
    ITestCaseStep step1 = fakeStep("Step 1", "Enter password", "OTP prompt", List.of(subStep));
    ITestCaseStep step2 = fakeStep("Step 2", "Logout", "Session cleared", List.of());
    ITestCase tc = fakeTestCase("tc-1", "LoginFlowTest", target, List.of(step1, step2));

    TestCaseDetailsDto details = extractor.extractTestCaseDetails(tc).orElseThrow();
    assertThat(details.getModelId()).contains("req-1");
    assertThat(details.getModelName()).contains("AuthReq");
    assertThat(details.getSteps()).hasSize(2);
    assertThat(details.getSteps().get(0).getName()).contains("Step 1");
    assertThat(details.getSteps().get(0).getSteps()).hasSize(1);
    assertThat(details.getSteps().get(0).getSteps().get(0).getExpectedResults())
        .contains("Session active");

    TestCaseNodeSummaryDto summary = extractor.extractTestCaseNodeSummary(tc).orElseThrow();
    assertThat(summary.getModelId()).contains("req-1");
    assertThat(summary.getStepCount()).contains(3);

    ITestCase emptyTc = fakeTestCase("tc-empty", "EmptyTC", null, List.of());
    assertThat(extractor.extractTestCaseDetails(emptyTc)).isEmpty();
    assertThat(extractor.extractTestCaseNodeSummary(emptyTc)).isEmpty();
  }

  private static IRequirement fakeRequirement(
      String id,
      String name,
      String reqId,
      String text,
      String source,
      String kind,
      String verifyMethod,
      String risk,
      IModelElement parent) {
    return (IRequirement)
        Proxy.newProxyInstance(
            RequirementDetailExtractorTest.class.getClassLoader(),
            new Class<?>[] {IRequirement.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return "Requirement";
                case "getParent":
                  return parent;
                case "getRequirementId":
                  return reqId;
                case "getText":
                  return text;
                case "getSource":
                  return source;
                case "getKind":
                  return kind;
                case "getVerifyMethod":
                  return verifyMethod;
                case "getRisk":
                  return risk;
                default:
                  return null;
              }
            });
  }

  private static ITestCase fakeTestCase(
      String id, String name, IModelElement model, List<ITestCaseStep> steps) {
    return (ITestCase)
        Proxy.newProxyInstance(
            RequirementDetailExtractorTest.class.getClassLoader(),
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
                case "toStepArray":
                  return steps.toArray(new ITestCaseStep[0]);
                case "stepCount":
                  return steps.size();
                default:
                  return null;
              }
            });
  }

  private static ITestCaseStep fakeStep(
      String name, String procedure, String expectedResults, List<ITestCaseStep> subSteps) {
    return (ITestCaseStep)
        Proxy.newProxyInstance(
            RequirementDetailExtractorTest.class.getClassLoader(),
            new Class<?>[] {ITestCaseStep.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getName":
                  return name;
                case "getProcedure":
                  return procedure;
                case "getExpectedResults":
                  return expectedResults;
                case "toStepArray":
                  return subSteps.toArray(new ITestCaseStep[0]);
                default:
                  return null;
              }
            });
  }

  private static IClass fakeClass(String id, String name) {
    return (IClass)
        Proxy.newProxyInstance(
            RequirementDetailExtractorTest.class.getClassLoader(),
            new Class<?>[] {IClass.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getId":
                  return id;
                case "getName":
                  return name;
                case "getModelType":
                  return "Class";
                default:
                  return null;
              }
            });
  }
}
