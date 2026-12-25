package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Set;

public final class StateMachineElementSpec {

  public static final Set<String> SUPPORTED_TRANSITION_KINDS =
      Set.of("external", "internal", "local");

  private final String entry;
  private final String doActivity;
  private final String exit;
  private final String trigger;
  private final String guard;
  private final String effect;
  private final String kind;

  public StateMachineElementSpec(String entry, String doActivity, String exit) {
    this(entry, doActivity, exit, null, null, null, null);
  }

  public StateMachineElementSpec(
      String entry,
      String doActivity,
      String exit,
      String trigger,
      String guard,
      String effect,
      String kind) {
    this.entry = entry;
    this.doActivity = doActivity;
    this.exit = exit;
    this.trigger = trigger;
    this.guard = guard;
    this.effect = effect;
    this.kind = kind;
  }

  public static boolean isSupportedTransitionKind(String kind) {
    return kind != null && SUPPORTED_TRANSITION_KINDS.contains(kind);
  }

  public String getEntry() {
    return entry;
  }

  public String getDoActivity() {
    return doActivity;
  }

  public String getExit() {
    return exit;
  }

  public String getTrigger() {
    return trigger;
  }

  public String getGuard() {
    return guard;
  }

  public String getEffect() {
    return effect;
  }

  public String getKind() {
    return kind;
  }

  public boolean hasAnyField() {
    return hasStateFields() || hasTransitionFields();
  }

  public boolean hasStateFields() {
    return entry != null || doActivity != null || exit != null;
  }

  public boolean hasTransitionFields() {
    return trigger != null || guard != null || effect != null || kind != null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof StateMachineElementSpec)) {
      return false;
    }
    StateMachineElementSpec that = (StateMachineElementSpec) o;
    return Objects.equals(entry, that.entry)
        && Objects.equals(doActivity, that.doActivity)
        && Objects.equals(exit, that.exit)
        && Objects.equals(trigger, that.trigger)
        && Objects.equals(guard, that.guard)
        && Objects.equals(effect, that.effect)
        && Objects.equals(kind, that.kind);
  }

  @Override
  public int hashCode() {
    return Objects.hash(entry, doActivity, exit, trigger, guard, effect, kind);
  }

  @Override
  public String toString() {
    return "StateMachineElementSpec{entry='"
        + entry
        + "', doActivity='"
        + doActivity
        + "', exit='"
        + exit
        + "', trigger='"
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
