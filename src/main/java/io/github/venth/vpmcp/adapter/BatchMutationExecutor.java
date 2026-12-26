package io.github.venth.vpmcp.adapter;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Error;
import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase2Error;

import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.batch.BatchDiagramStepExecutor;
import io.github.venth.vpmcp.adapter.batch.BatchDiagramStepValidator;
import io.github.venth.vpmcp.adapter.batch.BatchElementStepValidator;
import io.github.venth.vpmcp.adapter.batch.BatchHierarchyValidator;
import io.github.venth.vpmcp.adapter.batch.BatchModels.CompensationAction;
import io.github.venth.vpmcp.adapter.batch.BatchModels.StepOutcome;
import io.github.venth.vpmcp.adapter.batch.BatchNotationRefValidator;
import io.github.venth.vpmcp.adapter.batch.BatchPhase1Validator;
import io.github.venth.vpmcp.adapter.batch.BatchRefResolver;
import io.github.venth.vpmcp.adapter.batch.BatchRelationshipStepValidator;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshotManager;
import io.github.venth.vpmcp.adapter.batch.BatchStepExecutor;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.ComponentDeploymentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RequirementWriteDelegate;
import io.github.venth.vpmcp.adapter.write.TraceabilityWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactory;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.BatchOperationResultDto;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

final class BatchMutationExecutor {

  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final BatchPhase1Validator phase1Validator;
  private final BatchStepExecutor stepExecutor;

  BatchMutationExecutor(
      VpWriteGateway gateway,
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<VpModelElementFactory> factorySupplier,
      VpWriteSupport support,
      BpmnWriteValidator bpmnWriteValidator,
      ActivityStateWriteDelegate activityStateWriteDelegate,
      ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate,
      RequirementWriteDelegate requirementWriteDelegate,
      TraceabilityWriteDelegate traceabilityWriteDelegate,
      StateMachineDetailExtractor stateMachineDetailExtractor) {
    Objects.requireNonNull(gateway, "gateway must not be null");
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    Objects.requireNonNull(support, "support must not be null");
    Objects.requireNonNull(bpmnWriteValidator, "bpmnWriteValidator must not be null");
    Objects.requireNonNull(
        activityStateWriteDelegate, "activityStateWriteDelegate must not be null");
    Objects.requireNonNull(
        componentDeploymentWriteDelegate, "componentDeploymentWriteDelegate must not be null");
    Objects.requireNonNull(requirementWriteDelegate, "requirementWriteDelegate must not be null");
    Objects.requireNonNull(traceabilityWriteDelegate, "traceabilityWriteDelegate must not be null");
    Objects.requireNonNull(factorySupplier, "factorySupplier must not be null");
    Objects.requireNonNull(
        stateMachineDetailExtractor, "stateMachineDetailExtractor must not be null");

    BatchRefResolver refResolver = new BatchRefResolver(support);
    BatchNotationRefValidator notationRefValidator =
        new BatchNotationRefValidator(
            support,
            refResolver,
            bpmnWriteValidator,
            activityStateWriteDelegate,
            componentDeploymentWriteDelegate);
    BatchHierarchyValidator hierarchyValidator = new BatchHierarchyValidator(support);
    BatchElementStepValidator elementStepValidator =
        new BatchElementStepValidator(
            support,
            refResolver,
            notationRefValidator,
            hierarchyValidator,
            activityStateWriteDelegate,
            componentDeploymentWriteDelegate,
            requirementWriteDelegate);
    BatchRelationshipStepValidator relationshipStepValidator =
        new BatchRelationshipStepValidator(
            support, refResolver, hierarchyValidator, bpmnWriteValidator);
    BatchDiagramStepValidator diagramStepValidator =
        new BatchDiagramStepValidator(support, refResolver);
    this.phase1Validator =
        new BatchPhase1Validator(
            elementStepValidator, relationshipStepValidator, diagramStepValidator);

    BatchSnapshotManager snapshotManager =
        new BatchSnapshotManager(factorySupplier, stateMachineDetailExtractor);
    BatchDiagramStepExecutor diagramStepExecutor =
        new BatchDiagramStepExecutor(gateway, support, snapshotManager);
    this.stepExecutor =
        new BatchStepExecutor(
            gateway, support, traceabilityWriteDelegate, snapshotManager, diagramStepExecutor);
  }

