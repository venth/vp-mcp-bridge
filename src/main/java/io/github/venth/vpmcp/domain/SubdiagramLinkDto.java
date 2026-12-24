package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class SubdiagramLinkDto {

  private final String elementId;
  private final String diagramId;
  private final String diagramName;
  private final String diagramType;
  private final boolean alreadyLinked;

  public SubdiagramLinkDto(
      String elementId,
      String diagramId,
      String diagramName,
      String diagramType,
      boolean alreadyLinked) {
    this.elementId = Objects.requireNonNull(elementId, "elementId must not be null");
    this.diagramId = Objects.requireNonNull(diagramId, "diagramId must not be null");
    this.diagramName = Objects.requireNonNull(diagramName, "diagramName must not be null");
    this.diagramType = Objects.requireNonNull(diagramType, "diagramType must not be null");
    this.alreadyLinked = alreadyLinked;
  }

  public String getElementId() {
    return elementId;
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getDiagramName() {
    return diagramName;
  }

  public String getDiagramType() {
    return diagramType;
  }

  public boolean isAlreadyLinked() {
    return alreadyLinked;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof SubdiagramLinkDto)) {
      return false;
    }
    SubdiagramLinkDto that = (SubdiagramLinkDto) o;
    return alreadyLinked == that.alreadyLinked
        && elementId.equals(that.elementId)
        && diagramId.equals(that.diagramId)
        && diagramName.equals(that.diagramName)
        && diagramType.equals(that.diagramType);
  }

  @Override
  public int hashCode() {
    return Objects.hash(elementId, diagramId, diagramName, diagramType, alreadyLinked);
  }

  @Override
  public String toString() {
    return "SubdiagramLinkDto{elementId='"
        + elementId
        + "', diagramId='"
        + diagramId
        + "', diagramName='"
        + diagramName
        + "', diagramType='"
        + diagramType
        + "', alreadyLinked="
        + alreadyLinked
        + "}";
  }
}
