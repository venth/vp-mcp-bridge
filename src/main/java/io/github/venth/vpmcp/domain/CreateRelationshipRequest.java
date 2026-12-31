package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class CreateRelationshipRequest {

  public static final Set<String> SUPPORTED_MESSAGE_KINDS =
      Set.of("synch", "asynch", "reply", "create", "destroy", "send");

  private final String relationshipType;
  private final String fromId;
  private final String toId;
  private final String name;
  private final String documentation;
  private final List<String> stereotypes;
  private final String diagramId;
  private final String fromShapeId;
  private final String toShapeId;
  private final String messageKind;
  private final String operationId;
  private final String guard;
  private final BpmnElementSpec bpmn;
  private final ActivityElementSpec activity;
  private final StateMachineElementSpec stateMachine;
  private final Integer messageY;

  public CreateRelationshipRequest(
      String relationshipType,
      String fromId,
      String toId,
      String name,
      String documentation,
      List<String> stereotypes,
      String diagramId,
      String fromShapeId,
      String toShapeId) {
    this(
        relationshipType,
        fromId,
        toId,
        name,
        documentation,
        stereotypes,
        diagramId,
        fromShapeId,
        toShapeId,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  public CreateRelationshipRequest(
      String relationshipType,
      String fromId,
      String toId,
      String name,
      String documentation,
      List<String> stereotypes,
      String diagramId,
      String fromShapeId,
      String toShapeId,
      String messageKind,
      String operationId,
      String guard) {
    this(
        relationshipType,
        fromId,
        toId,
        name,
        documentation,
        stereotypes,
        diagramId,
        fromShapeId,
        toShapeId,
        messageKind,
        operationId,
        guard,
        null,
        null,
        null);
  }

  public CreateRelationshipRequest(
      String relationshipType,
      String fromId,
      String toId,
      String name,
      String documentation,
      List<String> stereotypes,
      String diagramId,
      String fromShapeId,
      String toShapeId,
      String messageKind,
      String operationId,
      String guard,
      BpmnElementSpec bpmn) {
    this(
        relationshipType,
        fromId,
        toId,
        name,
        documentation,
        stereotypes,
        diagramId,
        fromShapeId,
        toShapeId,
        messageKind,
        operationId,
        guard,
        bpmn,
        null,
        null);
  }

  public CreateRelationshipRequest(
      String relationshipType,
      String fromId,
      String toId,
      String name,
      String documentation,
      List<String> stereotypes,
      String diagramId,
      String fromShapeId,
      String toShapeId,
      String messageKind,
      String operationId,
      String guard,
      BpmnElementSpec bpmn,
      ActivityElementSpec activity,
      StateMachineElementSpec stateMachine) {
    this(
        relationshipType,
        fromId,
        toId,
        name,
        documentation,
        stereotypes,
        diagramId,
        fromShapeId,
        toShapeId,
        messageKind,
        operationId,
        guard,
        bpmn,
        activity,
        stateMachine,
        null);
  }

  public CreateRelationshipRequest(
      String relationshipType,
      String fromId,
      String toId,
      String name,
      String documentation,
      List<String> stereotypes,
      String diagramId,
      String fromShapeId,
      String toShapeId,
      String messageKind,
      String operationId,
      String guard,
      BpmnElementSpec bpmn,
      ActivityElementSpec activity,
      StateMachineElementSpec stateMachine,
      Integer messageY) {
    this.relationshipType = relationshipType;
    this.fromId = fromId;
    this.toId = toId;
    this.name = name;
    this.documentation = documentation;
    this.stereotypes = stereotypes != null ? List.copyOf(stereotypes) : List.of();
    this.diagramId = diagramId;
    this.fromShapeId = fromShapeId;
    this.toShapeId = toShapeId;
    this.messageKind = messageKind;
    this.operationId = operationId;
    this.guard = guard;
    this.bpmn = bpmn;
    this.activity = activity;
    this.stateMachine = stateMachine;
    this.messageY = messageY;
  }

  public static String normalizeRelationshipType(String relationshipType) {
    if (relationshipType == null) {
      return null;
    }
    switch (relationshipType) {
      case "SequenceFlow":
        return "BPSequenceFlow";
      case "MessageFlow":
        return "BPMessageFlow";
      case "Transition":
        return "Transition2";
      case "ActivityObjectFlow":
        return "ObjectFlow";
      default:
        return relationshipType;
    }
  }

  public static boolean isSupportedMessageKind(String messageKind) {
    return messageKind != null && SUPPORTED_MESSAGE_KINDS.contains(messageKind);
  }

  public String getRelationshipType() {
    return relationshipType;
  }

  public String getFromId() {
    return fromId;
  }

  public String getToId() {
    return toId;
  }

  public String getName() {
    return name;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getFromShapeId() {
    return fromShapeId;
  }

  public String getToShapeId() {
    return toShapeId;
  }

  public String getMessageKind() {
    return messageKind;
  }

  public String getOperationId() {
    return operationId;
  }

  public String getGuard() {
    return guard;
  }

  public BpmnElementSpec getBpmn() {
    return bpmn;
  }

  public ActivityElementSpec getActivity() {
    return activity;
  }

  public StateMachineElementSpec getStateMachine() {
    return stateMachine;
  }

  public Integer getMessageY() {
    return messageY;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreateRelationshipRequest)) {
      return false;
    }
    CreateRelationshipRequest that = (CreateRelationshipRequest) o;
    return Objects.equals(relationshipType, that.relationshipType)
        && Objects.equals(fromId, that.fromId)
        && Objects.equals(toId, that.toId)
        && Objects.equals(name, that.name)
        && Objects.equals(documentation, that.documentation)
        && stereotypes.equals(that.stereotypes)
        && Objects.equals(diagramId, that.diagramId)
        && Objects.equals(fromShapeId, that.fromShapeId)
        && Objects.equals(toShapeId, that.toShapeId)
        && Objects.equals(messageKind, that.messageKind)
        && Objects.equals(operationId, that.operationId)
        && Objects.equals(guard, that.guard)
        && Objects.equals(bpmn, that.bpmn)
        && Objects.equals(activity, that.activity)
        && Objects.equals(stateMachine, that.stateMachine)
        && Objects.equals(messageY, that.messageY);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        relationshipType,
        fromId,
        toId,
        name,
        documentation,
        stereotypes,
        diagramId,
        fromShapeId,
        toShapeId,
        messageKind,
        operationId,
        guard,
        bpmn,
        activity,
        stateMachine,
        messageY);
  }

  @Override
  public String toString() {
    return "CreateRelationshipRequest{relationshipType='"
        + relationshipType
        + "', fromId='"
        + fromId
        + "', toId='"
        + toId
        + "', name='"
        + name
        + "', documentation='"
        + documentation
        + "', stereotypes="
        + stereotypes
        + ", diagramId='"
        + diagramId
        + "', fromShapeId='"
        + fromShapeId
        + "', toShapeId='"
        + toShapeId
        + "', messageKind='"
        + messageKind
        + "', operationId='"
        + operationId
        + "', guard='"
        + guard
        + "', bpmn="
        + bpmn
        + ", activity="
        + activity
        + ", stateMachine="
        + stateMachine
        + ", messageY="
        + messageY
        + "}";
  }
}
