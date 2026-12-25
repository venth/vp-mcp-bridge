package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ActivityStateMachineHttpTest {

  @Test
  void handleCreateElementParsesActivityAndStateMachinePayloads() {
    AtomicReference<CreateElementRequest> captured = new AtomicReference<>();
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              if ("createElement".equals(method)) {
                captured.set((CreateElementRequest) args[0]);
                return new ElementDetailsDto(
                    "st-1",
                    "Active",
                    "State2",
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
                    Optional.of(
                        StateMachineDetailsDto.state("onEnter", "polling", "onExit", false)));
              }
              throw new AssertionError("Unexpected method: " + method);
            });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);
    WriteRequestHandler.WriteResponse response =
        handler.handleCreateElement(
            "{\"modelType\":\"State\",\"name\":\"Active\","
                + "\"stateMachine\":{\"entry\":\"onEnter\",\"doActivity\":\"polling\","
                + "\"exit\":\"onExit\"}}");

    assertThat(response.status).isEqualTo(201);
    assertThat(captured.get().getStateMachine())
        .isEqualTo(new StateMachineElementSpec("onEnter", "polling", "onExit"));
  }

  @Test
  void handleUpdateElementParsesActivityAndStateMachinePayloads() {
    AtomicReference<UpdateElementRequest> captured = new AtomicReference<>();
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              if ("updateElement".equals(method)) {
                captured.set((UpdateElementRequest) args[1]);
                return new ElementDetailsDto(
                    "tr-1",
                    "",
                    "Transition2",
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
                    Optional.of(new ActivityDetailsDto(null, null, null, "x > 0")),
                    Optional.of(StateMachineDetailsDto.transition("go", "ok", "run", "local")));
              }
              throw new AssertionError("Unexpected method: " + method);
            });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);
    handler.handleUpdateElement(
        "tr-1",
        "{\"activity\":{\"guard\":\"x > 0\",\"representsId\":\"cls-1\"},"
            + "\"stateMachine\":{\"trigger\":\"go\",\"guard\":\"ok\","
            + "\"effect\":\"run\",\"kind\":\"local\"}}");

    assertThat(captured.get().getActivity()).isEqualTo(new ActivityElementSpec("x > 0", "cls-1"));
    assertThat(captured.get().getStateMachine())
        .isEqualTo(new StateMachineElementSpec(null, null, null, "go", "ok", "run", "local"));
  }

  @Test
  void handleCreateRelationshipParsesActivityAndStateMachinePayloads() {
    AtomicReference<CreateRelationshipRequest> captured = new AtomicReference<>();
    VpWriteGateway gateway =
        stubWriteGateway(
            (method, args) -> {
              if ("createRelationship".equals(method)) {
                captured.set((CreateRelationshipRequest) args[0]);
                return new CreatedRelationshipDto(
                    "tr-1",
                    "Transition2",
                    "",
                    "st-1",
                    "st-2",
                    List.of(),
                    "",
                    "d-1",
                    "conn-1",
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(
                        StateMachineDetailsDto.transition(
                            "pay", "amount > 0", "charge", "external")));
              }
              throw new AssertionError("Unexpected method: " + method);
            });

    WriteRequestHandler handler = new WriteRequestHandler(gateway);
    WriteRequestHandler.WriteResponse response =
        handler.handleCreateRelationship(
            "{\"relationshipType\":\"Transition\",\"fromId\":\"st-1\",\"toId\":\"st-2\","
                + "\"diagramId\":\"d-1\","
                + "\"stateMachine\":{\"trigger\":\"pay\",\"guard\":\"amount > 0\","
                + "\"effect\":\"charge\",\"kind\":\"external\"}}");

    assertThat(response.status).isEqualTo(201);
    assertThat(captured.get().getStateMachine())
        .isEqualTo(
            new StateMachineElementSpec(
                null, null, null, "pay", "amount > 0", "charge", "external"));
  }

  @Test
  void handleCreateElementRejectsNonObjectStateMachineOrActivity() {
    VpWriteGateway gateway = stubWriteGateway((m, a) -> null);
    WriteRequestHandler handler = new WriteRequestHandler(gateway);

    assertThatThrownBy(
            () -> handler.handleCreateElement("{\"modelType\":\"State\",\"stateMachine\":\"bad\"}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("stateMachine");

    assertThatThrownBy(
            () -> handler.handleCreateElement("{\"modelType\":\"Action\",\"activity\":123}"))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("activity");
  }

  @FunctionalInterface
  private interface StubHandler {
    Object handle(String method, Object[] args);
  }

  private static VpWriteGateway stubWriteGateway(StubHandler handler) {
    return (VpWriteGateway)
        Proxy.newProxyInstance(
            VpWriteGateway.class.getClassLoader(),
            new Class<?>[] {VpWriteGateway.class},
            (proxy, method, args) -> handler.handle(method.getName(), args));
  }
}
