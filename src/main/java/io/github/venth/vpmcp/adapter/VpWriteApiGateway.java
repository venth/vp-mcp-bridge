package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.factory.IModelElementFactory;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.BpmnWriteValidator;
import io.github.venth.vpmcp.adapter.write.CombinedFragmentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.ComponentDeploymentWriteDelegate;
import io.github.venth.vpmcp.adapter.write.DiagramNodeWriteDelegate;
import io.github.venth.vpmcp.adapter.write.DiagramWriteDelegate;
import io.github.venth.vpmcp.adapter.write.ElementWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RelationshipWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RequirementWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RichUmlWriteDelegate;
import io.github.venth.vpmcp.adapter.write.TraceabilityWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactory;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactoryBridge;
import io.github.venth.vpmcp.adapter.write.VpWriteDtoAssembler;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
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
import io.github.venth.vpmcp.domain.ProjectSaveResultDto;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.File;
import java.util.Objects;
import java.util.function.Supplier;

public final class VpWriteApiGateway implements VpWriteGateway {

  private final EdtExecutor edtExecutor;
  private final Supplier<ProjectManager> projectManagerSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final Supplier<? extends VpModelElementFactory> modelElementFactorySupplier;
  private final VpWriteSupport support;
  private final BpmnWriteValidator bpmnWriteValidator;
  private final ActivityStateWriteDelegate activityStateWriteDelegate;
  private final ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate;
  private final RequirementWriteDelegate requirementWriteDelegate;
  private final TraceabilityWriteDelegate traceabilityWriteDelegate;
  private final ElementWriteDelegate elementWriteDelegate;
  private final RelationshipWriteDelegate relationshipWriteDelegate;
  private final DiagramWriteDelegate diagramWriteDelegate;
  private final DiagramNodeWriteDelegate diagramNodeWriteDelegate;
  private final CombinedFragmentWriteDelegate combinedFragmentWriteDelegate;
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
    TextSanitizer sanitizer =
        Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
    ModelLabelResolver modelLabelResolver = new ModelLabelResolver();
    SemanticDetailExtractor semanticDetailExtractor = new SemanticDetailExtractor(sanitizer);
    BpmnDetailExtractor bpmnDetailExtractor = new BpmnDetailExtractor(sanitizer);
    ActivityDetailExtractor activityDetailExtractor = new ActivityDetailExtractor(sanitizer);
    StateMachineDetailExtractor stateMachineDetailExtractor =
        new StateMachineDetailExtractor(sanitizer);
    ComponentDetailExtractor componentDetailExtractor = new ComponentDetailExtractor(sanitizer);
    DeploymentDetailExtractor deploymentDetailExtractor = new DeploymentDetailExtractor(sanitizer);
    RequirementDetailExtractor requirementDetailExtractor =
        new RequirementDetailExtractor(sanitizer);
    TraceabilityService traceabilityService =
        new TraceabilityService(sanitizer, modelLabelResolver);
    this.support = new VpWriteSupport(sanitizer);
    VpWriteDtoAssembler dtoAssembler =
        new VpWriteDtoAssembler(
            this.support,
            modelLabelResolver,
            semanticDetailExtractor,
            bpmnDetailExtractor,
            activityDetailExtractor,
            stateMachineDetailExtractor,
            componentDetailExtractor,
            deploymentDetailExtractor,
            requirementDetailExtractor);
    this.bpmnWriteValidator = new BpmnWriteValidator(this.support);
    this.activityStateWriteDelegate = new ActivityStateWriteDelegate(this.support);
    this.componentDeploymentWriteDelegate = new ComponentDeploymentWriteDelegate(this.support);
    this.requirementWriteDelegate = new RequirementWriteDelegate(this.support);
    RichUmlWriteDelegate richUmlWriteDelegate = new RichUmlWriteDelegate(this.support);
    this.traceabilityWriteDelegate =
        new TraceabilityWriteDelegate(
            this.edtExecutor,
            this::requireActiveProject,
            this::requireModelElementFactory,
            this.support,
            traceabilityService);
    this.elementWriteDelegate =
        new ElementWriteDelegate(
            this.edtExecutor,
            this::requireActiveProject,
            this::requireModelElementFactory,
            this.support,
            dtoAssembler,
            modelLabelResolver,
            this.bpmnWriteValidator,
            this.activityStateWriteDelegate,
            this.componentDeploymentWriteDelegate,
            this.requirementWriteDelegate,
            richUmlWriteDelegate);
    this.relationshipWriteDelegate =
        new RelationshipWriteDelegate(
            this.edtExecutor,
            this::requireActiveProject,
            this::requireDiagramManager,
            this::requireModelElementFactory,
            this.support,
            dtoAssembler,
            this.bpmnWriteValidator);
    this.diagramWriteDelegate =
        new DiagramWriteDelegate(
            this.edtExecutor,
            this::requireActiveProject,
            this::requireDiagramManager,
            this.support);
    this.diagramNodeWriteDelegate =
        new DiagramNodeWriteDelegate(
            this.edtExecutor,
            this::requireActiveProject,
            this::requireDiagramManager,
            this.support,
            dtoAssembler);
    this.combinedFragmentWriteDelegate =
        new CombinedFragmentWriteDelegate(
            this.edtExecutor,
            this::requireActiveProject,
            this::requireDiagramManager,
            this::requireModelElementFactory,
            this.support);
    this.batchMutationExecutor =
        new BatchMutationExecutor(
            this,
            this.edtExecutor,
            this::requireActiveProject,
            this::requireModelElementFactory,
            this.support,
            this.bpmnWriteValidator,
            this.activityStateWriteDelegate,
            this.componentDeploymentWriteDelegate,
            this.requirementWriteDelegate,
            this.traceabilityWriteDelegate,
            stateMachineDetailExtractor);
  }

  @Override
  public BatchMutateResultDto batchMutate(BatchMutateRequest request) {
    return batchMutationExecutor.execute(request);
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
    return traceabilityWriteDelegate.createTraceabilityLink(request);
  }

  @Override
  public DeleteTraceabilityLinkResultDto deleteTraceabilityLink(
      DeleteTraceabilityLinkRequest request) {
    return traceabilityWriteDelegate.deleteTraceabilityLink(request);
  }

  @Override
  public ElementDetailsDto updateElement(String elementId, UpdateElementRequest request) {
    return elementWriteDelegate.updateElement(elementId, request);
  }

  @Override
  public ElementDetailsDto createElement(CreateElementRequest request) {
    return elementWriteDelegate.createElement(request);
  }

  @Override
  public NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request) {
    return diagramNodeWriteDelegate.addDiagramNode(diagramId, request);
  }

  @Override
  public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
    return relationshipWriteDelegate.createRelationship(request);
  }

  @Override
  public DiagramElementRemovalDto removeDiagramElement(String diagramId, String diagramElementId) {
    return diagramWriteDelegate.removeDiagramElement(diagramId, diagramElementId);
  }

  @Override
  public ElementDeletionDto deleteElement(String elementId, boolean confirm) {
    return elementWriteDelegate.deleteElement(elementId, confirm);
  }

  @Override
  public DiagramSummary createDiagram(CreateDiagramRequest request) {
    return diagramWriteDelegate.createDiagram(request);
  }

  @Override
  public SubdiagramLinkDto linkSubdiagram(String elementId, LinkSubdiagramRequest request) {
    return diagramWriteDelegate.linkSubdiagram(elementId, request);
  }

  @Override
  public NodeDto updateDiagramElement(
      String diagramId, String diagramElementId, UpdateDiagramElementRequest request) {
    return diagramNodeWriteDelegate.updateDiagramElement(diagramId, diagramElementId, request);
  }

  @Override
  public DiagramLayoutResultDto layoutDiagram(String diagramId, LayoutDiagramRequest request) {
    return diagramWriteDelegate.layoutDiagram(diagramId, request);
  }

  @Override
  public CreatedCombinedFragmentDto createCombinedFragment(CreateCombinedFragmentRequest request) {
    return combinedFragmentWriteDelegate.createCombinedFragment(request);
  }

  <T> T supplyOnEdt(Supplier<T> supplier) {
    return edtExecutor.supply(supplier);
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

  String sanitizePlain(String input) {
    return support.sanitizePlain(input);
  }

  void removeTransitLink(
      IProject project,
      IModelElement source,
      IModelElement target,
      String sourceId,
      String targetId) {
    traceabilityWriteDelegate.removeTransitLink(project, source, target, sourceId, targetId);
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