  BatchMutateResultDto execute(BatchMutateRequest request) {
    if (request == null) {
      throw phase1Error("invalid_batch", "Batch request must not be null", null, null, false);
    }
    boolean dryRun = request.isDryRun();
    List<BatchOperationRequest> operations = request.getOperations();
    if (operations == null || operations.isEmpty()) {
      throw phase1Error(
          "invalid_batch", "operations must contain between 1 and 100 entries", null, null, dryRun);
    }
    if (operations.size() > BatchMutateRequest.MAX_OPERATIONS) {
      throw phase1Error(
          "invalid_batch",
          "operations exceeds maximum batch size of "
              + BatchMutateRequest.MAX_OPERATIONS
              + " (got "
              + operations.size()
              + ")",
          null,
          null,
          dryRun);
    }

    // Pre-scan declared aliases across all steps to produce clear forward/self reference messages.
    Map<String, Integer> allDeclaredAliasSteps = new LinkedHashMap<>();
    for (int i = 0; i < operations.size(); i++) {
      BatchOperationRequest step = operations.get(i);
      if (step != null && step.getAlias() != null && !step.getAlias().isEmpty()) {
        allDeclaredAliasSteps.putIfAbsent(step.getAlias(), i);
      }
    }

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();

          // Phase 1: Full read-only validation against live VP project (zero mutations).
          phase1Validator.validateAllSteps(project, operations, allDeclaredAliasSteps, dryRun);

          if (dryRun) {
            return new BatchMutateResultDto(
                true, true, operations.size(), 0, Collections.emptyMap(), List.of());
          }

          // Phase 2: Sequential single-EDT execution with reverse compensation journal.
          return executeAllSteps(project, operations);
        });
  }

  private BatchMutateResultDto executeAllSteps(
      IProject project, List<BatchOperationRequest> operations) {
    Map<String, String> resolvedAliases = new LinkedHashMap<>();
    List<CompensationAction> journal = new ArrayList<>();
    List<BatchOperationResultDto> results = new ArrayList<>(operations.size());

    for (int i = 0; i < operations.size(); i++) {
      BatchOperationRequest step = operations.get(i);
      String op = step.getOp();
      String alias = step.getAlias();
      Map<String, Object> params = step.getParams();

      try {
        StepOutcome outcome =
            stepExecutor.executeSingleStep(project, i, op, params, resolvedAliases);
        if (outcome.compensation() != null) {
          journal.add(outcome.compensation());
        }
        if (alias != null && outcome.primaryId() != null) {
          resolvedAliases.put(alias, outcome.primaryId());
        }
        results.add(
            new BatchOperationResultDto(
                i, op, alias, outcome.primaryId(), outcome.resultPayload()));
      } catch (RuntimeException failure) {
        List<String> rollbackWarnings = runCompensations(journal);
        boolean rolledBack = rollbackWarnings.isEmpty();
        throw phase2Error(i, op, failure, rolledBack, rollbackWarnings);
      }
    }

    return new BatchMutateResultDto(
        false, true, operations.size(), results.size(), resolvedAliases, results);
  }

  private List<String> runCompensations(List<CompensationAction> journal) {
    List<String> warnings = new ArrayList<>();
    for (int i = journal.size() - 1; i >= 0; i--) {
      try {
        journal.get(i).compensate(warnings);
      } catch (RuntimeException ex) {
        String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
        warnings.add("Compensation failed for journal entry " + i + ": " + msg);
      }
    }
    return warnings;
  }
}
