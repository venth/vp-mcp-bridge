package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class LinkSubdiagramRequest {

  private final String diagramId;

  public LinkSubdiagramRequest(String diagramId) {
    this.diagramId = diagramId;
  }

  public String getDiagramId() {
    return diagramId;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof LinkSubdiagramRequest)) {
      return false;
    }
    LinkSubdiagramRequest that = (LinkSubdiagramRequest) o;
    return Objects.equals(diagramId, that.diagramId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(diagramId);
  }

  @Override
  public String toString() {
    return "LinkSubdiagramRequest{diagramId='" + diagramId + "'}";
  }
}
