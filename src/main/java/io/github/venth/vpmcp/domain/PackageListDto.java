package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public final class PackageListDto {

  @SerializedName("root_element_id")
  private final String rootElementId;

  @SerializedName("max_depth")
  private final int maxDepth;

  @SerializedName("truncated")
  private final boolean truncated;

  @SerializedName("packages")
  private final List<PackageNodeDto> packages;

  public PackageListDto(
      String rootElementId, int maxDepth, boolean truncated, List<PackageNodeDto> packages) {
    this.rootElementId = rootElementId != null && !rootElementId.isBlank() ? rootElementId : null;
    this.maxDepth = maxDepth;
    this.truncated = truncated;
    this.packages = packages == null ? List.of() : List.copyOf(packages);
  }

  public String getRootElementId() {
    return rootElementId;
  }

  public int getMaxDepth() {
    return maxDepth;
  }

  public boolean isTruncated() {
    return truncated;
  }

  public List<PackageNodeDto> getPackages() {
    return packages;
  }
}
