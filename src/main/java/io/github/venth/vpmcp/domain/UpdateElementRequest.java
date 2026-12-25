package io.github.venth.vpmcp.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class UpdateElementRequest {

  private final String name;
  private final String documentation;
  private final List<String> addStereotypes;
  private final List<String> removeStereotypes;
  private final Map<String, String> setTaggedValues;
  private final List<String> removeTaggedValues;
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

  public UpdateElementRequest(
      String name,
      String documentation,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues) {
    this(
        name,
        documentation,
        addStereotypes,
        removeStereotypes,
        setTaggedValues,
        removeTaggedValues,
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

  public UpdateElementRequest(
      String name,
      String documentation,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId) {
    this(
        name,
        documentation,
        addStereotypes,
        removeStereotypes,
        setTaggedValues,
        removeTaggedValues,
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

  public UpdateElementRequest(
      String name,
      String documentation,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId,
      BpmnElementSpec bpmn) {
    this(
        name,
        documentation,
        addStereotypes,
        removeStereotypes,
        setTaggedValues,
        removeTaggedValues,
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

  public UpdateElementRequest(
      String name,
      String documentation,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId,
      BpmnElementSpec bpmn,
      ActivityElementSpec activity,
      StateMachineElementSpec stateMachine) {
    this(
        name,
        documentation,
        addStereotypes,
        removeStereotypes,
        setTaggedValues,
        removeTaggedValues,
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

  public UpdateElementRequest(
      String name,
      String documentation,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues,
      AttributeSpec attribute,
      OperationSpec operation,
      String baseClassifierId,
      BpmnElementSpec bpmn,
      ActivityElementSpec activity,
      StateMachineElementSpec stateMachine,
      ComponentElementSpec component,
      DeploymentElementSpec deployment) {
    this(
        name,
        documentation,
        addStereotypes,
        removeStereotypes,
        setTaggedValues,
        removeTaggedValues,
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

  public UpdateElementRequest(
      String name,
      String documentation,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues,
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
    this.name = name;
    this.documentation = documentation;
    this.addStereotypes = addStereotypes != null ? List.copyOf(addStereotypes) : List.of();
    this.removeStereotypes = removeStereotypes != null ? List.copyOf(removeStereotypes) : List.of();
    this.setTaggedValues =
        setTaggedValues != null
            ? Collections.unmodifiableMap(new LinkedHashMap<>(setTaggedValues))
            : Map.of();
    this.removeTaggedValues =
        removeTaggedValues != null ? List.copyOf(removeTaggedValues) : List.of();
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

  public String getName() {
    return name;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<String> getAddStereotypes() {
    return addStereotypes;
  }

  public List<String> getRemoveStereotypes() {
    return removeStereotypes;
  }

  public Map<String, String> getSetTaggedValues() {
    return setTaggedValues;
  }

  public List<String> getRemoveTaggedValues() {
    return removeTaggedValues;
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

  public boolean hasAnyMutation() {
    return name != null
        || documentation != null
        || !addStereotypes.isEmpty()
        || !removeStereotypes.isEmpty()
        || !setTaggedValues.isEmpty()
        || !removeTaggedValues.isEmpty()
        || (attribute != null && attribute.hasAnyField())
        || (operation != null && operation.hasAnyField())
        || baseClassifierId != null
        || (bpmn != null && bpmn.hasAnyField())
        || (activity != null && activity.hasAnyField())
        || (stateMachine != null && stateMachine.hasAnyField())
        || (component != null && component.hasAnyField())
        || (deployment != null && deployment.hasAnyField())
        || (requirement != null && requirement.hasAnyField())
        || (testCase != null && testCase.hasAnyField());
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UpdateElementRequest)) {
      return false;
    }
    UpdateElementRequest that = (UpdateElementRequest) o;
    return Objects.equals(name, that.name)
        && Objects.equals(documentation, that.documentation)
        && addStereotypes.equals(that.addStereotypes)
        && removeStereotypes.equals(that.removeStereotypes)
        && setTaggedValues.equals(that.setTaggedValues)
        && removeTaggedValues.equals(that.removeTaggedValues)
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
        name,
        documentation,
        addStereotypes,
        removeStereotypes,
        setTaggedValues,
        removeTaggedValues,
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
    return "UpdateElementRequest{name='"
        + name
        + "', documentation='"
        + documentation
        + "', addStereotypes="
        + addStereotypes
        + ", removeStereotypes="
        + removeStereotypes
        + ", setTaggedValues="
        + setTaggedValues
        + ", removeTaggedValues="
        + removeTaggedValues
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
