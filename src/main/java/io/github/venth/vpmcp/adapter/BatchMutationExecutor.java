package io.github.venth.vpmcp.adapter;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Error;
import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase2Error;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readCoveredLifelineIds;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalActivitySpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalAttributeSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBoolean;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBpmnSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalComponentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalDeploymentSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalInteger;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalOperands;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalOperationSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalRequirementSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStateMachineSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalString;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringList;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalStringMap;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalTestCaseSpec;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readRequiredString;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveActivitySpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveAttributeSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveBpmnSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveComponentSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.resolveOperationSpecRefs;
import static io.github.venth.vpmcp.adapter.batch.BatchRefResolver.substituteRef;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.createdCombinedFragmentToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.createdRelationshipToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.elementDetailsToSnakeMap;
import static io.github.venth.vpmcp.adapter.batch.BatchResultMapper.nodeDtoToSnakeMap;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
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
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ElementSnapshot;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ShapeSnapshot;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.ComponentDeploymentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.DiagramWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RequirementWriteDelegate;
import io.github.venth.vpmcp.adapter.write.TraceabilityWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactory;
import io.github.venth.vpmcp.adapter.write.VpParentAttachmentSupport;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.BatchOperationResultDto;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

final class BatchMutationExecutor {

  private final VpWriteGateway gateway;
  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final VpWriteSupport support;
  private final TraceabilityWriteDelegate traceabilityWriteDelegate;
  private final BatchSnapshotManager snapshotManager;
  private final BatchPhase1Validator phase1Validator;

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
    this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.traceabilityWriteDelegate =
        Objects.requireNonNull(
            traceabilityWriteDelegate, "traceabilityWriteDelegate must not be null");
    BatchRefResolver refResolver = new BatchRefResolver(this.support);
    BatchNotationRefValidator notationRefValidator =
        new BatchNotationRefValidator(
            this.support,
            refResolver,
            Objects.requireNonNull(bpmnWriteValidator, "bpmnWriteValidator must not be null"),
            Objects.requireNonNull(
                activityStateWriteDelegate, "activityStateWriteDelegate must not be null"),
            Objects.requireNonNull(
                componentDeploymentWriteDelegate,
                "componentDeploymentWriteDelegate must not be null"));
    BatchHierarchyValidator hierarchyValidator = new BatchHierarchyValidator(this.support);
    BatchElementStepValidator elementStepValidator =
        new BatchElementStepValidator(
            this.support,
            refResolver,
            notationRefValidator,
            hierarchyValidator,
            activityStateWriteDelegate,
            componentDeploymentWriteDelegate,
            Objects.requireNonNull(
                requirementWriteDelegate, "requirementWriteDelegate must not be null"));
    BatchRelationshipStepValidator relationshipStepValidator =
        new BatchRelationshipStepValidator(
            this.support, refResolver, hierarchyValidator, bpmnWriteValidator);
    BatchDiagramStepValidator diagramStepValidator =
        new BatchDiagramStepValidator(this.support, refResolver);
    this.phase1Validator =
        new BatchPhase1Validator(
            elementStepValidator, relationshipStepValidator, diagramStepValidator);
    this.snapshotManager =
        new BatchSnapshotManager(
            Objects.requireNonNull(factorySupplier, "factorySupplier must not be null"),
            Objects.requireNonNull(
                stateMachineDetailExtractor, "stateMachineDetailExtractor must not be null"));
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

  // ---- Phase 2 Execution + Reverse Compensation ----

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
        StepOutcome outcome = executeSingleStep(project, i, op, params, resolvedAliases);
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

  private StepOutcome executeSingleStep(
      IProject project,
      int stepIndex,
      String op,
      Map<String, Object> params,
      Map<String, String> aliases) {
    switch (op) {
      case "create_diagram":
        return executeCreateDiagram(project, params);
      case "create_element":
        return executeCreateElement(project, params, aliases);
      case "update_element":
        return executeUpdateElement(project, stepIndex, params, aliases);
      case "add_node_to_diagram":
        return executeAddNodeToDiagram(project, params, aliases);
      case "update_diagram_element":
        return executeUpdateDiagramElement(project, params, aliases);
      case "create_relationship":
        return executeCreateRelationship(project, params, aliases);
      case "create_combined_fragment":
        return executeCreateCombinedFragment(project, params, aliases);
      case "link_subdiagram":
        return executeLinkSubdiagram(project, params, aliases);
      case "create_traceability_link":
        return executeCreateTraceabilityLink(project, params, aliases);
      case "layout_diagram":
        return executeLayoutDiagram(stepIndex, params, aliases);
      default:
        throw new VpValidationException("Unsupported batch operation: " + op);
    }
  }

