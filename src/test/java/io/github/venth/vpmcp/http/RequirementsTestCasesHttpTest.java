package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepDto;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RequirementsTestCasesHttpTest {

  @Test
  void handleCreateElementParsesRequirementAndTestCasePayloads() {
    AtomicReference<CreateElementRequest> captured = new AtomicReference<>();
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              if ("createElement".equals(method)) {
                captured.set((CreateElementRequest) args[0]);
                return new ElementDetailsDto(
                    "req-1",
                    "AuthReq",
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
                    Optional.of(
                        new RequirementDetailsDto(
                            "REQ-001", "Must auth", "Sec", "Security", "Test", "High", null)),
                    Optional.empty());
              }
              throw new AssertionError("Unexpected method: " + method);
            });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);
    WriteRequestHandler.WriteResponse response =
        handler.handleCreateElement(
            "{\"modelType\":\"Requirement\",\"name\":\"AuthReq\","
                + "\"requirement\":{\"requirementId\":\"REQ-001\",\"text\":\"Must auth\","
                + "\"source\":\"Sec\",\"kind\":\"Security\",\"verifyMethod\":\"Test\",\"risk\":\"High\"}}");

    assertThat(response.status).isEqualTo(201);
    assertThat(captured.get().getRequirement())
        .isEqualTo(
            new RequirementElementSpec("REQ-001", "Must auth", "Sec", "Security", "Test", "High"));

    handler.handleCreateElement(
        "{\"modelType\":\"TestCase\",\"name\":\"AuthTC\","
            + "\"testCase\":{\"modelId\":\"req-1\",\"steps\":["
            + "{\"name\":\"Step 1\",\"procedure\":\"Login\",\"expectedResults\":\"Token issued\","
            + "\"steps\":[{\"name\":\"Sub 1.1\",\"procedure\":\"Verify JWT\",\"expectedResults\":\"Valid\"}]}"
            + "]}}");

    assertThat(captured.get().getTestCase())
        .isEqualTo(
            new TestCaseElementSpec(
                "req-1",
                List.of(
                    new TestCaseStepSpec(
                        "Step 1",
                        "Login",
                        "Token issued",
                        List.of(new TestCaseStepSpec("Sub 1.1", "Verify JWT", "Valid"))))));
  }

  @Test
  void handleUpdateElementParsesRequirementAndTestCasePayloadsIncludingEmptyStepsClear() {
    AtomicReference<UpdateElementRequest> captured = new AtomicReference<>();
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              if ("updateElement".equals(method)) {
                captured.set((UpdateElementRequest) args[1]);
                return new ElementDetailsDto(
                    "tc-1",
                    "AuthTC",
                    "TestCase",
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
                    Optional.empty(),
                    Optional.of(
                        new TestCaseDetailsDto(
                            null, null, List.of(new TestCaseStepDto("S1", "P1", "E1")))));
              }
              throw new AssertionError("Unexpected method: " + method);
            });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);
    handler.handleUpdateElement("tc-1", "{\"testCase\":{\"modelId\":\"\",\"steps\":[]}}");

    assertThat(captured.get().getTestCase()).isEqualTo(new TestCaseElementSpec("", List.of()));
    assertThat(captured.get().getTestCase().hasSteps()).isTrue();
    assertThat(captured.get().getTestCase().getSteps()).isEmpty();

    // Omitting steps preserves null (preserve existing steps semantics)
    handler.handleUpdateElement("tc-1", "{\"testCase\":{\"modelId\":\"req-2\"}}");
    assertThat(captured.get().getTestCase().hasSteps()).isFalse();
    assertThat(captured.get().getTestCase().getModelId()).isEqualTo("req-2");
  }

  @Test
  void rejectsMalformedRequirementOrTestCaseObjects() {
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              throw new AssertionError("Should not reach gateway");
            });
    WriteRequestHandler handler = new WriteRequestHandler(gateway);

    assertThatThrownBy(
            () ->
                handler.handleCreateElement(
                    "{\"modelType\":\"Requirement\",\"requirement\":\"bad\"}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("requirement");

    assertThatThrownBy(
            () -> handler.handleCreateElement("{\"modelType\":\"TestCase\",\"testCase\":123}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("testCase");

    assertThatThrownBy(
            () ->
                handler.handleCreateElement(
                    "{\"modelType\":\"TestCase\",\"testCase\":{\"steps\":\"not-an-array\"}}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("testCase.steps");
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
