package io.github.venth.vpmcp.domain.snapshot;

import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.ComponentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import java.util.List;
import java.util.Objects;

public final class SnapshotRelationshipDto {

  private final String id;
  private final String modelType;
  private final String name;
  private final String sourceId;
  private final String targetId;
  private final List<String> stereotypes;
  private final String documentation;
  private final List<TaggedValueDto> taggedValues;
  private final Boolean isDerived;
  private final SnapshotAssociationEndDto fromEnd;
  private final SnapshotAssociationEndDto toEnd;
  private final SnapshotExtendDetailsDto extend;
  private final BpmnDetailsDto bpmn;
  private final ActivityDetailsDto activity;
  private final StateMachineDetailsDto stateMachine;
  private final MessageDetailsDto message;
  private final ComponentEdgeSummaryDto component;
  private final DeploymentDetailsDto deployment;

  private SnapshotRelationshipDto(Builder b) {
    this.id = normalizeNonEmpty(b.id);
    this.modelType = Objects.requireNonNull(b.modelType, "modelType must not be null");
    this.name = b.name != null ? b.name : "";
    this.sourceId = normalizeNonEmpty(b.sourceId);
    this.targetId = normalizeNonEmpty(b.targetId);
    this.stereotypes = b.stereotypes != null ? List.copyOf(b.stereotypes) : List.of();
    this.documentation = normalizeNonEmpty(b.documentation);
    this.taggedValues =
        (b.taggedValues == null || b.taggedValues.isEmpty()) ? null : List.copyOf(b.taggedValues);
    this.isDerived = Boolean.TRUE.equals(b.isDerived) ? Boolean.TRUE : null;
    this.fromEnd = b.fromEnd;
    this.toEnd = b.toEnd;
    this.extend = b.extend;
    this.bpmn = b.bpmn;
    this.activity = b.activity;
    this.stateMachine = b.stateMachine;
    this.message = b.message;
    this.component = b.component;
    this.deployment = b.deployment;
  }

  public static Builder builder(String modelType) {
    return new Builder(modelType);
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

  public String getSourceId() {
    return sourceId;
  }

  public String getTargetId() {
    return targetId;
  }

  public List<String> getStereotypes() {
    return stereotypes;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<TaggedValueDto> getTaggedValues() {
    return taggedValues != null ? taggedValues : List.of();
  }

  public Boolean getIsDerived() {
    return isDerived;
  }

  public SnapshotAssociationEndDto getFromEnd() {
    return fromEnd;
  }

  public SnapshotAssociationEndDto getToEnd() {
    return toEnd;
  }

  public SnapshotExtendDetailsDto getExtend() {
    return extend;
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

  public MessageDetailsDto getMessage() {
    return message;
  }

  public ComponentEdgeSummaryDto getComponent() {
    return component;
  }

  public DeploymentDetailsDto getDeployment() {
    return deployment;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public static final class Builder {
    private final String modelType;
    private String id;
    private String name;
    private String sourceId;
    private String targetId;
    private List<String> stereotypes;
    private String documentation;
    private List<TaggedValueDto> taggedValues;
    private Boolean isDerived;
    private SnapshotAssociationEndDto fromEnd;
    private SnapshotAssociationEndDto toEnd;
    private SnapshotExtendDetailsDto extend;
    private BpmnDetailsDto bpmn;
    private ActivityDetailsDto activity;
    private StateMachineDetailsDto stateMachine;
    private MessageDetailsDto message;
    private ComponentEdgeSummaryDto component;
    private DeploymentDetailsDto deployment;

    private Builder(String modelType) {
      this.modelType = modelType;
    }

    public Builder id(String value) {
      this.id = value;
      return this;
    }

    public Builder name(String value) {
      this.name = value;
      return this;
    }

    public Builder sourceId(String value) {
      this.sourceId = value;
      return this;
    }

    public Builder targetId(String value) {
      this.targetId = value;
      return this;
    }

    public Builder stereotypes(List<String> value) {
      this.stereotypes = value;
      return this;
    }

    public Builder documentation(String value) {
      this.documentation = value;
      return this;
    }

    public Builder taggedValues(List<TaggedValueDto> value) {
      this.taggedValues = value;
      return this;
    }

    public Builder isDerived(Boolean value) {
      this.isDerived = value;
      return this;
    }

    public Builder fromEnd(SnapshotAssociationEndDto value) {
      this.fromEnd = value;
      return this;
    }

    public Builder toEnd(SnapshotAssociationEndDto value) {
      this.toEnd = value;
      return this;
    }

    public Builder extend(SnapshotExtendDetailsDto value) {
      this.extend = value;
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

    public Builder message(MessageDetailsDto value) {
      this.message = value;
      return this;
    }

    public Builder component(ComponentEdgeSummaryDto value) {
      this.component = value;
      return this;
    }

    public Builder deployment(DeploymentDetailsDto value) {
      this.deployment = value;
      return this;
    }

    public SnapshotRelationshipDto build() {
      return new SnapshotRelationshipDto(this);
    }
  }
}