  private StepOutcome executeCreateDiagram(IProject project, Map<String, Object> params) {
    DiagramSummary created =
        gateway.createDiagram(
            new CreateDiagramRequest(
                readOptionalString(params, "diagram_type"),
                readOptionalString(params, "name"),
                readOptionalString(params, "documentation")));
    String diagramId = created.getId();
    IDiagramUIModel createdDiagram = project.getDiagramById(diagramId);

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("id", created.getId());
    payload.put("name", created.getName());
    payload.put("type", created.getType());

    CompensationAction comp =
        warnings -> {
          IDiagramUIModel target =
              createdDiagram != null ? createdDiagram : project.getDiagramById(diagramId);
          if (target != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  target.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(diagramId, payload, comp);
  }

  private StepOutcome executeCreateElement(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    CreateElementRequest req =
        new CreateElementRequest(
            readOptionalString(params, "model_type"),
            readOptionalString(params, "name"),
            substituteRef(readOptionalString(params, "parent_id"), aliases),
            readOptionalString(params, "documentation"),
            readOptionalStringList(params, "stereotypes"),
            resolveAttributeSpecRefs(readOptionalAttributeSpec(params, "attribute"), aliases),
            resolveOperationSpecRefs(readOptionalOperationSpec(params, "operation"), aliases),
            substituteRef(readOptionalString(params, "base_classifier_id"), aliases),
            resolveBpmnSpecRefs(readOptionalBpmnSpec(params, "bpmn"), aliases),
            resolveActivitySpecRefs(readOptionalActivitySpec(params, "activity"), aliases),
            readOptionalStateMachineSpec(params, "state_machine"),
            resolveComponentSpecRefs(readOptionalComponentSpec(params, "component"), aliases),
            readOptionalDeploymentSpec(params, "deployment"),
            readOptionalRequirementSpec(params, "requirement"),
            readOptionalTestCaseSpec(params, "test_case"));

    ElementDetailsDto created = gateway.createElement(req);
    String elementId = created.getId();

    CompensationAction comp =
        warnings -> {
          IModelElement elem = support.findModelElementById(project, elementId);
          if (elem != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  ActivityStateWriteDelegate.deleteBehavioralSubElements(elem);
                  elem.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(elementId, elementDetailsToSnakeMap(created), comp);
  }

  private StepOutcome executeUpdateElement(
      IProject project, int stepIndex, Map<String, Object> params, Map<String, String> aliases) {
    String elementId = substituteRef(readRequiredString(params, "element_id"), aliases);
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");
    List<String> addStereotypes = readOptionalStringList(params, "add_stereotypes");
    List<String> removeStereotypes = readOptionalStringList(params, "remove_stereotypes");
    Map<String, String> setTaggedValues = readOptionalStringMap(params, "set_tagged_values");
    List<String> removeTaggedValues = readOptionalStringList(params, "remove_tagged_values");
    AttributeSpec attr =
        resolveAttributeSpecRefs(readOptionalAttributeSpec(params, "attribute"), aliases);
    OperationSpec opSpec =
        resolveOperationSpecRefs(readOptionalOperationSpec(params, "operation"), aliases);
    String baseClassifierId =
        substituteRef(readOptionalString(params, "base_classifier_id"), aliases);
    BpmnElementSpec bpmn = resolveBpmnSpecRefs(readOptionalBpmnSpec(params, "bpmn"), aliases);
    ActivityElementSpec activity =
        resolveActivitySpecRefs(readOptionalActivitySpec(params, "activity"), aliases);
    StateMachineElementSpec stateMachine = readOptionalStateMachineSpec(params, "state_machine");
    ComponentElementSpec component =
        resolveComponentSpecRefs(readOptionalComponentSpec(params, "component"), aliases);
    DeploymentElementSpec deployment = readOptionalDeploymentSpec(params, "deployment");
    RequirementElementSpec requirement = readOptionalRequirementSpec(params, "requirement");
    TestCaseElementSpec testCase = readOptionalTestCaseSpec(params, "test_case");

    // Capture pre-update state for rollback.
    IModelElement existing = support.findModelElementById(project, elementId);
    ElementSnapshot snapshot =
        existing != null
            ? snapshotManager.captureElementSnapshot(
                existing,
                name != null,
                documentation != null,
                addStereotypes,
                removeStereotypes,
                setTaggedValues,
                removeTaggedValues,
                baseClassifierId != null,
                attr != null || opSpec != null || bpmn != null,
                activity != null,
                stateMachine != null,
                component != null,
                deployment != null,
                requirement != null,
                testCase != null)
            : null;

    ElementDetailsDto updated =
        gateway.updateElement(
            elementId,
            new UpdateElementRequest(
                name,
                documentation,
                addStereotypes,
                removeStereotypes,
                setTaggedValues,
                removeTaggedValues,
                attr,
                opSpec,
                baseClassifierId,
                bpmn,
                activity,
                stateMachine,
                component,
                deployment,
                requirement,
                testCase));

    CompensationAction comp =
        warnings -> {
          if (snapshot == null) {
            warnings.add(
                "Step "
                    + stepIndex
                    + " (update_element): pre-update snapshot unavailable for "
                    + elementId);
            return;
          }
          IModelElement elem = support.findModelElementById(project, elementId);
          if (elem != null) {
            snapshotManager.restoreElementSnapshot(project, elem, snapshot);
          }
          if (snapshot.hasComplexSubObjectUpdate()) {
            warnings.add(
                "Step "
                    + stepIndex
                    + " (update_element): basic element fields restored, but complex"
                    + " attribute/operation/bpmn mutations on "
                    + elementId
                    + " could not be fully reverted");
          }
        };
    return new StepOutcome(null, elementDetailsToSnakeMap(updated), comp);
  }

  private StepOutcome executeAddNodeToDiagram(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    String modelElementId = substituteRef(readRequiredString(params, "model_element_id"), aliases);
    Integer x = readOptionalInteger(params, "x");
    Integer y = readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    String parentDiagramElementId =
        substituteRef(readOptionalString(params, "parent_diagram_element_id"), aliases);
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    NodeDto created =
        gateway.addDiagramNode(
            diagramId,
            new AddDiagramNodeRequest(
                modelElementId, x, y, width, height, parentDiagramElementId, collapsed, blackBox));
    String shapeId = created.getId();

    CompensationAction comp =
        warnings -> {
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            return;
          }
          IDiagramElement shape = support.findDiagramElementById(diagram, shapeId);
          if (shape != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  IDiagramElement parentShape =
                      shape instanceof IShapeUIModel ? ((IShapeUIModel) shape).getParent() : null;
                  if (parentShape != null) {
                    VpParentAttachmentSupport.syncDiagramContainment(
                        parentShape, null, shape.getModelElement());
                  }
                  DiagramWriteDelegate.removeDiagramElementView(diagram, shape);
                  return null;
                });
          }
        };
    return new StepOutcome(shapeId, nodeDtoToSnakeMap(created), comp);
  }

  private StepOutcome executeUpdateDiagramElement(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    String diagramElementId =
        substituteRef(readRequiredString(params, "diagram_element_id"), aliases);
    Integer x = readOptionalInteger(params, "x");
    Integer y = readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    boolean parentChangeRequested = params.containsKey("parent_diagram_element_id");
    String parentDiagramElementId =
        parentChangeRequested
            ? substituteRef(readOptionalString(params, "parent_diagram_element_id"), aliases)
            : null;
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    IDiagramUIModel diagramBefore = project.getDiagramById(diagramId);
    IDiagramElement rawBefore =
        diagramBefore != null
            ? support.findDiagramElementById(diagramBefore, diagramElementId)
            : null;
    ShapeSnapshot snapshot =
        rawBefore instanceof IShapeUIModel
            ? snapshotManager.captureShapeSnapshot(
                (IShapeUIModel) rawBefore,
                x != null || y != null || width != null || height != null,
                parentChangeRequested,
                collapsed != null,
                blackBox != null)
            : null;

    NodeDto updated =
        gateway.updateDiagramElement(
            diagramId,
            diagramElementId,
            new UpdateDiagramElementRequest(
                x,
                y,
                width,
                height,
                parentChangeRequested,
                parentDiagramElementId,
                collapsed,
                blackBox));

    CompensationAction comp =
        warnings -> {
          if (snapshot == null) {
            return;
          }
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            return;
          }
          IDiagramElement raw = support.findDiagramElementById(diagram, diagramElementId);
          if (!(raw instanceof IShapeUIModel)) {
            return;
          }
          snapshotManager.restoreShapeSnapshot(project, (IShapeUIModel) raw, snapshot);
        };
    return new StepOutcome(null, nodeDtoToSnakeMap(updated), comp);
  }

