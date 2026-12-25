package io.github.venth.vpmcp.domain;

import java.util.Objects;
import java.util.Optional;

public final class StateMachineNodeSummaryDto {

  private final String entry;
  private final String doActivity;
  private final String exit;
  private final Boolean isComposite;
  private final String pseudoStateKind;

  private StateMachineNodeSummaryDto(
      String entry, String doActivity, String exit, Boolean isComposite, String pseudoStateKind) {
    this.entry = normalizeNonEmpty(entry);
    this.doActivity = normalizeNonEmpty(doActivity);
    this.exit = normalizeNonEmpty(exit);
    this.isComposite = isComposite;
    this.pseudoStateKind = normalizeNonEmpty(pseudoStateKind);
  }

  public static StateMachineNodeSummaryDto state(
      String entry, String doActivity, String exit, boolean isComposite) {
    return new StateMachineNodeSummaryDto(entry, doActivity, exit, isComposite, null);
  }

  public static StateMachineNodeSummaryDto pseudoState(String pseudoStateKind) {
    return new StateMachineNodeSummaryDto(
        null,
        null,
        null,
        null,
        Objects.requireNonNull(pseudoStateKind, "pseudoStateKind must not be null"));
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

  public Optional<Boolean> getIsComposite() {
    return Optional.ofNullable(isComposite);
  }

  public Optional<String> getPseudoStateKind() {
    return Optional.ofNullable(pseudoStateKind);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof StateMachineNodeSummaryDto)) {
      return false;
    }
    StateMachineNodeSummaryDto that = (StateMachineNodeSummaryDto) o;
    return Objects.equals(entry, that.entry)
        && Objects.equals(doActivity, that.doActivity)
        && Objects.equals(exit, that.exit)
        && Objects.equals(isComposite, that.isComposite)
        && Objects.equals(pseudoStateKind, that.pseudoStateKind);
  }

  @Override
  public int hashCode() {
    return Objects.hash(entry, doActivity, exit, isComposite, pseudoStateKind);
  }

  @Override
  public String toString() {
    return "StateMachineNodeSummaryDto{entry='"
        + entry
        + "', doActivity='"
        + doActivity
        + "', exit='"
        + exit
        + "', isComposite="
        + isComposite
        + ", pseudoStateKind='"
        + pseudoStateKind
        + "'}";
  }
}
