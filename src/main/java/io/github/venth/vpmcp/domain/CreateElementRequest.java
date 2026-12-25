package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class CreateElementRequest {

  private final String modelType;
  private final String name;
  private final String parentId;
  private final String documentation;
  private final List<String> stereotypes;
  private final AttributeSpec attribute;
  private final OperationSpec operation;
  private final String baseClassifierId;
  private final BpmnElementSpec bpmn;
  private final ActivityElementSpec activity;
  private final StateMachineElementSpec stateMachine;
  private final ComponentElementSpec component;
  private final DeploymentElementSpec deployment;
  private final RequirementElementSpec requirement;
  private final TestCaseElementSpec testCase;

  public CreateElementRequest(
      String modelType,
      String name,
      String parentId,
      String documentation,
      List<String> stereotypes) {
    this(
        modelType,
        name,
        parentId,
        documentation,
        stereotypes,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  public CreateElementRequest(
      String modelType,
      String name,
      String parentId,
      String documentation,
      List<String> stereotypes,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId) {
    this(
        modelType,
        name,
        parentId,
        documentation,
        stereotypes,
        attribute,
        operation,
        baseClassifierId,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  public CreateElementRequest(
      String modelType,
      String name,
      String parentId,
      String documentation,
      List<String> stereotypes,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId,
      BpmnElementSpec bpmn) {
    this(
        modelType,
        name,
        parentId,
        documentation,
        stereotypes,
        attribute,
        operation,
        baseClassifierId,
        bpmn,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  public CreateElementRequest(
      String modelType,
      String name,
      String parentId,
      String documentation,
      List<String> stereotypes,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId,
      BpmnElementSpec bpmn,
      ActivityElementSpec activity,
      StateMachineElementSpec stateMachine) {
    this(
        modelType,
        name,
        parentId,
        documentation,
        stereotypes,
        attribute,
        operation,
        baseClassifierId,
        bpmn,
        activity,
        stateMachine,
        null,
        null,
        null,
        null);
  }

  public CreateElementRequest(
      String modelType,
      String name,
      String parentId,
      String documentation,
      List<String> stereotypes,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId,
      BpmnElementSpec bpmn,
      ActivityElementSpec activity,
      StateMachineElementSpec stateMachine,
      ComponentElementSpec component,
      DeploymentElementSpec deployment) {
    this(
        modelType,
        name,
        parentId,
        documentation,
        stereotypes,
        attribute,
        operation,
        baseClassifierId,
        bpmn,
        activity,
        stateMachine,
        component,
        deployment,
        null,
        null);
  }

  public CreateElementRequest(
      String modelType,
      String name,
      String parentId,
      String documentation,
      List<String> stereotypes,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId,
      BpmnElementSpec bpmn,
      ActivityElementSpec activity,
      StateMachineElementSpec stateMachine,
      ComponentElementSpec component,
      DeploymentElementSpec deployment,
      RequirementElementSpec requirement,
      TestCaseElementSpec testCase) {
    this.modelType = modelType;
    this.name = name;
    this.parentId = parentId;
    this.documentation = documentation;
    this.stereotypes = stereotypes != null ? List.copyOf(stereotypes) : List.of();
    this.attribute = attribute;
    this.operation = operation;
    this.baseClassifierId = baseClassifierId;
    this.bpmn = bpmn;
    this.activity = activity;
    this.stateMachine = stateMachine;
    this.component = component;
    this.deployment = deployment;
    this.requirement = requirement;
    this.testCase = testCase;
  }

  public static String normalizeModelType(String rawType) {
    if (rawType == null) {
      return null;
    }
    switch (rawType) {
      case "Note":
        return "NOTE";
      case "Pool":
        return "BPPool";
      case "Lane":
        return "BPLane";
      case "Task":
        return "BPTask";
      case "SubProcess":
        return "BPSubProcess";
      case "StartEvent":
        return "BPStartEvent";
      case "IntermediateEvent":
        return "BPIntermediateEvent";
      case "EndEvent":
        return "BPEndEvent";
      case "Gateway":
        return "BPGateway";
      case "Action":
        return "ActivityAction";
      case "State":
        return "State2";
      case "FinalState":
        return "FinalState2";
      case "ChoicePseudoState":
        return "Choice";
      case "JunctionPseudoState":
        return "Junction";
      case "ShallowHistoryPseudoState":
        return "ShallowHistory";
      case "DeepHistoryPseudoState":
        return "DeepHistory";
      case "TerminatePseudoState":
        return "Terminate";
      case "ForkPseudoState":
        return "Fork";
      case "JoinPseudoState":
        return "Join";
      default:
        return rawType;
    }
  }

  public String getModelType() {
    return modelType;
  }

  public String getName() {
    return name;
  }

  public String getParentId() {
    return parentId;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public AttributeSpec getAttribute() {
    return attribute;
  }

  public OperationSpec getOperation() {
    return operation;
  }

  public String getBaseClassifierId() {
    return baseClassifierId;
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

  public ComponentElementSpec getComponent() {
    return component;
  }

  public DeploymentElementSpec getDeployment() {
    return deployment;
  }

  public RequirementElementSpec getRequirement() {
    return requirement;
  }

  public TestCaseElementSpec getTestCase() {
    return testCase;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CreateElementRequest)) {
      return false;
    }
    CreateElementRequest that = (CreateElementRequest) o;
    return Objects.equals(modelType, that.modelType)
        && Objects.equals(name, that.name)
        && Objects.equals(parentId, that.parentId)
        && Objects.equals(documentation, that.documentation)
        && stereotypes.equals(that.stereotypes)
        && Objects.equals(attribute, that.attribute)
        && Objects.equals(operation, that.operation)
        && Objects.equals(baseClassifierId, that.baseClassifierId)
        && Objects.equals(bpmn, that.bpmn)
        && Objects.equals(activity, that.activity)
        && Objects.equals(stateMachine, that.stateMachine)
        && Objects.equals(component, that.component)
        && Objects.equals(deployment, that.deployment)
        && Objects.equals(requirement, that.requirement)
        && Objects.equals(testCase, that.testCase);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        modelType,
        name,
        parentId,
        documentation,
        stereotypes,
        attribute,
        operation,
        baseClassifierId,
        bpmn,
        activity,
        stateMachine,
        component,
        deployment,
        requirement,
        testCase);
  }

  @Override
  public String toString() {
    return "CreateElementRequest{modelType='"
        + modelType
        + "', name='"
        + name
        + "', parentId='"
        + parentId
        + "', documentation='"
        + documentation
        + "', stereotypes="
        + stereotypes
        + ", attribute="
        + attribute
        + ", operation="
        + operation
        + ", baseClassifierId='"
        + baseClassifierId
        + "', bpmn="
        + bpmn
        + ", activity="
        + activity
        + ", stateMachine="
        + stateMachine
        + ", component="
        + component
        + ", deployment="
        + deployment
        + ", requirement="
        + requirement
        + ", testCase="
        + testCase
        + "}";
  }
}
