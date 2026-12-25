package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class StateMachineDetailsDto {

  private final String entry;
  private final String doActivity;
  private final String exit;
  private final String pseudoStateKind;
  private final Boolean isComposite;
  private final String trigger;
  private final String guard;
  private final String effect;
  private final String kind;

  private StateMachineDetailsDto(
      String entry,
      String doActivity,
      String exit,
      String pseudoStateKind,
      Boolean isComposite,
      String trigger,
      String guard,
      String effect,
      String kind) {
    this.entry = normalizeNonEmpty(entry);
    this.doActivity = normalizeNonEmpty(doActivity);
    this.exit = normalizeNonEmpty(exit);
    this.pseudoStateKind = normalizeNonEmpty(pseudoStateKind);
    this.isComposite = isComposite;
    this.trigger = normalizeNonEmpty(trigger);
    this.guard = normalizeNonEmpty(guard);
    this.effect = normalizeNonEmpty(effect);
    this.kind = normalizeNonEmpty(kind);
  }

  public static StateMachineDetailsDto state(
      String entry, String doActivity, String exit, boolean isComposite) {
    return new StateMachineDetailsDto(
        entry, doActivity, exit, null, isComposite, null, null, null, null);
  }

  public static StateMachineDetailsDto pseudoState(String pseudoStateKind) {
    return new StateMachineDetailsDto(
        null,
        null,
        null,
        Objects.requireNonNull(pseudoStateKind, "pseudoStateKind must not be null"),
        null,
        null,
        null,
        null,
        null);
  }

  public static StateMachineDetailsDto transition(
      String trigger, String guard, String effect, String kind) {
    return new StateMachineDetailsDto(null, null, null, null, null, trigger, guard, effect, kind);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  public Optional<String> getEntry() {
    return Optional.ofNullable(entry);
  }

  public Optional<String> getDoActivity() {
    return Optional.ofNullable(doActivity);
  }

  public Optional<String> getExit() {
    return Optional.ofNullable(exit);
  }

  public Optional<String> getPseudoStateKind() {
    return Optional.ofNullable(pseudoStateKind);
  }

  public Optional<Boolean> getIsComposite() {
    return Optional.ofNullable(isComposite);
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

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof StateMachineDetailsDto)) {
      return false;
    }
    StateMachineDetailsDto that = (StateMachineDetailsDto) o;
    return Objects.equals(entry, that.entry)
        && Objects.equals(doActivity, that.doActivity)
        && Objects.equals(exit, that.exit)
        && Objects.equals(pseudoStateKind, that.pseudoStateKind)
        && Objects.equals(isComposite, that.isComposite)
        && Objects.equals(trigger, that.trigger)
        && Objects.equals(guard, that.guard)
        && Objects.equals(effect, that.effect)
        && Objects.equals(kind, that.kind);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        entry, doActivity, exit, pseudoStateKind, isComposite, trigger, guard, effect, kind);
  }

  @Override
  public String toString() {
    return "StateMachineDetailsDto{entry='"
        + entry
        + "', doActivity='"
        + doActivity
        + "', exit='"
        + exit
        + "', pseudoStateKind='"
        + pseudoStateKind
        + "', isComposite="
        + isComposite
        + ", trigger='"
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
