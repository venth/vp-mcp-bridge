package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public final class ModelTreeDto {

  @SerializedName("root_element_id")
  private final String rootElementId;

  @SerializedName("max_depth")
  private final int maxDepth;

  @SerializedName("max_nodes")
  private final int maxNodes;

  @SerializedName("returned_nodes")
  private final int returnedNodes;

  @SerializedName("truncated")
  private final boolean truncated;

  @SerializedName("nodes")
  private final List<ModelTreeNodeDto> nodes;

  public ModelTreeDto(
      String rootElementId,
      int maxDepth,
      int maxNodes,
      int returnedNodes,
      boolean truncated,
      List<ModelTreeNodeDto> nodes) {
    this.rootElementId = rootElementId != null && !rootElementId.isBlank() ? rootElementId : null;
    this.maxDepth = maxDepth;
    this.maxNodes = maxNodes;
    this.returnedNodes = Math.max(0, returnedNodes);
    this.truncated = truncated;
    this.nodes = nodes == null ? List.of() : List.copyOf(nodes);
  }

  public String getRootElementId() {
    return rootElementId;
  }

  public int getMaxDepth() {
    return maxDepth;
  }

  public int getMaxNodes() {
    return maxNodes;
  }

  public int getReturnedNodes() {
    return returnedNodes;
  }

  public boolean isTruncated() {
    return truncated;
  }

  public List<ModelTreeNodeDto> getNodes() {
    return nodes;
  }
}
