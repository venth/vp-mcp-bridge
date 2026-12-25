package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class DeploymentEdgeSummaryDto {

  private final Boolean isManifestation;

  public DeploymentEdgeSummaryDto(Boolean isManifestation) {
    this.isManifestation = Boolean.TRUE.equals(isManifestation) ? Boolean.TRUE : null;
  }

  public Optional<Boolean> getIsManifestation() {
    return Optional.ofNullable(isManifestation);
  }

  public boolean isEmpty() {
    return isManifestation == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DeploymentEdgeSummaryDto)) {
      return false;
    }
    DeploymentEdgeSummaryDto that = (DeploymentEdgeSummaryDto) o;
    return Objects.equals(isManifestation, that.isManifestation);
  }

  @Override
  public int hashCode() {
    return Objects.hash(isManifestation);
  }

  @Override
  public String toString() {
    return "DeploymentEdgeSummaryDto{isManifestation=" + isManifestation + "}";
  }
}
