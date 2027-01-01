package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.DiagramManager;
import com.vp.plugin.ExportDiagramAsImageOption;
import com.vp.plugin.ExportDiagramAsImageResult;
import com.vp.plugin.ModelConvertionManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IBaseDiagramElement;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.ActivityEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.BpmnEdgeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.BpmnXmlExportDto;
import io.github.venth.vpmcp.domain.CombinedFragmentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramImageExportDto;
import io.github.venth.vpmcp.domain.DiagramRefDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.ElementChildSummary;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ElementTraceabilityDto;
import io.github.venth.vpmcp.domain.ExportDiagramImageRequest;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.ModelRelationshipDto;
import io.github.venth.vpmcp.domain.ModelTreeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.OrphanAuditResultDto;
import io.github.venth.vpmcp.domain.PackageListDto;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineEdgeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.TestCaseNodeSummaryDto;
import io.github.venth.vpmcp.domain.TraceabilityGraphDto;
import io.github.venth.vpmcp.domain.UseCaseDetailsDto;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpPayloadTooLargeException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.awt.Point;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public final class VpApiGateway implements VpGateway {

  static final int MAX_CHILDREN_SUMMARY = 50;
  static final int MAX_RELATIONSHIPS = 50;
  static final int MAX_DIAGRAMS = 50;
  static final int MAX_SUB_DIAGRAMS = 50;
  static final long MAX_EXPORT_IMAGE_BYTES = 10L * 1024L * 1024L;

  private final EdtExecutor edtExecutor;
  private final Supplier<ProjectManager> projectManagerSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final Supplier<ModelConvertionManager> modelConvertionManagerSupplier;
  private final ProjectHealthService projectHealthService;
  private final TextSanitizer textSanitizer;
  private final ModelLabelResolver modelLabelResolver;
  private final SemanticDetailExtractor semanticDetailExtractor;
  private final BpmnDetailExtractor bpmnDetailExtractor;
  private final ActivityDetailExtractor activityDetailExtractor;
  private final StateMachineDetailExtractor stateMachineDetailExtractor;
  private final ComponentDetailExtractor componentDetailExtractor;
  private final DeploymentDetailExtractor deploymentDetailExtractor;
  private final RequirementDetailExtractor requirementDetailExtractor;
  private final RepositorySearchService repositorySearchService;
  private final RepositoryNavigationService repositoryNavigationService;
  private final TraceabilityService traceabilityService;
  private final UseCaseFlowExtractor useCaseFlowExtractor;
  private final long maxExportImageBytes;

  public VpApiGateway() {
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
        () -> {
          ApplicationManager appManager = ApplicationManager.instance();
          return appManager != null ? appManager.getModelConvertionManager() : null;
        },
        new VpProductMetadata(),
        new TextSanitizer(),
        MAX_EXPORT_IMAGE_BYTES);
  }

  VpApiGateway(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      TextSanitizer textSanitizer) {
    this(edtExecutor, projectManagerSupplier, () -> null, () -> null, textSanitizer);
  }

  VpApiGateway(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      TextSanitizer textSanitizer) {
    this(edtExecutor, projectManagerSupplier, diagramManagerSupplier, () -> null, textSanitizer);
  }

  VpApiGateway(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      Supplier<ModelConvertionManager> modelConvertionManagerSupplier,
      TextSanitizer textSanitizer) {
    this(
        edtExecutor,
        projectManagerSupplier,
        diagramManagerSupplier,
        modelConvertionManagerSupplier,
        textSanitizer,
        MAX_EXPORT_IMAGE_BYTES);
  }

  VpApiGateway(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      Supplier<ModelConvertionManager> modelConvertionManagerSupplier,
      TextSanitizer textSanitizer,
      long maxExportImageBytes) {
    this(
        edtExecutor,
        projectManagerSupplier,
        diagramManagerSupplier,
        modelConvertionManagerSupplier,
        new VpProductMetadata(() -> null, () -> null),
        textSanitizer,
        maxExportImageBytes);
  }

  VpApiGateway(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      Supplier<ModelConvertionManager> modelConvertionManagerSupplier,
      VpProductMetadata vpProductMetadata,
      TextSanitizer textSanitizer,
      long maxExportImageBytes) {
    if (maxExportImageBytes <= 0L) {
      throw new IllegalArgumentException("maxExportImageBytes must be positive");
    }
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectManagerSupplier =
        Objects.requireNonNull(projectManagerSupplier, "projectManagerSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
    this.modelConvertionManagerSupplier =
        Objects.requireNonNull(
            modelConvertionManagerSupplier, "modelConvertionManagerSupplier must not be null");
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
    this.projectHealthService =
        new ProjectHealthService(
            Objects.requireNonNull(vpProductMetadata, "vpProductMetadata must not be null"),
            this.textSanitizer);
    this.modelLabelResolver = new ModelLabelResolver();
    this.semanticDetailExtractor = new SemanticDetailExtractor(this.textSanitizer);
    this.bpmnDetailExtractor = new BpmnDetailExtractor(this.textSanitizer);
    this.activityDetailExtractor = new ActivityDetailExtractor(this.textSanitizer);
    this.stateMachineDetailExtractor = new StateMachineDetailExtractor(this.textSanitizer);
    this.componentDetailExtractor = new ComponentDetailExtractor(this.textSanitizer);
    this.deploymentDetailExtractor = new DeploymentDetailExtractor(this.textSanitizer);
    this.requirementDetailExtractor = new RequirementDetailExtractor(this.textSanitizer);
    this.repositorySearchService =
        new RepositorySearchService(this.textSanitizer, this.modelLabelResolver);
    this.repositoryNavigationService =
        new RepositoryNavigationService(this.textSanitizer, this.modelLabelResolver);
    this.traceabilityService = new TraceabilityService(this.textSanitizer, this.modelLabelResolver);
    this.useCaseFlowExtractor = new UseCaseFlowExtractor(this.textSanitizer);
    this.maxExportImageBytes = maxExportImageBytes;
  }

  @Override
  public HealthStatus getHealth() {
    return edtExecutor.supply(() -> projectHealthService.buildHealth(resolveActiveProject()));
  }

  @Override
  public ProjectInfoDto getProjectInfo() {
    return edtExecutor.supply(
        () ->
            projectHealthService.buildProjectInfo(
                repositoryNavigationService, resolveActiveProject()));
  }

  @Override
  public PackageListDto listPackages(String rootElementId, int maxDepth) {
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          return repositoryNavigationService.listPackages(project, rootElementId, maxDepth);
        });
  }

  @Override
  public ModelTreeDto getModelTree(
      String rootElementId,
      int maxDepth,
      List<String> types,
      boolean offDiagramOnly,
      int maxNodes) {
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          return repositoryNavigationService.getModelTree(
              project, rootElementId, maxDepth, types, offDiagramOnly, maxNodes);
        });
  }

  @Override
  public OrphanAuditResultDto findOrphanElements(
      String rootElementId, List<String> types, boolean includeDuplicates, String duplicateScope) {
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          return repositoryNavigationService.findOrphanElements(
              project, rootElementId, types, includeDuplicates, duplicateScope);
        });
  }

  @Override
  public Optional<TraceabilityGraphDto> getTraceability(
      String elementId, String direction, int maxDepth, List<String> linkKinds, int maxNodes) {
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          return traceabilityService.getTraceability(
              project, elementId, direction, maxDepth, linkKinds, maxNodes);
        });
  }

  @Override
  public List<DiagramSummary> listDiagrams() {
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          if (project == null) {
            return List.of();
          }
          IDiagramUIModel[] diagrams = project.toDiagramArray();
          if (diagrams == null || diagrams.length == 0) {
            return List.of();
          }
          List<DiagramSummary> summaries = new ArrayList<>(diagrams.length);
          for (IDiagramUIModel diagram : diagrams) {
            if (diagram == null) {
              continue;
            }
            summaries.add(
                new DiagramSummary(
                    sanitizePlain(diagram.getId()),
                    sanitizePlain(diagram.getName()),
                    sanitizePlain(diagram.getType())));
          }
          return List.copyOf(summaries);
        });
  }

  @Override
  public Optional<DiagramGraph> getDiagram(
      String diagramId, boolean includeBounds, boolean includeDocs) {
    Objects.requireNonNull(diagramId, "diagramId must not be null");
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          if (project == null) {
            return Optional.empty();
          }
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            return Optional.empty();
          }
          return Optional.of(extractDiagramGraph(diagram, includeBounds, includeDocs));
        });
  }

  @Override
  public Optional<DiagramGraph> getActiveDiagram(boolean includeBounds, boolean includeDocs) {
    return edtExecutor.supply(
        () -> {
          DiagramManager diagramManager = diagramManagerSupplier.get();
          if (diagramManager == null) {
            return Optional.empty();
          }
          IDiagramUIModel diagram = diagramManager.getActiveDiagram();
          if (diagram == null) {
            return Optional.empty();
          }
          return Optional.of(extractDiagramGraph(diagram, includeBounds, includeDocs));
        });
  }

  private DiagramGraph extractDiagramGraph(
      IDiagramUIModel diagram, boolean includeBounds, boolean includeDocs) {
    String id = sanitizePlain(diagram.getId());
    String name = sanitizePlain(diagram.getName());
    String type = sanitizePlain(diagram.getType());
    String diagramDocs = includeDocs ? extractDiagramDocumentation(diagram) : "";

    List<NodeDto> nodes = extractNodes(diagram, includeBounds, includeDocs);
    List<EdgeDto> edges = extractEdges(diagram, includeDocs);

    return new DiagramGraph(id, name, type, diagramDocs, nodes, edges);
  }

  @Override
  public Optional<ElementDetailsDto> getElement(
      String elementId,
      boolean includeChildren,
      boolean includeRelationships,
      boolean includeDiagrams,
      boolean includeTaggedValues,
      boolean includeScenarios) {
    Objects.requireNonNull(elementId, "elementId must not be null");
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          if (project == null) {
            return Optional.empty();
          }
          IModelElement element = findModelElementById(project, elementId);
          if (element == null) {
            return Optional.empty();
          }

          String id = sanitizePlain(element.getId());
          ModelLabelResolver.ResolvedLabel resolved = modelLabelResolver.resolve(element);
          String name = sanitizePlain(resolved.name());
          Optional<String> classifierId = sanitizeOptionalPlain(resolved.classifierId());
          String modelType = sanitizePlain(element.getModelType());
          IModelElement parent = element.getParent();
          String parentId = parent != null ? sanitizePlain(parent.getId()) : "";
          IModelElement[] rawChildren = element.toChildArray();
          List<String> childIds = extractChildIds(rawChildren);
          List<String> stereotypes = extractStereotypes(element);
          String documentation = extractElementDocumentation(element);

          Optional<List<ElementChildSummary>> childrenOpt = Optional.empty();
          boolean childrenTruncated = false;
          if (includeChildren) {
            ChildrenExtractionResult childrenResult = extractChildSummaries(rawChildren);
            childrenOpt = Optional.of(childrenResult.children);
            childrenTruncated = childrenResult.truncated;
          }

          Optional<List<ModelRelationshipDto>> relationshipsOpt = Optional.empty();
          boolean relationshipsTruncated = false;
          if (includeRelationships) {
            RelationshipsExtractionResult relsResult = extractRelationships(project, element);
            relationshipsOpt = Optional.of(relsResult.relationships);
            relationshipsTruncated = relsResult.truncated;
          }

          Optional<List<DiagramRefDto>> diagramsOpt = Optional.empty();
          boolean diagramsTruncated = false;
          Optional<List<DiagramRefDto>> subDiagramsOpt = Optional.empty();
          boolean subDiagramsTruncated = false;
          if (includeDiagrams) {
            DiagramsExtractionResult whereUsedResult = extractWhereUsedDiagrams(element);
            diagramsOpt = Optional.of(whereUsedResult.diagrams);
            diagramsTruncated = whereUsedResult.truncated;

            DiagramsExtractionResult subDiagramsResult = extractSubDiagrams(element);
            subDiagramsOpt = Optional.of(subDiagramsResult.diagrams);
            subDiagramsTruncated = subDiagramsResult.truncated;
          }

          Optional<List<TaggedValueDto>> taggedValuesOpt = Optional.empty();
          boolean taggedValuesTruncated = false;
          if (includeTaggedValues) {
            SemanticDetailExtractor.TaggedValuesResult tvResult =
                semanticDetailExtractor.extractTaggedValues(element);
            taggedValuesOpt = Optional.of(tvResult.items());
            taggedValuesTruncated = tvResult.truncated();
          }

          Optional<OperationDetailsDto> operationOpt =
              semanticDetailExtractor.extractOperationDetails(element);
          Optional<AttributeDetailsDto> attributeOpt =
              semanticDetailExtractor.extractAttributeDetails(element);
          Optional<MessageDetailsDto> messageOpt =
              semanticDetailExtractor.extractMessageDetails(element);

          Optional<UseCaseDetailsDto> useCaseOpt =
              includeScenarios ? useCaseFlowExtractor.extract(element) : Optional.empty();
          Optional<CombinedFragmentDetailsDto> combinedFragmentOpt =
              semanticDetailExtractor.extractCombinedFragmentDetails(element);
          Optional<BpmnDetailsDto> bpmnOpt = bpmnDetailExtractor.extractDetails(element);
          Optional<ElementTraceabilityDto> traceabilityOpt =
              traceabilityService.extractDirectTraceability(project, element);
          Optional<ActivityDetailsDto> activityOpt =
              activityDetailExtractor.extractDetails(element, project);
          Optional<StateMachineDetailsDto> stateMachineOpt =
              stateMachineDetailExtractor.extractDetails(element);
          Optional<ComponentDetailsDto> componentOpt =
              componentDetailExtractor.extractDetails(element);
          Optional<DeploymentDetailsDto> deploymentOpt =
              deploymentDetailExtractor.extractDetails(element);
          Optional<RequirementDetailsDto> requirementOpt =
              requirementDetailExtractor.extractRequirementDetails(element);
          Optional<TestCaseDetailsDto> testCaseOpt =
              requirementDetailExtractor.extractTestCaseDetails(element);

          return Optional.of(
              new ElementDetailsDto(
                  id,
                  name,
                  modelType,
                  parentId,
                  childIds,
                  stereotypes,
                  documentation,
                  childrenOpt,
                  childrenTruncated,
                  classifierId,
                  relationshipsOpt,
                  relationshipsTruncated,
                  diagramsOpt,
                  diagramsTruncated,
                  subDiagramsOpt,
                  subDiagramsTruncated,
                  taggedValuesOpt,
                  taggedValuesTruncated,
                  operationOpt,
                  attributeOpt,
                  messageOpt,
                  useCaseOpt,
                  combinedFragmentOpt,
                  bpmnOpt,
                  traceabilityOpt,
                  activityOpt,
                  stateMachineOpt,
                  componentOpt,
                  deploymentOpt,
                  requirementOpt,
                  testCaseOpt));
        });
  }

  @Override
  public ElementSearchResultDto searchElements(
      String query, String modelType, String stereotype, int limit, int offset) {
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          return repositorySearchService.search(
              project, query, modelType, stereotype, limit, offset);
        });
  }

  @Override
  public Optional<DiagramImageExportDto> exportDiagramImage(
      String diagramId, ExportDiagramImageRequest request) {
    if (!IdValidator.isValid(diagramId)) {
      throw new VpValidationException("Invalid diagramId");
    }
    ExportDiagramImageRequest effective =
        request != null ? request : new ExportDiagramImageRequest(null, null);
    String format = effective.getFormat();
    if (!ExportDiagramImageRequest.isSupportedFormat(format)) {
      throw new VpValidationException("Unsupported export format: " + format);
    }
    double scale = effective.getEffectiveScale();
    if (!ExportDiagramImageRequest.isValidScale(scale)) {
      throw new VpValidationException(
          "scale must be between "
              + ExportDiagramImageRequest.MIN_SCALE
              + " and "
              + ExportDiagramImageRequest.MAX_SCALE);
    }

    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          if (project == null) {
            return Optional.empty();
          }
          IDiagramUIModel diagram = project.getDiagramById(diagramId);
          if (diagram == null) {
            return Optional.empty();
          }
          ModelConvertionManager modelConvertionManager = modelConvertionManagerSupplier.get();
          if (modelConvertionManager == null) {
            throw new IllegalStateException(
                "Visual Paradigm ModelConvertionManager is unavailable");
          }
          int imageType =
              ExportDiagramImageRequest.FORMAT_SVG.equals(format)
                  ? ExportDiagramAsImageOption.IMAGE_TYPE_SVG
                  : ExportDiagramAsImageOption.IMAGE_TYPE_PNG;
          ExportDiagramAsImageOption option = new ExportDiagramAsImageOption(imageType);
          option.setScale((float) scale);

          Path tempFile = null;
          try {
            tempFile = Files.createTempFile("vp-mcp-export-", "." + format);
            modelConvertionManager.exportDiagramAsImage(diagram, tempFile.toFile(), option);
            long fileSize = Files.size(tempFile);
            if (fileSize == 0L) {
              throw new IllegalStateException(
                  "Visual Paradigm produced an empty image export for diagram " + diagramId);
            }
            if (fileSize > maxExportImageBytes) {
              throw new VpPayloadTooLargeException(
                  "Exported diagram image exceeds maximum allowed size of "
                      + maxExportImageBytes
                      + " bytes (got "
                      + fileSize
                      + " bytes)");
            }
            byte[] bytes = Files.readAllBytes(tempFile);
            Integer width = null;
            Integer height = null;
            ExportDiagramAsImageResult result = option.getResult();
            if (result != null) {
              if (result.getScaledWidth() > 0 && result.getScaledHeight() > 0) {
                width = result.getScaledWidth();
                height = result.getScaledHeight();
              } else if (result.getOriginalWidth() > 0 && result.getOriginalHeight() > 0) {
                width = result.getOriginalWidth();
                height = result.getOriginalHeight();
              }
            }
            String safeDiagramId = sanitizePlain(diagram.getId());
            if (ExportDiagramImageRequest.FORMAT_SVG.equals(format)) {
              return Optional.of(
                  DiagramImageExportDto.svg(
                      safeDiagramId, width, height, new String(bytes, StandardCharsets.UTF_8)));
            }
            return Optional.of(
                DiagramImageExportDto.png(
                    safeDiagramId, width, height, Base64.getEncoder().encodeToString(bytes)));
          } catch (IOException e) {
            throw new UncheckedIOException("Failed to export diagram image for " + diagramId, e);
          } finally {
            if (tempFile != null) {
              try {
                Files.deleteIfExists(tempFile);
              } catch (IOException ignored) {
                // Best-effort temp file cleanup
              }
            }
          }
        });
  }

  @Override
  public Optional<BpmnXmlExportDto> exportBpmnXml(String diagramId, boolean includeVpExtensions) {
    return edtExecutor.supply(
        () ->
            BpmnXmlExportService.export(
                resolveActiveProject(),
                modelConvertionManagerSupplier,
                diagramId,
                includeVpExtensions));
  }

  private IProject resolveActiveProject() {
    ProjectManager projectManager = projectManagerSupplier.get();
    return projectManager != null ? projectManager.getProject() : null;
  }

  private IModelElement findModelElementById(IProject project, String elementId) {
    IModelElement direct = project.getModelElementById(elementId);
    if (direct != null) {
      return direct;
    }
    Iterator<?> iterator = project.allLevelModelElementIterator();
    if (iterator == null) {
      return null;
    }
    Set<IModelElement> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    while (iterator.hasNext()) {
      Object candidate = iterator.next();
      if (candidate instanceof IModelElement) {
        IModelElement found = findInSubtree((IModelElement) candidate, elementId, visited);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  private IModelElement findInSubtree(
      IModelElement current, String targetId, Set<IModelElement> visited) {
    if (current == null || !visited.add(current)) {
      return null;
    }
    if (targetId.equals(sanitizePlain(current.getId()))) {
      return current;
    }
    IModelElement[] children = current.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        IModelElement found = findInSubtree(child, targetId, visited);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  private List<NodeDto> extractNodes(
      IDiagramUIModel diagram, boolean includeBounds, boolean includeDocs) {
    IShapeUIModel[] topShapes = diagram.toShapeUIModelArray();
    if (topShapes == null || topShapes.length == 0) {
      return List.of();
    }

    List<IShapeUIModel> orderedShapes = new ArrayList<>(topShapes.length);
    Set<IShapeUIModel> visitedInstances = Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> seenIds = new HashSet<>();
    Map<IShapeUIModel, IDiagramElement> inferredParents = new IdentityHashMap<>();

    for (IShapeUIModel shape : topShapes) {
      collectShapesRecursively(
          shape, null, orderedShapes, visitedInstances, seenIds, inferredParents);
    }

    boolean isActivityDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM.equals(diagram.getType());
    boolean isStateDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_STATE_DIAGRAM.equals(diagram.getType());
    boolean isComponentDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_COMPONENT_DIAGRAM.equals(diagram.getType());
    boolean isDeploymentDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_DEPLOYMENT_DIAGRAM.equals(diagram.getType());
    boolean isRequirementDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM.equals(diagram.getType());

    Map<String, String> modelElementIdToShapeId = new HashMap<>(orderedShapes.size());
    Map<String, String> partitionShapeByContainedModelId = new HashMap<>();
    for (IShapeUIModel shape : orderedShapes) {
      String shapeId = sanitizePlain(shape.getId());
      IModelElement model = shape.getModelElement();
      if (!shapeId.isEmpty() && model != null) {
        String modelId = sanitizePlain(model.getId());
        if (!modelId.isEmpty()) {
          modelElementIdToShapeId.putIfAbsent(modelId, shapeId);
        }
        if (isActivityDiagram && model instanceof IActivityPartition) {
          IModelElement[] contained = ((IActivityPartition) model).toContainedElementArray();
          if (contained != null) {
            for (IModelElement child : contained) {
              if (child != null) {
                String childModelId = sanitizePlain(child.getId());
                if (!childModelId.isEmpty()) {
                  partitionShapeByContainedModelId.putIfAbsent(childModelId, shapeId);
                }
              }
            }
          }
        }
      }
    }

    InteractionActivationParentResolver activationParents =
        InteractionActivationParentResolver.forDiagram(
            diagram, orderedShapes, seenIds, modelElementIdToShapeId, this::sanitizePlain);
    List<NodeDto> nodes = new ArrayList<>(orderedShapes.size());
    for (IShapeUIModel shape : orderedShapes) {
      nodes.add(
          mapShapeToNode(
              shape,
              inferredParents.get(shape),
              modelElementIdToShapeId,
              partitionShapeByContainedModelId,
              activationParents,
              isActivityDiagram,
              isStateDiagram,
              isComponentDiagram,
              isDeploymentDiagram,
              isRequirementDiagram,
              includeBounds,
              includeDocs));
    }
    return List.copyOf(nodes);
  }

  private void collectShapesRecursively(
      IShapeUIModel shape,
      IDiagramElement containerParent,
      List<IShapeUIModel> orderedShapes,
      Set<IShapeUIModel> visitedInstances,
      Set<String> seenIds,
      Map<IShapeUIModel, IDiagramElement> inferredParents) {
    if (shape == null) {
      return;
    }
    if (containerParent != null) {
      inferredParents.putIfAbsent(shape, containerParent);
    }
    if (!visitedInstances.add(shape)) {
      return;
    }
    String shapeId = sanitizePlain(shape.getId());
    if (!shapeId.isEmpty() && !seenIds.add(shapeId)) {
      return;
    }

    orderedShapes.add(shape);

    IShapeUIModel[] children = shape.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        collectShapesRecursively(
            child, shape, orderedShapes, visitedInstances, seenIds, inferredParents);
      }
    }
  }

  private NodeDto mapShapeToNode(
      IShapeUIModel shape,
      IDiagramElement fallbackParent,
      Map<String, String> modelElementIdToShapeId,
      Map<String, String> partitionShapeByContainedModelId,
      InteractionActivationParentResolver activationParents,
      boolean isActivityDiagram,
      boolean isStateDiagram,
      boolean isComponentDiagram,
      boolean isDeploymentDiagram,
      boolean isRequirementDiagram,
      boolean includeBounds,
      boolean includeDocs) {
    String id = sanitizePlain(shape.getId());
    String shapeType = sanitizePlain(shape.getShapeType());
    IModelElement model = shape.getModelElement();

    String modelElementId = model != null ? sanitizePlain(model.getId()) : "";
    String modelType = model != null ? sanitizePlain(model.getModelType()) : "";
    ModelLabelResolver.ResolvedLabel resolved = modelLabelResolver.resolve(model, shape);
    String name = sanitizePlain(resolved.name());
    Optional<String> classifierId = sanitizeOptionalPlain(resolved.classifierId());

    IDiagramElement parent = shape.getParent();
    if (parent == null) {
      parent = shape.getGroupParent();
    }
    if (parent == null) {
      parent = fallbackParent;
    }
    String parentId = parent != null ? sanitizePlain(parent.getId()) : "";
    if (parentId.isEmpty() && model != null) {
      IModelElement modelParent = model.getParent();
      if (modelParent != null) {
        String modelParentId = sanitizePlain(modelParent.getId());
        String parentShapeId = modelElementIdToShapeId.get(modelParentId);
        if (parentShapeId != null && !parentShapeId.equals(id)) {
          parentId = parentShapeId;
        }
      }
    }
    if (parentId.isEmpty() && isActivityDiagram && !modelElementId.isEmpty()) {
      String partitionShapeId = partitionShapeByContainedModelId.get(modelElementId);
      if (partitionShapeId != null && !partitionShapeId.equals(id)) {
        parentId = partitionShapeId;
      }
    }
    parentId = activationParents.resolveParentId(parentId, id, shapeType, model, modelElementId);

    List<String> stereotypes = extractStereotypes(model);
    Optional<String> documentation =
        includeDocs
            ? Optional.of(model != null ? extractElementDocumentation(model) : "")
            : Optional.empty();
    Optional<BoundsDto> bounds =
        includeBounds
            ? Optional.of(
                new BoundsDto(shape.getX(), shape.getY(), shape.getWidth(), shape.getHeight()))
            : Optional.empty();
    Optional<String> operator = extractInteractionOperator(model);
    Optional<String> guard = extractInteractionGuard(model);
    List<String> subDiagramIds = extractSubDiagramIds(model);
    Optional<BpmnNodeSummaryDto> bpmnSummary = bpmnDetailExtractor.extractNodeSummary(model, shape);
    Optional<ActivityNodeSummaryDto> activitySummary =
        isActivityDiagram
            ? activityDetailExtractor.extractNodeSummary(model, shape)
            : Optional.empty();
    Optional<StateMachineNodeSummaryDto> stateMachineSummary =
        isStateDiagram
            ? stateMachineDetailExtractor.extractNodeSummary(model, shape)
            : Optional.empty();
    Optional<ComponentNodeSummaryDto> componentSummary =
        isComponentDiagram
            ? componentDetailExtractor.extractNodeSummary(model, shape)
            : Optional.empty();
    Optional<DeploymentNodeSummaryDto> deploymentSummary =
        isDeploymentDiagram
            ? deploymentDetailExtractor.extractNodeSummary(model, shape)
            : Optional.empty();
    Optional<RequirementNodeSummaryDto> requirementSummary =
        isRequirementDiagram
            ? requirementDetailExtractor.extractRequirementNodeSummary(model, shape)
            : Optional.empty();
    Optional<TestCaseNodeSummaryDto> testCaseSummary =
        isRequirementDiagram
            ? requirementDetailExtractor.extractTestCaseNodeSummary(model)
            : Optional.empty();

    return new NodeDto(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        stereotypes,
        documentation,
        bounds,
        operator,
        guard,
        classifierId,
        subDiagramIds,
        bpmnSummary,
        activitySummary,
        stateMachineSummary,
        componentSummary,
        deploymentSummary,
        requirementSummary,
        testCaseSummary);
  }

  private Optional<String> extractInteractionOperator(IModelElement model) {
    if (model instanceof ICombinedFragment) {
      String rawOperator = sanitizePlain(((ICombinedFragment) model).getInteractionOperator());
      if (!rawOperator.isEmpty()) {
        return Optional.of(rawOperator);
      }
    }
    return Optional.empty();
  }

  private Optional<String> extractInteractionGuard(IModelElement model) {
    if (model instanceof IInteractionOperand) {
      IInteractionConstraint guardConstraint = ((IInteractionOperand) model).getGuard();
      if (guardConstraint != null) {
        String rawGuard = sanitizePlain(guardConstraint.getConstraint());
        if (!rawGuard.isEmpty()) {
          return Optional.of(rawGuard);
        }
      }
    }
    return Optional.empty();
  }

  private List<EdgeDto> extractEdges(IDiagramUIModel diagram, boolean includeDocs) {
    IConnectorUIModel[] connectors = diagram.toConnectorUIModelArray();
    if (connectors == null || connectors.length == 0) {
      return List.of();
    }
    boolean isActivityDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM.equals(diagram.getType());
    boolean isStateDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_STATE_DIAGRAM.equals(diagram.getType());
    boolean isComponentDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_COMPONENT_DIAGRAM.equals(diagram.getType());
    boolean isDeploymentDiagram =
        IDiagramTypeConstants.DIAGRAM_TYPE_DEPLOYMENT_DIAGRAM.equals(diagram.getType());

    List<SortableEdge> sortableEdges = new ArrayList<>(connectors.length);
    for (IConnectorUIModel connector : connectors) {
      if (connector == null) {
        continue;
      }
      String id = sanitizePlain(connector.getId());
      String shapeType = sanitizePlain(connector.getShapeType());
      IModelElement model = connector.getModelElement();

      String modelElementId = model != null ? sanitizePlain(model.getId()) : "";
      String name = model != null ? sanitizePlain(model.getName()) : "";
      String modelType = model != null ? sanitizePlain(model.getModelType()) : "";

      boolean inverted = VpRelationshipDirection.hasInvertedVpEndpoints(connector);
      String rawFromId = resolveEndpointId(connector.getFromShape(), connector.getFromConnector());
      String rawToId = resolveEndpointId(connector.getToShape(), connector.getToConnector());
      String sourceId = inverted ? rawToId : rawFromId;
      String targetId = inverted ? rawFromId : rawToId;

      Optional<String> documentation =
          includeDocs
              ? Optional.of(model != null ? extractElementDocumentation(model) : "")
              : Optional.empty();
      Optional<MessageDetailsDto> messageDetails =
          model != null ? semanticDetailExtractor.extractMessageDetails(model) : Optional.empty();
      Optional<BpmnEdgeSummaryDto> bpmnSummary =
          model != null ? bpmnDetailExtractor.extractEdgeSummary(model) : Optional.empty();
      Optional<ActivityEdgeSummaryDto> activitySummary =
          (isActivityDiagram && model != null)
              ? activityDetailExtractor.extractEdgeSummary(model)
              : Optional.empty();
      Optional<StateMachineEdgeSummaryDto> stateMachineSummary =
          (isStateDiagram && model != null)
              ? stateMachineDetailExtractor.extractEdgeSummary(model)
              : Optional.empty();
      Optional<ComponentEdgeSummaryDto> componentSummary =
          (isComponentDiagram && model != null)
              ? componentDetailExtractor.extractEdgeSummary(model)
              : Optional.empty();
      Optional<DeploymentEdgeSummaryDto> deploymentSummary =
          (isDeploymentDiagram && model != null)
              ? deploymentDetailExtractor.extractEdgeSummary(model)
              : Optional.empty();

      Point firstPoint = extractFirstPoint(connector);
      int sortY = firstPoint != null ? firstPoint.y : Integer.MAX_VALUE;
      int sortX = firstPoint != null ? firstPoint.x : Integer.MAX_VALUE;

      sortableEdges.add(
          new SortableEdge(
              new EdgeDto(
                  id,
                  modelElementId,
                  name,
                  shapeType,
                  modelType,
                  sourceId,
                  targetId,
                  documentation,
                  messageDetails,
                  bpmnSummary,
                  activitySummary,
                  stateMachineSummary,
                  componentSummary,
                  deploymentSummary),
              sortY,
              sortX));
    }

    sortableEdges.sort(
        Comparator.comparingInt((SortableEdge e) -> e.sortY)
            .thenComparingInt(e -> e.sortX)
            .thenComparing(e -> e.edge.getId()));

    List<EdgeDto> edges = new ArrayList<>(sortableEdges.size());
    for (SortableEdge sortable : sortableEdges) {
      edges.add(sortable.edge);
    }
    return List.copyOf(edges);
  }

  private static Point extractFirstPoint(IConnectorUIModel connector) {
    Point[] points = connector.getPoints();
    if (points != null && points.length > 0) {
      return points[0];
    }
    return null;
  }

  private String resolveEndpointId(
      IShapeUIModel shapeEndpoint, IConnectorUIModel connectorEndpoint) {
    IBaseDiagramElement endpoint = shapeEndpoint != null ? shapeEndpoint : connectorEndpoint;
    return endpoint != null ? sanitizePlain(endpoint.getId()) : "";
  }

  private List<String> extractChildIds(IModelElement[] children) {
    if (children == null || children.length == 0) {
      return List.of();
    }
    List<String> childIds = new ArrayList<>(children.length);
    for (IModelElement child : children) {
      if (child == null) {
        continue;
      }
      String childId = sanitizePlain(child.getId());
      if (!childId.isEmpty()) {
        childIds.add(childId);
      }
    }
    return List.copyOf(childIds);
  }

  private ChildrenExtractionResult extractChildSummaries(IModelElement[] children) {
    if (children == null || children.length == 0) {
      return new ChildrenExtractionResult(List.of(), false);
    }
    List<ElementChildSummary> summaries =
        new ArrayList<>(Math.min(children.length, MAX_CHILDREN_SUMMARY));
    boolean truncated = false;
    for (IModelElement child : children) {
      if (child == null) {
        continue;
      }
      if (summaries.size() >= MAX_CHILDREN_SUMMARY) {
        truncated = true;
        break;
      }
      ModelLabelResolver.ResolvedLabel resolved = modelLabelResolver.resolve(child);
      summaries.add(
          new ElementChildSummary(
              sanitizePlain(child.getId()),
              sanitizePlain(resolved.name()),
              sanitizePlain(child.getModelType()),
              extractStereotypes(child),
              sanitizeOptionalPlain(resolved.classifierId())));
    }
    return new ChildrenExtractionResult(List.copyOf(summaries), truncated);
  }

  private List<String> extractSubDiagramIds(IModelElement model) {
    if (model == null) {
      return List.of();
    }
    IDiagramUIModel[] subDiagrams = model.toSubDiagramArray();
    if (subDiagrams == null || subDiagrams.length == 0) {
      return List.of();
    }
    Set<String> ids = new LinkedHashSet<>(subDiagrams.length);
    for (IDiagramUIModel subDiagram : subDiagrams) {
      if (subDiagram == null) {
        continue;
      }
      String subId = sanitizePlain(subDiagram.getId());
      if (!subId.isEmpty()) {
        ids.add(subId);
      }
    }
    return List.copyOf(ids);
  }

  private RelationshipsExtractionResult extractRelationships(
      IProject project, IModelElement element) {
    List<ModelRelationshipDto> result = new ArrayList<>();
    Set<String> seenKeys = new HashSet<>();
    boolean[] truncated = {false};

    collectSimpleRelationships(
        element.toFromRelationshipArray(), true, result, seenKeys, truncated);
    collectSimpleRelationships(element.toToRelationshipArray(), false, result, seenKeys, truncated);
    collectEndRelationships(
        element.toFromRelationshipEndArray(), "OUTGOING", true, result, seenKeys, truncated);
    collectEndRelationships(
        element.toToRelationshipEndArray(), "INCOMING", false, result, seenKeys, truncated);

    collectTransitModelNeighbors(
        traceabilityService.resolveTransitNeighbors(
            project, element, TraceabilityService.PROP_TRANSIT_FROM),
        "TRANSIT_FROM",
        result,
        seenKeys,
        truncated);
    collectTransitModelNeighbors(
        traceabilityService.resolveTransitNeighbors(
            project, element, TraceabilityService.PROP_TRANSIT_TO),
        "TRANSIT_TO",
        result,
        seenKeys,
        truncated);

    if (element instanceof IHasChildrenBaseModelElement) {
      IHasChildrenBaseModelElement hasChildren = (IHasChildrenBaseModelElement) element;
      collectTransitRelationships(
          project, hasChildren.getTransitFrom(), "TRANSIT_FROM", result, seenKeys, truncated);
      collectTransitRelationships(
          project, hasChildren.getTransitTo(), "TRANSIT_TO", result, seenKeys, truncated);
    }

    return new RelationshipsExtractionResult(List.copyOf(result), truncated[0]);
  }

  private void collectSimpleRelationships(
      ISimpleRelationship[] relationships,
      boolean outgoing,
      List<ModelRelationshipDto> result,
      Set<String> seenKeys,
      boolean[] truncated) {
    if (relationships == null || relationships.length == 0) {
      return;
    }
    for (ISimpleRelationship rel : relationships) {
      if (rel == null) {
        continue;
      }
      String direction = VpRelationshipDirection.logicalDirection(rel, outgoing);
      IModelElement otherEnd = VpRelationshipDirection.oppositeElement(rel, outgoing);
      addRelationshipCandidate(
          buildRelationshipDto(rel, direction, otherEnd), result, seenKeys, truncated);
    }
  }

  private void collectEndRelationships(
      IRelationshipEnd[] ends,
      String direction,
      boolean outgoing,
      List<ModelRelationshipDto> result,
      Set<String> seenKeys,
      boolean[] truncated) {
    if (ends == null || ends.length == 0) {
      return;
    }
    for (IRelationshipEnd end : ends) {
      if (end == null) {
        continue;
      }
      IEndRelationship rel = end.getEndRelationship();
      if (rel == null) {
        continue;
      }
      IModelElement otherEnd = resolveOppositeModelElement(end, rel, outgoing);
      addRelationshipCandidate(
          buildRelationshipDto(rel, direction, otherEnd), result, seenKeys, truncated);
    }
  }

  private IModelElement resolveOppositeModelElement(
      IRelationshipEnd end, IEndRelationship rel, boolean outgoing) {
    IRelationshipEnd oppositeEnd = end.getOppositeEnd();
    if (oppositeEnd != null && oppositeEnd.getModelElement() != null) {
      return oppositeEnd.getModelElement();
    }
    return outgoing ? rel.getTo() : rel.getFrom();
  }

  private void collectTransitModelNeighbors(
      List<IModelElement> neighbors,
      String direction,
      List<ModelRelationshipDto> result,
      Set<String> seenKeys,
      boolean[] truncated) {
    for (IModelElement target : neighbors) {
      if (target == null) {
        continue;
      }
      String otherEndId = sanitizePlain(target.getId());
      if (otherEndId.isEmpty()) {
        continue;
      }
      String otherEndName = sanitizePlain(modelLabelResolver.resolve(target).name());
      String otherEndModelType = sanitizePlain(target.getModelType());
      addRelationshipCandidate(
          new ModelRelationshipDto(
              "", "Transit", "", direction, otherEndId, otherEndName, otherEndModelType, List.of()),
          result,
          seenKeys,
          truncated);
    }
  }

  private void collectTransitRelationships(
      IProject project,
      String rawTransitIds,
      String direction,
      List<ModelRelationshipDto> result,
      Set<String> seenKeys,
      boolean[] truncated) {
    if (rawTransitIds == null || rawTransitIds.isBlank()) {
      return;
    }
    String[] tokens = rawTransitIds.split("[,;]");
    for (String rawToken : tokens) {
      String token = sanitizePlain(rawToken).trim();
      if (token.isEmpty()) {
        continue;
      }
      IModelElement target = project != null ? project.getModelElementById(token) : null;
      String otherEndId = target != null ? sanitizePlain(target.getId()) : token;
      String otherEndName =
          target != null ? sanitizePlain(modelLabelResolver.resolve(target).name()) : "";
      String otherEndModelType = target != null ? sanitizePlain(target.getModelType()) : "";
      addRelationshipCandidate(
          new ModelRelationshipDto(
              "", "Transit", "", direction, otherEndId, otherEndName, otherEndModelType, List.of()),
          result,
          seenKeys,
          truncated);
    }
  }

  private ModelRelationshipDto buildRelationshipDto(
      IRelationship rel, String direction, IModelElement otherEnd) {
    String relId = sanitizePlain(rel.getId());
    String relModelType = sanitizePlain(rel.getModelType());
    String relName = sanitizePlain(rel.getName());
    List<String> stereotypes = extractStereotypes(rel);

    String otherEndId = otherEnd != null ? sanitizePlain(otherEnd.getId()) : "";
    String otherEndName =
        otherEnd != null ? sanitizePlain(modelLabelResolver.resolve(otherEnd).name()) : "";
    String otherEndModelType = otherEnd != null ? sanitizePlain(otherEnd.getModelType()) : "";

    return new ModelRelationshipDto(
        relId,
        relModelType,
        relName,
        direction,
        otherEndId,
        otherEndName,
        otherEndModelType,
        stereotypes);
  }

  private void addRelationshipCandidate(
      ModelRelationshipDto candidate,
      List<ModelRelationshipDto> result,
      Set<String> seenKeys,
      boolean[] truncated) {
    String key =
        candidate.getId()
            + '\u0000'
            + candidate.getDirection()
            + '\u0000'
            + candidate.getOtherEndId();
    if (!seenKeys.add(key)) {
      return;
    }
    if (result.size() >= MAX_RELATIONSHIPS) {
      truncated[0] = true;
      return;
    }
    result.add(candidate);
  }

  private DiagramsExtractionResult extractWhereUsedDiagrams(IModelElement element) {
    IDiagramElement[] views = element.getDiagramElements();
    if (views == null || views.length == 0) {
      return new DiagramsExtractionResult(List.of(), false);
    }
    List<DiagramRefDto> refs = new ArrayList<>(Math.min(views.length, MAX_DIAGRAMS));
    Set<String> seenIds = new HashSet<>();
    boolean truncated = false;
    for (IDiagramElement view : views) {
      if (view == null) {
        continue;
      }
      IDiagramUIModel diagram = view.getDiagramUIModel();
      if (diagram == null) {
        continue;
      }
      String diagId = sanitizePlain(diagram.getId());
      if (diagId.isEmpty() || !seenIds.add(diagId)) {
        continue;
      }
      if (refs.size() >= MAX_DIAGRAMS) {
        truncated = true;
        break;
      }
      refs.add(
          new DiagramRefDto(
              diagId, sanitizePlain(diagram.getName()), sanitizePlain(diagram.getType())));
    }
    return new DiagramsExtractionResult(List.copyOf(refs), truncated);
  }

  private DiagramsExtractionResult extractSubDiagrams(IModelElement element) {
    IDiagramUIModel[] subDiagrams = element.toSubDiagramArray();
    if (subDiagrams == null || subDiagrams.length == 0) {
      return new DiagramsExtractionResult(List.of(), false);
    }
    List<DiagramRefDto> refs = new ArrayList<>(Math.min(subDiagrams.length, MAX_SUB_DIAGRAMS));
    Set<String> seenIds = new HashSet<>();
    boolean truncated = false;
    for (IDiagramUIModel subDiagram : subDiagrams) {
      if (subDiagram == null) {
        continue;
      }
      String diagId = sanitizePlain(subDiagram.getId());
      if (diagId.isEmpty() || !seenIds.add(diagId)) {
        continue;
      }
      if (refs.size() >= MAX_SUB_DIAGRAMS) {
        truncated = true;
        break;
      }
      refs.add(
          new DiagramRefDto(
              diagId, sanitizePlain(subDiagram.getName()), sanitizePlain(subDiagram.getType())));
    }
    return new DiagramsExtractionResult(List.copyOf(refs), truncated);
  }

  private List<String> extractStereotypes(IModelElement element) {
    if (element == null) {
      return List.of();
    }
    IStereotype[] stereotypes = element.toStereotypeModelArray();
    if (stereotypes == null || stereotypes.length == 0) {
      return List.of();
    }
    List<String> names = new ArrayList<>(stereotypes.length);
    for (IStereotype stereotype : stereotypes) {
      if (stereotype == null) {
        continue;
      }
      String name = sanitizePlain(stereotype.getName());
      if (!name.isEmpty()) {
        names.add(name);
      }
    }
    return List.copyOf(names);
  }

  private String extractDiagramDocumentation(IDiagramUIModel diagram) {
    String raw = diagram.getDocumentation();
    if (raw == null || raw.isBlank()) {
      raw = diagram.getHtmlDocumentation();
    }
    return textSanitizer.sanitize(raw, true);
  }

  private String extractElementDocumentation(IModelElement element) {
    String raw = element.getDocumentation();
    if (raw == null || raw.isBlank()) {
      raw = element.getHTMLDocumentation();
    }
    return textSanitizer.sanitize(raw, true);
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }

  private Optional<String> sanitizeOptionalPlain(String input) {
    if (input == null) {
      return Optional.empty();
    }
    String sanitized = sanitizePlain(input);
    return sanitized.isEmpty() ? Optional.empty() : Optional.of(sanitized);
  }

  private static final class SortableEdge {
    final EdgeDto edge;
    final int sortY;
    final int sortX;

    SortableEdge(EdgeDto edge, int sortY, int sortX) {
      this.edge = edge;
      this.sortY = sortY;
      this.sortX = sortX;
    }
  }

  private static final class ChildrenExtractionResult {
    final List<ElementChildSummary> children;
    final boolean truncated;

    ChildrenExtractionResult(List<ElementChildSummary> children, boolean truncated) {
      this.children = children;
      this.truncated = truncated;
    }
  }

  private static final class RelationshipsExtractionResult {
    final List<ModelRelationshipDto> relationships;
    final boolean truncated;

    RelationshipsExtractionResult(List<ModelRelationshipDto> relationships, boolean truncated) {
      this.relationships = relationships;
      this.truncated = truncated;
    }
  }

  private static final class DiagramsExtractionResult {
    final List<DiagramRefDto> diagrams;
    final boolean truncated;

    DiagramsExtractionResult(List<DiagramRefDto> diagrams, boolean truncated) {
      this.diagrams = diagrams;
      this.truncated = truncated;
    }
  }
}
