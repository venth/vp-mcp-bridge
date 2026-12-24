package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class CombinedFragmentOperandDto {

  private final String id;
  private final String name;
  private final String guard;

  public CombinedFragmentOperandDto(String id, String name, Optional<String> guard) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    String rawGuard = Objects.requireNonNull(guard, "guard must not be null").orElse(null);
    this.guard = (rawGuard == null || rawGuard.isEmpty()) ? null : rawGuard;
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public Optional<String> getGuard() {
    return Optional.ofNullable(guard);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CombinedFragmentOperandDto)) {
      return false;
    }
    CombinedFragmentOperandDto that = (CombinedFragmentOperandDto) o;
    return id.equals(that.id) && name.equals(that.name) && Objects.equals(guard, that.guard);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, guard);
  }

  @Override
  public String toString() {
    return "CombinedFragmentOperandDto{id='"
        + id
        + "', name='"
        + name
        + "', guard="
        + Optional.ofNullable(guard)
        + "}";
  }
}
