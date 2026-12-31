package io.github.venth.vpmcp.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

public final class BatchMutateRequest {

  public static final int MAX_OPERATIONS = 100;
  public static final Pattern ALIAS_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{0,63}$");
  public static final String REF_PREFIX = "$ref:";

  public static final Set<String> ALLOWED_OPS =
      Set.of(
          "create_diagram",
          "create_element",
          "update_element",
          "add_node_to_diagram",
          "update_diagram_element",
          "create_relationship",
          "create_combined_fragment",
          "link_subdiagram",
          "create_traceability_link",
          "layout_diagram");

  public static final Set<String> EXPLICITLY_DISALLOWED_OPS =
      Set.of(
          "delete_element",
          "delete_diagram",
          "remove_from_diagram",
          "delete_traceability_link",
          "save_project");

  private final boolean dryRun;
  private final List<BatchOperationRequest> operations;

  public BatchMutateRequest(boolean dryRun, List<BatchOperationRequest> operations) {
    this.dryRun = dryRun;
    this.operations =
        operations != null ? Collections.unmodifiableList(new ArrayList<>(operations)) : null;
  }

  public boolean isDryRun() {
    return dryRun;
  }

  public List<BatchOperationRequest> getOperations() {
    return operations;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BatchMutateRequest)) {
      return false;
    }
    BatchMutateRequest that = (BatchMutateRequest) o;
    return dryRun == that.dryRun && Objects.equals(operations, that.operations);
  }

  @Override
  public int hashCode() {
    return Objects.hash(dryRun, operations);
  }

  @Override
  public String toString() {
    return "BatchMutateRequest{dryRun=" + dryRun + ", operations=" + operations + "}";
  }
}