  private StepOutcome executeCreateRelationship(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readOptionalString(params, "diagram_id"), aliases);
    CreateRelationshipRequest req =
        new CreateRelationshipRequest(
            readOptionalString(params, "relationship_type"),
            substituteRef(readRequiredString(params, "from_id"), aliases),
            substituteRef(readRequiredString(params, "to_id"), aliases),
            readOptionalString(params, "name"),
            readOptionalString(params, "documentation"),
            readOptionalStringList(params, "stereotypes"),
            diagramId,
            substituteRef(readOptionalString(params, "from_shape_id"), aliases),
            substituteRef(readOptionalString(params, "to_shape_id"), aliases),
            readOptionalString(params, "message_kind"),
            substituteRef(readOptionalString(params, "operation_id"), aliases),
            readOptionalString(params, "guard"),
            resolveBpmnSpecRefs(readOptionalBpmnSpec(params, "bpmn"), aliases),
            resolveActivitySpecRefs(readOptionalActivitySpec(params, "activity"), aliases),
            readOptionalStateMachineSpec(params, "state_machine"));

    CreatedRelationshipDto created = gateway.createRelationship(req);
    String relId = created.getId();
    String connectorId = created.getConnectorId();

    CompensationAction comp =
        warnings -> {
          if (diagramId != null && connectorId != null) {
            IDiagramUIModel diagram = project.getDiagramById(diagramId);
            if (diagram != null) {
              IDiagramElement connector = support.findDiagramElementById(diagram, connectorId);
              if (connector != null) {
                VpWriteSupport.inTransaction(
                    project,
                    () -> {
                      DiagramWriteDelegate.removeDiagramElementView(diagram, connector);
                      return null;
                    });
              }
            }
          }
          IModelElement rel = support.findModelElementById(project, relId);
          if (rel != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  if (rel instanceof IBPMessageFlow) {
                    IBPMessageFlow flow = (IBPMessageFlow) rel;
                    IBPMessage msg = flow.getMessage();
                    if (msg != null) {
                      flow.setMessage(null);
                      msg.delete();
                    }
                  }
                  ActivityStateWriteDelegate.deleteBehavioralSubElements(rel);
                  rel.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(relId, createdRelationshipToSnakeMap(created), comp);
  }

  private StepOutcome executeCreateCombinedFragment(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    List<String> rawLifelines = readCoveredLifelineIds(params);
    List<String> resolvedLifelines = new ArrayList<>(rawLifelines.size());
    for (String id : rawLifelines) {
      resolvedLifelines.add(substituteRef(id, aliases));
    }

    CreateCombinedFragmentRequest req =
        new CreateCombinedFragmentRequest(
            diagramId,
            readOptionalString(params, "name"),
            readOptionalString(params, "operator"),
            readOptionalOperands(params, "operands"),
            readOptionalInteger(params, "x"),
            readOptionalInteger(params, "y"),
            readOptionalInteger(params, "width"),
            readOptionalInteger(params, "height"),
            resolvedLifelines,
            readOptionalString(params, "documentation"));

    CreatedCombinedFragmentDto created = gateway.createCombinedFragment(req);
    String elementId = created.getElementId();
    String shapeId = created.getShapeId();

    CompensationAction comp =
        warnings -> {
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram != null && shapeId != null && !shapeId.isEmpty()) {
            IDiagramElement shape = support.findDiagramElementById(diagram, shapeId);
            if (shape != null) {
              VpWriteSupport.inTransaction(
                  project,
                  () -> {
                    DiagramWriteDelegate.removeDiagramElementView(diagram, shape);
                    return null;
                  });
            }
          }
          IModelElement fragment = support.findModelElementById(project, elementId);
          if (fragment != null) {
            VpWriteSupport.inTransaction(
                project,
                () -> {
                  fragment.delete();
                  return null;
                });
          }
        };
    return new StepOutcome(elementId, createdCombinedFragmentToSnakeMap(created), comp);
  }

