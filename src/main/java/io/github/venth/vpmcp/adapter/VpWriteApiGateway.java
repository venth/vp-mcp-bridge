package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.LayoutOption$DirectedTree;
import com.vp.plugin.diagram.LayoutOption$Hierarchical;
import com.vp.plugin.diagram.LayoutOption$Orientation;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeCreate;
import com.vp.plugin.model.IActionTypeDestroy;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPAdHocSubProcess;
import com.vp.plugin.model.IBPCallActivity;
import com.vp.plugin.model.IBPCancelTrigger;
import com.vp.plugin.model.IBPCompensationTrigger;
import com.vp.plugin.model.IBPEndEvent;
import com.vp.plugin.model.IBPErrorTrigger;
import com.vp.plugin.model.IBPEscalationTrigger;
import com.vp.plugin.model.IBPGateway;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPLane;
import com.vp.plugin.model.IBPLinkTrigger;
import com.vp.plugin.model.IBPLoopMultiInstance;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPMessageTrigger;
import com.vp.plugin.model.IBPMultipleTrigger;
import com.vp.plugin.model.IBPParallelMultipleTrigger;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPRuleTrigger;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPSignalTrigger;
import com.vp.plugin.model.IBPStartEvent;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IBPTask;
import com.vp.plugin.model.IBPTimerTrigger;
import com.vp.plugin.model.IBPTransaction;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IDataType;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IInterface;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenBaseModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import com.vp.plugin.model.IUseCase;
import com.vp.plugin.model.factory.IModelElementFactory;
import com.vp.plugin.model.property.IModelProperty;
import com.vp.plugin.model.property.ITransitProperty;
import io.github.venth.vpmcp.adapter.write.VpElementInstantiator;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactory;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactoryBridge;
import io.github.venth.vpmcp.adapter.write.VpParentAttachmentSupport;
import io.github.venth.vpmcp.adapter.write.VpWriteDtoAssembler;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport.DiagramViewImpact;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandDto;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.domain.ProjectSaveResultDto;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class VpWriteApiGateway implements VpWriteGateway {

  static final int MAX_NAME_LENGTH = VpWriteSupport.MAX_NAME_LENGTH;
  static final int MAX_DOCUMENTATION_LENGTH = VpWriteSupport.MAX_DOCUMENTATION_LENGTH;
  private static final int AUTO_PLACE_PADDING = 40;
  private static final int DEFAULT_NODE_WIDTH = 140;
  private static final int DEFAULT_NODE_HEIGHT = 60;
  private static final int DEFAULT_COMBINED_FRAGMENT_Y = 120;
  private static final int DEFAULT_COMBINED_FRAGMENT_WIDTH = 360;
  private static final int COMBINED_FRAGMENT_HEADER_HEIGHT = 28;
  private static final int DEFAULT_OPERAND_HEIGHT = 70;

  static final Set<String> ACTIVITY_PARTITION_CONTAINABLE_TYPES =
      VpElementInstantiator.ACTIVITY_PARTITION_CONTAINABLE_TYPES;

  static final Set<String> ALLOWED_RELATIONSHIP_TYPES =
      VpElementInstantiator.ALLOWED_RELATIONSHIP_TYPES;

  private static final Map<String, String> DIAGRAM_TYPE_MAP =
      Map.ofEntries(
          Map.entry("ClassDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM),
          Map.entry("InteractionDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM),
          Map.entry("UseCaseDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_USE_CASE_DIAGRAM),
          Map.entry("ComponentDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_COMPONENT_DIAGRAM),
          Map.entry("ActivityDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM),
          Map.entry("StateDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_STATE_DIAGRAM),
          Map.entry("DeploymentDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_DEPLOYMENT_DIAGRAM),
          Map.entry("PackageDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_PACKAGE_DIAGRAM),
          Map.entry(
              "CompositeStructureDiagram",
              IDiagramTypeConstants.DIAGRAM_TYPE_COMPOSITE_STRUCTURE_DIAGRAM),
          Map.entry(
              "CommunicationDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_COMMUNICATION_DIAGRAM),
          Map.entry("TimingDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_TIMING_DIAGRAM),
          Map.entry(
              "BusinessProcessDiagram",
              IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM),
          Map.entry("ERDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_ER_DIAGRAM),
          Map.entry("RequirementDiagram", IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM));

  private final EdtExecutor edtExecutor;
  private final Supplier<ProjectManager> projectManagerSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final Supplier<? extends VpModelElementFactory> modelElementFactorySupplier;
  private final TextSanitizer textSanitizer;
  private final ModelLabelResolver modelLabelResolver;
  private final SemanticDetailExtractor semanticDetailExtractor;
  private final BpmnDetailExtractor bpmnDetailExtractor;
  private final ActivityDetailExtractor activityDetailExtractor;
  private final StateMachineDetailExtractor stateMachineDetailExtractor;
  private final ComponentDetailExtractor componentDetailExtractor;
  private final DeploymentDetailExtractor deploymentDetailExtractor;
  private final RequirementDetailExtractor requirementDetailExtractor;
  private final TraceabilityService traceabilityService;
  private final VpWriteSupport support;
  private final VpWriteDtoAssembler dtoAssembler;
  private final BatchMutationExecutor batchMutationExecutor;

  public VpWriteApiGateway() {
    this(
        new EdtExecutor(),
        () -> {
          ApplicationManager appManager = ApplicationManager.instance();
          return appManager != null ? appManager.getProjectManager() : null;
        },
        () -> {
          ApplicationManager appManager = ApplicationManager.instance();
          return appManager != null ? appManager.getDiagramManager() : null;
        },
        () -> VpModelElementFactoryBridge.wrap(IModelElementFactory.instance()),
        new TextSanitizer());
  }

  VpWriteApiGateway(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      Supplier<? extends VpModelElementFactory> modelElementFactorySupplier,
      TextSanitizer textSanitizer) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectManagerSupplier =
        Objects.requireNonNull(projectManagerSupplier, "projectManagerSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
    this.modelElementFactorySupplier =
        Objects.requireNonNull(
            modelElementFactorySupplier, "modelElementFactorySupplier must not be null");
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
    this.modelLabelResolver = new ModelLabelResolver();
    this.semanticDetailExtractor = new SemanticDetailExtractor(this.textSanitizer);
    this.bpmnDetailExtractor = new BpmnDetailExtractor(this.textSanitizer);
    this.activityDetailExtractor = new ActivityDetailExtractor(this.textSanitizer);
    this.stateMachineDetailExtractor = new StateMachineDetailExtractor(this.textSanitizer);
    this.componentDetailExtractor = new ComponentDetailExtractor(this.textSanitizer);
    this.deploymentDetailExtractor = new DeploymentDetailExtractor(this.textSanitizer);
    this.requirementDetailExtractor = new RequirementDetailExtractor(this.textSanitizer);
    this.traceabilityService = new TraceabilityService(this.textSanitizer, this.modelLabelResolver);
    this.support = new VpWriteSupport(this.textSanitizer);
    this.dtoAssembler =
        new VpWriteDtoAssembler(
            this.support,
            this.modelLabelResolver,
            this.semanticDetailExtractor,
            this.bpmnDetailExtractor,
            this.activityDetailExtractor,
            this.stateMachineDetailExtractor,
            this.componentDetailExtractor,
            this.deploymentDetailExtractor,
            this.requirementDetailExtractor);
    this.batchMutationExecutor = new BatchMutationExecutor(this);
  }

  @Override
  public BatchMutateResultDto batchMutate(BatchMutateRequest request) {
    return batchMutationExecutor.execute(request);
  }

  <T> T supplyOnEdt(Supplier<T> supplier) {
    return edtExecutor.supply(supplier);
  }

  @Override
  public ProjectSaveResultDto saveProject() {
    return edtExecutor.supply(
        () -> {
          ProjectManager projectManager = projectManagerSupplier.get();
          IProject project = projectManager != null ? projectManager.getProject() : null;
          if (project == null) {
            throw new VpConflictException("No active Visual Paradigm project is open");
          }
          File projectFile = project.getProjectFile();
          if (projectFile == null) {
            throw new VpConflictException(
                "Active project has no backing .vpp file; in-place save requires an existing"
                    + " project file");
          }
          boolean wasDirty = project.isModified();
          String projectName = sanitizePlain(project.getName());
          boolean saved = projectManager.saveProject();
          boolean dirtyAfter = project.isModified();
          return new ProjectSaveResultDto(saved, wasDirty, dirtyAfter, projectName);
        });
  }

  @Override
  public CreateTraceabilityLinkResultDto createTraceabilityLink(
      CreateTraceabilityLinkRequest request) {
    if (request == null) {
      throw new VpValidationException("Create traceability link request must not be null");
    }
    VpWriteSupport.requireValidId(request.getSourceId(), "source_id");
    VpWriteSupport.requireValidId(request.getTargetId(), "target_id");
    String sourceId = request.getSourceId().trim();
    String targetId = request.getTargetId().trim();
    if (sourceId.equals(targetId)) {
      throw new VpValidationException(
          "Self-referencing traceability links are not allowed (source_id == target_id)");
    }
    String kind = TraceabilityService.normalizeLinkKind(request.getKind());
    if (TraceabilityService.KIND_TRANSIT.equals(kind)) {
      if (request.getName() != null && !request.getName().isEmpty()) {
        throw new VpValidationException(
            "name is not supported for 'transit' links (VP Model Transitor does not support link"
                + " names)");
      }
      if (request.getDocumentation() != null && !request.getDocumentation().isEmpty()) {
        throw new VpValidationException(
            "documentation is not supported for 'transit' links (VP Model Transitor does not"
                + " support link documentation)");
      }
    } else {
      validateOptionalName(request.getName());
      validateOptionalDocumentation(request.getDocumentation());
    }

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IModelElement source = findModelElementById(project, sourceId);
          if (source == null) {
            throw new VpNotFoundException("Source element not found: " + sourceId);
          }
          IModelElement target = findModelElementById(project, targetId);
          if (target == null) {
            throw new VpNotFoundException("Target element not found: " + targetId);
          }

          if (TraceabilityService.KIND_TRANSIT.equals(kind)) {
            if (hasTransitLink(project, source, target, sourceId, targetId)) {
              return new CreateTraceabilityLinkResultDto(
                  false, true, kind, sourceId, targetId, null);
            }
            return inTransaction(
                project,
                () -> {
                  addTransitLink(project, source, target, sourceId, targetId);
                  return new CreateTraceabilityLinkResultDto(
                      true, false, kind, sourceId, targetId, null);
                });
          }

          if (source instanceof INoChildrenNoRelationshipBaseModelElement) {
            throw new VpConflictException(
                "Source element cannot participate in trace relationships: "
                    + sanitizePlain(source.getModelType()));
          }
          if (target instanceof INoChildrenNoRelationshipBaseModelElement) {
            throw new VpConflictException(
                "Target element cannot participate in trace relationships: "
                    + sanitizePlain(target.getModelType()));
          }

          String wantedName = request.getName() != null ? request.getName().trim() : "";
          ISimpleRelationship existing =
              findExistingTraceRelationship(source, targetId, wantedName);
          if (existing != null) {
            return new CreateTraceabilityLinkResultDto(
                false, true, kind, sourceId, targetId, sanitizePlain(existing.getId()));
          }

          VpModelElementFactory factory = requireModelElementFactory();
          return inTransaction(
              project,
              () -> {
                IDependency dep = factory.createDependency();
                support.attachRelationshipEndpoints(
                    dep, "Dependency", source, target, sourceId, targetId);
                if (!dep.hasStereotype(TraceabilityService.TRACE_STEREOTYPE)) {
                  dep.addStereotype(TraceabilityService.TRACE_STEREOTYPE);
                }
                if (!wantedName.isEmpty()) {
                  dep.setName(wantedName);
                }
                if (request.getDocumentation() != null) {
                  dep.setDocumentation(request.getDocumentation());
                  dep.setHTMLDocumentation("");
                }
                return new CreateTraceabilityLinkResultDto(
                    true, false, kind, sourceId, targetId, sanitizePlain(dep.getId()));
              });
        });
  }

  @Override
  public DeleteTraceabilityLinkResultDto deleteTraceabilityLink(
      DeleteTraceabilityLinkRequest request) {
    if (request == null) {
      throw new VpValidationException("Delete traceability link request must not be null");
    }
    VpWriteSupport.requireValidId(request.getSourceId(), "source_id");
    VpWriteSupport.requireValidId(request.getTargetId(), "target_id");
    String sourceId = request.getSourceId().trim();
    String targetId = request.getTargetId().trim();
    String kind = TraceabilityService.normalizeLinkKind(request.getKind());
    String relationshipId =
        request.getRelationshipId() != null && !request.getRelationshipId().isBlank()
            ? request.getRelationshipId().trim()
            : null;

    if (TraceabilityService.KIND_TRANSIT.equals(kind) && relationshipId != null) {
      throw new VpValidationException("relationship_id is not supported for 'transit' links");
    }
    if (relationshipId != null) {
      VpWriteSupport.requireValidId(relationshipId, "relationship_id");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IModelElement source = findModelElementById(project, sourceId);
          if (source == null) {
            throw new VpNotFoundException("Source element not found: " + sourceId);
          }
          IModelElement target = findModelElementById(project, targetId);
          if (target == null) {
            throw new VpNotFoundException("Target element not found: " + targetId);
          }

          if (TraceabilityService.KIND_TRANSIT.equals(kind)) {
            if (!hasTransitLink(project, source, target, sourceId, targetId)) {
              throw new VpNotFoundException(
                  "No transit link found from " + sourceId + " to " + targetId);
            }
            return inTransaction(
                project,
                () -> {
                  removeTransitLink(project, source, target, sourceId, targetId);
                  return new DeleteTraceabilityLinkResultDto(true, kind, sourceId, targetId, null);
                });
          }

          List<ISimpleRelationship> matches = findMatchingTraceRelationships(source, targetId);
          ISimpleRelationship toDelete;
          if (relationshipId != null) {
            toDelete = null;
            for (ISimpleRelationship rel : matches) {
              if (relationshipId.equals(sanitizePlain(rel.getId()))) {
                toDelete = rel;
                break;
              }
            }
            if (toDelete == null) {
              throw new VpNotFoundException(
                  "No trace link found with relationship_id="
                      + relationshipId
                      + " from "
                      + sourceId
                      + " to "
                      + targetId);
            }
          } else {
            if (matches.isEmpty()) {
              throw new VpNotFoundException(
                  "No trace link found from " + sourceId + " to " + targetId);
            }
            if (matches.size() > 1) {
              List<String> ids = new ArrayList<>(matches.size());
              for (ISimpleRelationship rel : matches) {
                ids.add(sanitizePlain(rel.getId()));
              }
              throw new VpConflictException(
                  "Multiple trace links exist from "
                      + sourceId
                      + " to "
                      + targetId
                      + " ("
                      + String.join(", ", ids)
                      + "); specify relationship_id to disambiguate");
            }
            toDelete = matches.get(0);
          }

          String deletedId = sanitizePlain(toDelete.getId());
          ISimpleRelationship finalToDelete = toDelete;
          return inTransaction(
              project,
              () -> {
                finalToDelete.delete();
                return new DeleteTraceabilityLinkResultDto(
                    true, kind, sourceId, targetId, deletedId);
              });
        });
  }

  private boolean hasTransitLink(
      IProject project,
      IModelElement source,
      IModelElement target,
      String sourceId,
      String targetId) {
    for (IModelElement neighbor :
        traceabilityService.resolveTransitNeighbors(
            project, source, TraceabilityService.PROP_TRANSIT_TO)) {
      if (targetId.equals(sanitizePlain(neighbor.getId()))) {
        return true;
      }
    }
    for (IModelElement neighbor :
        traceabilityService.resolveTransitNeighbors(
            project, target, TraceabilityService.PROP_TRANSIT_FROM)) {
      if (sourceId.equals(sanitizePlain(neighbor.getId()))) {
        return true;
      }
    }
    return false;
  }

  private void addTransitLink(
      IProject project,
      IModelElement source,
      IModelElement target,
      String sourceId,
      String targetId) {
    IModelProperty toProp = source.getModelPropertyByName(TraceabilityService.PROP_TRANSIT_TO);
    IModelProperty fromProp = target.getModelPropertyByName(TraceabilityService.PROP_TRANSIT_FROM);
    boolean mutatedViaProperty = false;
    if (toProp instanceof ITransitProperty) {
      ((ITransitProperty) toProp).addValue(target);
      mutatedViaProperty = true;
    }
    if (fromProp instanceof ITransitProperty) {
      boolean alreadyPresent = false;
      for (IModelElement existing :
          traceabilityService.resolveTransitNeighbors(
              project, target, TraceabilityService.PROP_TRANSIT_FROM)) {
        if (sourceId.equals(sanitizePlain(existing.getId()))) {
          alreadyPresent = true;
          break;
        }
      }
      if (!alreadyPresent) {
        ((ITransitProperty) fromProp).addValue(source);
      }
      mutatedViaProperty = true;
    }
    if (mutatedViaProperty) {
      return;
    }

    boolean mutatedViaString =
        updateRawTransitString(source, false, targetId, true)
            | updateRawTransitString(target, true, sourceId, true);
    if (!mutatedViaString) {
      throw new VpConflictException(
          "Elements do not support Model Transitor properties: "
              + sanitizePlain(source.getModelType())
              + " -> "
              + sanitizePlain(target.getModelType()));
    }
  }

  void removeTransitLink(
      IProject project,
      IModelElement source,
      IModelElement target,
      String sourceId,
      String targetId) {
    IModelProperty toProp = source.getModelPropertyByName(TraceabilityService.PROP_TRANSIT_TO);
    IModelProperty fromProp = target.getModelPropertyByName(TraceabilityService.PROP_TRANSIT_FROM);
    boolean mutatedViaProperty = false;
    if (toProp instanceof ITransitProperty) {
      ((ITransitProperty) toProp).removeValue(target);
      mutatedViaProperty = true;
    }
    if (fromProp instanceof ITransitProperty) {
      boolean stillPresent = false;
      for (IModelElement existing :
          traceabilityService.resolveTransitNeighbors(
              project, target, TraceabilityService.PROP_TRANSIT_FROM)) {
        if (sourceId.equals(sanitizePlain(existing.getId()))) {
          stillPresent = true;
          break;
        }
      }
      if (stillPresent) {
        ((ITransitProperty) fromProp).removeValue(source);
      }
      mutatedViaProperty = true;
    }
    if (mutatedViaProperty) {
      return;
    }

    updateRawTransitString(source, false, targetId, false);
    updateRawTransitString(target, true, sourceId, false);
  }

  private boolean updateRawTransitString(
      IModelElement element, boolean isFrom, String otherId, boolean add) {
    String current =
        TraceabilityService.readRawTransitString(
            element,
            isFrom ? TraceabilityService.PROP_TRANSIT_FROM : TraceabilityService.PROP_TRANSIT_TO);
    List<String> ids = new ArrayList<>();
    if (current != null && !current.isBlank()) {
      for (String raw : current.split("[,;]")) {
        String trimmed = sanitizePlain(raw).trim();
        if (!trimmed.isEmpty() && !ids.contains(trimmed)) {
          ids.add(trimmed);
        }
      }
    }
    if (add) {
      if (!ids.contains(otherId)) {
        ids.add(otherId);
      }
    } else {
      ids.remove(otherId);
    }
    String updated = String.join(",", ids);
    if (element instanceof IHasChildrenBaseModelElement) {
      IHasChildrenBaseModelElement elem = (IHasChildrenBaseModelElement) element;
      if (isFrom) {
        elem.setTransitFrom(updated);
      } else {
        elem.setTransitTo(updated);
      }
      return true;
    }
    if (element instanceof INoChildrenBaseModelElement) {
      INoChildrenBaseModelElement elem = (INoChildrenBaseModelElement) element;
      if (isFrom) {
        elem.setTransitFrom(updated);
      } else {
        elem.setTransitTo(updated);
      }
      return true;
    }
    if (element instanceof INoChildrenNoRelationshipBaseModelElement) {
      INoChildrenNoRelationshipBaseModelElement elem =
          (INoChildrenNoRelationshipBaseModelElement) element;
      if (isFrom) {
        elem.setTransitFrom(updated);
      } else {
        elem.setTransitTo(updated);
      }
      return true;
    }
    return false;
  }

  private List<ISimpleRelationship> findMatchingTraceRelationships(
      IModelElement source, String targetId) {
    ISimpleRelationship[] outgoing = source.toFromRelationshipArray();
    if (outgoing == null || outgoing.length == 0) {
      return List.of();
    }
    List<ISimpleRelationship> matches = new ArrayList<>();
    for (ISimpleRelationship rel : outgoing) {
      if (!traceabilityService.isTraceRelationship(rel)) {
        continue;
      }
      IModelElement to = rel.getTo();
      if (to != null && targetId.equals(sanitizePlain(to.getId()))) {
        matches.add(rel);
      }
    }
    return matches;
  }

  private ISimpleRelationship findExistingTraceRelationship(
      IModelElement source, String targetId, String wantedName) {
    for (ISimpleRelationship rel : findMatchingTraceRelationships(source, targetId)) {
      String existingName = sanitizePlain(rel.getName()).trim();
      if (wantedName.equals(existingName)) {
        return rel;
      }
    }
    return null;
  }

  @Override
  public ElementDetailsDto updateElement(String elementId, UpdateElementRequest request) {
    VpWriteSupport.requireValidId(elementId, "elementId");
    if (request == null || !request.hasAnyMutation()) {
      throw new VpValidationException("At least one field must be provided for update");
    }
    validateOptionalName(request.getName());
    validateOptionalDocumentation(request.getDocumentation());
    validateNonBlankList(request.getAddStereotypes(), "addStereotypes");
    validateNonBlankList(request.getRemoveStereotypes(), "removeStereotypes");
    validateTaggedValues(request.getSetTaggedValues());
    validateNonBlankList(request.getRemoveTaggedValues(), "removeTaggedValues");
    validateAttributeSpec(request.getAttribute());
    validateOperationSpec(request.getOperation());
    validateBaseClassifierId(request.getBaseClassifierId(), true);
    validateBpmnSpecEnums(request.getBpmn());
    validateStateMachineSpecEnums(request.getStateMachine());
    validateComponentSpecBasic(request.getComponent());
    validateDeploymentSpecBasic(request.getDeployment());
    validateRequirementSpecBasic(request.getRequirement());
    validateTestCaseSpecBasic(request.getTestCase());

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IModelElement element = findModelElementById(project, elementId);
          if (element == null) {
            throw new VpNotFoundException("Element not found: " + elementId);
          }

          if (request.getAttribute() != null && !(element instanceof IAttribute)) {
            throw new VpValidationException(
                "attribute payload is only valid for Attribute elements, got: "
                    + sanitizePlain(element.getModelType()));
          }
          if (request.getOperation() != null && !(element instanceof IOperation)) {
            throw new VpValidationException(
                "operation payload is only valid for Operation elements, got: "
                    + sanitizePlain(element.getModelType()));
          }
          if (request.getBaseClassifierId() != null && !(element instanceof IInteractionLifeLine)) {
            throw new VpValidationException(
                "baseClassifierId is only valid for InteractionLifeLine elements, got: "
                    + sanitizePlain(element.getModelType()));
          }
          if (request.getBpmn() != null) {
            validateBpmnSpecForTargetElement(request.getBpmn(), element);
          }
          if (request.getActivity() != null) {
            validateActivitySpecForTargetElement(request.getActivity(), element, true);
          }
          if (request.getStateMachine() != null) {
            validateStateMachineSpecForTargetElement(request.getStateMachine(), element);
          }
          if (request.getComponent() != null) {
            validateComponentSpecForTargetElement(request.getComponent(), element);
          }
          if (request.getDeployment() != null) {
            validateDeploymentSpecForTargetElement(request.getDeployment(), element);
          }
          if (request.getRequirement() != null) {
            validateRequirementSpecForTargetElement(request.getRequirement(), element);
          }
          if (request.getTestCase() != null) {
            validateTestCaseSpecForTargetElement(request.getTestCase(), element);
          }

          IModelElement resolvedAttrType =
              resolveOptionalTypeElement(project, request.getAttribute(), "attribute.typeId");
          IModelElement resolvedOpReturnType =
              resolveOptionalReturnTypeElement(
                  project, request.getOperation(), "operation.returnTypeId");
          List<IModelElement> resolvedParamTypes =
              resolveParameterTypeElements(project, request.getOperation());
          IModelElement resolvedBaseClassifier =
              resolveOptionalBaseClassifier(project, request.getBaseClassifierId());
          IModelElement resolvedAttachedHost =
              resolveOptionalAttachedHost(project, request.getBpmn());
          IModelElement resolvedRepresents =
              resolveOptionalRepresentsElement(project, request.getActivity());
          IModelElement resolvedPortType =
              resolveOptionalPortTypeElement(project, request.getComponent());

          VpModelElementFactory factory =
              needsFactoryForUpdate(request) ? requireModelElementFactory() : null;

          return inTransaction(
              project,
              () -> {
                if (request.getName() != null) {
                  element.setName(request.getName());
                }
                if (request.getDocumentation() != null) {
                  element.setDocumentation(request.getDocumentation());
                  element.setHTMLDocumentation("");
                }
                for (String stereotype : request.getAddStereotypes()) {
                  if (!element.hasStereotype(stereotype)) {
                    element.addStereotype(stereotype);
                  }
                }
                for (String stereotype : request.getRemoveStereotypes()) {
                  if (element.hasStereotype(stereotype)) {
                    element.removeStereotype(stereotype);
                  }
                }
                if (!request.getSetTaggedValues().isEmpty()) {
                  ITaggedValueContainer container = element.getTaggedValues();
                  if (container == null) {
                    container = factory.createTaggedValueContainer();
                    element.setTaggedValues(container);
                  }
                  for (Map.Entry<String, String> entry : request.getSetTaggedValues().entrySet()) {
                    ITaggedValue tv = container.getTaggedValueByName(entry.getKey());
                    if (tv == null) {
                      tv = container.createTaggedValue();
                      tv.setName(entry.getKey());
                    }
                    tv.setType(ITaggedValue.TYPE_STRING);
                    tv.setValue(entry.getValue());
                  }
                }
                if (!request.getRemoveTaggedValues().isEmpty()) {
                  ITaggedValueContainer container = element.getTaggedValues();
                  if (container != null) {
                    for (String tagName : request.getRemoveTaggedValues()) {
                      ITaggedValue tv = container.getTaggedValueByName(tagName);
                      if (tv != null) {
                        container.removeTaggedValue(tv);
                      }
                    }
                  }
                }
                if (request.getAttribute() != null) {
                  applyAttributeSpec(
                      (IAttribute) element, request.getAttribute(), resolvedAttrType);
                }
                if (request.getOperation() != null) {
                  applyOperationSpec(
                      (IOperation) element,
                      request.getOperation(),
                      resolvedOpReturnType,
                      resolvedParamTypes,
                      factory);
                }
                if (request.getBaseClassifierId() != null) {
                  applyBaseClassifier(
                      (IInteractionLifeLine) element,
                      request.getBaseClassifierId(),
                      resolvedBaseClassifier);
                }
                if (request.getBpmn() != null) {
                  applyBpmnSpec(element, request.getBpmn(), factory, resolvedAttachedHost);
                }
                if (request.getActivity() != null) {
                  applyActivitySpec(element, request.getActivity(), resolvedRepresents, factory);
                }
                if (request.getStateMachine() != null) {
                  applyStateMachineSpec(element, request.getStateMachine(), factory);
                }
                if (request.getComponent() != null) {
                  applyComponentSpec(element, request.getComponent(), resolvedPortType);
                }
                if (request.getDeployment() != null) {
                  applyDeploymentSpec(element, request.getDeployment());
                }
                if (request.getRequirement() != null) {
                  applyRequirementSpec((IRequirement) element, request.getRequirement());
                }
                if (request.getTestCase() != null) {
                  applyTestCaseSpec((ITestCase) element, request.getTestCase(), factory);
                }
                return dtoAssembler.buildElementDetails(project, element, true);
              });
        });
  }

  @Override
  public ElementDetailsDto createElement(CreateElementRequest request) {
    if (request == null) {
      throw new VpValidationException("Create element request must not be null");
    }
    String normalizedType = normalizeElementType(request.getModelType());
    validateOptionalName(request.getName());
    validateOptionalDocumentation(request.getDocumentation());
    validateNonBlankList(request.getStereotypes(), "stereotypes");
    validateAttributeSpec(request.getAttribute());
    validateOperationSpec(request.getOperation());
    validateBaseClassifierId(request.getBaseClassifierId(), false);
    validateBpmnSpecForModelType(request.getBpmn(), normalizedType);
    validateActivitySpecForModelType(request.getActivity(), normalizedType);
    validateStateMachineSpecForModelType(request.getStateMachine(), normalizedType);
    validateComponentSpecForModelType(request.getComponent(), normalizedType);
    validateDeploymentSpecForModelType(request.getDeployment(), normalizedType);
    validateRequirementSpecForModelType(request.getRequirement(), normalizedType);
    validateTestCaseSpecForModelType(request.getTestCase(), normalizedType);

    if (request.getAttribute() != null && !"Attribute".equals(normalizedType)) {
      throw new VpValidationException(
          "attribute payload is only valid when modelType is Attribute");
    }
    if (request.getOperation() != null && !"Operation".equals(normalizedType)) {
      throw new VpValidationException(
          "operation payload is only valid when modelType is Operation");
    }
    if (request.getBaseClassifierId() != null && !"InteractionLifeLine".equals(normalizedType)) {
      throw new VpValidationException(
          "baseClassifierId is only valid when modelType is InteractionLifeLine");
    }

    boolean requiresUmlTypedParent =
        "Attribute".equals(normalizedType) || "Operation".equals(normalizedType);
    boolean isBpmnLane = "BPLane".equals(normalizedType);
    boolean isBpmnFlowNode =
        "BPTask".equals(normalizedType)
            || "BPSubProcess".equals(normalizedType)
            || "BPStartEvent".equals(normalizedType)
            || "BPIntermediateEvent".equals(normalizedType)
            || "BPEndEvent".equals(normalizedType)
            || "BPGateway".equals(normalizedType);
    String parentId = VpWriteSupport.normalizeOptionalId(request.getParentId(), "parentId");
    String attachedToId = request.getBpmn() != null ? request.getBpmn().getAttachedToId() : null;
    if ("BPIntermediateEvent".equals(normalizedType)
        && parentId != null
        && attachedToId != null
        && !parentId.equals(attachedToId)) {
      throw new VpValidationException(
          "parentId and bpmn.attachedToId must not specify different elements");
    }
    if ((requiresUmlTypedParent || isBpmnLane) && parentId == null) {
      throw new VpValidationException("parentId is required for " + normalizedType);
    }

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IModelElement resolvedAttachedHost =
              resolveOptionalAttachedHost(project, request.getBpmn());
          IModelElement parent = null;
          if (parentId != null && resolvedAttachedHost == null) {
            parent = findModelElementById(project, parentId);
            if (parent == null) {
              throw new VpNotFoundException("Parent element not found: " + parentId);
            }
            VpParentAttachmentSupport.validateParentForCreate(
                parent,
                normalizedType,
                requiresUmlTypedParent,
                isBpmnLane,
                isBpmnFlowNode,
                support);
          }

          IModelElement resolvedAttrType =
              resolveOptionalTypeElement(project, request.getAttribute(), "attribute.typeId");
          IModelElement resolvedOpReturnType =
              resolveOptionalReturnTypeElement(
                  project, request.getOperation(), "operation.returnTypeId");
          List<IModelElement> resolvedParamTypes =
              resolveParameterTypeElements(project, request.getOperation());
          IModelElement resolvedBaseClassifier =
              resolveOptionalBaseClassifier(project, request.getBaseClassifierId());
          IModelElement resolvedRepresents =
              resolveOptionalRepresentsElement(project, request.getActivity());
          IModelElement resolvedPortType =
              resolveOptionalPortTypeElement(project, request.getComponent());

          VpModelElementFactory factory = requireModelElementFactory();
          IModelElement resolvedParent = parent;
          return inTransaction(
              project,
              () -> {
                IModelElement created =
                    VpElementInstantiator.instantiateElement(factory, normalizedType);
                if (request.getName() != null) {
                  created.setName(request.getName());
                }
                if (request.getDocumentation() != null) {
                  created.setDocumentation(request.getDocumentation());
                  created.setHTMLDocumentation("");
                }
                for (String stereotype : request.getStereotypes()) {
                  if (!created.hasStereotype(stereotype)) {
                    created.addStereotype(stereotype);
                  }
                }
                if ("Interface".equals(normalizedType) && !created.hasStereotype("Interface")) {
                  created.addStereotype("Interface");
                }
                if (resolvedAttachedHost != null && created instanceof IBPIntermediateEvent) {
                  attachBoundaryEventToHost((IBPIntermediateEvent) created, resolvedAttachedHost);
                } else if (resolvedParent != null) {
                  VpParentAttachmentSupport.attachToParent(resolvedParent, created, normalizedType);
                }
                if (request.getAttribute() != null) {
                  applyAttributeSpec(
                      (IAttribute) created, request.getAttribute(), resolvedAttrType);
                }
                if (request.getOperation() != null) {
                  applyOperationSpec(
                      (IOperation) created,
                      request.getOperation(),
                      resolvedOpReturnType,
                      resolvedParamTypes,
                      factory);
                }
                if (request.getBaseClassifierId() != null) {
                  applyBaseClassifier(
                      (IInteractionLifeLine) created,
                      request.getBaseClassifierId(),
                      resolvedBaseClassifier);
                }
                if (request.getBpmn() != null) {
                  applyBpmnSpec(created, request.getBpmn(), factory, null);
                }
                if (request.getActivity() != null) {
                  applyActivitySpec(created, request.getActivity(), resolvedRepresents, factory);
                }
                if (request.getStateMachine() != null) {
                  applyStateMachineSpec(created, request.getStateMachine(), factory);
                }
                if (request.getComponent() != null) {
                  applyComponentSpec(created, request.getComponent(), resolvedPortType);
                }
                if (request.getDeployment() != null) {
                  applyDeploymentSpec(created, request.getDeployment());
                }
                if (request.getRequirement() != null) {
                  applyRequirementSpec((IRequirement) created, request.getRequirement());
                }
                if (request.getTestCase() != null) {
                  applyTestCaseSpec((ITestCase) created, request.getTestCase(), factory);
                }
                return dtoAssembler.buildElementDetails(project, created, false);
              });
        });
  }

  @Override
  public NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    if (request == null) {
      throw new VpValidationException("Add diagram node request must not be null");
    }
    VpWriteSupport.requireValidId(request.getModelElementId(), "modelElementId");
    if (request.getWidth() != null && request.getWidth() <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (request.getHeight() != null && request.getHeight() <= 0) {
      throw new VpValidationException("height must be positive");
    }
    String parentDiagramElementId =
        VpWriteSupport.normalizeOptionalId(
            request.getParentDiagramElementId(), "parentDiagramElementId");

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          DiagramManager diagramManager = requireDiagramManager();

          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }
          IModelElement modelElement = findModelElementById(project, request.getModelElementId());
          if (modelElement == null) {
            throw new VpNotFoundException("Element not found: " + request.getModelElementId());
          }
          if (request.getCollapsed() != null && !(modelElement instanceof IBPSubProcess)) {
            throw new VpValidationException(
                "collapsed is only valid for BPSubProcess shapes, got: "
                    + sanitizePlain(modelElement.getModelType()));
          }
          if (request.getBlackBox() != null && !(modelElement instanceof IBPPool)) {
            throw new VpValidationException(
                "blackBox is only valid for BPPool shapes, got: "
                    + sanitizePlain(modelElement.getModelType()));
          }

          IShapeUIModel parentShape = null;
          if (parentDiagramElementId != null) {
            IDiagramElement rawParent = findDiagramElementById(diagram, parentDiagramElementId);
            if (rawParent == null) {
              throw new VpNotFoundException(
                  "Parent diagram element not found: " + parentDiagramElementId);
            }
            if (!(rawParent instanceof IShapeUIModel)) {
              throw new VpValidationException(
                  "parentDiagramElementId must reference a container shape diagram element");
            }
            parentShape = (IShapeUIModel) rawParent;
          }

          int autoX = computeAutoPlaceX(diagram);
          int autoY = AUTO_PLACE_PADDING;
          IShapeUIModel resolvedParentShape = parentShape;

          return inTransaction(
              project,
              () -> {
                IDiagramElement shape =
                    VpElementInstantiator.createShapeForModelElement(
                        diagramManager, diagram, modelElement);
                if (shape == null) {
                  throw new VpConflictException(
                      "Unable to place element "
                          + request.getModelElementId()
                          + " on diagram "
                          + diagramId);
                }
                if (request.getCollapsed() != null && !(shape instanceof IBPSubProcessUIModel)) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "collapsed is only valid for BPSubProcess shapes, got: "
                          + sanitizePlain(shape.getShapeType()));
                }
                if (request.getBlackBox() != null && !(shape instanceof IBPPoolUIModel)) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "blackBox is only valid for BPPool shapes, got: "
                          + sanitizePlain(shape.getShapeType()));
                }
                if (resolvedParentShape != null && !(shape instanceof IShapeUIModel)) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "Only shape diagram elements can be placed inside a container shape");
                }
                if (resolvedParentShape != null
                    && modelElement instanceof IRequirement
                    && resolvedParentShape.getModelElement() instanceof IUseCase) {
                  shape.deleteViewOnly();
                  throw new VpValidationException(
                      "Requirement parent cannot be a UseCase; use an RQRefine relationship"
                          + " (UseCase -> Requirement) instead");
                }

                int finalX = request.getX() != null ? request.getX() : autoX;
                int finalY = request.getY() != null ? request.getY() : autoY;
                int finalW =
                    request.getWidth() != null
                        ? request.getWidth()
                        : (shape.getWidth() > 0 ? shape.getWidth() : DEFAULT_NODE_WIDTH);
                int finalH =
                    request.getHeight() != null
                        ? request.getHeight()
                        : (shape.getHeight() > 0 ? shape.getHeight() : DEFAULT_NODE_HEIGHT);

                if (resolvedParentShape != null) {
                  resolvedParentShape.addChild((IShapeUIModel) shape);
                  syncActivityPartitionContainment(null, resolvedParentShape, modelElement);
                  syncStructuralContainment(null, resolvedParentShape, modelElement);
                  syncRequirementContainment(null, resolvedParentShape, modelElement);
                }
                shape.setBounds(finalX, finalY, finalW, finalH);

                if (request.getCollapsed() != null) {
                  ((IBPSubProcessUIModel) shape).setExpanded(!request.getCollapsed());
                }
                if (request.getBlackBox() != null) {
                  ((IBPPoolUIModel) shape)
                      .setBlackBox(
                          request.getBlackBox()
                              ? IBPPoolUIModel.BLACK_BOX_YES
                              : IBPPoolUIModel.BLACK_BOX_NO);
                }

                String expectedParentId =
                    resolvedParentShape != null ? sanitizePlain(resolvedParentShape.getId()) : null;
                return dtoAssembler.buildNodeDto(
                    diagram, shape, modelElement, finalX, finalY, finalW, finalH, expectedParentId);
              });
        });
  }

  @Override
  public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
    if (request == null) {
      throw new VpValidationException("Create relationship request must not be null");
    }
    String relType =
        CreateRelationshipRequest.normalizeRelationshipType(request.getRelationshipType());
    if (relType == null || !ALLOWED_RELATIONSHIP_TYPES.contains(relType)) {
      throw new VpValidationException(
          "Unsupported relationshipType: " + request.getRelationshipType());
    }
    VpWriteSupport.requireValidId(request.getFromId(), "fromId");
    VpWriteSupport.requireValidId(request.getToId(), "toId");
    validateOptionalName(request.getName());
    validateOptionalDocumentation(request.getDocumentation());
    validateNonBlankList(request.getStereotypes(), "stereotypes");

    String diagramId = VpWriteSupport.normalizeOptionalId(request.getDiagramId(), "diagramId");
    String fromShapeId =
        VpWriteSupport.normalizeOptionalId(request.getFromShapeId(), "fromShapeId");
    String toShapeId = VpWriteSupport.normalizeOptionalId(request.getToShapeId(), "toShapeId");
    if ((fromShapeId != null || toShapeId != null) && diagramId == null) {
      throw new VpValidationException("fromShapeId and toShapeId require diagramId");
    }

    String messageKind = request.getMessageKind();
    String operationId = request.getOperationId();
    String guard = request.getGuard();
    boolean hasMessageOnlyOptions = messageKind != null || operationId != null;
    boolean hasMessageOptions =
        hasMessageOnlyOptions || (guard != null && "Message".equals(relType));
    if (hasMessageOnlyOptions && !"Message".equals(relType)) {
      throw new VpValidationException(
          "messageKind and operationId are only valid when relationshipType is Message");
    }
    if (guard != null
        && !"Message".equals(relType)
        && !"ControlFlow".equals(relType)
        && !"ObjectFlow".equals(relType)
        && !"Transition2".equals(relType)) {
      throw new VpValidationException(
          "guard is only valid for Message, ControlFlow, ObjectFlow, and Transition2, got: "
              + relType);
    }
    if (messageKind != null && !CreateRelationshipRequest.isSupportedMessageKind(messageKind)) {
      throw new VpValidationException("Unsupported messageKind: " + messageKind);
    }
    String effectiveMessageKind = messageKind != null ? messageKind : "synch";
    if (operationId != null) {
      VpWriteSupport.requireValidId(operationId, "operationId");
      if (!"synch".equals(effectiveMessageKind) && !"asynch".equals(effectiveMessageKind)) {
        throw new VpValidationException(
            "operationId is only supported for 'synch' and 'asynch' messageKind, got: "
                + effectiveMessageKind);
      }
    }

    BpmnElementSpec bpmnSpec = request.getBpmn();
    if (bpmnSpec != null) {
      validateBpmnSpecForRelationshipType(bpmnSpec, relType);
    }
    ActivityElementSpec activitySpec = request.getActivity();
    if (activitySpec != null) {
      validateActivitySpecForRelationshipType(activitySpec, relType);
    }
    StateMachineElementSpec stateMachineSpec = request.getStateMachine();
    if (stateMachineSpec != null) {
      validateStateMachineSpecForRelationshipType(stateMachineSpec, relType);
    }
    if (guard != null
        && activitySpec != null
        && activitySpec.getGuard() != null
        && !guard.equals(activitySpec.getGuard())) {
      throw new VpValidationException(
          "Top-level guard conflicts with activity.guard; specify one consistent guard value");
    }
    if (guard != null
        && stateMachineSpec != null
        && stateMachineSpec.getGuard() != null
        && !guard.equals(stateMachineSpec.getGuard())) {
      throw new VpValidationException(
          "Top-level guard conflicts with stateMachine.guard; specify one consistent guard value");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IModelElement fromElement = findModelElementById(project, request.getFromId());
          if (fromElement == null) {
            throw new VpNotFoundException("Source element not found: " + request.getFromId());
          }
          IModelElement toElement = findModelElementById(project, request.getToId());
          if (toElement == null) {
            throw new VpNotFoundException("Target element not found: " + request.getToId());
          }
          if ("BPSequenceFlow".equals(relType)) {
            validateSequenceFlowEndpoints(fromElement, toElement);
          } else if ("BPMessageFlow".equals(relType)) {
            validateMessageFlowEndpoints(fromElement, toElement);
          }
          if (fromElement instanceof INoChildrenNoRelationshipBaseModelElement) {
            throw new VpConflictException(
                "Source element cannot participate in relationships: "
                    + sanitizePlain(fromElement.getModelType()));
          }
          if (toElement instanceof INoChildrenNoRelationshipBaseModelElement) {
            throw new VpConflictException(
                "Target element cannot participate in relationships: "
                    + sanitizePlain(toElement.getModelType()));
          }

          IOperation resolvedOperation = null;
          if (operationId != null) {
            IModelElement opCandidate = findModelElementById(project, operationId);
            if (opCandidate == null) {
              throw new VpNotFoundException("Operation not found: " + operationId);
            }
            if (!(opCandidate instanceof IOperation)) {
              throw new VpValidationException(
                  "operationId must reference an Operation, got: "
                      + sanitizePlain(opCandidate.getModelType()));
            }
            resolvedOperation = (IOperation) opCandidate;
          }

          IDiagramUIModel diagram = null;
          IDiagramElement fromShape = null;
          IDiagramElement toShape = null;
          DiagramManager diagramManager = null;

          if (diagramId != null) {
            diagramManager = requireDiagramManager();
            diagram = project.getDiagramById(diagramId);
            if (diagram == null) {
              throw new VpNotFoundException("Diagram not found: " + diagramId);
            }
            fromShape =
                support.resolveEndpointShape(diagram, request.getFromId(), fromShapeId, "from");
            toShape = support.resolveEndpointShape(diagram, request.getToId(), toShapeId, "to");
          }

          VpModelElementFactory factory = requireModelElementFactory();
          IDiagramUIModel resolvedDiagram = diagram;
          IDiagramElement resolvedFromShape = fromShape;
          IDiagramElement resolvedToShape = toShape;
          DiagramManager resolvedDiagramManager = diagramManager;
          IOperation finalOperation = resolvedOperation;

          return inTransaction(
              project,
              () -> {
                IRelationship rel = VpElementInstantiator.instantiateRelationship(factory, relType);
                support.attachRelationshipEndpoints(
                    rel, relType, fromElement, toElement, request.getFromId(), request.getToId());
                if (request.getName() != null) {
                  rel.setName(request.getName());
                }
                if (request.getDocumentation() != null) {
                  rel.setDocumentation(request.getDocumentation());
                  rel.setHTMLDocumentation("");
                }
                for (String stereotype : request.getStereotypes()) {
                  if (!rel.hasStereotype(stereotype)) {
                    rel.addStereotype(stereotype);
                  }
                }
                if ("Manifestation".equals(relType)
                    && !rel.hasStereotype(DeploymentDetailExtractor.MANIFEST_STEREOTYPE)) {
                  rel.addStereotype(DeploymentDetailExtractor.MANIFEST_STEREOTYPE);
                }
                if (hasMessageOptions && rel instanceof IMessage) {
                  applyMessageOptions(
                      (IMessage) rel, effectiveMessageKind, finalOperation, guard, factory);
                }
                if (bpmnSpec != null && rel instanceof IBPSequenceFlow) {
                  applyBpmnSequenceFlowSpec((IBPSequenceFlow) rel, bpmnSpec);
                } else if (bpmnSpec != null && rel instanceof IBPMessageFlow) {
                  applyBpmnMessageFlowSpec((IBPMessageFlow) rel, bpmnSpec, factory);
                }
                String effectiveActivityGuard =
                    activitySpec != null && activitySpec.getGuard() != null
                        ? activitySpec.getGuard()
                        : (("ControlFlow".equals(relType) || "ObjectFlow".equals(relType))
                            ? guard
                            : null);
                if (effectiveActivityGuard != null) {
                  applyActivityFlowGuard(rel, effectiveActivityGuard, factory);
                }
                if (rel instanceof ITransition2 && (stateMachineSpec != null || guard != null)) {
                  StateMachineElementSpec effectiveSmSpec =
                      mergeTransitionGuard(stateMachineSpec, guard);
                  applyStateMachineTransitionSpec((ITransition2) rel, effectiveSmSpec, factory);
                }

                String connectorId = null;
                if (resolvedDiagram != null) {
                  IDiagramElement connector =
                      resolvedDiagramManager.createConnector(
                          resolvedDiagram, rel, resolvedFromShape, resolvedToShape, null);
                  if (connector == null) {
                    throw new VpConflictException(
                        "Unable to create connector on diagram " + diagramId);
                  }
                  connectorId = sanitizePlain(connector.getId());
                }

                return dtoAssembler.buildCreatedRelationshipDto(
                    project, rel, relType, fromElement, toElement, diagramId, connectorId);
              });
        });
  }

  @Override
  public DiagramElementRemovalDto removeDiagramElement(String diagramId, String diagramElementId) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    VpWriteSupport.requireValidId(diagramElementId, "diagramElementId");

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }
          IDiagramElement diagramElement = diagram.getDiagramElementById(diagramElementId);
          if (diagramElement == null) {
            throw new VpNotFoundException(
                "Diagram element not found: " + diagramElementId + " on diagram " + diagramId);
          }

          String resolvedDiagramId = sanitizePlain(diagram.getId());
          String resolvedElementId = sanitizePlain(diagramElement.getId());
          String shapeType = sanitizePlain(diagramElement.getShapeType());
          IModelElement model = diagramElement.getModelElement();
          String modelElementId = model != null ? sanitizePlain(model.getId()) : "";

          return inTransaction(
              project,
              () -> {
                removeDiagramElementView(diagram, diagramElement);
                return new DiagramElementRemovalDto(
                    resolvedDiagramId, resolvedElementId, shapeType, modelElementId, true, true);
              });
        });
  }

  static void removeDiagramElementView(IDiagramUIModel diagram, IDiagramElement target) {
    List<IDiagramElement> elementsBottomUp = new ArrayList<>();
    Set<IDiagramElement> visitedElements = Collections.newSetFromMap(new IdentityHashMap<>());
    if (!(target instanceof IConnectorUIModel)) {
      collectDiagramElementsBottomUp(target, elementsBottomUp, visitedElements);
    }

    List<IConnectorUIModel> connectorsToRemove = new ArrayList<>();
    Set<IDiagramElement> removedSet = Collections.newSetFromMap(new IdentityHashMap<>());
    removedSet.addAll(elementsBottomUp);

    Deque<IDiagramElement> queue = new ArrayDeque<>(elementsBottomUp);
    if (target instanceof IConnectorUIModel) {
      IConnectorUIModel targetConnector = (IConnectorUIModel) target;
      if (removedSet.add(targetConnector)) {
        connectorsToRemove.add(targetConnector);
        queue.add(targetConnector);
      }
    }

    IConnectorUIModel[] allDiagramConnectors = diagram.toConnectorUIModelArray();
    while (!queue.isEmpty()) {
      IDiagramElement current = queue.poll();
      enqueueAttachedConnectors(
          current.toFromConnectorArray(), removedSet, connectorsToRemove, queue);
      enqueueAttachedConnectors(
          current.toToConnectorArray(), removedSet, connectorsToRemove, queue);
      if (allDiagramConnectors != null) {
        for (IConnectorUIModel conn : allDiagramConnectors) {
          if (conn == null || removedSet.contains(conn)) {
            continue;
          }
          if (conn.getFromShape() == current
              || conn.getToShape() == current
              || conn.getFromConnector() == current
              || conn.getToConnector() == current) {
            if (removedSet.add(conn)) {
              connectorsToRemove.add(conn);
              queue.add(conn);
            }
          }
        }
      }
    }

    List<IDiagramElement> connectorChildrenBottomUp = new ArrayList<>();
    for (int i = connectorsToRemove.size() - 1; i >= 0; i--) {
      IShapeUIModel[] connChildren = connectorsToRemove.get(i).toChildArray();
      if (connChildren != null) {
        for (IShapeUIModel child : connChildren) {
          collectDiagramElementsBottomUp(child, connectorChildrenBottomUp, visitedElements);
        }
      }
    }

    for (IDiagramElement child : connectorChildrenBottomUp) {
      child.deleteViewOnly();
    }

    for (int i = connectorsToRemove.size() - 1; i >= 0; i--) {
      connectorsToRemove.get(i).deleteViewOnly();
    }

    for (IDiagramElement element : elementsBottomUp) {
      element.deleteViewOnly();
    }
  }

  private static void collectDiagramElementsBottomUp(
      IDiagramElement current, List<IDiagramElement> outBottomUp, Set<IDiagramElement> visited) {
    if (current == null || !visited.add(current)) {
      return;
    }
    IShapeUIModel[] children = current.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        collectDiagramElementsBottomUp(child, outBottomUp, visited);
      }
    }
    outBottomUp.add(current);
  }

  private static void enqueueAttachedConnectors(
      IConnectorUIModel[] connectors,
      Set<IDiagramElement> removedSet,
      List<IConnectorUIModel> connectorsToRemove,
      Deque<IDiagramElement> queue) {
    if (connectors == null) {
      return;
    }
    for (IConnectorUIModel connector : connectors) {
      if (connector != null && removedSet.add(connector)) {
        connectorsToRemove.add(connector);
        queue.add(connector);
      }
    }
  }

  @Override
  public ElementDeletionDto deleteElement(String elementId, boolean confirm) {
    VpWriteSupport.requireValidId(elementId, "elementId");

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IModelElement element = findModelElementById(project, elementId);
          if (element == null) {
            throw new VpNotFoundException("Element not found: " + elementId);
          }

          String id = sanitizePlain(element.getId());
          String name = sanitizePlain(modelLabelResolver.resolve(element).name());
          String modelType = sanitizePlain(element.getModelType());

          int childCount = VpWriteSupport.countDescendants(element);
          DiagramViewImpact viewImpact = support.countDiagramViews(element);

          if (!confirm) {
            throw new VpValidationException(
                "Deletion requires confirm=true. Impact: "
                    + name
                    + " ("
                    + modelType
                    + ") has "
                    + childCount
                    + " child element(s) and appears on "
                    + viewImpact.diagramCount()
                    + " diagram(s) ("
                    + viewImpact.viewCount()
                    + " view(s)).");
          }

          return inTransaction(
              project,
              () -> {
                deleteBehavioralSubElements(element);
                element.delete();
                return new ElementDeletionDto(
                    id,
                    name,
                    modelType,
                    true,
                    childCount,
                    viewImpact.diagramCount(),
                    viewImpact.viewCount());
              });
        });
  }

  @Override
  public DiagramSummary createDiagram(CreateDiagramRequest request) {
    if (request == null) {
      throw new VpValidationException("Create diagram request must not be null");
    }
    String normalizedType = CreateDiagramRequest.normalizeDiagramType(request.getDiagramType());
    if (!CreateDiagramRequest.isSupportedDiagramType(normalizedType)) {
      throw new VpValidationException("Unsupported diagramType: " + request.getDiagramType());
    }
    String name = request.getName();
    if (name == null || name.isBlank()) {
      throw new VpValidationException("name is required");
    }
    validateOptionalName(name);
    validateOptionalDocumentation(request.getDocumentation());

    String vpDiagramType = DIAGRAM_TYPE_MAP.get(normalizedType);
    String trimmedName = name.trim();

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          DiagramManager diagramManager = requireDiagramManager();
          return inTransaction(
              project,
              () -> {
                IDiagramUIModel diagram = diagramManager.createDiagram(vpDiagramType);
                if (diagram == null) {
                  throw new VpConflictException(
                      "Visual Paradigm could not create diagram of type: " + normalizedType);
                }
                diagram.setName(trimmedName);
                if (request.getDocumentation() != null) {
                  diagram.setDocumentation(request.getDocumentation());
                  diagram.setHtmlDocumentation("");
                }
                return new DiagramSummary(
                    sanitizePlain(diagram.getId()),
                    sanitizePlain(diagram.getName()),
                    sanitizePlain(diagram.getType()));
              });
        });
  }

  @Override
  public SubdiagramLinkDto linkSubdiagram(String elementId, LinkSubdiagramRequest request) {
    VpWriteSupport.requireValidId(elementId, "elementId");
    if (request == null) {
      throw new VpValidationException("Link subdiagram request must not be null");
    }
    VpWriteSupport.requireValidId(request.getDiagramId(), "diagramId");

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IModelElement element = findModelElementById(project, elementId);
          if (element == null) {
            throw new VpNotFoundException("Element not found: " + elementId);
          }
          IDiagramUIModel diagram = project.getDiagramById(request.getDiagramId());
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + request.getDiagramId());
          }
          if (support.isSubdiagramLinked(element, diagram, request.getDiagramId())) {
            return new SubdiagramLinkDto(
                sanitizePlain(element.getId()),
                sanitizePlain(diagram.getId()),
                sanitizePlain(diagram.getName()),
                sanitizePlain(diagram.getType()),
                true);
          }
          return inTransaction(
              project,
              () -> {
                element.addSubDiagram(diagram);
                return new SubdiagramLinkDto(
                    sanitizePlain(element.getId()),
                    sanitizePlain(diagram.getId()),
                    sanitizePlain(diagram.getName()),
                    sanitizePlain(diagram.getType()),
                    false);
              });
        });
  }

  @Override
  public NodeDto updateDiagramElement(
      String diagramId, String diagramElementId, UpdateDiagramElementRequest request) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    VpWriteSupport.requireValidId(diagramElementId, "diagramElementId");
    if (request == null || !request.hasAnyMutation()) {
      throw new VpValidationException(
          "At least one field must be provided for diagram element update");
    }
    if (request.getWidth() != null && request.getWidth() <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (request.getHeight() != null && request.getHeight() <= 0) {
      throw new VpValidationException("height must be positive");
    }
    if (request.isParentChangeRequested() && !request.isDetachToRoot()) {
      VpWriteSupport.requireValidId(request.getParentDiagramElementId(), "parentDiagramElementId");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }
          IDiagramElement element = findDiagramElementById(diagram, diagramElementId);
          if (element == null) {
            throw new VpNotFoundException("Diagram element not found: " + diagramElementId);
          }
          if (!(element instanceof IShapeUIModel)) {
            throw new VpConflictException(
                "Only shape diagram elements can be updated; got: "
                    + sanitizePlain(element.getShapeType()));
          }
          IShapeUIModel shape = (IShapeUIModel) element;
          if (request.getCollapsed() != null && !(shape instanceof IBPSubProcessUIModel)) {
            throw new VpValidationException(
                "collapsed is only valid for BPSubProcess shapes, got: "
                    + sanitizePlain(shape.getShapeType()));
          }
          if (request.getBlackBox() != null && !(shape instanceof IBPPoolUIModel)) {
            throw new VpValidationException(
                "blackBox is only valid for BPPool shapes, got: "
                    + sanitizePlain(shape.getShapeType()));
          }

          IShapeUIModel targetParent = null;
          if (request.isParentChangeRequested() && !request.isDetachToRoot()) {
            IDiagramElement rawTargetParent =
                findDiagramElementById(diagram, request.getParentDiagramElementId());
            if (rawTargetParent == null) {
              throw new VpNotFoundException(
                  "Parent diagram element not found: " + request.getParentDiagramElementId());
            }
            if (!(rawTargetParent instanceof IShapeUIModel)) {
              throw new VpConflictException("Target parent must be a shape diagram element");
            }
            targetParent = (IShapeUIModel) rawTargetParent;
            if (targetParent == shape
                || diagramElementId.equals(sanitizePlain(targetParent.getId()))) {
              throw new VpConflictException("A diagram element cannot be its own parent");
            }
            if (wouldCreateReparentCycle(shape, diagramElementId, targetParent)) {
              throw new VpConflictException(
                  "Cannot reparent diagram element into its own descendant");
            }
            if (shape.getModelElement() instanceof IRequirement
                && targetParent.getModelElement() instanceof IUseCase) {
              throw new VpValidationException(
                  "Requirement parent cannot be a UseCase; use an RQRefine relationship"
                      + " (UseCase -> Requirement) instead");
            }
          }

          boolean hasBoundsUpdate =
              request.getX() != null
                  || request.getY() != null
                  || request.getWidth() != null
                  || request.getHeight() != null;
          IShapeUIModel resolvedTargetParent = targetParent;

          return inTransaction(
              project,
              () -> {
                int finalX = request.getX() != null ? request.getX() : shape.getX();
                int finalY = request.getY() != null ? request.getY() : shape.getY();
                int finalW = request.getWidth() != null ? request.getWidth() : shape.getWidth();
                int finalH = request.getHeight() != null ? request.getHeight() : shape.getHeight();

                if (hasBoundsUpdate) {
                  shape.setBounds(finalX, finalY, finalW, finalH);
                }

                if (request.isParentChangeRequested()) {
                  IDiagramElement currentParent = shape.getParent();
                  if (request.isDetachToRoot()) {
                    if (currentParent != null) {
                      currentParent.removeChild(shape);
                    }
                    syncActivityPartitionContainment(currentParent, null, shape.getModelElement());
                    syncStructuralContainment(currentParent, null, shape.getModelElement());
                    syncRequirementContainment(currentParent, null, shape.getModelElement());
                  } else if (resolvedTargetParent != null) {
                    if (currentParent != null && currentParent != resolvedTargetParent) {
                      currentParent.removeChild(shape);
                    }
                    if (currentParent != resolvedTargetParent) {
                      resolvedTargetParent.addChild(shape);
                    }
                    syncActivityPartitionContainment(
                        currentParent, resolvedTargetParent, shape.getModelElement());
                    syncStructuralContainment(
                        currentParent, resolvedTargetParent, shape.getModelElement());
                    syncRequirementContainment(
                        currentParent, resolvedTargetParent, shape.getModelElement());
                  }
                }

                if (hasBoundsUpdate && request.isParentChangeRequested()) {
                  shape.setBounds(finalX, finalY, finalW, finalH);
                }
                if (request.getCollapsed() != null) {
                  ((IBPSubProcessUIModel) shape).setExpanded(!request.getCollapsed());
                }
                if (request.getBlackBox() != null) {
                  ((IBPPoolUIModel) shape)
                      .setBlackBox(
                          request.getBlackBox()
                              ? IBPPoolUIModel.BLACK_BOX_YES
                              : IBPPoolUIModel.BLACK_BOX_NO);
                }

                String expectedParentId = null;
                if (request.isParentChangeRequested()) {
                  expectedParentId =
                      request.isDetachToRoot() ? "" : sanitizePlain(resolvedTargetParent.getId());
                }
                return dtoAssembler.buildUpdatedNodeDto(
                    diagram, shape, finalX, finalY, finalW, finalH, expectedParentId);
              });
        });
  }

  @Override
  public DiagramLayoutResultDto layoutDiagram(String diagramId, LayoutDiagramRequest request) {
    VpWriteSupport.requireValidId(diagramId, "diagramId");
    LayoutDiagramRequest effective =
        request != null ? request : new LayoutDiagramRequest(null, null);
    String layoutType = effective.getLayoutType();
    if (!LayoutDiagramRequest.isSupportedLayoutType(layoutType)) {
      throw new VpValidationException("Unsupported layoutType: " + layoutType);
    }
    String orientation = effective.getOrientation();
    if (orientation != null && !LayoutDiagramRequest.isSupportedOrientation(orientation)) {
      throw new VpValidationException("Unsupported orientation: " + orientation);
    }
    if (orientation != null
        && !("hierarchical".equals(layoutType) || "directed_tree".equals(layoutType))) {
      throw new VpValidationException(
          "orientation is only supported for 'hierarchical' and 'directed_tree' layout types");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          DiagramManager diagramManager = requireDiagramManager();
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + diagramId);
          }

          return inTransaction(
              project,
              () -> {
                if (orientation != null) {
                  LayoutOption$Orientation vpOrientation = mapLayoutOrientation(orientation);
                  if ("hierarchical".equals(layoutType)) {
                    LayoutOption$Hierarchical opt = diagramManager.createHierarchicalLayoutOption();
                    if (opt == null) {
                      throw new VpConflictException(
                          "Visual Paradigm could not create hierarchical layout option");
                    }
                    opt.setOrientation(vpOrientation);
                    diagramManager.openAndLayoutDiagram(diagram, opt);
                  } else {
                    LayoutOption$DirectedTree opt = diagramManager.createDirectedTreeLayoutOption();
                    if (opt == null) {
                      throw new VpConflictException(
                          "Visual Paradigm could not create directed tree layout option");
                    }
                    opt.setOrientation(vpOrientation);
                    diagramManager.openAndLayoutDiagram(diagram, opt);
                  }
                } else if ("auto".equals(layoutType)) {
                  diagramManager.autoLayout(diagram);
                } else {
                  diagramManager.layout(diagram, mapLayoutConstant(layoutType));
                }

                IDiagramElement[] elements = diagram.toDiagramElementArray();
                int elementCount = elements != null ? elements.length : 0;
                return new DiagramLayoutResultDto(
                    sanitizePlain(diagram.getId()), layoutType, orientation, elementCount);
              });
        });
  }

  @Override
  public CreatedCombinedFragmentDto createCombinedFragment(CreateCombinedFragmentRequest request) {
    if (request == null) {
      throw new VpValidationException("Create combined fragment request must not be null");
    }
    VpWriteSupport.requireValidId(request.getDiagramId(), "diagramId");
    validateOptionalName(request.getName());
    validateOptionalDocumentation(request.getDocumentation());
    if (!CreateCombinedFragmentRequest.isSupportedOperator(request.getOperator())) {
      throw new VpValidationException("Unsupported operator: " + request.getOperator());
    }
    List<CombinedFragmentOperandSpec> operandSpecs = request.getOperands();
    if (operandSpecs.isEmpty()) {
      throw new VpValidationException("operands must contain at least one operand");
    }
    for (CombinedFragmentOperandSpec operandSpec : operandSpecs) {
      if (operandSpec == null) {
        throw new VpValidationException("operands must not contain null entries");
      }
      if (operandSpec.getName() != null && operandSpec.getName().length() > MAX_NAME_LENGTH) {
        throw new VpValidationException(
            "operand name must not exceed " + MAX_NAME_LENGTH + " characters");
      }
    }
    if (request.getWidth() != null && request.getWidth() <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (request.getHeight() != null && request.getHeight() <= 0) {
      throw new VpValidationException("height must be positive");
    }
    for (String lifelineId : request.getCoveredLifelineIds()) {
      VpWriteSupport.requireValidId(lifelineId, "coveredLifelineIds");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = requireActiveProject();
          DiagramManager diagramManager = requireDiagramManager();
          IDiagramUIModel diagram = project.getDiagramById(request.getDiagramId());
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + request.getDiagramId());
          }
          if (!(diagram instanceof IInteractionDiagramUIModel)
              && !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(
                  diagram.getType())) {
            throw new VpValidationException(
                "CombinedFragment can only be placed on an InteractionDiagram, got: "
                    + sanitizePlain(diagram.getType()));
          }

          List<IModelElement> coveredLifelines = new ArrayList<>();
          for (String lifelineId : request.getCoveredLifelineIds()) {
            IModelElement lifeline = findModelElementById(project, lifelineId);
            if (lifeline == null) {
              throw new VpNotFoundException("Covered lifeline not found: " + lifelineId);
            }
            if (!(lifeline instanceof IInteractionLifeLine)
                && !(lifeline instanceof IInteractionActor)) {
              throw new VpValidationException(
                  "coveredLifelineIds must reference InteractionLifeLine or InteractionActor, got: "
                      + sanitizePlain(lifeline.getModelType()));
            }
            coveredLifelines.add(lifeline);
          }

          VpModelElementFactory factory = requireModelElementFactory();
          int finalX = request.getX() != null ? request.getX() : AUTO_PLACE_PADDING;
          int finalY = request.getY() != null ? request.getY() : DEFAULT_COMBINED_FRAGMENT_Y;
          int finalW =
              request.getWidth() != null ? request.getWidth() : DEFAULT_COMBINED_FRAGMENT_WIDTH;
          int defaultHeight =
              Math.max(
                  120,
                  COMBINED_FRAGMENT_HEADER_HEIGHT + operandSpecs.size() * DEFAULT_OPERAND_HEIGHT);
          int finalH = request.getHeight() != null ? request.getHeight() : defaultHeight;

          return inTransaction(
              project,
              () -> {
                ICombinedFragment fragment = factory.createCombinedFragment();
                if (request.getName() != null) {
                  fragment.setName(request.getName());
                }
                if (request.getDocumentation() != null) {
                  fragment.setDocumentation(request.getDocumentation());
                  fragment.setHTMLDocumentation("");
                }
                fragment.setInteractionOperator(mapInteractionOperator(request.getOperator()));

                clearDefaultOperands(fragment);

                List<IInteractionOperand> createdOperands = new ArrayList<>(operandSpecs.size());
                for (CombinedFragmentOperandSpec operandSpec : operandSpecs) {
                  IInteractionOperand operand = factory.createInteractionOperand();
                  if (operandSpec.getName() != null) {
                    operand.setName(operandSpec.getName());
                  }
                  if (operandSpec.getGuard() != null && !operandSpec.getGuard().isEmpty()) {
                    IInteractionConstraint guardConstraint = factory.createInteractionConstraint();
                    guardConstraint.setConstraint(operandSpec.getGuard());
                    operand.setGuard(guardConstraint);
                  }
                  fragment.addOperand(operand);
                  createdOperands.add(operand);
                }

                List<String> coveredIds = new ArrayList<>(coveredLifelines.size());
                for (IModelElement lifeline : coveredLifelines) {
                  fragment.addCoveredLifeLine(lifeline);
                  coveredIds.add(sanitizePlain(lifeline.getId()));
                }

                if (diagram instanceof IInteractionDiagramUIModel) {
                  IFrame rootFrame = ((IInteractionDiagramUIModel) diagram).getRootFrame(true);
                  if (rootFrame != null) {
                    rootFrame.addCombinedFragment(fragment);
                  }
                }

                IDiagramElement fragmentShape =
                    diagramManager.createDiagramElement(diagram, fragment);
                if (fragmentShape == null) {
                  throw new VpConflictException(
                      "Unable to place CombinedFragment on diagram " + request.getDiagramId());
                }
                fragmentShape.setBounds(finalX, finalY, finalW, finalH);

                int operandAreaHeight = Math.max(finalH - COMBINED_FRAGMENT_HEADER_HEIGHT, 1);
                int perOperandHeight = Math.max(operandAreaHeight / createdOperands.size(), 1);
                int currentY = finalY + COMBINED_FRAGMENT_HEADER_HEIGHT;
                for (int i = 0; i < createdOperands.size(); i++) {
                  IInteractionOperand operand = createdOperands.get(i);
                  int opHeight =
                      (i == createdOperands.size() - 1)
                          ? Math.max((finalY + finalH) - currentY, 1)
                          : perOperandHeight;
                  ensureOperandShape(
                      diagramManager,
                      diagram,
                      fragmentShape,
                      operand,
                      finalX,
                      currentY,
                      finalW,
                      opHeight);
                  currentY += opHeight;
                }

                List<CombinedFragmentOperandDto> operandDtos =
                    new ArrayList<>(createdOperands.size());
                for (IInteractionOperand operand : createdOperands) {
                  IInteractionConstraint guardConstraint = operand.getGuard();
                  Optional<String> guard =
                      guardConstraint != null
                          ? support.sanitizeOptionalPlain(guardConstraint.getConstraint())
                          : Optional.empty();
                  operandDtos.add(
                      new CombinedFragmentOperandDto(
                          sanitizePlain(operand.getId()), sanitizePlain(operand.getName()), guard));
                }

                return new CreatedCombinedFragmentDto(
                    sanitizePlain(diagram.getId()),
                    sanitizePlain(fragment.getId()),
                    sanitizePlain(fragmentShape.getId()),
                    sanitizePlain(fragment.getName()),
                    sanitizePlain(fragment.getInteractionOperator()),
                    operandDtos,
                    coveredIds);
              });
        });
  }

  IProject requireActiveProject() {
    ProjectManager pm = projectManagerSupplier.get();
    IProject project = pm != null ? pm.getProject() : null;
    if (project == null) {
      throw new VpConflictException("No active Visual Paradigm project is open");
    }
    return project;
  }

  DiagramManager requireDiagramManager() {
    DiagramManager dm = diagramManagerSupplier.get();
    if (dm == null) {
      throw new VpConflictException("Visual Paradigm DiagramManager is unavailable");
    }
    return dm;
  }

  VpModelElementFactory requireModelElementFactory() {
    VpModelElementFactory factory = modelElementFactorySupplier.get();
    if (factory == null) {
      throw new VpConflictException("Visual Paradigm IModelElementFactory is unavailable");
    }
    return factory;
  }

  static <T> T inTransaction(IProject project, Supplier<T> action) {
    return VpWriteSupport.inTransaction(project, action);
  }

  static String normalizeElementType(String rawType) {
    return VpElementInstantiator.normalizeElementType(rawType);
  }

  private static int computeAutoPlaceX(IDiagramUIModel diagram) {
    IShapeUIModel[] shapes = diagram.toShapeUIModelArray();
    if (shapes == null || shapes.length == 0) {
      return AUTO_PLACE_PADDING;
    }
    boolean foundAny = false;
    int maxRight = Integer.MIN_VALUE;
    for (IShapeUIModel shape : shapes) {
      if (shape == null) {
        continue;
      }
      foundAny = true;
      int right = shape.getX() + Math.max(shape.getWidth(), 0);
      if (right > maxRight) {
        maxRight = right;
      }
    }
    return foundAny ? maxRight + AUTO_PLACE_PADDING : AUTO_PLACE_PADDING;
  }

  IModelElement findModelElementById(IProject project, String elementId) {
    return support.findModelElementById(project, elementId);
  }

  IDiagramElement findDiagramElementById(IDiagramUIModel diagram, String targetId) {
    return support.findDiagramElementById(diagram, targetId);
  }

  boolean wouldCreateReparentCycle(
      IShapeUIModel shape, String shapeId, IShapeUIModel targetParent) {
    return support.wouldCreateReparentCycle(shape, shapeId, targetParent);
  }

  private static LayoutOption$Orientation mapLayoutOrientation(String orientation) {
    switch (orientation) {
      case "top_to_bottom":
        return LayoutOption$Orientation.TopToBottom;
      case "left_to_right":
        return LayoutOption$Orientation.LeftToRight;
      case "bottom_to_top":
        return LayoutOption$Orientation.BottomToTop;
      case "right_to_left":
        return LayoutOption$Orientation.RightToLeft;
      default:
        throw new VpValidationException("Unsupported orientation: " + orientation);
    }
  }

  private static int mapLayoutConstant(String layoutType) {
    switch (layoutType) {
      case "hierarchical":
        return DiagramManager.LAYOUT_HIERARCHIC;
      case "orthogonal":
        return DiagramManager.LAYOUT_ORTHOGONAL;
      case "organic":
        return DiagramManager.LAYOUT_ORGANIC;
      case "circular":
        return DiagramManager.LAYOUT_CIRCULAR;
      case "tree":
        return DiagramManager.LAYOUT_TREE_STYLE;
      case "compact":
        return DiagramManager.LAYOUT_COMPACT;
      case "balloon_tree":
        return DiagramManager.LAYOUT_BALLOON_TREE;
      case "compact_tree":
        return DiagramManager.LAYOUT_COMPACT_TREE;
      case "directed_tree":
        return DiagramManager.LAYOUT_DIRECTED_TREE;
      case "hv_tree":
        return DiagramManager.LAYOUT_HORIZONTAL_VERTICAL_TREE;
      case "smart_organic":
        return DiagramManager.LAYOUT_SMART_ORGANIC_LAYOUT;
      default:
        throw new VpValidationException("Unsupported layoutType: " + layoutType);
    }
  }

  String sanitizePlain(String input) {
    return support.sanitizePlain(input);
  }

  static void validateOptionalName(String name) {
    VpWriteSupport.validateOptionalName(name);
  }

  static void validateOptionalDocumentation(String documentation) {
    VpWriteSupport.validateOptionalDocumentation(documentation);
  }

  static void validateNonBlankList(List<String> values, String fieldName) {
    VpWriteSupport.validateNonBlankList(values, fieldName);
  }

  static void validateTaggedValues(Map<String, String> taggedValues) {
    VpWriteSupport.validateTaggedValues(taggedValues);
  }

  static void validateAttributeSpec(AttributeSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getVisibility() != null
        && !AttributeSpec.isSupportedVisibility(spec.getVisibility())) {
      throw new VpValidationException("Unsupported attribute visibility: " + spec.getVisibility());
    }
    if (spec.getType() != null && spec.getTypeId() != null) {
      throw new VpValidationException("attribute.type and attribute.typeId are mutually exclusive");
    }
    if (spec.getTypeId() != null) {
      VpWriteSupport.requireValidId(spec.getTypeId(), "attribute.typeId");
    }
  }

  static void validateOperationSpec(OperationSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getVisibility() != null
        && !AttributeSpec.isSupportedVisibility(spec.getVisibility())) {
      throw new VpValidationException("Unsupported operation visibility: " + spec.getVisibility());
    }
    if (spec.getReturnType() != null && spec.getReturnTypeId() != null) {
      throw new VpValidationException(
          "operation.returnType and operation.returnTypeId are mutually exclusive");
    }
    if (spec.getReturnTypeId() != null) {
      VpWriteSupport.requireValidId(spec.getReturnTypeId(), "operation.returnTypeId");
    }
    if (spec.hasParameters()) {
      for (ParameterSpec param : spec.getParameters()) {
        if (param == null) {
          throw new VpValidationException("operation.parameters must not contain null entries");
        }
        if (param.getName() == null || param.getName().isBlank()) {
          throw new VpValidationException("operation.parameters[].name is required");
        }
        validateOptionalName(param.getName());
        if (param.getType() != null && param.getTypeId() != null) {
          throw new VpValidationException(
              "operation.parameters[].type and typeId are mutually exclusive");
        }
        if (param.getTypeId() != null) {
          VpWriteSupport.requireValidId(param.getTypeId(), "operation.parameters[].typeId");
        }
        if (param.getDirection() != null
            && !ParameterSpec.isSupportedDirection(param.getDirection())) {
          throw new VpValidationException(
              "Unsupported parameter direction: " + param.getDirection());
        }
      }
    }
  }

  static void validateBaseClassifierId(String baseClassifierId, boolean allowEmptyDetach) {
    if (baseClassifierId == null) {
      return;
    }
    if (baseClassifierId.isEmpty()) {
      if (!allowEmptyDetach) {
        throw new VpValidationException("baseClassifierId must not be empty");
      }
      return;
    }
    VpWriteSupport.requireValidId(baseClassifierId, "baseClassifierId");
  }

  static void validateBpmnSpecEnums(BpmnElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getTaskType() != null && !BpmnElementSpec.isSupportedTaskType(spec.getTaskType())) {
      throw new VpValidationException("Unsupported bpmn.taskType: " + spec.getTaskType());
    }
    if (spec.getSubProcessType() != null
        && !BpmnElementSpec.isSupportedSubProcessType(spec.getSubProcessType())) {
      throw new VpValidationException(
          "Unsupported bpmn.subProcessType: " + spec.getSubProcessType());
    }
    if (spec.getLoopType() != null && !BpmnElementSpec.isSupportedLoopType(spec.getLoopType())) {
      throw new VpValidationException("Unsupported bpmn.loopType: " + spec.getLoopType());
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedAnyEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException("Unsupported bpmn.eventTrigger: " + spec.getEventTrigger());
    }
    if (spec.getGatewayType() != null
        && !BpmnElementSpec.isSupportedGatewayType(spec.getGatewayType())) {
      throw new VpValidationException("Unsupported bpmn.gatewayType: " + spec.getGatewayType());
    }
    if (spec.getGatewayDirection() != null
        && !BpmnElementSpec.isSupportedGatewayDirection(spec.getGatewayDirection())) {
      throw new VpValidationException(
          "Unsupported bpmn.gatewayDirection: " + spec.getGatewayDirection());
    }
    if (spec.getConditionType() != null
        && !BpmnElementSpec.isSupportedConditionType(spec.getConditionType())) {
      throw new VpValidationException("Unsupported bpmn.conditionType: " + spec.getConditionType());
    }
  }

  static void validateBpmnSpecForRelationshipType(BpmnElementSpec spec, String relType) {
    validateBpmnSpecEnums(spec);
    if ("BPSequenceFlow".equals(relType)) {
      validateSequenceFlowSpec(spec);
      return;
    }
    if ("BPMessageFlow".equals(relType)) {
      validateMessageFlowSpec(spec);
      return;
    }
    throw new VpValidationException(
        "bpmn payload is only valid for BPSequenceFlow and BPMessageFlow, got: " + relType);
  }

  private static void validateSequenceFlowSpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields()
        || spec.hasEventFields()
        || spec.hasGatewayFields()
        || spec.hasMessageFlowFields()) {
      throw new VpValidationException(
          "Only conditionType, conditionExpression, and isDefault are valid for BPSequenceFlow");
    }
    String condType = spec.getConditionType();
    String condExpr = spec.getConditionExpression();
    Boolean isDefault = spec.getIsDefault();
    boolean hasNonEmptyExpr = condExpr != null && !condExpr.isBlank();

    if (Boolean.TRUE.equals(isDefault)) {
      if (condType != null && !"default".equals(condType)) {
        throw new VpValidationException(
            "bpmn.isDefault=true conflicts with bpmn.conditionType '" + condType + "'");
      }
      if (hasNonEmptyExpr) {
        throw new VpValidationException(
            "bpmn.isDefault=true cannot be combined with a non-empty bpmn.conditionExpression");
      }
    }
    if ("default".equals(condType) && Boolean.FALSE.equals(isDefault)) {
      throw new VpValidationException(
          "bpmn.conditionType 'default' conflicts with bpmn.isDefault=false");
    }
    if (hasNonEmptyExpr && ("none".equals(condType) || "default".equals(condType))) {
      throw new VpValidationException(
          "Non-empty bpmn.conditionExpression conflicts with bpmn.conditionType '"
              + condType
              + "'");
    }
    if ("expression".equals(condType) && (condExpr == null || condExpr.isBlank())) {
      throw new VpValidationException(
          "bpmn.conditionType 'expression' requires a non-empty bpmn.conditionExpression");
    }
  }

  private static void validateMessageFlowSpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields()
        || spec.hasEventFields()
        || spec.hasGatewayFields()
        || spec.hasSequenceFlowFields()) {
      throw new VpValidationException("Only messageName is valid for BPMessageFlow");
    }
  }

  void validateSequenceFlowEndpoints(IModelElement fromElement, IModelElement toElement) {
    if (!isBpmnFlowNode(fromElement)) {
      throw new VpValidationException(
          "BPSequenceFlow fromId must reference a BPMN flow node, got: "
              + sanitizePlain(fromElement.getModelType()));
    }
    if (!isBpmnFlowNode(toElement)) {
      throw new VpValidationException(
          "BPSequenceFlow toId must reference a BPMN flow node, got: "
              + sanitizePlain(toElement.getModelType()));
    }
  }

  void validateMessageFlowEndpoints(IModelElement fromElement, IModelElement toElement) {
    if (!isBpmnMessageEndpoint(fromElement)) {
      throw new VpValidationException(
          "BPMessageFlow fromId must reference a BPMN Pool or message-capable flow node, got: "
              + sanitizePlain(fromElement.getModelType()));
    }
    if (!isBpmnMessageEndpoint(toElement)) {
      throw new VpValidationException(
          "BPMessageFlow toId must reference a BPMN Pool or message-capable flow node, got: "
              + sanitizePlain(toElement.getModelType()));
    }
  }

  private static boolean isBpmnFlowNode(IModelElement element) {
    return element instanceof IBPTask
        || element instanceof IBPSubProcess
        || element instanceof IBPCallActivity
        || element instanceof IBPStartEvent
        || element instanceof IBPIntermediateEvent
        || element instanceof IBPEndEvent
        || element instanceof IBPGateway;
  }

  private static boolean isBpmnMessageEndpoint(IModelElement element) {
    return element instanceof IBPPool
        || element instanceof IBPTask
        || element instanceof IBPSubProcess
        || element instanceof IBPCallActivity
        || element instanceof IBPStartEvent
        || element instanceof IBPIntermediateEvent
        || element instanceof IBPEndEvent;
  }

  static void validateBpmnSpecForModelType(BpmnElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateBpmnSpecEnums(spec);
    if ("BPPool".equals(normalizedType)) {
      throw new VpValidationException(
          "bpmn payload is not supported for BPPool; Pool black_box is a diagram view property"
              + " configured via vp_add_node_to_diagram or vp_update_diagram_element");
    }
    if ("BPTask".equals(normalizedType)) {
      if (spec.hasSubProcessOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only taskType, loopType, and isForCompensation are valid for BPTask");
      }
      return;
    }
    if ("BPSubProcess".equals(normalizedType)) {
      if (spec.hasTaskOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only subProcessType, loopType, adHoc, triggeredByEvent, isTransaction, and"
                + " isForCompensation are valid for BPSubProcess");
      }
      return;
    }
    if ("BPStartEvent".equals(normalizedType)) {
      validateStartEventSpec(spec, "none");
      return;
    }
    if ("BPIntermediateEvent".equals(normalizedType)) {
      validateIntermediateEventSpec(spec, "none", false);
      return;
    }
    if ("BPEndEvent".equals(normalizedType)) {
      validateEndEventSpec(spec);
      return;
    }
    if ("BPGateway".equals(normalizedType)) {
      validateGatewaySpec(spec);
      return;
    }
    throw new VpValidationException(
        "bpmn payload is only valid for BPTask, BPSubProcess, BPStartEvent, BPIntermediateEvent,"
            + " BPEndEvent, and BPGateway, got: "
            + normalizedType);
  }

  void validateBpmnSpecForTargetElement(BpmnElementSpec spec, IModelElement element) {
    if (element instanceof IBPPool) {
      throw new VpValidationException(
          "bpmn payload is not supported for BPPool; Pool black_box is a diagram view property"
              + " configured via vp_add_node_to_diagram or vp_update_diagram_element");
    }
    if (element instanceof IBPTask) {
      if (spec.hasSubProcessOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only taskType, loopType, and isForCompensation are valid for BPTask");
      }
      return;
    }
    if (element instanceof IBPSubProcess) {
      if (spec.hasTaskOnlyFields()
          || spec.hasEventFields()
          || spec.hasGatewayFields()
          || spec.hasFlowFields()) {
        throw new VpValidationException(
            "Only subProcessType, loopType, adHoc, triggeredByEvent, isTransaction, and"
                + " isForCompensation are valid for BPSubProcess");
      }
      return;
    }
    if (element instanceof IBPStartEvent) {
      validateStartEventSpec(
          spec, resolveCurrentTriggerName(((IBPStartEvent) element).getTrigger()));
      return;
    }
    if (element instanceof IBPIntermediateEvent) {
      validateIntermediateEventSpec(
          spec, resolveCurrentTriggerName(((IBPIntermediateEvent) element).getTrigger()), true);
      return;
    }
    if (element instanceof IBPEndEvent) {
      validateEndEventSpec(spec);
      return;
    }
    if (element instanceof IBPGateway) {
      validateGatewaySpec(spec);
      return;
    }
    if (element instanceof IBPSequenceFlow) {
      validateSequenceFlowSpec(spec);
      return;
    }
    if (element instanceof IBPMessageFlow) {
      validateMessageFlowSpec(spec);
      return;
    }
    throw new VpValidationException(
        "bpmn payload is only valid for BPTask, BPSubProcess, BPStartEvent, BPIntermediateEvent,"
            + " BPEndEvent, BPGateway, BPSequenceFlow, and BPMessageFlow, got: "
            + sanitizePlain(element.getModelType()));
  }

  private static void validateStartEventSpec(BpmnElementSpec spec, String currentTrigger) {
    if (spec.hasActivityFields() || spec.hasGatewayFields() || spec.hasFlowFields()) {
      throw new VpValidationException(
          "Only eventTrigger and interrupting are valid for BPStartEvent");
    }
    if (spec.getThrowing() != null) {
      throw new VpValidationException("bpmn.throwing is only valid for BPIntermediateEvent");
    }
    if (spec.getAttachedToId() != null) {
      throw new VpValidationException("bpmn.attachedToId is only valid for BPIntermediateEvent");
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedStartEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException(
          "Unsupported bpmn.eventTrigger for BPStartEvent: " + spec.getEventTrigger());
    }
    String effectiveTrigger =
        spec.getEventTrigger() != null ? spec.getEventTrigger() : currentTrigger;
    if (spec.getInterrupting() != null && !BpmnElementSpec.supportsInterrupting(effectiveTrigger)) {
      throw new VpValidationException(
          "bpmn.interrupting is not supported for eventTrigger '" + effectiveTrigger + "'");
    }
  }

  private static void validateIntermediateEventSpec(
      BpmnElementSpec spec, String currentTrigger, boolean allowEmptyDetach) {
    if (spec.hasActivityFields() || spec.hasGatewayFields() || spec.hasFlowFields()) {
      throw new VpValidationException(
          "Only eventTrigger, interrupting, throwing, and attachedToId are valid for"
              + " BPIntermediateEvent");
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedIntermediateEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException(
          "Unsupported bpmn.eventTrigger for BPIntermediateEvent: " + spec.getEventTrigger());
    }
    if (spec.getAttachedToId() != null) {
      if (spec.getAttachedToId().isEmpty()) {
        if (!allowEmptyDetach) {
          throw new VpValidationException("bpmn.attachedToId must not be empty on create");
        }
      } else {
        VpWriteSupport.requireValidId(spec.getAttachedToId(), "bpmn.attachedToId");
      }
    }
    String effectiveTrigger =
        spec.getEventTrigger() != null ? spec.getEventTrigger() : currentTrigger;
    if (spec.getInterrupting() != null && !BpmnElementSpec.supportsInterrupting(effectiveTrigger)) {
      throw new VpValidationException(
          "bpmn.interrupting is not supported for eventTrigger '" + effectiveTrigger + "'");
    }
    if (spec.getThrowing() != null && !BpmnElementSpec.supportsThrowing(effectiveTrigger)) {
      throw new VpValidationException(
          "bpmn.throwing is not supported for eventTrigger '" + effectiveTrigger + "'");
    }
  }

  private static void validateEndEventSpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields() || spec.hasGatewayFields() || spec.hasFlowFields()) {
      throw new VpValidationException("Only eventTrigger is valid for BPEndEvent");
    }
    if (spec.getInterrupting() != null) {
      throw new VpValidationException("bpmn.interrupting is not valid for BPEndEvent");
    }
    if (spec.getThrowing() != null) {
      throw new VpValidationException("bpmn.throwing is not valid for BPEndEvent");
    }
    if (spec.getAttachedToId() != null) {
      throw new VpValidationException("bpmn.attachedToId is not valid for BPEndEvent");
    }
    if (spec.getEventTrigger() != null
        && !BpmnElementSpec.isSupportedEndEventTrigger(spec.getEventTrigger())) {
      throw new VpValidationException(
          "Unsupported bpmn.eventTrigger for BPEndEvent: " + spec.getEventTrigger());
    }
  }

  private static void validateGatewaySpec(BpmnElementSpec spec) {
    if (spec.hasActivityFields() || spec.hasEventFields() || spec.hasFlowFields()) {
      throw new VpValidationException(
          "Only gatewayType and gatewayDirection are valid for BPGateway");
    }
  }

  private IModelElement resolveOptionalAttachedHost(IProject project, BpmnElementSpec spec) {
    if (spec == null || spec.getAttachedToId() == null || spec.getAttachedToId().isEmpty()) {
      return null;
    }
    IModelElement host = findModelElementById(project, spec.getAttachedToId());
    if (host == null) {
      throw new VpNotFoundException("Attached host element not found: " + spec.getAttachedToId());
    }
    if (!isBoundaryHost(host)) {
      throw new VpValidationException(
          "bpmn.attachedToId must reference a BPTask, BPSubProcess, or BPCallActivity, got: "
              + sanitizePlain(host.getModelType()));
    }
    return host;
  }

  static boolean isBoundaryHost(IModelElement candidate) {
    return candidate instanceof IBPTask
        || candidate instanceof IBPSubProcess
        || candidate instanceof IBPCallActivity;
  }

  private static void attachBoundaryEventToHost(IBPIntermediateEvent event, IModelElement host) {
    event.setTarget(host);
    addIntermediateEventToHost(host, event);
  }

  private static void addIntermediateEventToHost(IModelElement host, IBPIntermediateEvent event) {
    if (host instanceof IBPTask) {
      ((IBPTask) host).addBPIntermediateEvent(event);
    } else if (host instanceof IBPSubProcess) {
      ((IBPSubProcess) host).addBPIntermediateEvent(event);
    } else if (host instanceof IBPCallActivity) {
      ((IBPCallActivity) host).addBPIntermediateEvent(event);
    }
  }

  private static void removeIntermediateEventFromHost(
      IModelElement host, IBPIntermediateEvent event) {
    if (host instanceof IBPTask) {
      ((IBPTask) host).removeBPIntermediateEvent(event);
    } else if (host instanceof IBPSubProcess) {
      ((IBPSubProcess) host).removeBPIntermediateEvent(event);
    } else if (host instanceof IBPCallActivity) {
      ((IBPCallActivity) host).removeBPIntermediateEvent(event);
    }
  }

  private static void detachBoundaryEvent(IBPIntermediateEvent event) {
    IModelElement currentHost = event.getTarget();
    IModelElement currentParent = event.getParent();
    if (currentHost == null && isBoundaryHost(currentParent)) {
      currentHost = currentParent;
    }
    IModelElement fallbackContainer = findEnclosingBpmnContainer(currentHost);
    event.setTarget(null);
    if (currentHost != null) {
      removeIntermediateEventFromHost(currentHost, event);
    }
    if (fallbackContainer != null && event.getParent() != fallbackContainer) {
      if (fallbackContainer instanceof IBPLane) {
        ((IBPLane) fallbackContainer).addBPIntermediateEvent(event);
      } else if (fallbackContainer instanceof IBPPool) {
        ((IBPPool) fallbackContainer).addBPIntermediateEvent(event);
      } else if (fallbackContainer instanceof IBPSubProcess) {
        ((IBPSubProcess) fallbackContainer).addBPIntermediateEvent(event);
      } else if (fallbackContainer instanceof IPackage) {
        fallbackContainer.addChild(event);
      }
    }
  }

  private static IModelElement findEnclosingBpmnContainer(IModelElement host) {
    if (host == null) {
      return null;
    }
    Set<IModelElement> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    visited.add(host);
    IModelElement cursor = host.getParent();
    while (cursor != null && visited.add(cursor)) {
      if (cursor instanceof IBPLane
          || cursor instanceof IBPPool
          || cursor instanceof IBPSubProcess
          || cursor instanceof IPackage) {
        return cursor;
      }
      cursor = cursor.getParent();
    }
    return null;
  }

  private static void applyBpmnSpec(
      IModelElement element,
      BpmnElementSpec spec,
      VpModelElementFactory factory,
      IModelElement resolvedAttachedHost) {
    if (element instanceof IBPTask) {
      applyBpmnTaskSpec((IBPTask) element, spec, factory);
    } else if (element instanceof IBPSubProcess) {
      applyBpmnSubProcessSpec((IBPSubProcess) element, spec, factory);
    } else if (element instanceof IBPStartEvent) {
      applyBpmnStartEventSpec((IBPStartEvent) element, spec, factory);
    } else if (element instanceof IBPIntermediateEvent) {
      applyBpmnIntermediateEventSpec(
          (IBPIntermediateEvent) element, spec, factory, resolvedAttachedHost);
    } else if (element instanceof IBPEndEvent) {
      applyBpmnEndEventSpec((IBPEndEvent) element, spec, factory);
    } else if (element instanceof IBPGateway) {
      applyBpmnGatewaySpec((IBPGateway) element, spec, factory);
    } else if (element instanceof IBPSequenceFlow) {
      applyBpmnSequenceFlowSpec((IBPSequenceFlow) element, spec);
    } else if (element instanceof IBPMessageFlow) {
      applyBpmnMessageFlowSpec((IBPMessageFlow) element, spec, factory);
    }
  }

  private static void applyBpmnSequenceFlowSpec(IBPSequenceFlow flow, BpmnElementSpec spec) {
    String condType = spec.getConditionType();
    String condExpr = spec.getConditionExpression();
    Boolean isDefault = spec.getIsDefault();

    if (Boolean.TRUE.equals(isDefault) || "default".equals(condType)) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_DEFAULT);
      flow.setConditionExpression("");
      return;
    }
    if (condExpr != null && !condExpr.isEmpty()) {
      if ("timeout".equals(condType)) {
        flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_TIMEOUT);
      } else {
        flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_EXPRESSION);
      }
      flow.setConditionExpression(condExpr);
      return;
    }
    if ("none".equals(condType) || (condExpr != null && condExpr.isEmpty())) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_NONE);
      flow.setConditionExpression("");
      return;
    }
    if ("timeout".equals(condType)) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_TIMEOUT);
      flow.setConditionExpression("");
      return;
    }
    if (Boolean.FALSE.equals(isDefault)
        && flow.getConditionType() == IBPSequenceFlow.CONDITION_TYPE_DEFAULT) {
      flow.setConditionType(IBPSequenceFlow.CONDITION_TYPE_NONE);
      flow.setConditionExpression("");
    }
  }

  private static void applyBpmnMessageFlowSpec(
      IBPMessageFlow flow, BpmnElementSpec spec, VpModelElementFactory factory) {
    String messageName = spec.getMessageName();
    if (messageName == null) {
      return;
    }
    if (messageName.isEmpty()) {
      IBPMessage oldMessage = flow.getMessage();
      flow.setMessage(null);
      if (oldMessage != null) {
        oldMessage.delete();
      }
      return;
    }
    IBPMessage existing = flow.getMessage();
    if (existing != null) {
      existing.setName(messageName);
    } else {
      IBPMessage message = factory.createBPMessage();
      message.setName(messageName);
      flow.setMessage(message);
    }
  }

  private static void applyBpmnStartEventSpec(
      IBPStartEvent event, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getEventTrigger() != null) {
      IModelElement oldTrigger = event.getTrigger();
      event.setTrigger(null);
      if (oldTrigger != null) {
        oldTrigger.delete();
      }
      IModelElement newTrigger = instantiateEventTrigger(factory, spec.getEventTrigger());
      if (newTrigger != null) {
        event.setTrigger(newTrigger);
      }
    }
    if (spec.getInterrupting() != null) {
      applyTriggerInterrupting(event.getTrigger(), spec.getInterrupting(), false);
    }
  }

  private static void applyBpmnIntermediateEventSpec(
      IBPIntermediateEvent event,
      BpmnElementSpec spec,
      VpModelElementFactory factory,
      IModelElement resolvedAttachedHost) {
    if (spec.getAttachedToId() != null) {
      if (spec.getAttachedToId().isEmpty()) {
        detachBoundaryEvent(event);
      } else if (resolvedAttachedHost != null) {
        IModelElement previousHost = event.getTarget();
        if (previousHost == null && isBoundaryHost(event.getParent())) {
          previousHost = event.getParent();
        }
        if (previousHost != null && previousHost != resolvedAttachedHost) {
          removeIntermediateEventFromHost(previousHost, event);
        }
        attachBoundaryEventToHost(event, resolvedAttachedHost);
      }
    }
    if (spec.getEventTrigger() != null) {
      IModelElement oldTrigger = event.getTrigger();
      event.setTrigger(null);
      if (oldTrigger != null) {
        oldTrigger.delete();
      }
      IModelElement newTrigger = instantiateEventTrigger(factory, spec.getEventTrigger());
      if (newTrigger != null) {
        event.setTrigger(newTrigger);
      }
    }
    if (spec.getInterrupting() != null) {
      applyTriggerInterrupting(event.getTrigger(), spec.getInterrupting(), true);
    }
    if (spec.getThrowing() != null) {
      applyTriggerThrowing(event.getTrigger(), spec.getThrowing());
    }
  }

  private static void applyBpmnEndEventSpec(
      IBPEndEvent event, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getEventTrigger() != null) {
      IModelElement oldResult = event.getResult();
      event.setResult(null);
      if (oldResult != null) {
        oldResult.delete();
      }
      IModelElement newResult = instantiateEventResult(factory, spec.getEventTrigger());
      if (newResult != null) {
        event.setResult(newResult);
      }
    }
  }

  private static void applyBpmnGatewaySpec(
      IBPGateway gateway, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getGatewayType() != null) {
      IModelElement oldGatewayType = gateway.getGatewayType();
      gateway.setGatewayType(null);
      if (oldGatewayType != null) {
        oldGatewayType.delete();
      }
      IModelElement newGatewayType = instantiateGatewayType(factory, spec.getGatewayType());
      if (newGatewayType != null) {
        gateway.setGatewayType(newGatewayType);
      }
    }
    if (spec.getGatewayDirection() != null) {
      gateway.setGatewayDirection(mapGatewayDirection(spec.getGatewayDirection()));
    }
  }

  private static String resolveCurrentTriggerName(IModelElement trigger) {
    if (trigger == null) {
      return "none";
    }
    if (trigger instanceof IBPMessageTrigger) {
      return "message";
    }
    if (trigger instanceof IBPTimerTrigger) {
      return "timer";
    }
    if (trigger instanceof IBPErrorTrigger) {
      return "error";
    }
    if (trigger instanceof IBPEscalationTrigger) {
      return "escalation";
    }
    if (trigger instanceof IBPCancelTrigger) {
      return "cancel";
    }
    if (trigger instanceof IBPCompensationTrigger) {
      return "compensation";
    }
    if (trigger instanceof IBPRuleTrigger) {
      return "conditional";
    }
    if (trigger instanceof IBPLinkTrigger) {
      return "link";
    }
    if (trigger instanceof IBPSignalTrigger) {
      return "signal";
    }
    if (trigger instanceof IBPParallelMultipleTrigger) {
      return "parallel_multiple";
    }
    if (trigger instanceof IBPMultipleTrigger) {
      return "multiple";
    }
    return "none";
  }

  private static IModelElement instantiateEventTrigger(
      VpModelElementFactory factory, String eventTrigger) {
    switch (eventTrigger) {
      case "none":
        return null;
      case "message":
        return factory.createBPMessageTrigger();
      case "timer":
        return factory.createBPTimerTrigger();
      case "error":
        return factory.createBPErrorTrigger();
      case "escalation":
        return factory.createBPEscalationTrigger();
      case "cancel":
        return factory.createBPCancelTrigger();
      case "compensation":
        return factory.createBPCompensationTrigger();
      case "conditional":
        return factory.createBPRuleTrigger();
      case "link":
        return factory.createBPLinkTrigger();
      case "signal":
        return factory.createBPSignalTrigger();
      case "multiple":
        return factory.createBPMultipleTrigger();
      case "parallel_multiple":
        return factory.createBPParallelMultipleTrigger();
      default:
        throw new VpValidationException("Unsupported bpmn.eventTrigger: " + eventTrigger);
    }
  }

  private static IModelElement instantiateEventResult(
      VpModelElementFactory factory, String eventTrigger) {
    switch (eventTrigger) {
      case "none":
        return null;
      case "message":
        return factory.createBPMessageResult();
      case "error":
        return factory.createBPErrorResult();
      case "escalation":
        return factory.createBPEscalationResult();
      case "cancel":
        return factory.createBPCancelResult();
      case "compensation":
        return factory.createBPCompensationResult();
      case "link":
        return factory.createBPLinkResult();
      case "signal":
        return factory.createBPSignalResult();
      case "multiple":
        return factory.createBPMultipleResult();
      case "terminate":
        return factory.createBPTerminateResult();
      default:
        throw new VpValidationException(
            "Unsupported bpmn.eventTrigger for BPEndEvent: " + eventTrigger);
    }
  }

  private static void applyTriggerInterrupting(
      IModelElement trigger, boolean interrupting, boolean setCancelActivityToo) {
    if (trigger instanceof IBPMessageTrigger) {
      IBPMessageTrigger t = (IBPMessageTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPTimerTrigger) {
      IBPTimerTrigger t = (IBPTimerTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPEscalationTrigger) {
      IBPEscalationTrigger t = (IBPEscalationTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPRuleTrigger) {
      IBPRuleTrigger t = (IBPRuleTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPSignalTrigger) {
      IBPSignalTrigger t = (IBPSignalTrigger) trigger;
      t.setInterrupting(interrupting);
      if (setCancelActivityToo) {
        t.setCancelActivity(interrupting);
      }
      return;
    }
    if (trigger instanceof IBPParallelMultipleTrigger) {
      ((IBPParallelMultipleTrigger) trigger).setInterrupting(interrupting);
      return;
    }
    if (trigger instanceof IBPMultipleTrigger) {
      ((IBPMultipleTrigger) trigger).setInterrupting(interrupting);
      return;
    }
    throw new VpValidationException("Current event trigger does not support interrupting flag");
  }

  private static void applyTriggerThrowing(IModelElement trigger, boolean throwing) {
    if (trigger instanceof IBPMessageTrigger) {
      ((IBPMessageTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPMessageTrigger.TRIGGER_TYPE_THROWING
                  : IBPMessageTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPEscalationTrigger) {
      ((IBPEscalationTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPEscalationTrigger.TRIGGER_TYPE_THROWING
                  : IBPEscalationTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPCompensationTrigger) {
      ((IBPCompensationTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPCompensationTrigger.TRIGGER_TYPE_THROWING
                  : IBPCompensationTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPLinkTrigger) {
      ((IBPLinkTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPLinkTrigger.TRIGGER_TYPE_THROWING
                  : IBPLinkTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPSignalTrigger) {
      ((IBPSignalTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPSignalTrigger.TRIGGER_TYPE_THROWING
                  : IBPSignalTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    if (trigger instanceof IBPMultipleTrigger) {
      ((IBPMultipleTrigger) trigger)
          .setTriggerType(
              throwing
                  ? IBPMultipleTrigger.TRIGGER_TYPE_THROWING
                  : IBPMultipleTrigger.TRIGGER_TYPE_CATCHING);
      return;
    }
    throw new VpValidationException("Current event trigger does not support throwing flag");
  }

  private static IModelElement instantiateGatewayType(
      VpModelElementFactory factory, String gatewayType) {
    switch (gatewayType) {
      case "none":
        return null;
      case "exclusive":
        return factory.createBPGatewayDataBasedXOR();
      case "parallel":
        return factory.createBPGatewayAND();
      case "inclusive":
        return factory.createBPGatewayOR();
      case "event_based":
        return factory.createBPGatewayEventBasedXOR();
      case "complex":
        return factory.createBPGatewayComplex();
      default:
        throw new VpValidationException("Unsupported bpmn.gatewayType: " + gatewayType);
    }
  }

  private static int mapGatewayDirection(String direction) {
    switch (direction) {
      case "unspecified":
        return IBPGateway.GATEWAY_DIRECTION_UNSPECIFIED;
      case "converging":
        return IBPGateway.GATEWAY_DIRECTION_CONVERGING;
      case "diverging":
        return IBPGateway.GATEWAY_DIRECTION_DIVERGING;
      case "mixed":
        return IBPGateway.GATEWAY_DIRECTION_MIXED;
      default:
        throw new VpValidationException("Unsupported bpmn.gatewayDirection: " + direction);
    }
  }

  private static void applyBpmnTaskSpec(
      IBPTask task, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getTaskType() != null) {
      IModelElement oldTaskType = task.getTaskType();
      task.setTaskType(null);
      if (oldTaskType != null) {
        oldTaskType.delete();
      }
      IModelElement newTaskType = instantiateBpmnTaskType(factory, spec.getTaskType());
      if (newTaskType != null) {
        task.setTaskType(newTaskType);
      }
    }
    if (spec.getLoopType() != null) {
      applyBpmnLoopType(task.getLoopType(), task::setLoopType, spec.getLoopType(), factory);
    }
    if (spec.getIsForCompensation() != null) {
      task.setCompensation(spec.getIsForCompensation());
    }
  }

  private static void applyBpmnSubProcessSpec(
      IBPSubProcess subProcess, BpmnElementSpec spec, VpModelElementFactory factory) {
    if (spec.getSubProcessType() != null) {
      IModelElement oldSpType = subProcess.getSubProcessType();
      subProcess.setSubProcessType(null);
      if (oldSpType != null) {
        oldSpType.delete();
      }
      IModelElement newSpType = instantiateBpmnSubProcessType(factory, spec.getSubProcessType());
      if (newSpType != null) {
        subProcess.setSubProcessType(newSpType);
      }
    }
    if (spec.getLoopType() != null) {
      applyBpmnLoopType(
          subProcess.getLoopType(), subProcess::setLoopType, spec.getLoopType(), factory);
    }
    if (spec.getAdHoc() != null) {
      IBPAdHocSubProcess oldAdHoc = subProcess.getAdHocSubProcess();
      if (Boolean.TRUE.equals(spec.getAdHoc())) {
        if (oldAdHoc == null) {
          subProcess.setAdHocSubProcess(factory.createBPAdHocSubProcess());
        }
      } else if (oldAdHoc != null) {
        subProcess.setAdHocSubProcess(null);
        oldAdHoc.delete();
      }
    }
    if (spec.getTriggeredByEvent() != null) {
      subProcess.setTriggeredByEvent(spec.getTriggeredByEvent());
    }
    if (spec.getIsTransaction() != null) {
      subProcess.setIsTransaction(spec.getIsTransaction());
      if (Boolean.FALSE.equals(spec.getIsTransaction())) {
        IBPTransaction oldTx = subProcess.getTransaction();
        if (oldTx != null) {
          subProcess.setTransaction(null);
          oldTx.delete();
        }
      }
    }
    if (spec.getIsForCompensation() != null) {
      subProcess.setCompensation(spec.getIsForCompensation());
    }
  }

  private static void applyBpmnLoopType(
      IModelElement oldLoop,
      Consumer<IModelElement> loopSetter,
      String loopType,
      VpModelElementFactory factory) {
    loopSetter.accept(null);
    if (oldLoop != null) {
      if (oldLoop instanceof IBPLoopMultiInstance) {
        IBPLoopMultiInstance oldMi = (IBPLoopMultiInstance) oldLoop;
        IModelElement oldOrdering = oldMi.getOrdering();
        oldMi.setOrdering(null);
        if (oldOrdering != null) {
          oldOrdering.delete();
        }
      }
      oldLoop.delete();
    }
    switch (loopType) {
      case "none":
        break;
      case "standard":
        loopSetter.accept(factory.createBPLoopStandard());
        break;
      case "mi_parallel":
        {
          IBPLoopMultiInstance mi = factory.createBPLoopMultiInstance();
          mi.setOrdering(factory.createBPMIOrderingParallel());
          loopSetter.accept(mi);
          break;
        }
      case "mi_sequential":
        {
          IBPLoopMultiInstance mi = factory.createBPLoopMultiInstance();
          mi.setOrdering(factory.createBPMIOrderingSequential());
          loopSetter.accept(mi);
          break;
        }
      default:
        throw new VpValidationException("Unsupported bpmn.loopType: " + loopType);
    }
  }

  private static IModelElement instantiateBpmnTaskType(
      VpModelElementFactory factory, String taskType) {
    switch (taskType) {
      case "none":
        return null;
      case "service":
        return factory.createBPServiceTask();
      case "user":
        return factory.createBPUserTask();
      case "script":
        return factory.createBPScriptTask();
      case "manual":
        return factory.createBPManualTask();
      case "send":
        return factory.createBPSendTask();
      case "receive":
        return factory.createBPReceiveTask();
      case "business_rule":
        return factory.createBPBusinessRuleTask();
      default:
        throw new VpValidationException("Unsupported bpmn.taskType: " + taskType);
    }
  }

  private static IModelElement instantiateBpmnSubProcessType(
      VpModelElementFactory factory, String subProcessType) {
    switch (subProcessType) {
      case "none":
        return null;
      case "embedded":
        return factory.createBPEmbeddedSubProcess();
      case "independent":
        return factory.createBPIndependentSubProcess();
      case "reference":
        return factory.createBPReferenceSubProcess();
      default:
        throw new VpValidationException("Unsupported bpmn.subProcessType: " + subProcessType);
    }
  }

  private static boolean needsFactoryForUpdate(UpdateElementRequest request) {
    return !request.getSetTaggedValues().isEmpty()
        || (request.getOperation() != null && request.getOperation().hasParameters())
        || (request.getBpmn() != null && request.getBpmn().hasAnyField())
        || (request.getActivity() != null && request.getActivity().hasFlowFields())
        || (request.getStateMachine() != null && request.getStateMachine().hasAnyField())
        || (request.getTestCase() != null && request.getTestCase().hasSteps());
  }

  // ---- Activity & State Machine Validation, Mutation & Orphan-Free Cleanup ----

  static void validateActivitySpecForModelType(ActivityElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    if ("ActivityPartition".equals(normalizedType)) {
      if (spec.hasFlowFields()) {
        throw new VpValidationException("activity.guard is only valid for ControlFlow/ObjectFlow");
      }
      if (spec.getRepresentsId() != null) {
        if (spec.getRepresentsId().isEmpty()) {
          throw new VpValidationException("activity.representsId must not be empty on create");
        }
        VpWriteSupport.requireValidId(spec.getRepresentsId(), "activity.representsId");
      }
      return;
    }
    throw new VpValidationException(
        "activity payload is only valid for ActivityPartition, ControlFlow, and ObjectFlow, got: "
            + normalizedType);
  }

  static void validateActivitySpecForRelationshipType(ActivityElementSpec spec, String relType) {
    if (spec == null) {
      return;
    }
    if ("ControlFlow".equals(relType) || "ObjectFlow".equals(relType)) {
      if (spec.hasPartitionFields()) {
        throw new VpValidationException(
            "activity.representsId is only valid for ActivityPartition");
      }
      return;
    }
    throw new VpValidationException(
        "activity payload is only valid for ControlFlow and ObjectFlow, got: " + relType);
  }

  void validateActivitySpecForTargetElement(
      ActivityElementSpec spec, IModelElement element, boolean allowEmptyClear) {
    if (element instanceof IActivityPartition) {
      if (spec.hasFlowFields()) {
        throw new VpValidationException("activity.guard is only valid for ControlFlow/ObjectFlow");
      }
      if (spec.getRepresentsId() != null) {
        if (spec.getRepresentsId().isEmpty()) {
          if (!allowEmptyClear) {
            throw new VpValidationException("activity.representsId must not be empty");
          }
        } else {
          VpWriteSupport.requireValidId(spec.getRepresentsId(), "activity.representsId");
        }
      }
      return;
    }
    if (element instanceof IControlFlow
        || element instanceof IObjectFlow
        || element instanceof IActivityObjectFlow) {
      if (spec.hasPartitionFields()) {
        throw new VpValidationException(
            "activity.representsId is only valid for ActivityPartition");
      }
      return;
    }
    throw new VpValidationException(
        "activity payload is only valid for ActivityPartition, ControlFlow, and ObjectFlow, got: "
            + sanitizePlain(element.getModelType()));
  }

  static void validateStateMachineSpecEnums(StateMachineElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getKind() != null
        && !StateMachineElementSpec.isSupportedTransitionKind(spec.getKind())) {
      throw new VpValidationException("Unsupported stateMachine.kind: " + spec.getKind());
    }
  }

  static void validateStateMachineSpecForModelType(
      StateMachineElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateStateMachineSpecEnums(spec);
    if ("State2".equals(normalizedType)) {
      if (spec.hasTransitionFields()) {
        throw new VpValidationException(
            "Only entry, doActivity, and exit are valid in stateMachine payload for State");
      }
      return;
    }
    throw new VpValidationException(
        "stateMachine payload is only valid for State (State2) elements, got: " + normalizedType);
  }

  static void validateStateMachineSpecForRelationshipType(
      StateMachineElementSpec spec, String relType) {
    if (spec == null) {
      return;
    }
    validateStateMachineSpecEnums(spec);
    if ("Transition2".equals(relType)) {
      if (spec.hasStateFields()) {
        throw new VpValidationException(
            "Only trigger, guard, effect, and kind are valid in stateMachine payload for"
                + " Transition");
      }
      return;
    }
    throw new VpValidationException(
        "stateMachine payload is only valid for Transition (Transition2), got: " + relType);
  }

  void validateStateMachineSpecForTargetElement(
      StateMachineElementSpec spec, IModelElement element) {
    validateStateMachineSpecEnums(spec);
    if (element instanceof IState2) {
      if (spec.hasTransitionFields()) {
        throw new VpValidationException(
            "Only entry, doActivity, and exit are valid in stateMachine payload for State");
      }
      return;
    }
    if (element instanceof ITransition2) {
      if (spec.hasStateFields()) {
        throw new VpValidationException(
            "Only trigger, guard, effect, and kind are valid in stateMachine payload for"
                + " Transition");
      }
      return;
    }
    throw new VpValidationException(
        "stateMachine payload is only valid for State (State2) and Transition (Transition2), got: "
            + sanitizePlain(element.getModelType()));
  }

  private IModelElement resolveOptionalRepresentsElement(
      IProject project, ActivityElementSpec spec) {
    if (spec == null || spec.getRepresentsId() == null || spec.getRepresentsId().isEmpty()) {
      return null;
    }
    IModelElement elem = findModelElementById(project, spec.getRepresentsId());
    if (elem == null) {
      throw new VpNotFoundException("Represents element not found: " + spec.getRepresentsId());
    }
    return elem;
  }

  static void syncActivityPartitionContainment(
      IDiagramElement oldParentShape, IDiagramElement newParentShape, IModelElement childModel) {
    if (childModel == null) {
      return;
    }
    IModelElement oldParentModel = oldParentShape != null ? oldParentShape.getModelElement() : null;
    IModelElement newParentModel = newParentShape != null ? newParentShape.getModelElement() : null;
    if (oldParentModel instanceof IActivityPartition && oldParentModel != newParentModel) {
      ((IActivityPartition) oldParentModel).removeContainedElement(childModel);
    }
    if (newParentModel instanceof IActivityPartition && oldParentModel != newParentModel) {
      ((IActivityPartition) newParentModel).addContainedElement(childModel);
    }
  }

  static void syncStructuralContainment(
      IDiagramElement oldParentShape, IDiagramElement newParentShape, IModelElement childModel) {
    if (childModel == null) {
      return;
    }
    IModelElement oldParentModel = oldParentShape != null ? oldParentShape.getModelElement() : null;
    IModelElement newParentModel = newParentShape != null ? newParentShape.getModelElement() : null;
    if (oldParentModel == newParentModel) {
      return;
    }
    if (childModel instanceof IPort) {
      IPort port = (IPort) childModel;
      if (oldParentModel != null && port.getParent() == oldParentModel) {
        detachPortFromParent(oldParentModel, port);
      }
      if (newParentModel != null && port.getParent() != newParentModel) {
        attachPortToParentIfCompatible(newParentModel, port);
      }
      return;
    }
    if (childModel instanceof IDeploymentSpecification) {
      IDeploymentSpecification spec = (IDeploymentSpecification) childModel;
      if (oldParentModel != null && spec.getParent() == oldParentModel) {
        detachDeploymentSpecFromParent(oldParentModel, spec);
      }
      if (newParentModel != null && spec.getParent() != newParentModel) {
        attachDeploymentSpecToParentIfCompatible(newParentModel, spec);
      }
      return;
    }
    if (childModel instanceof INode) {
      INode node = (INode) childModel;
      if (oldParentModel instanceof INode && node.getParent() == oldParentModel) {
        ((INode) oldParentModel).removeNode(node);
      }
      if (newParentModel instanceof INode && node.getParent() != newParentModel) {
        ((INode) newParentModel).addNode(node);
      }
      return;
    }
    if (childModel instanceof IArtifact) {
      IArtifact artifact = (IArtifact) childModel;
      if (oldParentModel != null && artifact.getParent() == oldParentModel) {
        detachArtifactFromParent(oldParentModel, artifact);
      }
      if (newParentModel != null && artifact.getParent() != newParentModel) {
        attachArtifactToParentIfCompatible(newParentModel, artifact);
      }
      return;
    }
    if (childModel instanceof IComponent) {
      IComponent component = (IComponent) childModel;
      if (oldParentModel != null && component.getParent() == oldParentModel) {
        detachComponentFromParent(oldParentModel, component);
      }
      if (newParentModel != null && component.getParent() != newParentModel) {
        attachComponentToParentIfCompatible(newParentModel, component);
      }
    }
  }

  private static void detachPortFromParent(IModelElement parent, IPort port) {
    if (parent instanceof IComponent) {
      ((IComponent) parent).removePort(port);
    } else if (parent instanceof IClass) {
      ((IClass) parent).removePort(port);
    } else if (parent instanceof INode) {
      ((INode) parent).removePort(port);
    } else if (parent instanceof IPort) {
      ((IPort) parent).removePort(port);
    }
  }

  private static void attachPortToParentIfCompatible(IModelElement parent, IPort port) {
    if (parent instanceof IComponent) {
      ((IComponent) parent).addPort(port);
    } else if (parent instanceof IClass) {
      ((IClass) parent).addPort(port);
    } else if (parent instanceof INode) {
      ((INode) parent).addPort(port);
    } else if (parent instanceof IPort) {
      ((IPort) parent).addPort(port);
    }
  }

  private static void detachDeploymentSpecFromParent(
      IModelElement parent, IDeploymentSpecification spec) {
    if (parent instanceof IArtifact) {
      ((IArtifact) parent).removeDeploymentSpecification(spec);
    } else if (parent instanceof INode) {
      ((INode) parent).removeDeploymentSpecification(spec);
    }
  }

  private static void attachDeploymentSpecToParentIfCompatible(
      IModelElement parent, IDeploymentSpecification spec) {
    if (parent instanceof IArtifact) {
      ((IArtifact) parent).addDeploymentSpecification(spec);
    } else if (parent instanceof INode) {
      ((INode) parent).addDeploymentSpecification(spec);
    }
  }

  private static void detachArtifactFromParent(IModelElement parent, IArtifact artifact) {
    if (parent instanceof INode) {
      ((INode) parent).removeArtifact(artifact);
    } else if (parent instanceof IArtifact) {
      ((IArtifact) parent).removeArtifact(artifact);
    } else if (parent instanceof IDeploymentSpecification) {
      ((IDeploymentSpecification) parent).removeArtifact(artifact);
    }
  }

  private static void attachArtifactToParentIfCompatible(IModelElement parent, IArtifact artifact) {
    if (parent instanceof INode) {
      ((INode) parent).addArtifact(artifact);
    } else if (parent instanceof IArtifact) {
      ((IArtifact) parent).addArtifact(artifact);
    } else if (parent instanceof IDeploymentSpecification) {
      ((IDeploymentSpecification) parent).addArtifact(artifact);
    }
  }

  private static void detachComponentFromParent(IModelElement parent, IComponent component) {
    if (parent instanceof INode) {
      ((INode) parent).removeComponent(component);
    } else if (parent instanceof IComponent) {
      ((IComponent) parent).removeComponent(component);
    }
  }

  private static void attachComponentToParentIfCompatible(
      IModelElement parent, IComponent component) {
    if (parent instanceof INode) {
      ((INode) parent).addComponent(component);
    } else if (parent instanceof IComponent) {
      ((IComponent) parent).addComponent(component);
    }
  }

  static void validateComponentSpecBasic(ComponentElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getVisibility() != null
        && !spec.getVisibility().isEmpty()
        && !AttributeSpec.isSupportedVisibility(spec.getVisibility())) {
      throw new VpValidationException("Unsupported component visibility: " + spec.getVisibility());
    }
    if (spec.getType() != null && spec.getTypeId() != null) {
      throw new VpValidationException("component.type and component.typeId are mutually exclusive");
    }
    if (spec.getTypeId() != null && !spec.getTypeId().isEmpty()) {
      VpWriteSupport.requireValidId(spec.getTypeId(), "component.typeId");
    }
  }

  static void validateComponentSpecForModelType(ComponentElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateComponentSpecBasic(spec);
    if ("Port".equals(normalizedType)) {
      if (spec.hasComponentFields()) {
        throw new VpValidationException(
            "component.indirectlyInstantiated is only valid for Component");
      }
      return;
    }
    if ("Component".equals(normalizedType)) {
      if (spec.hasPortFields()) {
        throw new VpValidationException(
            "Port fields in component payload are only valid for Port elements");
      }
      return;
    }
    throw new VpValidationException(
        "component payload is only valid for Port and Component elements, got: " + normalizedType);
  }

  void validateComponentSpecForTargetElement(ComponentElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateComponentSpecBasic(spec);
    if (element instanceof IPort) {
      if (spec.hasComponentFields()) {
        throw new VpValidationException(
            "component.indirectlyInstantiated is only valid for Component");
      }
      return;
    }
    if (element instanceof IComponent) {
      if (spec.hasPortFields()) {
        throw new VpValidationException(
            "Port fields in component payload are only valid for Port elements");
      }
      return;
    }
    throw new VpValidationException(
        "component payload is only valid for Port and Component elements, got: "
            + sanitizePlain(element.getModelType()));
  }

  static void validateDeploymentSpecBasic(DeploymentElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getFileName() != null && spec.getFileName().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "deployment.fileName exceeds maximum length of " + MAX_NAME_LENGTH);
    }
    if (spec.getDeploymentLocation() != null
        && spec.getDeploymentLocation().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "deployment.deploymentLocation exceeds maximum length of " + MAX_NAME_LENGTH);
    }
    if (spec.getExecutionLocation() != null
        && spec.getExecutionLocation().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "deployment.executionLocation exceeds maximum length of " + MAX_NAME_LENGTH);
    }
  }

  static void validateDeploymentSpecForModelType(
      DeploymentElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateDeploymentSpecBasic(spec);
    if ("Node".equals(normalizedType)) {
      if (spec.hasArtifactFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "fileName, deploymentLocation, and executionLocation are not valid on Node");
      }
      return;
    }
    if ("Artifact".equals(normalizedType)) {
      if (spec.hasNodeFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "isActive, deploymentLocation, and executionLocation are not valid on Artifact");
      }
      return;
    }
    if ("DeploymentSpecification".equals(normalizedType)) {
      if (spec.hasNodeFields()) {
        throw new VpValidationException("isActive is only valid on Node");
      }
      return;
    }
    throw new VpValidationException(
        "deployment payload is only valid for Node, Artifact, and DeploymentSpecification"
            + " elements, got: "
            + normalizedType);
  }

  void validateDeploymentSpecForTargetElement(DeploymentElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateDeploymentSpecBasic(spec);
    if (element instanceof INode) {
      if (spec.hasArtifactFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "fileName, deploymentLocation, and executionLocation are not valid on Node");
      }
      return;
    }
    if (element instanceof IArtifact) {
      if (spec.hasNodeFields() || spec.hasLocationFields()) {
        throw new VpValidationException(
            "isActive, deploymentLocation, and executionLocation are not valid on Artifact");
      }
      return;
    }
    if (element instanceof IDeploymentSpecification) {
      if (spec.hasNodeFields()) {
        throw new VpValidationException("isActive is only valid on Node");
      }
      return;
    }
    throw new VpValidationException(
        "deployment payload is only valid for Node, Artifact, and DeploymentSpecification"
            + " elements, got: "
            + sanitizePlain(element.getModelType()));
  }

  private IModelElement resolveOptionalPortTypeElement(
      IProject project, ComponentElementSpec spec) {
    if (spec == null || spec.getTypeId() == null || spec.getTypeId().isEmpty()) {
      return null;
    }
    return resolveTypeElement(project, spec.getTypeId(), "component.typeId");
  }

  static void applyComponentSpec(
      IModelElement element, ComponentElementSpec spec, IModelElement resolvedPortType) {
    if (element instanceof IPort) {
      IPort port = (IPort) element;
      if (spec.getTypeId() != null) {
        if (spec.getTypeId().isEmpty()) {
          port.setType((IModelElement) null);
          port.setType("");
        } else if (resolvedPortType != null) {
          port.setType(resolvedPortType);
        }
      } else if (spec.getType() != null) {
        if (spec.getType().isEmpty()) {
          port.setType((IModelElement) null);
          port.setType("");
        } else {
          port.setType((IModelElement) null);
          port.setType(spec.getType());
        }
      }
      if (spec.getIsService() != null) {
        port.setService(spec.getIsService());
      }
      if (spec.getIsBehavior() != null) {
        port.setBehavior(spec.getIsBehavior());
      }
      if (spec.getIsConjugated() != null) {
        port.setConjugated(spec.getIsConjugated());
      }
      if (spec.getMultiplicity() != null) {
        if (spec.getMultiplicity().isEmpty()) {
          port.setMultiplicity(IPort.MULTIPLICITY_UNSPECIFIED);
        } else {
          port.setMultiplicity(spec.getMultiplicity());
        }
      }
      if (spec.getVisibility() != null) {
        if (spec.getVisibility().isEmpty()) {
          port.setVisibility(IPort.VISIBILITY_UNSPECIFIED);
        } else {
          port.setVisibility(mapPortVisibility(spec.getVisibility()));
        }
      }
    } else if (element instanceof IComponent) {
      IComponent component = (IComponent) element;
      if (spec.getIndirectlyInstantiated() != null) {
        component.setIndirectlyInstantiated(spec.getIndirectlyInstantiated());
      }
    }
  }

  private static String mapPortVisibility(String visibility) {
    switch (visibility) {
      case "public":
        return IPort.VISIBILITY_PUBLIC;
      case "private":
        return IPort.VISIBILITY_PRIVATE;
      case "protected":
        return IPort.VISIBILITY_PROTECTED;
      case "package":
        return IPort.VISIBILITY_PACKAGE;
      case "unspecified":
      default:
        return IPort.VISIBILITY_UNSPECIFIED;
    }
  }

  static void applyDeploymentSpec(IModelElement element, DeploymentElementSpec spec) {
    if (element instanceof INode) {
      INode node = (INode) element;
      if (spec.getIsActive() != null) {
        node.setActive(spec.getIsActive());
      }
    } else if (element instanceof IArtifact) {
      IArtifact artifact = (IArtifact) element;
      if (spec.getFileName() != null) {
        artifact.setFileName(spec.getFileName());
      }
    } else if (element instanceof IDeploymentSpecification) {
      IDeploymentSpecification depSpec = (IDeploymentSpecification) element;
      if (spec.getFileName() != null) {
        depSpec.setFileName(spec.getFileName());
      }
      if (spec.getDeploymentLocation() != null) {
        depSpec.setDeploymentLocation(spec.getDeploymentLocation());
      }
      if (spec.getExecutionLocation() != null) {
        depSpec.setExecutionLocation(spec.getExecutionLocation());
      }
    }
  }

  private static StateMachineElementSpec mergeTransitionGuard(
      StateMachineElementSpec spec, String topLevelGuard) {
    if (spec == null) {
      return new StateMachineElementSpec(null, null, null, null, topLevelGuard, null, null);
    }
    if (spec.getGuard() != null || topLevelGuard == null) {
      return spec;
    }
    return new StateMachineElementSpec(
        spec.getEntry(),
        spec.getDoActivity(),
        spec.getExit(),
        spec.getTrigger(),
        topLevelGuard,
        spec.getEffect(),
        spec.getKind());
  }

  private static void applyActivitySpec(
      IModelElement element,
      ActivityElementSpec spec,
      IModelElement resolvedRepresents,
      VpModelElementFactory factory) {
    if (element instanceof IActivityPartition && spec.getRepresentsId() != null) {
      IActivityPartition partition = (IActivityPartition) element;
      partition.setRepresents(spec.getRepresentsId().isEmpty() ? null : resolvedRepresents);
    }
    if (spec.getGuard() != null) {
      applyActivityFlowGuard(element, spec.getGuard(), factory);
    }
  }

  static void applyActivityFlowGuard(
      IModelElement flow, String guardValue, VpModelElementFactory factory) {
    if (guardValue == null) {
      return;
    }
    if (flow instanceof IControlFlow) {
      ((IControlFlow) flow).setGuard(guardValue);
      return;
    }
    if (flow instanceof IActivityObjectFlow) {
      ((IActivityObjectFlow) flow).setGuard(guardValue);
      return;
    }
    if (flow instanceof IObjectFlow) {
      IObjectFlow objectFlow = (IObjectFlow) flow;
      IGuard oldGuard = objectFlow.getGuard();
      if (oldGuard != null) {
        objectFlow.setGuard(null);
        oldGuard.delete();
      }
      if (!guardValue.isEmpty()) {
        IGuard newGuard = factory.createGuard();
        newGuard.setExpression(guardValue);
        objectFlow.setGuard(newGuard);
      }
    }
  }

  static void applyStateMachineSpec(
      IModelElement element, StateMachineElementSpec spec, VpModelElementFactory factory) {
    if (element instanceof IState2) {
      applyStateMachineStateSpec((IState2) element, spec, factory);
    } else if (element instanceof ITransition2) {
      applyStateMachineTransitionSpec((ITransition2) element, spec, factory);
    }
  }

  static void applyStateMachineStateSpec(
      IState2 state, StateMachineElementSpec spec, VpModelElementFactory factory) {
    if (spec.getEntry() != null) {
      replaceStateActivity(state::getEntry, state::setEntry, spec.getEntry(), factory);
    }
    if (spec.getDoActivity() != null) {
      replaceStateActivity(
          state::getDoActivity, state::setDoActivity, spec.getDoActivity(), factory);
    }
    if (spec.getExit() != null) {
      replaceStateActivity(state::getExit, state::setExit, spec.getExit(), factory);
    }
  }

  private static void replaceStateActivity(
      Supplier<IActivity> getter,
      Consumer<IActivity> setter,
      String value,
      VpModelElementFactory factory) {
    IActivity old = getter.get();
    if (old != null) {
      setter.accept(null);
      old.delete();
    }
    if (!value.isEmpty()) {
      IActivity created = factory.createActivity();
      created.setName(value);
      setter.accept(created);
    }
  }

  static void applyStateMachineTransitionSpec(
      ITransition2 transition, StateMachineElementSpec spec, VpModelElementFactory factory) {
    if (spec.getTrigger() != null) {
      clearTransitionTriggers(transition);
      if (!spec.getTrigger().isEmpty()) {
        ITrigger trigger = factory.createTrigger();
        trigger.setName(spec.getTrigger());
        transition.addTriggers2(trigger);
      }
    }
    if (spec.getGuard() != null) {
      clearTransitionGuard(transition);
      if (!spec.getGuard().isEmpty()) {
        IConstraintElement constraint = factory.createConstraintElement();
        constraint.setName(spec.getGuard());
        ICompositeValueSpecification valueSpec = factory.createCompositeValueSpecification();
        valueSpec.setValue(spec.getGuard());
        constraint.setSpecification(valueSpec);
        transition.setGuard(constraint);
      }
    }
    if (spec.getEffect() != null) {
      clearTransitionEffect(transition);
      if (!spec.getEffect().isEmpty()) {
        IActivity effect = factory.createActivity();
        effect.setName(spec.getEffect());
        effect.setBody(spec.getEffect());
        transition.setEffect(effect);
      }
    }
    if (spec.getKind() != null) {
      transition.setKind(mapTransitionKind(spec.getKind()));
    }
  }

  private static int mapTransitionKind(String kind) {
    switch (kind) {
      case "internal":
        return ITransition2.KIND_INTERNAL;
      case "local":
        return ITransition2.KIND_LOCAL;
      case "external":
      default:
        return ITransition2.KIND_EXTERNAL;
    }
  }

  private static void clearTransitionTriggers(ITransition2 transition) {
    ITrigger[] triggers2 = transition.toTriggers2Array();
    if (triggers2 != null) {
      for (ITrigger old : triggers2) {
        if (old != null) {
          transition.removeTriggers2(old);
          old.delete();
        }
      }
    }
    IModelElement[] triggers = transition.toTriggerArray();
    if (triggers != null) {
      for (IModelElement old : triggers) {
        if (old != null) {
          transition.removeTrigger(old);
          old.delete();
        }
      }
    }
  }

  private static void clearTransitionGuard(ITransition2 transition) {
    IConstraintElement old = transition.getGuard();
    if (old != null) {
      transition.setGuard(null);
      ICompositeValueSpecification oldSpec = old.getSpecification();
      if (oldSpec != null) {
        old.setSpecification(null);
        oldSpec.delete();
      }
      old.delete();
    }
  }

  private static void clearTransitionEffect(ITransition2 transition) {
    IModelElement old = transition.getEffect();
    if (old != null) {
      transition.setEffect(null);
      old.delete();
    }
  }

  static void deleteBehavioralSubElements(IModelElement element) {
    if (element == null) {
      return;
    }
    deleteBehavioralSubElementsRecursive(
        element, Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  private static void deleteBehavioralSubElementsRecursive(
      IModelElement element, Set<IModelElement> visited) {
    if (element == null || !visited.add(element)) {
      return;
    }
    if (element instanceof IState2) {
      IState2 state = (IState2) element;
      IActivity entry = state.getEntry();
      if (entry != null) {
        state.setEntry(null);
        entry.delete();
      }
      IActivity doActivity = state.getDoActivity();
      if (doActivity != null) {
        state.setDoActivity(null);
        doActivity.delete();
      }
      IActivity exit = state.getExit();
      if (exit != null) {
        state.setExit(null);
        exit.delete();
      }
    } else if (element instanceof ITransition2) {
      ITransition2 transition = (ITransition2) element;
      clearTransitionTriggers(transition);
      clearTransitionGuard(transition);
      clearTransitionEffect(transition);
    } else if (element instanceof IObjectFlow) {
      IObjectFlow flow = (IObjectFlow) element;
      IGuard guard = flow.getGuard();
      if (guard != null) {
        flow.setGuard(null);
        guard.delete();
      }
    } else if (element instanceof ITestCase) {
      clearTestCaseSteps((ITestCase) element);
    }
    IModelElement[] children = element.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        deleteBehavioralSubElementsRecursive(child, visited);
      }
    }
  }

  static void syncRequirementContainment(
      IDiagramElement oldParentShape, IDiagramElement newParentShape, IModelElement childModel) {
    if (!(childModel instanceof IRequirement)) {
      return;
    }
    IModelElement oldParentModel = oldParentShape != null ? oldParentShape.getModelElement() : null;
    IModelElement newParentModel = newParentShape != null ? newParentShape.getModelElement() : null;
    if (oldParentModel == newParentModel) {
      return;
    }
    IRequirement req = (IRequirement) childModel;
    if (oldParentModel instanceof IRequirement && req.getParent() == oldParentModel) {
      ((IRequirement) oldParentModel).removeRequirement(req);
    }
    if (newParentModel instanceof IRequirement && req.getParent() != newParentModel) {
      ((IRequirement) newParentModel).addRequirement(req);
    }
  }

  static void validateRequirementSpecBasic(RequirementElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getRequirementId() != null && spec.getRequirementId().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.requirementId exceeds maximum length of " + MAX_NAME_LENGTH);
    }
    if (spec.getText() != null && spec.getText().length() > MAX_DOCUMENTATION_LENGTH) {
      throw new VpValidationException(
          "requirement.text exceeds maximum length of " + MAX_DOCUMENTATION_LENGTH);
    }
    if (spec.getSource() != null && spec.getSource().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.source exceeds maximum length of " + MAX_NAME_LENGTH);
    }
    if (spec.getKind() != null && spec.getKind().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.kind exceeds maximum length of " + MAX_NAME_LENGTH);
    }
    if (spec.getVerifyMethod() != null && spec.getVerifyMethod().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.verifyMethod exceeds maximum length of " + MAX_NAME_LENGTH);
    }
    if (spec.getRisk() != null && spec.getRisk().length() > MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.risk exceeds maximum length of " + MAX_NAME_LENGTH);
    }
  }

  static void validateRequirementSpecForModelType(
      RequirementElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateRequirementSpecBasic(spec);
    if (!"Requirement".equals(normalizedType)) {
      throw new VpValidationException(
          "requirement payload is only valid for Requirement elements, got: " + normalizedType);
    }
  }

  void validateRequirementSpecForTargetElement(RequirementElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateRequirementSpecBasic(spec);
    if (!(element instanceof IRequirement)) {
      throw new VpValidationException(
          "requirement payload is only valid for Requirement elements, got: "
              + sanitizePlain(element.getModelType()));
    }
  }

  static void applyRequirementSpec(IRequirement req, RequirementElementSpec spec) {
    if (req == null || spec == null) {
      return;
    }
    if (spec.getRequirementId() != null) {
      req.setRequirementId(spec.getRequirementId());
    }
    if (spec.getText() != null) {
      req.setText(spec.getText());
    }
    if (spec.getSource() != null) {
      req.setSource(spec.getSource());
    }
    if (spec.getKind() != null) {
      req.setKind(spec.getKind());
    }
    if (spec.getVerifyMethod() != null) {
      req.setVerifyMethod(spec.getVerifyMethod());
    }
    if (spec.getRisk() != null) {
      req.setRisk(spec.getRisk());
    }
  }

  static void validateTestCaseSpecBasic(TestCaseElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.hasSteps()) {
      validateTestCaseStepSpecs(spec.getSteps(), 1);
    }
  }

  private static void validateTestCaseStepSpecs(List<TestCaseStepSpec> steps, int depth) {
    if (depth > 10) {
      throw new VpValidationException("testCase.steps exceeds maximum nesting depth of 10");
    }
    for (TestCaseStepSpec step : steps) {
      if (step == null) {
        throw new VpValidationException("testCase.steps entries must not be null");
      }
      if (step.getName() != null && step.getName().length() > MAX_NAME_LENGTH) {
        throw new VpValidationException(
            "testCase.steps[].name exceeds maximum length of " + MAX_NAME_LENGTH);
      }
      if (step.getProcedure() != null && step.getProcedure().length() > MAX_DOCUMENTATION_LENGTH) {
        throw new VpValidationException(
            "testCase.steps[].procedure exceeds maximum length of " + MAX_DOCUMENTATION_LENGTH);
      }
      if (step.getExpectedResults() != null
          && step.getExpectedResults().length() > MAX_DOCUMENTATION_LENGTH) {
        throw new VpValidationException(
            "testCase.steps[].expectedResults exceeds maximum length of "
                + MAX_DOCUMENTATION_LENGTH);
      }
      if (!step.getSteps().isEmpty()) {
        validateTestCaseStepSpecs(step.getSteps(), depth + 1);
      }
    }
  }

  static void validateTestCaseSpecForModelType(TestCaseElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateTestCaseSpecBasic(spec);
    if (!"TestCase".equals(normalizedType)) {
      throw new VpValidationException(
          "testCase payload is only valid for TestCase elements, got: " + normalizedType);
    }
  }

  void validateTestCaseSpecForTargetElement(TestCaseElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateTestCaseSpecBasic(spec);
    if (!(element instanceof ITestCase)) {
      throw new VpValidationException(
          "testCase payload is only valid for TestCase elements, got: "
              + sanitizePlain(element.getModelType()));
    }
  }

  static void applyTestCaseSpec(
      ITestCase testCase, TestCaseElementSpec spec, VpModelElementFactory factory) {
    if (testCase == null || spec == null) {
      return;
    }
    if (spec.hasSteps()) {
      clearTestCaseSteps(testCase);
      for (TestCaseStepSpec stepSpec : spec.getSteps()) {
        ITestCaseStep createdStep = buildTestCaseStepTree(stepSpec, factory);
        testCase.addStep(createdStep);
      }
    }
  }

  static void clearTestCaseSteps(ITestCase testCase) {
    if (testCase == null) {
      return;
    }
    ITestCaseStep[] existing = testCase.toStepArray();
    if (existing == null || existing.length == 0) {
      return;
    }
    Set<ITestCaseStep> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    for (ITestCaseStep step : existing) {
      if (step == null) {
        continue;
      }
      testCase.removeStep(step);
      deleteTestCaseStepTree(step, visited);
    }
  }

  private static void deleteTestCaseStepTree(ITestCaseStep step, Set<ITestCaseStep> visited) {
    if (step == null || !visited.add(step)) {
      return;
    }
    ITestCaseStep[] subSteps = step.toStepArray();
    if (subSteps != null) {
      for (ITestCaseStep sub : subSteps) {
        if (sub == null) {
          continue;
        }
        step.removeStep(sub);
        deleteTestCaseStepTree(sub, visited);
      }
    }
    step.delete();
  }

  private static ITestCaseStep buildTestCaseStepTree(
      TestCaseStepSpec spec, VpModelElementFactory factory) {
    ITestCaseStep step = factory.createTestCaseStep();
    if (spec.getName() != null) {
      step.setName(spec.getName());
    }
    if (spec.getProcedure() != null) {
      step.setProcedure(spec.getProcedure());
    }
    if (spec.getExpectedResults() != null) {
      step.setExpectedResults(spec.getExpectedResults());
    }
    for (TestCaseStepSpec childSpec : spec.getSteps()) {
      ITestCaseStep childStep = buildTestCaseStepTree(childSpec, factory);
      step.addStep(childStep);
    }
    return step;
  }

  private IModelElement resolveOptionalTypeElement(
      IProject project, AttributeSpec spec, String fieldName) {
    if (spec == null || spec.getTypeId() == null) {
      return null;
    }
    return resolveTypeElement(project, spec.getTypeId(), fieldName);
  }

  private IModelElement resolveOptionalReturnTypeElement(
      IProject project, OperationSpec spec, String fieldName) {
    if (spec == null || spec.getReturnTypeId() == null) {
      return null;
    }
    return resolveTypeElement(project, spec.getReturnTypeId(), fieldName);
  }

  private List<IModelElement> resolveParameterTypeElements(IProject project, OperationSpec spec) {
    if (spec == null || !spec.hasParameters()) {
      return List.of();
    }
    List<IModelElement> resolved = new ArrayList<>(spec.getParameters().size());
    for (ParameterSpec param : spec.getParameters()) {
      if (param.getTypeId() != null) {
        resolved.add(
            resolveTypeElement(project, param.getTypeId(), "operation.parameters[].typeId"));
      } else {
        resolved.add(null);
      }
    }
    return resolved;
  }

  private IModelElement resolveTypeElement(IProject project, String typeId, String fieldName) {
    IModelElement target = findModelElementById(project, typeId);
    if (target == null) {
      throw new VpNotFoundException("Type element not found for " + fieldName + ": " + typeId);
    }
    if (!isSupportedTypeElement(target)) {
      throw new VpValidationException(
          fieldName
              + " must reference a Class, Interface, Component, Actor, or DataType, got: "
              + sanitizePlain(target.getModelType()));
    }
    return target;
  }

  private IModelElement resolveOptionalBaseClassifier(IProject project, String baseClassifierId) {
    if (baseClassifierId == null || baseClassifierId.isEmpty()) {
      return null;
    }
    IModelElement target = findModelElementById(project, baseClassifierId);
    if (target == null) {
      throw new VpNotFoundException("Base classifier not found: " + baseClassifierId);
    }
    if (!(target instanceof IClass)
        && !(target instanceof IInterface)
        && !(target instanceof IComponent)
        && !(target instanceof IActor)) {
      throw new VpValidationException(
          "baseClassifierId must reference a Class, Interface, Component, or Actor, got: "
              + sanitizePlain(target.getModelType()));
    }
    return target;
  }

  static boolean isSupportedTypeElement(IModelElement target) {
    return target instanceof IClass
        || target instanceof IInterface
        || target instanceof IComponent
        || target instanceof IActor
        || target instanceof IDataType;
  }

  private static void applyAttributeSpec(
      IAttribute attr, AttributeSpec spec, IModelElement resolvedTypeElement) {
    if (spec.getVisibility() != null) {
      attr.setVisibility(mapAttributeVisibility(spec.getVisibility()));
    }
    if (spec.getType() != null) {
      if (spec.getType().isEmpty()) {
        attr.setType((IModelElement) null);
        attr.setType("");
      } else {
        attr.setType(spec.getType());
      }
    } else if (resolvedTypeElement != null) {
      attr.setType(resolvedTypeElement);
    }
    if (spec.getMultiplicity() != null) {
      if (spec.getMultiplicity().isEmpty()) {
        attr.setMultiplicity(IAttribute.MULTIPLICITY_UNSPECIFIED);
      } else {
        attr.setMultiplicity(spec.getMultiplicity());
      }
    }
    if (spec.getInitialValue() != null) {
      attr.setInitialValue(spec.getInitialValue());
    }
    if (spec.getIsStatic() != null) {
      attr.setScope(spec.getIsStatic() ? IAttribute.SCOPE_CLASSIFIER : IAttribute.SCOPE_INSTANCE);
    }
  }

  private static void applyOperationSpec(
      IOperation op,
      OperationSpec spec,
      IModelElement resolvedReturnType,
      List<IModelElement> resolvedParamTypes,
      VpModelElementFactory factory) {
    if (spec.getVisibility() != null) {
      op.setVisibility(mapOperationVisibility(spec.getVisibility()));
    }
    if (spec.getReturnType() != null) {
      if (spec.getReturnType().isEmpty()) {
        op.setReturnType((IModelElement) null);
        op.setReturnType("");
      } else {
        op.setReturnType(spec.getReturnType());
      }
    } else if (resolvedReturnType != null) {
      op.setReturnType(resolvedReturnType);
    }
    if (spec.getIsStatic() != null) {
      op.setStatic(spec.getIsStatic());
      op.setScope(spec.getIsStatic() ? IOperation.SCOPE_CLASSIFIER : IOperation.SCOPE_INSTANCE);
    }
    if (spec.getIsAbstract() != null) {
      op.setAbstract(spec.getIsAbstract());
    }
    if (spec.hasParameters()) {
      IParameter[] existing = op.toParameterArray();
      if (existing != null) {
        for (IParameter oldParam : existing) {
          if (oldParam != null) {
            op.removeParameter(oldParam);
            oldParam.delete();
          }
        }
      }
      List<ParameterSpec> params = spec.getParameters();
      for (int i = 0; i < params.size(); i++) {
        ParameterSpec paramSpec = params.get(i);
        IModelElement paramTypeElem =
            i < resolvedParamTypes.size() ? resolvedParamTypes.get(i) : null;
        IParameter param = factory.createParameter();
        param.setName(paramSpec.getName());
        if (paramSpec.getType() != null) {
          param.setType(paramSpec.getType());
        } else if (paramTypeElem != null) {
          param.setType(paramTypeElem);
        }
        if (paramSpec.getDirection() != null) {
          param.setDirection(mapParameterDirection(paramSpec.getDirection()));
        }
        if (paramSpec.getMultiplicity() != null) {
          if (paramSpec.getMultiplicity().isEmpty()) {
            param.setMultiplicity(IParameter.MULTIPLICITY_UNSPECIFIED);
          } else {
            param.setMultiplicity(paramSpec.getMultiplicity());
          }
        }
        if (paramSpec.getDefaultValue() != null) {
          param.setDefaultValue(paramSpec.getDefaultValue());
        }
        op.addParameter(param);
      }
    }
  }

  private static void applyBaseClassifier(
      IInteractionLifeLine lifeline,
      String baseClassifierId,
      IModelElement resolvedBaseClassifier) {
    if (baseClassifierId.isEmpty()) {
      lifeline.setBaseClassifier((IModelElement) null);
      lifeline.setBaseClassifier("");
    } else if (resolvedBaseClassifier != null) {
      lifeline.setBaseClassifier(resolvedBaseClassifier);
    }
  }

  private static void applyMessageOptions(
      IMessage message,
      String messageKind,
      IOperation operation,
      String guard,
      VpModelElementFactory factory) {
    switch (messageKind) {
      case "synch":
        {
          IActionTypeCall action = factory.createActionTypeCall();
          action.setAsynchronous(false);
          if (operation != null) {
            action.setOperation(operation);
          }
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "asynch":
        {
          IActionTypeCall action = factory.createActionTypeCall();
          action.setAsynchronous(true);
          if (operation != null) {
            action.setOperation(operation);
          }
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(true);
          message.setActionType(action);
          break;
        }
      case "reply":
        {
          IActionTypeReturn action = factory.createActionTypeReturn();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "create":
        {
          IActionTypeCreate action = factory.createActionTypeCreate();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setType(IMessage.TYPE_CREATE_MESSAGE);
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "destroy":
        {
          IActionTypeDestroy action = factory.createActionTypeDestroy();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "send":
        {
          IActionTypeSend action = factory.createActionTypeSend();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      default:
        throw new VpValidationException("Unsupported messageKind: " + messageKind);
    }
  }

  private static void clearDefaultOperands(ICombinedFragment fragment) {
    IInteractionOperand[] existing = fragment.toOperandArray();
    if (existing == null || existing.length == 0) {
      existing = fragment.toInteractionOperandArray();
    }
    if (existing != null) {
      for (IInteractionOperand operand : existing) {
        if (operand != null) {
          fragment.removeOperand(operand);
          operand.delete();
        }
      }
    }
  }

  private static void ensureOperandShape(
      DiagramManager diagramManager,
      IDiagramUIModel diagram,
      IDiagramElement fragmentShape,
      IInteractionOperand operand,
      int x,
      int y,
      int width,
      int height) {
    IDiagramElement[] existing = operand.getDiagramElements();
    if (existing != null && existing.length > 0) {
      return;
    }
    IDiagramElement operandShape = diagramManager.createDiagramElement(diagram, operand);
    if (operandShape != null) {
      operandShape.setBounds(x, y, width, height);
      if (fragmentShape != null && operandShape instanceof IShapeUIModel) {
        fragmentShape.addChild((IShapeUIModel) operandShape);
      }
    }
  }

  private static String mapAttributeVisibility(String visibility) {
    switch (visibility) {
      case "public":
        return IAttribute.VISIBILITY_PUBLIC;
      case "private":
        return IAttribute.VISIBILITY_PRIVATE;
      case "protected":
        return IAttribute.VISIBILITY_PROTECTED;
      case "package":
        return IAttribute.VISIBILITY_PACKAGE;
      default:
        throw new VpValidationException("Unsupported attribute visibility: " + visibility);
    }
  }

  private static String mapOperationVisibility(String visibility) {
    switch (visibility) {
      case "public":
        return IOperation.VISIBILITY_PUBLIC;
      case "private":
        return IOperation.VISIBILITY_PRIVATE;
      case "protected":
        return IOperation.VISIBILITY_PROTECTED;
      case "package":
        return IOperation.VISIBILITY_PACKAGE;
      default:
        throw new VpValidationException("Unsupported operation visibility: " + visibility);
    }
  }

  private static String mapParameterDirection(String direction) {
    switch (direction) {
      case "in":
        return IParameter.DIRECTION_IN;
      case "out":
        return IParameter.DIRECTION_OUT;
      case "inout":
        return IParameter.DIRECTION_INOUT;
      case "return":
        return IParameter.DIRECTION_RETURN;
      default:
        throw new VpValidationException("Unsupported parameter direction: " + direction);
    }
  }

  private static String mapInteractionOperator(String operator) {
    switch (operator) {
      case "alt":
        return ICombinedFragment.INTERACTION_OPERATOR_ALT;
      case "opt":
        return ICombinedFragment.INTERACTION_OPERATOR_OPT;
      case "loop":
        return ICombinedFragment.INTERACTION_OPERATOR_LOOP;
      case "par":
        return ICombinedFragment.INTERACTION_OPERATOR_PAR;
      case "break":
        return ICombinedFragment.INTERACTION_OPERATOR_BREAK;
      case "critical":
        return ICombinedFragment.INTERACTION_OPERATOR_CRITICAL;
      case "neg":
        return ICombinedFragment.INTERACTION_OPERATOR_NEG;
      case "assert":
        return ICombinedFragment.INTERACTION_OPERATOR_ASSERT;
      case "ignore":
        return ICombinedFragment.INTERACTION_OPERATOR_IGNORE;
      case "consider":
        return ICombinedFragment.INTERACTION_OPERATOR_CONSIDER;
      case "strict":
        return ICombinedFragment.INTERACTION_OPERATOR_STRICT;
      case "seq":
        return ICombinedFragment.INTERACTION_OPERATOR_SEQ;
      default:
        throw new VpValidationException("Unsupported operator: " + operator);
    }
  }

  public interface ModelElementFactory extends VpModelElementFactory {}
}
