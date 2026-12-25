package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ComponentDeploymentHttpTest {

  @Test
  void handleCreateElementParsesComponentAndDeploymentPayloads() {
    AtomicReference<CreateElementRequest> captured = new AtomicReference<>();
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              if ("createElement".equals(method)) {
                captured.set((CreateElementRequest) args[0]);
                return new ElementDetailsDto(
                    "port-1",
                    "httpIn",
                    "Port",
                    "cmp-1",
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
                    Optional.of(
                        ComponentDetailsDto.port(
                            true, true, false, "if-1", "HttpAPI", "cmp-1", "1", "public")),
                    Optional.empty());
              }
              throw new AssertionError("Unexpected method: " + method);
            });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);
    WriteRequestHandler.WriteResponse response =
        handler.handleCreateElement(
            "{\"modelType\":\"Port\",\"name\":\"httpIn\",\"parentId\":\"cmp-1\","
                + "\"component\":{\"typeId\":\"if-1\",\"isService\":true,\"isBehavior\":true,"
                + "\"isConjugated\":false,\"multiplicity\":\"1\",\"visibility\":\"public\"}}");

    assertThat(response.status).isEqualTo(201);
    assertThat(captured.get().getComponent())
        .isEqualTo(ComponentElementSpec.port("if-1", null, true, true, false, "1", "public"));

    handler.handleCreateElement(
        "{\"modelType\":\"DeploymentSpecification\",\"name\":\"prodSpec\","
            + "\"deployment\":{\"fileName\":\"prod.yaml\","
            + "\"deploymentLocation\":\"/etc/app\",\"executionLocation\":\"/opt/app\"}}");
    assertThat(captured.get().getDeployment())
        .isEqualTo(
            DeploymentElementSpec.deploymentSpecification("prod.yaml", "/etc/app", "/opt/app"));
  }

  @Test
  void handleUpdateElementParsesComponentAndDeploymentPayloads() {
    AtomicReference<UpdateElementRequest> captured = new AtomicReference<>();
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              if ("updateElement".equals(method)) {
                captured.set((UpdateElementRequest) args[1]);
                return new ElementDetailsDto(
                    "art-1",
                    "ApiJar",
                    "Artifact",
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
                    Optional.of(DeploymentDetailsDto.artifact("api-v2.jar")));
              }
              throw new AssertionError("Unexpected method: " + method);
            });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);
    handler.handleUpdateElement(
        "art-1",
        "{\"component\":{\"indirectlyInstantiated\":true},"
            + "\"deployment\":{\"isActive\":true,\"fileName\":\"api-v2.jar\"}}");

    assertThat(captured.get().getComponent()).isEqualTo(ComponentElementSpec.component(true));
    assertThat(captured.get().getDeployment())
        .isEqualTo(new DeploymentElementSpec(true, "api-v2.jar", null, null));
  }

  @Test
  void rejectsMalformedComponentOrDeploymentObjects() {
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              throw new AssertionError("Should not reach gateway");
            });
    WriteRequestHandler handler = new WriteRequestHandler(gateway);

    assertThatThrownBy(
            () -> handler.handleCreateElement("{\"modelType\":\"Port\",\"component\":\"bad\"}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("component");

    assertThatThrownBy(
            () -> handler.handleCreateElement("{\"modelType\":\"Node\",\"deployment\":123}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("deployment");
  }

  @FunctionalInterface
  private interface HandlerFn {
    Object handle(String method, Object[] args);
  }

  private static VpWriteGateway stubWriteGateway(HandlerFn fn) {
    return (VpWriteGateway)
        Proxy.newProxyInstance(
            VpWriteGateway.class.getClassLoader(),
            new Class<?>[] {VpWriteGateway.class},
            (proxy, method, args) -> fn.handle(method.getName(), args));
  }
}
