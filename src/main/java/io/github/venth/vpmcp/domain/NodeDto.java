package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class NodeDto {

  private final String id;
  private final String modelElementId;
  private final String name;
  private final String shapeType;
  private final String modelType;
  private final String parentId;
  private final List<String> stereotypes;
  private final String documentation;
  private final BoundsDto bounds;
  private final String operator;
  private final String guard;
  private final String classifierId;
  private final List<String> subDiagramIds;
  private final BpmnNodeSummaryDto bpmn;
  private final ActivityNodeSummaryDto activity;
  private final StateMachineNodeSummaryDto stateMachine;
  private final ComponentNodeSummaryDto component;
  private final DeploymentNodeSummaryDto deployment;
  private final RequirementNodeSummaryDto requirement;
  private final TestCaseNodeSummaryDto testCase;

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds,
      Optional<String> operator,
      Optional<String> guard) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        Optional.empty());
  }

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds,
      Optional<String> operator,
      Optional<String> guard,
      Optional<String> classifierId) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        classifierId,
        List.of());
  }

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds,
      Optional<String> operator,
      Optional<String> guard,
      Optional<String> classifierId,
      List<String> subDiagramIds) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        classifierId,
        subDiagramIds,
        Optional.empty());
  }

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds,
      Optional<String> operator,
      Optional<String> guard,
      Optional<String> classifierId,
      List<String> subDiagramIds,
      Optional<BpmnNodeSummaryDto> bpmn) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        classifierId,
        subDiagramIds,
        bpmn,
        Optional.empty(),
        Optional.empty());
  }

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds,
      Optional<String> operator,
      Optional<String> guard,
      Optional<String> classifierId,
      List<String> subDiagramIds,
      Optional<BpmnNodeSummaryDto> bpmn,
      Optional<ActivityNodeSummaryDto> activity,
      Optional<StateMachineNodeSummaryDto> stateMachine) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        classifierId,
        subDiagramIds,
        bpmn,
        activity,
        stateMachine,
        Optional.empty(),
        Optional.empty());
  }

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds,
      Optional<String> operator,
      Optional<String> guard,
      Optional<String> classifierId,
      List<String> subDiagramIds,
      Optional<BpmnNodeSummaryDto> bpmn,
      Optional<ActivityNodeSummaryDto> activity,
      Optional<StateMachineNodeSummaryDto> stateMachine,
      Optional<ComponentNodeSummaryDto> component,
      Optional<DeploymentNodeSummaryDto> deployment) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        classifierId,
        subDiagramIds,
        bpmn,
        activity,
        stateMachine,
        component,
        deployment,
        Optional.empty(),
        Optional.empty());
  }

  public NodeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String parentId,
      List<String> stereotypes,
      Optional<String> documentation,
      Optional<BoundsDto> bounds,
      Optional<String> operator,
      Optional<String> guard,
      Optional<String> classifierId,
      List<String> subDiagramIds,
      Optional<BpmnNodeSummaryDto> bpmn,
      Optional<ActivityNodeSummaryDto> activity,
      Optional<StateMachineNodeSummaryDto> stateMachine,
      Optional<ComponentNodeSummaryDto> component,
      Optional<DeploymentNodeSummaryDto> deployment,
      Optional<RequirementNodeSummaryDto> requirement,
      Optional<TestCaseNodeSummaryDto> testCase) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.modelElementId = Objects.requireNonNull(modelElementId, "modelElementId must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.shapeType = Objects.requireNonNull(shapeType, "shapeType must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.parentId = Objects.requireNonNull(parentId, "parentId must not be null");
    this.stereotypes =
        List.copyOf(Objects.requireNonNull(stereotypes, "stereotypes must not be null"));
    this.documentation =
        Objects.requireNonNull(documentation, "documentation must not be null").orElse(null);
    this.bounds = Objects.requireNonNull(bounds, "bounds must not be null").orElse(null);
    this.operator = normalizeOptionalNonEmpty(operator, "operator");
    this.guard = normalizeOptionalNonEmpty(guard, "guard");
    this.classifierId = normalizeOptionalNonEmpty(classifierId, "classifierId");
    List<String> safeSubDiagramIds =
        Objects.requireNonNull(subDiagramIds, "subDiagramIds must not be null");
    this.subDiagramIds = safeSubDiagramIds.isEmpty() ? null : List.copyOf(safeSubDiagramIds);
    this.bpmn = Objects.requireNonNull(bpmn, "bpmn must not be null").orElse(null);
    ActivityNodeSummaryDto rawActivity =
        Objects.requireNonNull(activity, "activity must not be null").orElse(null);
    this.activity = (rawActivity != null && !rawActivity.isEmpty()) ? rawActivity : null;
    this.stateMachine =
        Objects.requireNonNull(stateMachine, "stateMachine must not be null").orElse(null);
    ComponentNodeSummaryDto rawComponent =
        Objects.requireNonNull(component, "component must not be null").orElse(null);
    this.component = (rawComponent != null && !rawComponent.isEmpty()) ? rawComponent : null;
    DeploymentNodeSummaryDto rawDeployment =
        Objects.requireNonNull(deployment, "deployment must not be null").orElse(null);
    this.deployment = (rawDeployment != null && !rawDeployment.isEmpty()) ? rawDeployment : null;
    RequirementNodeSummaryDto rawRequirement =
        Objects.requireNonNull(requirement, "requirement must not be null").orElse(null);
    this.requirement =
        (rawRequirement != null && !rawRequirement.isEmpty()) ? rawRequirement : null;
    TestCaseNodeSummaryDto rawTestCase =
        Objects.requireNonNull(testCase, "testCase must not be null").orElse(null);
    this.testCase = (rawTestCase != null && !rawTestCase.isEmpty()) ? rawTestCase : null;
  }

  private static String normalizeOptionalNonEmpty(Optional<String> value, String fieldName) {
    String raw = Objects.requireNonNull(value, fieldName + " must not be null").orElse(null);
    return (raw == null || raw.isEmpty()) ? null : raw;
  }

  public String getId() {
    return id;
  }

  public String getModelElementId() {
    return modelElementId;
  }

  public String getName() {
    return name;
  }

  public String getShapeType() {
    return shapeType;
  }

  public String getModelType() {
    return modelType;
  }

  public String getParentId() {
    return parentId;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public Optional<String> getDocumentation() {
    return Optional.ofNullable(documentation);
  }

  public Optional<BoundsDto> getBounds() {
    return Optional.ofNullable(bounds);
  }

  public Optional<String> getOperator() {
    return Optional.ofNullable(operator);
  }

  public Optional<String> getGuard() {
    return Optional.ofNullable(guard);
  }

  public Optional<String> getClassifierId() {
    return Optional.ofNullable(classifierId);
  }

  public List<String> getSubDiagramIds() {
    return subDiagramIds != null ? subDiagramIds : List.of();
  }

  public Optional<BpmnNodeSummaryDto> getBpmn() {
    return Optional.ofNullable(bpmn);
  }

  public Optional<ActivityNodeSummaryDto> getActivity() {
    return Optional.ofNullable(activity);
  }

  public Optional<StateMachineNodeSummaryDto> getStateMachine() {
    return Optional.ofNullable(stateMachine);
  }

  public Optional<ComponentNodeSummaryDto> getComponent() {
    return Optional.ofNullable(component);
  }

  public Optional<DeploymentNodeSummaryDto> getDeployment() {
    return Optional.ofNullable(deployment);
  }

  public Optional<RequirementNodeSummaryDto> getRequirement() {
    return Optional.ofNullable(requirement);
  }

  public Optional<TestCaseNodeSummaryDto> getTestCase() {
    return Optional.ofNullable(testCase);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof NodeDto)) {
      return false;
    }
    NodeDto that = (NodeDto) o;
    return id.equals(that.id)
        && modelElementId.equals(that.modelElementId)
        && name.equals(that.name)
        && shapeType.equals(that.shapeType)
        && modelType.equals(that.modelType)
        && parentId.equals(that.parentId)
        && stereotypes.equals(that.stereotypes)
        && Objects.equals(documentation, that.documentation)
        && Objects.equals(bounds, that.bounds)
        && Objects.equals(operator, that.operator)
        && Objects.equals(guard, that.guard)
        && Objects.equals(classifierId, that.classifierId)
        && Objects.equals(subDiagramIds, that.subDiagramIds)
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
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        classifierId,
        subDiagramIds,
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
    return "NodeDto{id='"
        + id
        + "', modelElementId='"
        + modelElementId
        + "', name='"
        + name
        + "', shapeType='"
        + shapeType
        + "', modelType='"
        + modelType
        + "', parentId='"
        + parentId
        + "', stereotypes="
        + stereotypes
        + ", documentation="
        + Optional.ofNullable(documentation)
        + ", bounds="
        + Optional.ofNullable(bounds)
        + ", operator="
        + Optional.ofNullable(operator)
        + ", guard="
        + Optional.ofNullable(guard)
        + ", classifierId="
        + Optional.ofNullable(classifierId)
        + ", subDiagramIds="
        + getSubDiagramIds()
        + ", bpmn="
        + Optional.ofNullable(bpmn)
        + ", activity="
        + Optional.ofNullable(activity)
        + ", stateMachine="
        + Optional.ofNullable(stateMachine)
        + ", component="
        + Optional.ofNullable(component)
        + ", deployment="
        + Optional.ofNullable(deployment)
        + ", requirement="
        + Optional.ofNullable(requirement)
        + ", testCase="
        + Optional.ofNullable(testCase)
        + "}";
  }
}
