package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ComponentDeploymentDtosTest {

  private final Gson gson = new Gson();

  @Test
  void componentAndDeploymentElementSpecsDetectFieldPresence() {
    ComponentElementSpec emptyComp =
        new ComponentElementSpec(null, null, null, null, null, null, null, null);
    assertThat(emptyComp.hasAnyField()).isFalse();
    assertThat(emptyComp.hasPortFields()).isFalse();
    assertThat(emptyComp.hasComponentFields()).isFalse();

    ComponentElementSpec portSpec =
        ComponentElementSpec.port("iface-1", null, true, false, true, "1..*", "public");
    assertThat(portSpec.hasAnyField()).isTrue();
    assertThat(portSpec.hasPortFields()).isTrue();
    assertThat(portSpec.hasComponentFields()).isFalse();

    ComponentElementSpec compSpec = ComponentElementSpec.component(true);
    assertThat(compSpec.hasAnyField()).isTrue();
    assertThat(compSpec.hasPortFields()).isFalse();
    assertThat(compSpec.hasComponentFields()).isTrue();

    DeploymentElementSpec emptyDep = new DeploymentElementSpec(null, null, null, null);
    assertThat(emptyDep.hasAnyField()).isFalse();

    DeploymentElementSpec nodeSpec = DeploymentElementSpec.node(true);
    assertThat(nodeSpec.hasNodeFields()).isTrue();
    assertThat(nodeSpec.hasArtifactFields()).isFalse();
    assertThat(nodeSpec.hasLocationFields()).isFalse();

    DeploymentElementSpec artifactSpec = DeploymentElementSpec.artifact("app.jar");
    assertThat(artifactSpec.hasNodeFields()).isFalse();
    assertThat(artifactSpec.hasArtifactFields()).isTrue();
    assertThat(artifactSpec.hasLocationFields()).isFalse();

    DeploymentElementSpec depSpec =
        DeploymentElementSpec.deploymentSpecification("deploy.yaml", "/opt/app", "/var/run/app");
    assertThat(depSpec.hasArtifactFields()).isTrue();
    assertThat(depSpec.hasLocationFields()).isTrue();
  }

  @Test
  void zeroNoiseSerializationOmitsEmptyComponentAndDeploymentFields() {
    ElementDetailsDto classElement =
        new ElementDetailsDto("c-1", "Order", "Class", "", List.of(), List.of(), "");
    JsonObject classJson = gson.toJsonTree(classElement).getAsJsonObject();
    assertThat(classJson.has("component")).isFalse();
    assertThat(classJson.has("deployment")).isFalse();

    ComponentDetailsDto emptyComp = ComponentDetailsDto.component(false);
    assertThat(emptyComp.isEmpty()).isTrue();
    DeploymentDetailsDto emptyDep = DeploymentDetailsDto.node(false);
    assertThat(emptyDep.isEmpty()).isTrue();

    ElementDetailsDto withEmptyDetails =
        new ElementDetailsDto(
            "cmp-1",
            "OrderService",
            "Component",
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
            Optional.of(emptyComp),
            Optional.of(emptyDep));
    JsonObject json = gson.toJsonTree(withEmptyDetails).getAsJsonObject();
    assertThat(json.has("component")).isFalse();
    assertThat(json.has("deployment")).isFalse();

    NodeDto emptySummaryNode =
        new NodeDto(
            "n-1",
            "m-1",
            "Svc",
            "Component",
            "Component",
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
            Optional.of(new ComponentNodeSummaryDto("", null, null, null, "", "", null)),
            Optional.of(new DeploymentNodeSummaryDto("", "", "", "", null)));
    JsonObject nodeJson = gson.toJsonTree(emptySummaryNode).getAsJsonObject();
    assertThat(nodeJson.has("component")).isFalse();
    assertThat(nodeJson.has("deployment")).isFalse();

    EdgeDto emptySummaryEdge =
        new EdgeDto(
            "e-1",
            "m-1",
            "",
            "Dependency",
            "Dependency",
            "s-1",
            "s-2",
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(new ComponentEdgeSummaryDto("")),
            Optional.of(new DeploymentEdgeSummaryDto(false)));
    JsonObject edgeJson = gson.toJsonTree(emptySummaryEdge).getAsJsonObject();
    assertThat(edgeJson.has("component")).isFalse();
    assertThat(edgeJson.has("deployment")).isFalse();
  }

  @Test
  void populatedComponentAndDeploymentDtosSerializeExpectedFields() {
    ComponentDetailsDto portDetails =
        ComponentDetailsDto.port(true, true, false, "if-1", "PaymentAPI", "cmp-1", "1", "public");
    JsonObject portJson = gson.toJsonTree(portDetails).getAsJsonObject();
    assertThat(portJson.get("isService").getAsBoolean()).isTrue();
    assertThat(portJson.get("isBehavior").getAsBoolean()).isTrue();
    assertThat(portJson.get("isConjugated").getAsBoolean()).isFalse();
    assertThat(portJson.get("typeId").getAsString()).isEqualTo("if-1");
    assertThat(portJson.get("typeName").getAsString()).isEqualTo("PaymentAPI");
    assertThat(portJson.get("ownerId").getAsString()).isEqualTo("cmp-1");
    assertThat(portJson.get("multiplicity").getAsString()).isEqualTo("1");
    assertThat(portJson.get("visibility").getAsString()).isEqualTo("public");
    assertThat(portJson.has("indirectlyInstantiated")).isFalse();

    DeploymentDetailsDto manifestDetails = DeploymentDetailsDto.manifestation();
    JsonObject manifestJson = gson.toJsonTree(manifestDetails).getAsJsonObject();
    assertThat(manifestJson.get("isManifestation").getAsBoolean()).isTrue();
    assertThat(manifestJson.has("fileName")).isFalse();
    assertThat(manifestJson.has("isActive")).isFalse();
  }

  @Test
  void updateElementRequestDetectsComponentAndDeploymentMutations() {
    UpdateElementRequest emptyReq =
        new UpdateElementRequest(
            null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    assertThat(emptyReq.hasAnyMutation()).isFalse();

    UpdateElementRequest compReq =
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
            ComponentElementSpec.component(true),
            null);
    assertThat(compReq.hasAnyMutation()).isTrue();

    UpdateElementRequest depReq =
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
            DeploymentElementSpec.artifact("service.jar"));
    assertThat(depReq.hasAnyMutation()).isTrue();
  }
}
