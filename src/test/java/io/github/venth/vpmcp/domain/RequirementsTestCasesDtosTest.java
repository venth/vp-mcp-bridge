package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RequirementsTestCasesDtosTest {

  private final Gson gson = new Gson();

  @Test
  void requirementDiagramIsSupportedInCreateDiagramRequest() {
    assertThat(CreateDiagramRequest.isSupportedDiagramType("RequirementDiagram")).isTrue();
    assertThat(CreateDiagramRequest.normalizeDiagramType("RequirementDiagram"))
        .isEqualTo("RequirementDiagram");
  }

  @Test
  void requirementAndTestCaseSpecsDetectFieldPresence() {
    RequirementElementSpec emptyReq =
        new RequirementElementSpec(null, null, null, null, null, null);
    assertThat(emptyReq.hasAnyField()).isFalse();

    RequirementElementSpec populatedReq =
        new RequirementElementSpec(
            "REQ-001", "Must authenticate", "Security", "Functional", "Test", "High");
    assertThat(populatedReq.hasAnyField()).isTrue();

    TestCaseElementSpec emptyTc = new TestCaseElementSpec(null);
    assertThat(emptyTc.hasAnyField()).isFalse();
    assertThat(emptyTc.hasSteps()).isFalse();

    TestCaseElementSpec clearStepsTc = new TestCaseElementSpec(List.of());
    assertThat(clearStepsTc.hasAnyField()).isTrue();
    assertThat(clearStepsTc.hasSteps()).isTrue();
    assertThat(clearStepsTc.getSteps()).isEmpty();

    TestCaseElementSpec populatedStepsTc =
        new TestCaseElementSpec(List.of(new TestCaseStepSpec("S1", "P1", "E1")));
    assertThat(populatedStepsTc.hasAnyField()).isTrue();
    assertThat(populatedStepsTc.hasSteps()).isTrue();
    assertThat(populatedStepsTc.getSteps()).hasSize(1);
  }

  @Test
  void zeroNoiseSerializationOmitsEmptyRequirementAndTestCaseFields() {
    ElementDetailsDto classElement =
        new ElementDetailsDto("c-1", "Order", "Class", "", List.of(), List.of(), "");
    JsonObject classJson = gson.toJsonTree(classElement).getAsJsonObject();
    assertThat(classJson.has("requirement")).isFalse();
    assertThat(classJson.has("testCase")).isFalse();

    RequirementDetailsDto emptyReq = new RequirementDetailsDto("", "", "", "", "", "", "");
    assertThat(emptyReq.isEmpty()).isTrue();

    TestCaseDetailsDto emptyTc = new TestCaseDetailsDto("", "", List.of());
    assertThat(emptyTc.isEmpty()).isTrue();

    ElementDetailsDto withEmptyDetails =
        new ElementDetailsDto(
            "r-1",
            "EmptyReq",
            "Requirement",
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
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(emptyReq),
            Optional.of(emptyTc));
    JsonObject json = gson.toJsonTree(withEmptyDetails).getAsJsonObject();
    assertThat(json.has("requirement")).isFalse();
    assertThat(json.has("testCase")).isFalse();

    NodeDto emptySummaryNode =
        new NodeDto(
            "n-1",
            "m-1",
            "Req",
            "Requirement",
            "Requirement",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(new RequirementNodeSummaryDto("", "", "", "", "", "")),
            Optional.of(new TestCaseNodeSummaryDto("", 0)));
    JsonObject nodeJson = gson.toJsonTree(emptySummaryNode).getAsJsonObject();
    assertThat(nodeJson.has("requirement")).isFalse();
    assertThat(nodeJson.has("testCase")).isFalse();
  }

  @Test
  void populatedRequirementAndTestCaseDtosSerializeExpectedFields() {
    RequirementDetailsDto reqDetails =
        new RequirementDetailsDto(
            "REQ-101",
            "Encrypt data at rest",
            "Compliance",
            "Security",
            "Inspection",
            "High",
            "req-parent");
    JsonObject reqJson = gson.toJsonTree(reqDetails).getAsJsonObject();
    assertThat(reqJson.get("requirementId").getAsString()).isEqualTo("REQ-101");
    assertThat(reqJson.get("text").getAsString()).isEqualTo("Encrypt data at rest");
    assertThat(reqJson.get("source").getAsString()).isEqualTo("Compliance");
    assertThat(reqJson.get("kind").getAsString()).isEqualTo("Security");
    assertThat(reqJson.get("verifyMethod").getAsString()).isEqualTo("Inspection");
    assertThat(reqJson.get("risk").getAsString()).isEqualTo("High");
    assertThat(reqJson.get("parentRequirementId").getAsString()).isEqualTo("req-parent");

    TestCaseStepDto subStep = new TestCaseStepDto("Sub 1.1", "Check DB", "Ciphertext stored");
    TestCaseStepDto topStep =
        new TestCaseStepDto("Step 1", "Save record", "Record persisted", List.of(subStep));
    TestCaseDetailsDto tcDetails = new TestCaseDetailsDto("req-1", "EncryptData", List.of(topStep));
    JsonObject tcJson = gson.toJsonTree(tcDetails).getAsJsonObject();
    assertThat(tcJson.get("modelId").getAsString()).isEqualTo("req-1");
    assertThat(tcJson.get("modelName").getAsString()).isEqualTo("EncryptData");
    assertThat(tcJson.getAsJsonArray("steps")).hasSize(1);
    JsonObject stepJson = tcJson.getAsJsonArray("steps").get(0).getAsJsonObject();
    assertThat(stepJson.get("name").getAsString()).isEqualTo("Step 1");
    assertThat(stepJson.get("procedure").getAsString()).isEqualTo("Save record");
    assertThat(stepJson.get("expectedResults").getAsString()).isEqualTo("Record persisted");
    assertThat(stepJson.getAsJsonArray("steps")).hasSize(1);
    assertThat(stepJson.getAsJsonArray("steps").get(0).getAsJsonObject().has("steps")).isFalse();
  }

  @Test
  void updateElementRequestDetectsRequirementAndTestCaseMutations() {
    UpdateElementRequest emptyReq =
        new UpdateElementRequest(
            null, null, null, null, null, null, null, null, null, null, null, null, null, null,
            null, null);
    assertThat(emptyReq.hasAnyMutation()).isFalse();

    UpdateElementRequest reqUpdate =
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
            new RequirementElementSpec("REQ-2", null, null, null, null, null),
            null);
    assertThat(reqUpdate.hasAnyMutation()).isTrue();

    UpdateElementRequest tcUpdate =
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
            new TestCaseElementSpec(List.of()));
    assertThat(tcUpdate.hasAnyMutation()).isTrue();
  }

  @Test
  void traceabilityLinksPreserveOptionalRelationshipType() {
    TraceabilityLinkDto plain = new TraceabilityLinkDto("transit", "a", "b", null, null, null);
    JsonObject plainJson = gson.toJsonTree(plain).getAsJsonObject();
    assertThat(plainJson.has("relationship_type")).isFalse();

    TraceabilityLinkDto reqLink =
        new TraceabilityLinkDto("requirement", "r-1", "c-1", "rel-1", "satisfies", null, "Satisfy");
    JsonObject reqJson = gson.toJsonTree(reqLink).getAsJsonObject();
    assertThat(reqJson.get("kind").getAsString()).isEqualTo("requirement");
    assertThat(reqJson.get("relationship_type").getAsString()).isEqualTo("Satisfy");

    ElementTraceabilityLinkDto elemLink =
        new ElementTraceabilityLinkDto(
            "requirement", "tc-1", "LoginTest", "TestCase", null, "TestCaseModel");
    JsonObject elemJson = gson.toJsonTree(elemLink).getAsJsonObject();
    assertThat(elemJson.get("relationship_type").getAsString()).isEqualTo("TestCaseModel");
  }
}
