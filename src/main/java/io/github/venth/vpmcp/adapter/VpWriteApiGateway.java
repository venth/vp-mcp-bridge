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
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSequenceFlow;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IDataType;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IFrame;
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
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.IUseCase;
import com.vp.plugin.model.factory.IModelElementFactory;
import com.vp.plugin.model.property.IModelProperty;
import com.vp.plugin.model.property.ITransitProperty;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteApplier;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.ComponentDeploymentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RequirementWriteDelegate;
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
  private final BpmnWriteValidator bpmnWriteValidator;
  private final ActivityStateWriteDelegate activityStateWriteDelegate;
  private final ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate;
  private final RequirementWriteDelegate requirementWriteDelegate;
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
    this.bpmnWriteValidator = new BpmnWriteValidator(this.support);
    this.activityStateWriteDelegate = new ActivityStateWriteDelegate(this.support);
    this.componentDeploymentWriteDelegate = new ComponentDeploymentWriteDelegate(this.support);
    this.requirementWriteDelegate = new RequirementWriteDelegate(this.support);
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
    BpmnWriteValidator.validateBpmnSpecEnums(request.getBpmn());
    ActivityStateWriteDelegate.validateStateMachineSpecEnums(request.getStateMachine());
    ComponentDeploymentWriteDelegate.validateComponentSpecBasic(request.getComponent());
    ComponentDeploymentWriteDelegate.validateDeploymentSpecBasic(request.getDeployment());
    RequirementWriteDelegate.validateRequirementSpecBasic(request.getRequirement());
    RequirementWriteDelegate.validateTestCaseSpecBasic(request.getTestCase());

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
              bpmnWriteValidator.resolveOptionalAttachedHost(project, request.getBpmn());
          IModelElement resolvedRepresents =
              activityStateWriteDelegate.resolveOptionalRepresentsElement(
                  project, request.getActivity());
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
                  BpmnWriteApplier.applyBpmnSpec(
                      element, request.getBpmn(), factory, resolvedAttachedHost);
                }
                if (request.getActivity() != null) {
                  ActivityStateWriteDelegate.applyActivitySpec(
                      element, request.getActivity(), resolvedRepresents, factory);
                }
                if (request.getStateMachine() != null) {
                  ActivityStateWriteDelegate.applyStateMachineSpec(
                      element, request.getStateMachine(), factory);
                }
                if (request.getComponent() != null) {
                  ComponentDeploymentWriteDelegate.applyComponentSpec(
                      element, request.getComponent(), resolvedPortType);
                }
                if (request.getDeployment() != null) {
                  ComponentDeploymentWriteDelegate.applyDeploymentSpec(
                      element, request.getDeployment());
                }
                if (request.getRequirement() != null) {
                  RequirementWriteDelegate.applyRequirementSpec(
                      (IRequirement) element, request.getRequirement());
                }
                if (request.getTestCase() != null) {
                  RequirementWriteDelegate.applyTestCaseSpec(
                      (ITestCase) element, request.getTestCase(), factory);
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
    BpmnWriteValidator.validateBpmnSpecForModelType(request.getBpmn(), normalizedType);
    ActivityStateWriteDelegate.validateActivitySpecForModelType(
        request.getActivity(), normalizedType);
    ActivityStateWriteDelegate.validateStateMachineSpecForModelType(
        request.getStateMachine(), normalizedType);
    ComponentDeploymentWriteDelegate.validateComponentSpecForModelType(
        request.getComponent(), normalizedType);
    ComponentDeploymentWriteDelegate.validateDeploymentSpecForModelType(
        request.getDeployment(), normalizedType);
    RequirementWriteDelegate.validateRequirementSpecForModelType(
        request.getRequirement(), normalizedType);
    RequirementWriteDelegate.validateTestCaseSpecForModelType(
        request.getTestCase(), normalizedType);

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
              bpmnWriteValidator.resolveOptionalAttachedHost(project, request.getBpmn());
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
              activityStateWriteDelegate.resolveOptionalRepresentsElement(
                  project, request.getActivity());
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
                  BpmnWriteApplier.attachBoundaryEventToHost(
                      (IBPIntermediateEvent) created, resolvedAttachedHost);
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
                  BpmnWriteApplier.applyBpmnSpec(created, request.getBpmn(), factory, null);
                }
                if (request.getActivity() != null) {
                  ActivityStateWriteDelegate.applyActivitySpec(
                      created, request.getActivity(), resolvedRepresents, factory);
                }
                if (request.getStateMachine() != null) {
                  ActivityStateWriteDelegate.applyStateMachineSpec(
                      created, request.getStateMachine(), factory);
                }
                if (request.getComponent() != null) {
                  ComponentDeploymentWriteDelegate.applyComponentSpec(
                      created, request.getComponent(), resolvedPortType);
                }
                if (request.getDeployment() != null) {
                  ComponentDeploymentWriteDelegate.applyDeploymentSpec(
                      created, request.getDeployment());
                }
                if (request.getRequirement() != null) {
                  RequirementWriteDelegate.applyRequirementSpec(
                      (IRequirement) created, request.getRequirement());
                }
                if (request.getTestCase() != null) {
                  RequirementWriteDelegate.applyTestCaseSpec(
                      (ITestCase) created, request.getTestCase(), factory);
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
                  VpParentAttachmentSupport.syncDiagramContainment(
                      null, resolvedParentShape, modelElement);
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
      BpmnWriteValidator.validateBpmnSpecForRelationshipType(bpmnSpec, relType);
    }
    ActivityElementSpec activitySpec = request.getActivity();
    if (activitySpec != null) {
      ActivityStateWriteDelegate.validateActivitySpecForRelationshipType(activitySpec, relType);
    }
    StateMachineElementSpec stateMachineSpec = request.getStateMachine();
    if (stateMachineSpec != null) {
      ActivityStateWriteDelegate.validateStateMachineSpecForRelationshipType(
          stateMachineSpec, relType);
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
                  BpmnWriteApplier.applyBpmnSequenceFlowSpec((IBPSequenceFlow) rel, bpmnSpec);
                } else if (bpmnSpec != null && rel instanceof IBPMessageFlow) {
                  BpmnWriteApplier.applyBpmnMessageFlowSpec(
                      (IBPMessageFlow) rel, bpmnSpec, factory);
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
                      ActivityStateWriteDelegate.mergeTransitionGuard(stateMachineSpec, guard);
                  ActivityStateWriteDelegate.applyStateMachineTransitionSpec(
                      (ITransition2) rel, effectiveSmSpec, factory);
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
                ActivityStateWriteDelegate.deleteBehavioralSubElements(element);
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
                    VpParentAttachmentSupport.syncDiagramContainment(
                        currentParent, null, shape.getModelElement());
                  } else if (resolvedTargetParent != null) {
                    if (currentParent != null && currentParent != resolvedTargetParent) {
                      currentParent.removeChild(shape);
                    }
                    if (currentParent != resolvedTargetParent) {
                      resolvedTargetParent.addChild(shape);
                    }
                    VpParentAttachmentSupport.syncDiagramContainment(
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

  private static boolean needsFactoryForUpdate(UpdateElementRequest request) {
    return !request.getSetTaggedValues().isEmpty()
        || (request.getOperation() != null && request.getOperation().hasParameters())
        || (request.getBpmn() != null && request.getBpmn().hasAnyField())
        || (request.getActivity() != null && request.getActivity().hasFlowFields())
        || (request.getStateMachine() != null && request.getStateMachine().hasAnyField())
        || (request.getTestCase() != null && request.getTestCase().hasSteps());
  }

  // ---- Activity & State Machine Validation, Mutation & Orphan-Free Cleanup ----

  private IModelElement resolveOptionalPortTypeElement(
      IProject project, ComponentElementSpec spec) {
    if (spec == null || spec.getTypeId() == null || spec.getTypeId().isEmpty()) {
      return null;
    }
    return resolveTypeElement(project, spec.getTypeId(), "component.typeId");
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

  void validateSequenceFlowEndpoints(IModelElement fromElement, IModelElement toElement) {
    bpmnWriteValidator.validateSequenceFlowEndpoints(fromElement, toElement);
  }

  void validateMessageFlowEndpoints(IModelElement fromElement, IModelElement toElement) {
    bpmnWriteValidator.validateMessageFlowEndpoints(fromElement, toElement);
  }

  void validateBpmnSpecForTargetElement(BpmnElementSpec spec, IModelElement element) {
    bpmnWriteValidator.validateBpmnSpecForTargetElement(spec, element);
  }

  void validateActivitySpecForTargetElement(
      ActivityElementSpec spec, IModelElement element, boolean allowClearGuard) {
    activityStateWriteDelegate.validateActivitySpecForTargetElement(spec, element, allowClearGuard);
  }

  void validateStateMachineSpecForTargetElement(
      StateMachineElementSpec spec, IModelElement element) {
    activityStateWriteDelegate.validateStateMachineSpecForTargetElement(spec, element);
  }

  void validateComponentSpecForTargetElement(ComponentElementSpec spec, IModelElement element) {
    componentDeploymentWriteDelegate.validateComponentSpecForTargetElement(spec, element);
  }

  void validateDeploymentSpecForTargetElement(DeploymentElementSpec spec, IModelElement element) {
    componentDeploymentWriteDelegate.validateDeploymentSpecForTargetElement(spec, element);
  }

  void validateRequirementSpecForTargetElement(RequirementElementSpec spec, IModelElement element) {
    requirementWriteDelegate.validateRequirementSpecForTargetElement(spec, element);
  }

  void validateTestCaseSpecForTargetElement(TestCaseElementSpec spec, IModelElement element) {
    requirementWriteDelegate.validateTestCaseSpecForTargetElement(spec, element);
  }

  static void applyActivityFlowGuard(
      IRelationship relationship, String guardText, VpModelElementFactory factory) {
    ActivityStateWriteDelegate.applyActivityFlowGuard(relationship, guardText, factory);
  }

  public interface ModelElementFactory extends VpModelElementFactory {}
}
