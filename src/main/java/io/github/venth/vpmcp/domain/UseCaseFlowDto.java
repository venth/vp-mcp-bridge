package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class UseCaseFlowDto {

  private final String name;
  private final String inputHeader;
  private final String responseHeader;
  private final List<UseCaseFlowItemDto> items;

  public UseCaseFlowDto(
      String name,
      Optional<String> inputHeader,
      Optional<String> responseHeader,
      List<UseCaseFlowItemDto> items) {
    this.name = Objects.requireNonNull(name, "name must not be null");
    String rawInputHeader =
        Objects.requireNonNull(inputHeader, "inputHeader must not be null").orElse(null);
    this.inputHeader = (rawInputHeader == null || rawInputHeader.isEmpty()) ? null : rawInputHeader;
    String rawResponseHeader =
        Objects.requireNonNull(responseHeader, "responseHeader must not be null").orElse(null);
    this.responseHeader =
        (rawResponseHeader == null || rawResponseHeader.isEmpty()) ? null : rawResponseHeader;
    this.items = List.copyOf(Objects.requireNonNull(items, "items must not be null"));
  }

  public String getName() {
    return name;
  }

  public Optional<String> getInputHeader() {
    return Optional.ofNullable(inputHeader);
  }

  public Optional<String> getResponseHeader() {
    return Optional.ofNullable(responseHeader);
  }

  public List<UseCaseFlowItemDto> getItems() {
    return items;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UseCaseFlowDto)) {
      return false;
    }
    UseCaseFlowDto that = (UseCaseFlowDto) o;
    return name.equals(that.name)
        && Objects.equals(inputHeader, that.inputHeader)
        && Objects.equals(responseHeader, that.responseHeader)
        && items.equals(that.items);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, inputHeader, responseHeader, items);
  }

  @Override
  public String toString() {
    return "UseCaseFlowDto{name='"
        + name
        + "', inputHeader="
        + Optional.ofNullable(inputHeader)
        + ", responseHeader="
        + Optional.ofNullable(responseHeader)
        + ", items="
        + items
        + "}";
  }
}
