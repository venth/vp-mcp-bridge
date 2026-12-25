package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class DeploymentElementSpec {

  private final Boolean isActive;
  private final String fileName;
  private final String deploymentLocation;
  private final String executionLocation;

  public DeploymentElementSpec(
      Boolean isActive, String fileName, String deploymentLocation, String executionLocation) {
    this.isActive = isActive;
    this.fileName = fileName;
    this.deploymentLocation = deploymentLocation;
    this.executionLocation = executionLocation;
  }

  public static DeploymentElementSpec node(Boolean isActive) {
    return new DeploymentElementSpec(isActive, null, null, null);
  }

  public static DeploymentElementSpec artifact(String fileName) {
    return new DeploymentElementSpec(null, fileName, null, null);
  }

  public static DeploymentElementSpec deploymentSpecification(
      String fileName, String deploymentLocation, String executionLocation) {
    return new DeploymentElementSpec(null, fileName, deploymentLocation, executionLocation);
  }

  public Boolean getIsActive() {
    return isActive;
  }

  public String getFileName() {
    return fileName;
  }

  public String getDeploymentLocation() {
    return deploymentLocation;
  }

  public String getExecutionLocation() {
    return executionLocation;
  }

  public boolean hasNodeFields() {
    return isActive != null;
  }

  public boolean hasArtifactFields() {
    return fileName != null;
  }

  public boolean hasLocationFields() {
    return deploymentLocation != null || executionLocation != null;
  }

  public boolean hasAnyField() {
    return isActive != null
        || fileName != null
        || deploymentLocation != null
        || executionLocation != null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DeploymentElementSpec)) {
      return false;
    }
    DeploymentElementSpec that = (DeploymentElementSpec) o;
    return Objects.equals(isActive, that.isActive)
        && Objects.equals(fileName, that.fileName)
        && Objects.equals(deploymentLocation, that.deploymentLocation)
        && Objects.equals(executionLocation, that.executionLocation);
  }

  @Override
  public int hashCode() {
    return Objects.hash(isActive, fileName, deploymentLocation, executionLocation);
  }

  @Override
  public String toString() {
    return "DeploymentElementSpec{isActive="
        + isActive
        + ", fileName='"
        + fileName
        + "', deploymentLocation='"
        + deploymentLocation
        + "', executionLocation='"
        + executionLocation
        + "'}";
  }
}
