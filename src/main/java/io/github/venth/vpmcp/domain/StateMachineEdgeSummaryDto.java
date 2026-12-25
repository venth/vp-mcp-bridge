package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class StateMachineEdgeSummaryDto {

  private final String trigger;
  private final String guard;
  private final String effect;
  private final String kind;

  public StateMachineEdgeSummaryDto(String trigger, String guard, String effect, String kind) {
    this.trigger = normalizeNonEmpty(trigger);
    this.guard = normalizeNonEmpty(guard);
    this.effect = normalizeNonEmpty(effect);
    this.kind = normalizeNonEmpty(kind);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getTrigger() {
    return Optional.ofNullable(trigger);
  }

  public Optional<String> getGuard() {
    return Optional.ofNullable(guard);
  }

  public Optional<String> getEffect() {
    return Optional.ofNullable(effect);
  }

  public Optional<String> getKind() {
    return Optional.ofNullable(kind);
  }

  public boolean isEmpty() {
    return trigger == null && guard == null && effect == null && kind == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof StateMachineEdgeSummaryDto)) {
      return false;
    }
    StateMachineEdgeSummaryDto that = (StateMachineEdgeSummaryDto) o;
    return Objects.equals(trigger, that.trigger)
        && Objects.equals(guard, that.guard)
        && Objects.equals(effect, that.effect)
        && Objects.equals(kind, that.kind);
  }

  @Override
  public int hashCode() {
    return Objects.hash(trigger, guard, effect, kind);
  }

  @Override
  public String toString() {
    return "StateMachineEdgeSummaryDto{trigger='"
        + trigger
        + "', guard='"
        + guard
        + "', effect='"
        + effect
        + "', kind='"
        + kind
        + "'}";
  }
}
