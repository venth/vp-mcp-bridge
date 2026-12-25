package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class CreatedRelationshipDto {

  private final String id;
  private final String modelType;
  private final String name;
  private final String fromId;
  private final String toId;
  private final List<String> stereotypes;
  private final String documentation;
  private final String diagramId;
  private final String connectorId;
  private final MessageDetailsDto message;
  private final BpmnDetailsDto bpmn;
  private final ActivityDetailsDto activity;
  private final StateMachineDetailsDto stateMachine;

  public CreatedRelationshipDto(
      String id,
      String modelType,
      String name,
      String fromId,
      String toId,
      List<String> stereotypes,
      String documentation,
      String diagramId,
      String connectorId) {
    this(
        id,
        modelType,
        name,
        fromId,
        toId,
        stereotypes,
        documentation,
        diagramId,
        connectorId,
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  public CreatedRelationshipDto(
      String id,
      String modelType,
      String name,
      String fromId,
      String toId,
      List<String> stereotypes,
      String documentation,
      String diagramId,
      String connectorId,
      Optional<MessageDetailsDto> message) {
    this(
        id,
        modelType,
        name,
        fromId,
        toId,
        stereotypes,
        documentation,
        diagramId,
        connectorId,
        message,
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  public CreatedRelationshipDto(
      String id,
      String modelType,
      String name,
      String fromId,
      String toId,
      List<String> stereotypes,
      String documentation,
      String diagramId,
      String connectorId,
      Optional<MessageDetailsDto> message,
      Optional<BpmnDetailsDto> bpmn) {
    this(
        id,
        modelType,
        name,
        fromId,
        toId,
        stereotypes,
        documentation,
        diagramId,
        connectorId,
        message,
        bpmn,
        Optional.empty(),
        Optional.empty());
  }

  public CreatedRelationshipDto(
      String id,
      String modelType,
      String name,
      String fromId,
      String toId,
      List<String> stereotypes,
      String documentation,
      String diagramId,
      String connectorId,
      Optional<MessageDetailsDto> message,
      Optional<BpmnDetailsDto> bpmn,
      Optional<ActivityDetailsDto> activity,
      Optional<StateMachineDetailsDto> stateMachine) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.fromId = Objects.requireNonNull(fromId, "fromId must not be null");
    this.toId = Objects.requireNonNull(toId, "toId must not be null");
    this.stereotypes =
        List.copyOf(Objects.requireNonNull(stereotypes, "stereotypes must not be null"));
    this.documentation = Objects.requireNonNull(documentation, "documentation must not be null");
    this.diagramId = (diagramId == null || diagramId.isEmpty()) ? null : diagramId;
    this.connectorId = (connectorId == null || connectorId.isEmpty()) ? null : connectorId;
    this.message = Objects.requireNonNull(message, "message must not be null").orElse(null);
    this.bpmn = Objects.requireNonNull(bpmn, "bpmn must not be null").orElse(null);
    ActivityDetailsDto rawActivity =
        Objects.requireNonNull(activity, "activity must not be null").orElse(null);
    this.activity = (rawActivity != null && !rawActivity.isEmpty()) ? rawActivity : null;
    this.stateMachine =
        Objects.requireNonNull(stateMachine, "stateMachine must not be null").orElse(null);
  }

  public String getId() {
    return id;
  }

  public String getModelType() {
    return modelType;
  }

  public String getName() {
    return name;
  }

  public String getFromId() {
    return fromId;
  }

  public String getToId() {
    return toId;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDocumentation() {
    return documentation;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getConnectorId() {
    return connectorId;
  }

  public Optional<MessageDetailsDto> getMessage() {
    return Optional.ofNullable(message);
  }

  public Optional<BpmnDetailsDto> getBpmn() {
    return Optional.ofNullable(bpmn);
  }

  public Optional<ActivityDetailsDto> getActivity() {
    return Optional.ofNullable(activity);
  }

  public Optional<StateMachineDetailsDto> getStateMachine() {
    return Optional.ofNullable(stateMachine);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreatedRelationshipDto)) {
      return false;
    }
    CreatedRelationshipDto that = (CreatedRelationshipDto) o;
    return id.equals(that.id)
        && modelType.equals(that.modelType)
        && name.equals(that.name)
        && fromId.equals(that.fromId)
        && toId.equals(that.toId)
        && stereotypes.equals(that.stereotypes)
        && documentation.equals(that.documentation)
        && Objects.equals(diagramId, that.diagramId)
        && Objects.equals(connectorId, that.connectorId)
        && Objects.equals(message, that.message)
        && Objects.equals(bpmn, that.bpmn)
        && Objects.equals(activity, that.activity)
        && Objects.equals(stateMachine, that.stateMachine);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        id,
        modelType,
        name,
        fromId,
        toId,
        stereotypes,
        documentation,
        diagramId,
        connectorId,
        message,
        bpmn,
        activity,
        stateMachine);
  }

  @Override
  public String toString() {
    return "CreatedRelationshipDto{id='"
        + id
        + "', modelType='"
        + modelType
        + "', name='"
        + name
        + "', fromId='"
        + fromId
        + "', toId='"
        + toId
        + "', stereotypes="
        + stereotypes
        + ", documentation='"
        + documentation
        + "', diagramId='"
        + diagramId
        + "', connectorId='"
        + connectorId
        + "', message="
        + Optional.ofNullable(message)
        + ", bpmn="
        + Optional.ofNullable(bpmn)
        + ", activity="
        + Optional.ofNullable(activity)
        + ", stateMachine="
        + Optional.ofNullable(stateMachine)
        + "}";
  }
}
