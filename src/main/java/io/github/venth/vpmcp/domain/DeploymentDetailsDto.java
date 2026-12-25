package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class DeploymentDetailsDto {

  private final String fileName;
  private final String deploymentLocation;
  private final String executionLocation;
  private final Boolean isActive;
  private final Boolean isManifestation;

  public DeploymentDetailsDto(
      String fileName,
      String deploymentLocation,
      String executionLocation,
      Boolean isActive,
      Boolean isManifestation) {
    this.fileName = normalizeNonEmpty(fileName);
    this.deploymentLocation = normalizeNonEmpty(deploymentLocation);
    this.executionLocation = normalizeNonEmpty(executionLocation);
    this.isActive = isActive;
    this.isManifestation = Boolean.TRUE.equals(isManifestation) ? Boolean.TRUE : null;
  }

  public static DeploymentDetailsDto node(boolean isActive) {
    return new DeploymentDetailsDto(null, null, null, isActive ? Boolean.TRUE : null, null);
  }

  public static DeploymentDetailsDto artifact(String fileName) {
    return new DeploymentDetailsDto(fileName, null, null, null, null);
  }

  public static DeploymentDetailsDto deploymentSpecification(
      String fileName, String deploymentLocation, String executionLocation) {
    return new DeploymentDetailsDto(fileName, deploymentLocation, executionLocation, null, null);
  }

  public static DeploymentDetailsDto manifestation() {
    return new DeploymentDetailsDto(null, null, null, null, Boolean.TRUE);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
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

  public Optional<Boolean> getIsManifestation() {
    return Optional.ofNullable(isManifestation);
  }

  public boolean isEmpty() {
    return fileName == null
        && deploymentLocation == null
        && executionLocation == null
        && isActive == null
        && isManifestation == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DeploymentDetailsDto)) {
      return false;
    }
    DeploymentDetailsDto that = (DeploymentDetailsDto) o;
    return Objects.equals(fileName, that.fileName)
        && Objects.equals(deploymentLocation, that.deploymentLocation)
        && Objects.equals(executionLocation, that.executionLocation)
        && Objects.equals(isActive, that.isActive)
        && Objects.equals(isManifestation, that.isManifestation);
  }

  @Override
  public int hashCode() {
    return Objects.hash(fileName, deploymentLocation, executionLocation, isActive, isManifestation);
  }

  @Override
  public String toString() {
    return "DeploymentDetailsDto{fileName='"
        + fileName
        + "', deploymentLocation='"
        + deploymentLocation
        + "', executionLocation='"
        + executionLocation
        + "', isActive="
        + isActive
        + ", isManifestation="
        + isManifestation
        + "}";
  }
}
