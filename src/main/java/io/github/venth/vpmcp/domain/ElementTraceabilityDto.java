package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;
import java.util.Objects;

public final class ElementTraceabilityDto {

  @SerializedName("upstream")
  private final List<ElementTraceabilityLinkDto> upstream;

  @SerializedName("downstream")
  private final List<ElementTraceabilityLinkDto> downstream;

  public ElementTraceabilityDto(
      List<ElementTraceabilityLinkDto> upstream, List<ElementTraceabilityLinkDto> downstream) {
    this.upstream = upstream != null ? List.copyOf(upstream) : List.of();
    this.downstream = downstream != null ? List.copyOf(downstream) : List.of();
  }

  public List<ElementTraceabilityLinkDto> getUpstream() {
    return upstream;
  }

  public List<ElementTraceabilityLinkDto> getDownstream() {
    return downstream;
  }

  public boolean isEmpty() {
    return upstream.isEmpty() && downstream.isEmpty();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ElementTraceabilityDto)) {
      return false;
    }
    ElementTraceabilityDto that = (ElementTraceabilityDto) o;
    return upstream.equals(that.upstream) && downstream.equals(that.downstream);
  }

  @Override
  public int hashCode() {
    return Objects.hash(upstream, downstream);
  }
}
