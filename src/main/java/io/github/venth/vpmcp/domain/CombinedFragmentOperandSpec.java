package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class CombinedFragmentOperandSpec {

  private final String name;
  private final String guard;

  public CombinedFragmentOperandSpec(String name, String guard) {
    this.name = name;
    this.guard = guard;
  }

  public String getName() {
    return name;
  }

  public String getGuard() {
    return guard;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof CombinedFragmentOperandSpec)) {
      return false;
    }
    CombinedFragmentOperandSpec that = (CombinedFragmentOperandSpec) o;
    return Objects.equals(name, that.name) && Objects.equals(guard, that.guard);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, guard);
  }

  @Override
  public String toString() {
    return "CombinedFragmentOperandSpec{name='" + name + "', guard='" + guard + "'}";
  }
}