  private StepOutcome executeLinkSubdiagram(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String elementId = substituteRef(readRequiredString(params, "element_id"), aliases);
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);

    SubdiagramLinkDto linked =
        gateway.linkSubdiagram(elementId, new LinkSubdiagramRequest(diagramId));

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("element_id", linked.getElementId());
    payload.put("diagram_id", linked.getDiagramId());
    payload.put("diagram_name", linked.getDiagramName());
    payload.put("diagram_type", linked.getDiagramType());
    payload.put("already_linked", linked.isAlreadyLinked());

    CompensationAction comp =
        linked.isAlreadyLinked()
            ? null
            : warnings -> {
              IModelElement elem = support.findModelElementById(project, elementId);
              IDiagramUIModel diag = project.getDiagramById(diagramId);
              if (elem != null && diag != null) {
                VpWriteSupport.inTransaction(
                    project,
                    () -> {
                      elem.removeSubDiagram(diag);
                      return null;
                    });
              }
            };
    return new StepOutcome(null, payload, comp);
  }

  private StepOutcome executeCreateTraceabilityLink(
      IProject project, Map<String, Object> params, Map<String, String> aliases) {
    String sourceId = substituteRef(readRequiredString(params, "source_id"), aliases);
    String targetId = substituteRef(readRequiredString(params, "target_id"), aliases);
    String kind = readOptionalString(params, "kind");
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");

    CreateTraceabilityLinkResultDto res =
        gateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest(sourceId, targetId, kind, name, documentation));

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("created", res.isCreated());
    payload.put("already_exists", res.isAlreadyExists());
    payload.put("kind", res.getKind());
    payload.put("source_id", res.getSourceId());
    payload.put("target_id", res.getTargetId());
    if (res.getRelationshipId() != null) {
      payload.put("relationship_id", res.getRelationshipId());
    }

    String primaryId =
        TraceabilityService.KIND_TRACE.equals(res.getKind()) ? res.getRelationshipId() : null;

    CompensationAction comp = null;
    if (res.isCreated()) {
      if (TraceabilityService.KIND_TRANSIT.equals(res.getKind())) {
        comp =
            warnings -> {
              IModelElement source = support.findModelElementById(project, sourceId);
              IModelElement target = support.findModelElementById(project, targetId);
              if (source != null && target != null) {
                VpWriteSupport.inTransaction(
                    project,
                    () -> {
                      traceabilityWriteDelegate.removeTransitLink(
                          project, source, target, sourceId, targetId);
                      return null;
                    });
              }
            };
      } else if (res.getRelationshipId() != null) {
        String relId = res.getRelationshipId();
        comp =
            warnings -> {
              IModelElement rel = support.findModelElementById(project, relId);
              if (rel != null) {
                VpWriteSupport.inTransaction(
                    project,
                    () -> {
                      rel.delete();
                      return null;
                    });
              }
            };
      }
    }
    return new StepOutcome(primaryId, payload, comp);
  }

  private StepOutcome executeLayoutDiagram(
      int stepIndex, Map<String, Object> params, Map<String, String> aliases) {
    String diagramId = substituteRef(readRequiredString(params, "diagram_id"), aliases);
    String layoutType = readOptionalString(params, "layout_type");
    String orientation = readOptionalString(params, "orientation");

    DiagramLayoutResultDto res =
        gateway.layoutDiagram(diagramId, new LayoutDiagramRequest(layoutType, orientation));

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("diagram_id", res.getDiagramId());
    payload.put("layout_type", res.getLayoutType());
    if (res.getOrientation() != null) {
      payload.put("orientation", res.getOrientation());
    }
    payload.put("element_count", res.getElementCount());

    CompensationAction comp =
        warnings ->
            warnings.add(
                "Step "
                    + stepIndex
                    + " (layout_diagram): automatic diagram layout on "
                    + diagramId
                    + " could not be reverted");
    return new StepOutcome(null, payload, comp);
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
