package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class DeploymentNodeSummaryDto {

  private final String parentId;
  private final String fileName;
  private final String deploymentLocation;
  private final String executionLocation;
  private final Boolean isActive;

  public DeploymentNodeSummaryDto(
      String parentId,
      String fileName,
      String deploymentLocation,
      String executionLocation,
      Boolean isActive) {
    this.parentId = normalizeNonEmpty(parentId);
    this.fileName = normalizeNonEmpty(fileName);
    this.deploymentLocation = normalizeNonEmpty(deploymentLocation);
    this.executionLocation = normalizeNonEmpty(executionLocation);
    this.isActive = isActive;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getParentId() {
    return Optional.ofNullable(parentId);
  }

  public Optional<String> getFileName() {
    return Optional.ofNullable(fileName);
  }

  public Optional<String> getDeploymentLocation() {
    return Optional.ofNullable(deploymentLocation);
  }

  public Optional<String> getExecutionLocation() {
    return Optional.ofNullable(executionLocation);
  }

  public Optional<Boolean> getIsActive() {
    return Optional.ofNullable(isActive);
  }

  public boolean isEmpty() {
    return parentId == null
        && fileName == null
        && deploymentLocation == null
        && executionLocation == null
        && isActive == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DeploymentNodeSummaryDto)) {
      return false;
    }
    DeploymentNodeSummaryDto that = (DeploymentNodeSummaryDto) o;
    return Objects.equals(parentId, that.parentId)
        && Objects.equals(fileName, that.fileName)
        && Objects.equals(deploymentLocation, that.deploymentLocation)
        && Objects.equals(executionLocation, that.executionLocation)
        && Objects.equals(isActive, that.isActive);
  }

  @Override
  public int hashCode() {
    return Objects.hash(parentId, fileName, deploymentLocation, executionLocation, isActive);
  }

  @Override
  public String toString() {
    return "DeploymentNodeSummaryDto{parentId='"
        + parentId
        + "', fileName='"
        + fileName
        + "', deploymentLocation='"
        + deploymentLocation
        + "', executionLocation='"
        + executionLocation
        + "', isActive="
        + isActive
        + "}";
  }
}
