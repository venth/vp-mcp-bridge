package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class ElementSearchResultDto {

  private final List<ElementSummaryDto> items;
  private final int total;
  private final int offset;
  private final int limit;
  private final boolean hasMore;

  public ElementSearchResultDto(
      List<ElementSummaryDto> items, int total, int offset, int limit, boolean hasMore) {
    this.items = List.copyOf(Objects.requireNonNull(items, "items must not be null"));
    if (total < 0) {
      throw new IllegalArgumentException("total must be >= 0");
    }
    if (offset < 0) {
      throw new IllegalArgumentException("offset must be >= 0");
    }
    if (limit < 1) {
      throw new IllegalArgumentException("limit must be >= 1");
    }
    this.total = total;
    this.offset = offset;
    this.limit = limit;
    this.hasMore = hasMore;
  }

  public List<ElementSummaryDto> getItems() {
    return items;
  }

  public int getTotal() {
    return total;
  }

  public int getOffset() {
    return offset;
  }

  public int getLimit() {
    return limit;
  }

  public boolean isHasMore() {
    return hasMore;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ElementSearchResultDto)) {
      return false;
    }
    ElementSearchResultDto that = (ElementSearchResultDto) o;
    return total == that.total
        && offset == that.offset
        && limit == that.limit
        && hasMore == that.hasMore
        && items.equals(that.items);
  }

  @Override
  public int hashCode() {
    return Objects.hash(items, total, offset, limit, hasMore);
  }

  @Override
  public String toString() {
    return "ElementSearchResultDto{items="
        + items
        + ", total="
        + total
        + ", offset="
        + offset
        + ", limit="
        + limit
        + ", hasMore="
        + hasMore
        + "}";
  }
}
