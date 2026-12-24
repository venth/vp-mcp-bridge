package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Objects;

public final class TraceabilityGraphDto {

  @SerializedName("root_element_id")
  private final String rootElementId;

  @SerializedName("direction")
  private final String direction;

  @SerializedName("max_depth")
  private final int maxDepth;

  @SerializedName("truncated")
  private final boolean truncated;

  @SerializedName("nodes")
  private final List<TraceabilityNodeDto> nodes;

  @SerializedName("links")
  private final List<TraceabilityLinkDto> links;

  public TraceabilityGraphDto(
      String rootElementId,
      String direction,
      int maxDepth,
      boolean truncated,
      List<TraceabilityNodeDto> nodes,
      List<TraceabilityLinkDto> links) {
    this.rootElementId = Objects.requireNonNull(rootElementId, "rootElementId must not be null");
    this.direction = Objects.requireNonNull(direction, "direction must not be null");
    this.maxDepth = maxDepth;
    this.truncated = truncated;
    this.nodes = nodes != null ? List.copyOf(nodes) : List.of();
    this.links = links != null ? List.copyOf(links) : List.of();
  }

  public String getRootElementId() {
    return rootElementId;
  }

  public String getDirection() {
    return direction;
  }

  public int getMaxDepth() {
    return maxDepth;
  }

  public boolean isTruncated() {
    return truncated;
  }

  public List<TraceabilityNodeDto> getNodes() {
    return nodes;
  }

  public List<TraceabilityLinkDto> getLinks() {
    return links;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof TraceabilityGraphDto)) {
      return false;
    }
    TraceabilityGraphDto that = (TraceabilityGraphDto) o;
    return maxDepth == that.maxDepth
        && truncated == that.truncated
        && rootElementId.equals(that.rootElementId)
        && direction.equals(that.direction)
        && nodes.equals(that.nodes)
        && links.equals(that.links);
  }

  @Override
  public int hashCode() {
    return Objects.hash(rootElementId, direction, maxDepth, truncated, nodes, links);
  }
}
