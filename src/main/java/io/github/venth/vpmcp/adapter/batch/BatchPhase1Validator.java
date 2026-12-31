package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Error;

import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Coordinates Phase 1 read-only upfront validation across all steps of a batch mutation request.
 */
public final class BatchPhase1Validator {

  private final BatchElementStepValidator elementStepValidator;
  private final BatchRelationshipStepValidator relationshipStepValidator;
  private final BatchDiagramStepValidator diagramStepValidator;

  public BatchPhase1Validator(
      BatchElementStepValidator elementStepValidator,
      BatchRelationshipStepValidator relationshipStepValidator,
      BatchDiagramStepValidator diagramStepValidator) {
    this.elementStepValidator =
        Objects.requireNonNull(elementStepValidator, "elementStepValidator must not be null");
    this.relationshipStepValidator =
        Objects.requireNonNull(
            relationshipStepValidator, "relationshipStepValidator must not be null");
    this.diagramStepValidator =
        Objects.requireNonNull(diagramStepValidator, "diagramStepValidator must not be null");
  }

  public void validateAllSteps(
      IProject project,
      List<BatchOperationRequest> operations,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    Map<String, AliasMeta> declared = new LinkedHashMap<>();
    Map<String, List<String>> pendingGeneralizations = new LinkedHashMap<>();

    for (int i = 0; i < operations.size(); i++) {
      BatchOperationRequest step = operations.get(i);
      if (step == null) {
        throw phase1Error("invalid_batch", "Step must not be null", i, null, dryRun);
      }
      String op = step.getOp();
      if (op == null || op.isBlank()) {
        throw phase1Error("invalid_batch", "Step 'op' is required", i, op, dryRun);
      }
      if (BatchMutateRequest.EXPLICITLY_DISALLOWED_OPS.contains(op)) {
        throw phase1Error(
            "disallowed_operation",
            "Operation '"
                + op
                + "' is explicitly disallowed inside vp_batch_mutate; invoke its standalone tool"
                + " instead",
            i,
            op,
            dryRun);
      }
      if (!BatchMutateRequest.ALLOWED_OPS.contains(op)) {
        throw phase1Error(
            "disallowed_operation", "Unsupported batch operation: " + op, i, op, dryRun);
      }
      Map<String, Object> params = step.getParams();
      if (params == null) {
        throw phase1Error(
            "validation_error", "Field 'params' is required and must be an object", i, op, dryRun);
      }

      String alias = step.getAlias();
      if (alias != null) {
        if (!BatchMutateRequest.ALIAS_PATTERN.matcher(alias).matches()) {
          throw phase1Error(
              "invalid_alias",
              "Alias '" + alias + "' must match ^[A-Za-z][A-Za-z0-9_-]{0,63}$",
              i,
              op,
              dryRun);
        }
        if (declared.containsKey(alias)) {
          throw phase1Error("invalid_alias", "Duplicate alias: " + alias, i, op, dryRun);
        }
      }

      AliasMeta produced =
          validateStep(
              project,
              i,
              op,
              alias,
              params,
              declared,
              allDeclaredAliasSteps,
              pendingGeneralizations,
              dryRun);

      if (alias != null) {
        if (produced == null) {
          throw phase1Error(
              "invalid_alias",
              "Alias '" + alias + "' is not allowed on operation '" + op + "'",
              i,
              op,
              dryRun);
        }
        declared.put(alias, produced);
      }
    }
  }

  private AliasMeta validateStep(
      IProject project,
      int stepIndex,
      String op,
      String alias,
      Map<String, Object> params,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      Map<String, List<String>> pendingGeneralizations,
      boolean dryRun) {
    try {
      switch (op) {
        case "create_diagram":
          return diagramStepValidator.validateCreateDiagram(params, stepIndex, op, dryRun);
        case "create_element":
          return elementStepValidator.validateCreateElement(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "update_element":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'update_element'",
                stepIndex,
                op,
                dryRun);
          }
          elementStepValidator.validateUpdateElement(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        case "add_node_to_diagram":
          return diagramStepValidator.validateAddNodeToDiagram(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "update_diagram_element":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'update_diagram_element'",
                stepIndex,
                op,
                dryRun);
          }
          diagramStepValidator.validateUpdateDiagramElement(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        case "create_relationship":
          return relationshipStepValidator.validateCreateRelationship(
              project,
              params,
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              pendingGeneralizations,
              dryRun);
        case "create_combined_fragment":
          return diagramStepValidator.validateCreateCombinedFragment(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "link_subdiagram":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'link_subdiagram'",
                stepIndex,
                op,
                dryRun);
          }
          diagramStepValidator.validateLinkSubdiagram(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        case "create_traceability_link":
          return relationshipStepValidator.validateCreateTraceabilityLink(
              project, params, alias, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
        case "layout_diagram":
          if (alias != null) {
            throw phase1Error(
                "invalid_alias",
                "Alias is not allowed on operation 'layout_diagram'",
                stepIndex,
                op,
                dryRun);
          }
          diagramStepValidator.validateLayoutDiagram(
              project, params, stepIndex, op, declared, allDeclaredAliasSteps, dryRun);
          return null;
        default:
          throw phase1Error(
              "disallowed_operation", "Unsupported batch operation: " + op, stepIndex, op, dryRun);
      }
    } catch (VpBatchExecutionException e) {
      throw e;
    } catch (VpNotFoundException e) {
      throw phase1Error("not_found", e.getMessage(), stepIndex, op, dryRun);
    } catch (VpValidationException | VpConflictException e) {
      throw phase1Error("validation_error", e.getMessage(), stepIndex, op, dryRun);
    }
  }
}
