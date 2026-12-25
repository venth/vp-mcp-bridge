package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ElementDetailsDto {

  private final String id;
  private final String name;
  private final String modelType;
  private final String parentId;
  private final List<String> childIds;
  private final List<String> stereotypes;
  private final String documentation;
  private final List<ElementChildSummary> children;
  private final Boolean childrenTruncated;
  private final String classifierId;
  private final List<ModelRelationshipDto> relationships;
  private final Boolean relationshipsTruncated;
  private final List<DiagramRefDto> diagrams;
  private final Boolean diagramsTruncated;
  private final List<DiagramRefDto> subDiagrams;
  private final Boolean subDiagramsTruncated;
  private final List<TaggedValueDto> taggedValues;
  private final Boolean taggedValuesTruncated;
  private final OperationDetailsDto operation;
  private final AttributeDetailsDto attribute;
  private final MessageDetailsDto message;
  private final UseCaseDetailsDto useCase;
  private final CombinedFragmentDetailsDto combinedFragment;
  private final BpmnDetailsDto bpmn;
  private final ElementTraceabilityDto traceability;
  private final ActivityDetailsDto activity;
  private final StateMachineDetailsDto stateMachine;
  private final ComponentDetailsDto component;
  private final DeploymentDetailsDto deployment;
  private final RequirementDetailsDto requirement;
  private final TestCaseDetailsDto testCase;

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        Optional.empty(),
        false,
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        Optional.empty(),
        false,
        Optional.empty(),
        false,
        Optional.empty(),
        false);
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        Optional.empty(),
        false,
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated,
      Optional<List<TaggedValueDto>> taggedValues,
      boolean taggedValuesTruncated,
      Optional<OperationDetailsDto> operation,
      Optional<AttributeDetailsDto> attribute,
      Optional<MessageDetailsDto> message,
      Optional<UseCaseDetailsDto> useCase) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        taggedValues,
        taggedValuesTruncated,
        operation,
        attribute,
        message,
        useCase,
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated,
      Optional<List<TaggedValueDto>> taggedValues,
      boolean taggedValuesTruncated,
      Optional<OperationDetailsDto> operation,
      Optional<AttributeDetailsDto> attribute,
      Optional<MessageDetailsDto> message,
      Optional<UseCaseDetailsDto> useCase,
      Optional<CombinedFragmentDetailsDto> combinedFragment) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        taggedValues,
        taggedValuesTruncated,
        operation,
        attribute,
        message,
        useCase,
        combinedFragment,
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated,
      Optional<List<TaggedValueDto>> taggedValues,
      boolean taggedValuesTruncated,
      Optional<OperationDetailsDto> operation,
      Optional<AttributeDetailsDto> attribute,
      Optional<MessageDetailsDto> message,
      Optional<UseCaseDetailsDto> useCase,
      Optional<CombinedFragmentDetailsDto> combinedFragment,
      Optional<BpmnDetailsDto> bpmn) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        taggedValues,
        taggedValuesTruncated,
        operation,
        attribute,
        message,
        useCase,
        combinedFragment,
        bpmn,
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated,
      Optional<List<TaggedValueDto>> taggedValues,
      boolean taggedValuesTruncated,
      Optional<OperationDetailsDto> operation,
      Optional<AttributeDetailsDto> attribute,
      Optional<MessageDetailsDto> message,
      Optional<UseCaseDetailsDto> useCase,
      Optional<CombinedFragmentDetailsDto> combinedFragment,
      Optional<BpmnDetailsDto> bpmn,
      Optional<ElementTraceabilityDto> traceability) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        taggedValues,
        taggedValuesTruncated,
        operation,
        attribute,
        message,
        useCase,
        combinedFragment,
        bpmn,
        traceability,
        Optional.empty(),
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated,
      Optional<List<TaggedValueDto>> taggedValues,
      boolean taggedValuesTruncated,
      Optional<OperationDetailsDto> operation,
      Optional<AttributeDetailsDto> attribute,
      Optional<MessageDetailsDto> message,
      Optional<UseCaseDetailsDto> useCase,
      Optional<CombinedFragmentDetailsDto> combinedFragment,
      Optional<BpmnDetailsDto> bpmn,
      Optional<ElementTraceabilityDto> traceability,
      Optional<ActivityDetailsDto> activity,
      Optional<StateMachineDetailsDto> stateMachine) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        taggedValues,
        taggedValuesTruncated,
        operation,
        attribute,
        message,
        useCase,
        combinedFragment,
        bpmn,
        traceability,
        activity,
        stateMachine,
        Optional.empty(),
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated,
      Optional<List<TaggedValueDto>> taggedValues,
      boolean taggedValuesTruncated,
      Optional<OperationDetailsDto> operation,
      Optional<AttributeDetailsDto> attribute,
      Optional<MessageDetailsDto> message,
      Optional<UseCaseDetailsDto> useCase,
      Optional<CombinedFragmentDetailsDto> combinedFragment,
      Optional<BpmnDetailsDto> bpmn,
      Optional<ElementTraceabilityDto> traceability,
      Optional<ActivityDetailsDto> activity,
      Optional<StateMachineDetailsDto> stateMachine,
      Optional<ComponentDetailsDto> component,
      Optional<DeploymentDetailsDto> deployment) {
    this(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        taggedValues,
        taggedValuesTruncated,
        operation,
        attribute,
        message,
        useCase,
        combinedFragment,
        bpmn,
        traceability,
        activity,
        stateMachine,
        component,
        deployment,
        Optional.empty(),
        Optional.empty());
  }

  public ElementDetailsDto(
      String id,
      String name,
      String modelType,
      String parentId,
      List<String> childIds,
      List<String> stereotypes,
      String documentation,
      Optional<List<ElementChildSummary>> children,
      boolean childrenTruncated,
      Optional<String> classifierId,
      Optional<List<ModelRelationshipDto>> relationships,
      boolean relationshipsTruncated,
      Optional<List<DiagramRefDto>> diagrams,
      boolean diagramsTruncated,
      Optional<List<DiagramRefDto>> subDiagrams,
      boolean subDiagramsTruncated,
      Optional<List<TaggedValueDto>> taggedValues,
      boolean taggedValuesTruncated,
      Optional<OperationDetailsDto> operation,
      Optional<AttributeDetailsDto> attribute,
      Optional<MessageDetailsDto> message,
      Optional<UseCaseDetailsDto> useCase,
      Optional<CombinedFragmentDetailsDto> combinedFragment,
      Optional<BpmnDetailsDto> bpmn,
      Optional<ElementTraceabilityDto> traceability,
      Optional<ActivityDetailsDto> activity,
      Optional<StateMachineDetailsDto> stateMachine,
      Optional<ComponentDetailsDto> component,
      Optional<DeploymentDetailsDto> deployment,
      Optional<RequirementDetailsDto> requirement,
      Optional<TestCaseDetailsDto> testCase) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.parentId = Objects.requireNonNull(parentId, "parentId must not be null");
    this.childIds = List.copyOf(Objects.requireNonNull(childIds, "childIds must not be null"));
    this.stereotypes =
        List.copyOf(Objects.requireNonNull(stereotypes, "stereotypes must not be null"));
    this.documentation = Objects.requireNonNull(documentation, "documentation must not be null");
    this.children =
        Objects.requireNonNull(children, "children must not be null")
            .map(List::copyOf)
            .orElse(null);
    this.childrenTruncated = (this.children != null && childrenTruncated) ? Boolean.TRUE : null;
    String rawClassifierId =
        Objects.requireNonNull(classifierId, "classifierId must not be null").orElse(null);
    this.classifierId =
        (rawClassifierId == null || rawClassifierId.isEmpty()) ? null : rawClassifierId;
    this.relationships =
        Objects.requireNonNull(relationships, "relationships must not be null")
            .map(List::copyOf)
            .orElse(null);
    this.relationshipsTruncated =
        (this.relationships != null && relationshipsTruncated) ? Boolean.TRUE : null;
    this.diagrams =
        Objects.requireNonNull(diagrams, "diagrams must not be null")
            .map(List::copyOf)
            .orElse(null);
    this.diagramsTruncated = (this.diagrams != null && diagramsTruncated) ? Boolean.TRUE : null;
    this.subDiagrams =
        Objects.requireNonNull(subDiagrams, "subDiagrams must not be null")
            .map(List::copyOf)
            .orElse(null);
    this.subDiagramsTruncated =
        (this.subDiagrams != null && subDiagramsTruncated) ? Boolean.TRUE : null;
    this.taggedValues =
        Objects.requireNonNull(taggedValues, "taggedValues must not be null")
            .map(List::copyOf)
            .orElse(null);
    this.taggedValuesTruncated =
        (this.taggedValues != null && taggedValuesTruncated) ? Boolean.TRUE : null;
    this.operation = Objects.requireNonNull(operation, "operation must not be null").orElse(null);
    this.attribute = Objects.requireNonNull(attribute, "attribute must not be null").orElse(null);
    this.message = Objects.requireNonNull(message, "message must not be null").orElse(null);
    this.useCase = Objects.requireNonNull(useCase, "useCase must not be null").orElse(null);
    this.combinedFragment =
        Objects.requireNonNull(combinedFragment, "combinedFragment must not be null").orElse(null);
    this.bpmn = Objects.requireNonNull(bpmn, "bpmn must not be null").orElse(null);
    ElementTraceabilityDto rawTraceability =
        Objects.requireNonNull(traceability, "traceability must not be null").orElse(null);
    this.traceability =
        (rawTraceability != null && !rawTraceability.isEmpty()) ? rawTraceability : null;
    ActivityDetailsDto rawActivity =
        Objects.requireNonNull(activity, "activity must not be null").orElse(null);
    this.activity = (rawActivity != null && !rawActivity.isEmpty()) ? rawActivity : null;
    this.stateMachine =
        Objects.requireNonNull(stateMachine, "stateMachine must not be null").orElse(null);
    ComponentDetailsDto rawComponent =
        Objects.requireNonNull(component, "component must not be null").orElse(null);
    this.component = (rawComponent != null && !rawComponent.isEmpty()) ? rawComponent : null;
    DeploymentDetailsDto rawDeployment =
        Objects.requireNonNull(deployment, "deployment must not be null").orElse(null);
    this.deployment = (rawDeployment != null && !rawDeployment.isEmpty()) ? rawDeployment : null;
    RequirementDetailsDto rawRequirement =
        Objects.requireNonNull(requirement, "requirement must not be null").orElse(null);
    this.requirement =
        (rawRequirement != null && !rawRequirement.isEmpty()) ? rawRequirement : null;
    TestCaseDetailsDto rawTestCase =
        Objects.requireNonNull(testCase, "testCase must not be null").orElse(null);
    this.testCase = (rawTestCase != null && !rawTestCase.isEmpty()) ? rawTestCase : null;
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getModelType() {
    return modelType;
  }

  public String getParentId() {
    return parentId;
  }

  public List<String> getChildIds() {
    return childIds;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDocumentation() {
    return documentation;
  }

  public Optional<List<ElementChildSummary>> getChildren() {
    return Optional.ofNullable(children);
  }

  public boolean isChildrenTruncated() {
    return Boolean.TRUE.equals(childrenTruncated);
  }

  public Optional<String> getClassifierId() {
    return Optional.ofNullable(classifierId);
  }

  public Optional<List<ModelRelationshipDto>> getRelationships() {
    return Optional.ofNullable(relationships);
  }

  public boolean isRelationshipsTruncated() {
    return Boolean.TRUE.equals(relationshipsTruncated);
  }

  public Optional<List<DiagramRefDto>> getDiagrams() {
    return Optional.ofNullable(diagrams);
  }

  public boolean isDiagramsTruncated() {
    return Boolean.TRUE.equals(diagramsTruncated);
  }

  public Optional<List<DiagramRefDto>> getSubDiagrams() {
    return Optional.ofNullable(subDiagrams);
  }

  public boolean isSubDiagramsTruncated() {
    return Boolean.TRUE.equals(subDiagramsTruncated);
  }

  public Optional<List<TaggedValueDto>> getTaggedValues() {
    return Optional.ofNullable(taggedValues);
  }

  public boolean isTaggedValuesTruncated() {
    return Boolean.TRUE.equals(taggedValuesTruncated);
  }

  public Optional<OperationDetailsDto> getOperation() {
    return Optional.ofNullable(operation);
  }

  public Optional<AttributeDetailsDto> getAttribute() {
    return Optional.ofNullable(attribute);
  }

  public Optional<MessageDetailsDto> getMessage() {
    return Optional.ofNullable(message);
  }

  public Optional<UseCaseDetailsDto> getUseCase() {
    return Optional.ofNullable(useCase);
  }

  public Optional<CombinedFragmentDetailsDto> getCombinedFragment() {
    return Optional.ofNullable(combinedFragment);
  }

  public Optional<BpmnDetailsDto> getBpmn() {
    return Optional.ofNullable(bpmn);
  }

  public Optional<ElementTraceabilityDto> getTraceability() {
    return Optional.ofNullable(traceability);
  }

  public Optional<ActivityDetailsDto> getActivity() {
    return Optional.ofNullable(activity);
  }

  public Optional<StateMachineDetailsDto> getStateMachine() {
    return Optional.ofNullable(stateMachine);
  }

  public Optional<ComponentDetailsDto> getComponent() {
    return Optional.ofNullable(component);
  }

  public Optional<DeploymentDetailsDto> getDeployment() {
    return Optional.ofNullable(deployment);
  }

  public Optional<RequirementDetailsDto> getRequirement() {
    return Optional.ofNullable(requirement);
  }

  public Optional<TestCaseDetailsDto> getTestCase() {
    return Optional.ofNullable(testCase);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ElementDetailsDto)) {
      return false;
    }
    ElementDetailsDto that = (ElementDetailsDto) o;
    return id.equals(that.id)
        && name.equals(that.name)
        && modelType.equals(that.modelType)
        && parentId.equals(that.parentId)
        && childIds.equals(that.childIds)
        && stereotypes.equals(that.stereotypes)
        && documentation.equals(that.documentation)
        && Objects.equals(children, that.children)
        && Objects.equals(childrenTruncated, that.childrenTruncated)
        && Objects.equals(classifierId, that.classifierId)
        && Objects.equals(relationships, that.relationships)
        && Objects.equals(relationshipsTruncated, that.relationshipsTruncated)
        && Objects.equals(diagrams, that.diagrams)
        && Objects.equals(diagramsTruncated, that.diagramsTruncated)
        && Objects.equals(subDiagrams, that.subDiagrams)
        && Objects.equals(subDiagramsTruncated, that.subDiagramsTruncated)
        && Objects.equals(taggedValues, that.taggedValues)
        && Objects.equals(taggedValuesTruncated, that.taggedValuesTruncated)
        && Objects.equals(operation, that.operation)
        && Objects.equals(attribute, that.attribute)
        && Objects.equals(message, that.message)
        && Objects.equals(useCase, that.useCase)
        && Objects.equals(combinedFragment, that.combinedFragment)
        && Objects.equals(bpmn, that.bpmn)
        && Objects.equals(traceability, that.traceability)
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
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        children,
        childrenTruncated,
        classifierId,
        relationships,
        relationshipsTruncated,
        diagrams,
        diagramsTruncated,
        subDiagrams,
        subDiagramsTruncated,
        taggedValues,
        taggedValuesTruncated,
        operation,
        attribute,
        message,
        useCase,
        combinedFragment,
        bpmn,
        traceability,
        activity,
        stateMachine,
        component,
        deployment,
        requirement,
        testCase);
  }

  @Override
  public String toString() {
    return "ElementDetailsDto{id='"
        + id
        + "', name='"
        + name
        + "', modelType='"
        + modelType
        + "', parentId='"
        + parentId
        + "', childIds="
        + childIds
        + ", stereotypes="
        + stereotypes
        + ", documentation='"
        + documentation
        + "', children="
        + Optional.ofNullable(children)
        + ", childrenTruncated="
        + isChildrenTruncated()
        + ", classifierId="
        + Optional.ofNullable(classifierId)
        + ", relationships="
        + Optional.ofNullable(relationships)
        + ", relationshipsTruncated="
        + isRelationshipsTruncated()
        + ", diagrams="
        + Optional.ofNullable(diagrams)
        + ", diagramsTruncated="
        + isDiagramsTruncated()
        + ", subDiagrams="
        + Optional.ofNullable(subDiagrams)
        + ", subDiagramsTruncated="
        + isSubDiagramsTruncated()
        + ", taggedValues="
        + Optional.ofNullable(taggedValues)
        + ", taggedValuesTruncated="
        + isTaggedValuesTruncated()
        + ", operation="
        + Optional.ofNullable(operation)
        + ", attribute="
        + Optional.ofNullable(attribute)
        + ", message="
        + Optional.ofNullable(message)
        + ", useCase="
        + Optional.ofNullable(useCase)
        + ", combinedFragment="
        + Optional.ofNullable(combinedFragment)
        + ", bpmn="
        + Optional.ofNullable(bpmn)
        + ", traceability="
        + Optional.ofNullable(traceability)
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
