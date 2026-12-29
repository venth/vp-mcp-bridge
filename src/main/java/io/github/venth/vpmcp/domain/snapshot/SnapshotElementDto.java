package io.github.venth.vpmcp.domain.snapshot;

import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.CombinedFragmentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import java.util.List;
import java.util.Objects;

public final class SnapshotElementDto {

  private final String id;
  private final String modelType;
  private final String name;
  private final String parentId;
  private final String documentation;
  private final List<String> stereotypes;
  private final List<TaggedValueDto> taggedValues;
  private final String classifierId;
  private final List<String> subDiagramIds;
  private final SnapshotClassifierDetailsDto classifier;
  private final List<SnapshotAttributeDto> attributes;
  private final List<SnapshotOperationDto> operations;
  private final CombinedFragmentDetailsDto combinedFragment;
  private final BpmnDetailsDto bpmn;
  private final ActivityDetailsDto activity;
  private final StateMachineDetailsDto stateMachine;
  private final ComponentDetailsDto component;
  private final DeploymentDetailsDto deployment;
  private final RequirementDetailsDto requirement;
  private final TestCaseDetailsDto testCase;

  private SnapshotElementDto(Builder b) {
    this.id = Objects.requireNonNull(b.id, "id must not be null");
    this.modelType = Objects.requireNonNull(b.modelType, "modelType must not be null");
    this.name = b.name != null ? b.name : "";
    this.parentId = normalizeNonEmpty(b.parentId);
    this.documentation = normalizeNonEmpty(b.documentation);
    this.stereotypes = b.stereotypes != null ? List.copyOf(b.stereotypes) : List.of();
    this.taggedValues =
        (b.taggedValues == null || b.taggedValues.isEmpty()) ? null : List.copyOf(b.taggedValues);
    this.classifierId = normalizeNonEmpty(b.classifierId);
    this.subDiagramIds = b.subDiagramIds != null ? List.copyOf(b.subDiagramIds) : List.of();
    this.classifier = b.classifier;
    this.attributes =
        (b.attributes == null || b.attributes.isEmpty()) ? null : List.copyOf(b.attributes);
    this.operations =
        (b.operations == null || b.operations.isEmpty()) ? null : List.copyOf(b.operations);
    this.combinedFragment = b.combinedFragment;
    this.bpmn = b.bpmn;
    this.activity = b.activity;
    this.stateMachine = b.stateMachine;
    this.component = b.component;
    this.deployment = b.deployment;
    this.requirement = b.requirement;
    this.testCase = b.testCase;
  }

  public static Builder builder(String id, String modelType) {
    return new Builder(id, modelType);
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

  public String getParentId() {
    return parentId;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public List<TaggedValueDto> getTaggedValues() {
    return taggedValues != null ? taggedValues : List.of();
  }

  public String getClassifierId() {
    return classifierId;
  }

  public List<String> getSubDiagramIds() {
    return subDiagramIds;
  }

  public SnapshotClassifierDetailsDto getClassifier() {
    return classifier;
  }

  public List<SnapshotAttributeDto> getAttributes() {
    return attributes != null ? attributes : List.of();
  }

  public List<SnapshotOperationDto> getOperations() {
    return operations != null ? operations : List.of();
  }

  public CombinedFragmentDetailsDto getCombinedFragment() {
    return combinedFragment;
  }

  public BpmnDetailsDto getBpmn() {
    return bpmn;
  }

  public ActivityDetailsDto getActivity() {
    return activity;
  }

  public StateMachineDetailsDto getStateMachine() {
    return stateMachine;
  }

  public ComponentDetailsDto getComponent() {
    return component;
  }

  public DeploymentDetailsDto getDeployment() {
    return deployment;
  }

  public RequirementDetailsDto getRequirement() {
    return requirement;
  }

  public TestCaseDetailsDto getTestCase() {
    return testCase;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public static final class Builder {
    private final String id;
    private final String modelType;
    private String name;
    private String parentId;
    private String documentation;
    private List<String> stereotypes;
    private List<TaggedValueDto> taggedValues;
    private String classifierId;
    private List<String> subDiagramIds;
    private SnapshotClassifierDetailsDto classifier;
    private List<SnapshotAttributeDto> attributes;
    private List<SnapshotOperationDto> operations;
    private CombinedFragmentDetailsDto combinedFragment;
    private BpmnDetailsDto bpmn;
    private ActivityDetailsDto activity;
    private StateMachineDetailsDto stateMachine;
    private ComponentDetailsDto component;
    private DeploymentDetailsDto deployment;
    private RequirementDetailsDto requirement;
    private TestCaseDetailsDto testCase;

    private Builder(String id, String modelType) {
      this.id = id;
      this.modelType = modelType;
    }

    public Builder name(String value) {
      this.name = value;
      return this;
    }

    public Builder parentId(String value) {
      this.parentId = value;
      return this;
    }

    public Builder documentation(String value) {
      this.documentation = value;
      return this;
    }

    public Builder stereotypes(List<String> value) {
      this.stereotypes = value;
      return this;
    }

    public Builder taggedValues(List<TaggedValueDto> value) {
      this.taggedValues = value;
      return this;
    }

    public Builder classifierId(String value) {
      this.classifierId = value;
      return this;
    }

    public Builder subDiagramIds(List<String> value) {
      this.subDiagramIds = value;
      return this;
    }

    public Builder classifier(SnapshotClassifierDetailsDto value) {
      this.classifier = value;
      return this;
    }

    public Builder attributes(List<SnapshotAttributeDto> value) {
      this.attributes = value;
      return this;
    }

    public Builder operations(List<SnapshotOperationDto> value) {
      this.operations = value;
      return this;
    }

    public Builder combinedFragment(CombinedFragmentDetailsDto value) {
      this.combinedFragment = value;
      return this;
    }

    public Builder bpmn(BpmnDetailsDto value) {
      this.bpmn = value;
      return this;
    }

    public Builder activity(ActivityDetailsDto value) {
      this.activity = value;
      return this;
    }

    public Builder stateMachine(StateMachineDetailsDto value) {
      this.stateMachine = value;
      return this;
    }

    public Builder component(ComponentDetailsDto value) {
      this.component = value;
      return this;
    }

    public Builder deployment(DeploymentDetailsDto value) {
      this.deployment = value;
      return this;
    }

    public Builder requirement(RequirementDetailsDto value) {
      this.requirement = value;
      return this;
    }

    public Builder testCase(TestCaseDetailsDto value) {
      this.testCase = value;
      return this;
    }

    public SnapshotElementDto build() {
      return new SnapshotElementDto(this);
    }
  }
}
