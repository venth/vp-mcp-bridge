package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class EdgeDto {

  private final String id;
  private final String modelElementId;
  private final String name;
  private final String shapeType;
  private final String modelType;
  private final String sourceId;
  private final String targetId;
  private final String documentation;
  private final MessageDetailsDto message;
  private final BpmnEdgeSummaryDto bpmn;

  public EdgeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String sourceId,
      String targetId,
      Optional<String> documentation) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        sourceId,
        targetId,
        documentation,
        Optional.empty());
  }

  public EdgeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String sourceId,
      String targetId,
      Optional<String> documentation,
      Optional<MessageDetailsDto> message) {
    this(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        sourceId,
        targetId,
        documentation,
        message,
        Optional.empty());
  }

  public EdgeDto(
      String id,
      String modelElementId,
      String name,
      String shapeType,
      String modelType,
      String sourceId,
      String targetId,
      Optional<String> documentation,
      Optional<MessageDetailsDto> message,
      Optional<BpmnEdgeSummaryDto> bpmn) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.modelElementId = Objects.requireNonNull(modelElementId, "modelElementId must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.shapeType = Objects.requireNonNull(shapeType, "shapeType must not be null");
    this.modelType = Objects.requireNonNull(modelType, "modelType must not be null");
    this.sourceId = Objects.requireNonNull(sourceId, "sourceId must not be null");
    this.targetId = Objects.requireNonNull(targetId, "targetId must not be null");
    this.documentation =
        Objects.requireNonNull(documentation, "documentation must not be null").orElse(null);
    this.message = Objects.requireNonNull(message, "message must not be null").orElse(null);
    this.bpmn = Objects.requireNonNull(bpmn, "bpmn must not be null").orElse(null);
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

  public String getSourceId() {
    return sourceId;
  }

  public String getTargetId() {
    return targetId;
  }

  public Optional<String> getDocumentation() {
    return Optional.ofNullable(documentation);
  }

  public Optional<MessageDetailsDto> message() {
    return Optional.ofNullable(message);
  }

  public Optional<MessageDetailsDto> getMessage() {
    return Optional.ofNullable(message);
  }

  public Optional<BpmnEdgeSummaryDto> getBpmn() {
    return Optional.ofNullable(bpmn);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof EdgeDto)) {
      return false;
    }
    EdgeDto that = (EdgeDto) o;
    return id.equals(that.id)
        && modelElementId.equals(that.modelElementId)
        && name.equals(that.name)
        && shapeType.equals(that.shapeType)
        && modelType.equals(that.modelType)
        && sourceId.equals(that.sourceId)
        && targetId.equals(that.targetId)
        && Objects.equals(documentation, that.documentation)
        && Objects.equals(message, that.message)
        && Objects.equals(bpmn, that.bpmn);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        sourceId,
        targetId,
        documentation,
        message,
        bpmn);
  }

  @Override
  public String toString() {
    return "EdgeDto{id='"
        + id
        + "', modelElementId='"
        + modelElementId
        + "', name='"
        + name
        + "', shapeType='"
        + shapeType
        + "', modelType='"
        + modelType
        + "', sourceId='"
        + sourceId
        + "', targetId='"
        + targetId
        + "', documentation="
        + Optional.ofNullable(documentation)
        + ", message="
        + Optional.ofNullable(message)
        + ", bpmn="
        + Optional.ofNullable(bpmn)
        + "}";
  }
}
