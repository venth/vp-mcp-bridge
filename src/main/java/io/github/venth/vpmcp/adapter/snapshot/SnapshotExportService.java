package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.VPProductInfo;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITransition2;
import io.github.venth.vpmcp.adapter.ActivityDetailExtractor;
import io.github.venth.vpmcp.adapter.BpmnDetailExtractor;
import io.github.venth.vpmcp.adapter.ComponentDetailExtractor;
import io.github.venth.vpmcp.adapter.DeploymentDetailExtractor;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.adapter.ModelLabelResolver;
import io.github.venth.vpmcp.adapter.RequirementDetailExtractor;
import io.github.venth.vpmcp.adapter.SemanticDetailExtractor;
import io.github.venth.vpmcp.adapter.StateMachineDetailExtractor;
import io.github.venth.vpmcp.adapter.TraceabilityService;
import io.github.venth.vpmcp.domain.PluginMetadata;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotElementDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotExtendDetailsDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotMetadataDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotReferencedDiagramDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotRelationshipDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotScopeDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotWireDto;
import io.github.venth.vpmcp.ports.VpSnapshotGateway;
import io.github.venth.vpmcp.ports.VpSnapshotLimitExceededException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class SnapshotExportService implements VpSnapshotGateway {

  public static final long SNAPSHOT_EDT_TIMEOUT_SECONDS = 30L;
  public static final int MAX_ELEMENTS = 10_000;
  public static final int MAX_RELATIONSHIPS = 25_000;
  public static final int MAX_DIAGRAMS = 1_000;

  private static final Comparator<SnapshotElementDto> ELEMENT_COMPARATOR =
      Comparator.comparing(
              SnapshotElementDto::getModelType, Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotElementDto::getName, Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotElementDto::getId, Comparator.nullsFirst(Comparator.naturalOrder()));

  private static final Comparator<SnapshotDiagramDto> DIAGRAM_COMPARATOR =
      Comparator.comparing(
              SnapshotDiagramDto::getDiagramType, Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramDto::getName, Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotDiagramDto::getId, Comparator.nullsFirst(Comparator.naturalOrder()));

  private final EdtExecutor edtExecutor;
  private final Supplier<ProjectManager> projectManagerSupplier;
  private final Supplier<String> vpVersionSupplier;
  private final TextSanitizer textSanitizer;
  private final SnapshotElementMapper elementMapper;
  private final SnapshotDiagramExtractor diagramExtractor;
  private final SnapshotRelationshipExtractor relationshipExtractor;
  private final int maxElements;
  private final int maxRelationships;
  private final int maxDiagrams;

  public SnapshotExportService() {
    this(
        new EdtExecutor(),
        () -> {
          ApplicationManager app = ApplicationManager.instance();
          return app != null ? app.getProjectManager() : null;
        },
        SnapshotExportService::readVpVersion,
        MAX_ELEMENTS,
        MAX_RELATIONSHIPS,
        MAX_DIAGRAMS);
  }

  SnapshotExportService(
      EdtExecutor edtExecutor,
      Supplier<ProjectManager> projectManagerSupplier,
      Supplier<String> vpVersionSupplier,
      int maxElements,
      int maxRelationships,
      int maxDiagrams) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectManagerSupplier =
        Objects.requireNonNull(projectManagerSupplier, "projectManagerSupplier must not be null");
    this.vpVersionSupplier =
        Objects.requireNonNull(vpVersionSupplier, "vpVersionSupplier must not be null");
    this.textSanitizer = new TextSanitizer();
    ModelLabelResolver labelResolver = new ModelLabelResolver();
    SemanticDetailExtractor semanticDetailExtractor = new SemanticDetailExtractor(textSanitizer);
    BpmnDetailExtractor bpmnDetailExtractor = new BpmnDetailExtractor(textSanitizer);
    ActivityDetailExtractor activityDetailExtractor = new ActivityDetailExtractor(textSanitizer);
    StateMachineDetailExtractor stateMachineDetailExtractor =
        new StateMachineDetailExtractor(textSanitizer);
    ComponentDetailExtractor componentDetailExtractor = new ComponentDetailExtractor(textSanitizer);
    DeploymentDetailExtractor deploymentDetailExtractor =
        new DeploymentDetailExtractor(textSanitizer);
    RequirementDetailExtractor requirementDetailExtractor =
        new RequirementDetailExtractor(textSanitizer);
    this.elementMapper =
        new SnapshotElementMapper(
            textSanitizer,
            labelResolver,
            semanticDetailExtractor,
            new ClassifierDetailExtractor(textSanitizer),
            bpmnDetailExtractor,
            activityDetailExtractor,
            stateMachineDetailExtractor,
            componentDetailExtractor,
            deploymentDetailExtractor,
            requirementDetailExtractor);
    this.diagramExtractor =
        new SnapshotDiagramExtractor(textSanitizer, labelResolver, semanticDetailExtractor);
    this.relationshipExtractor =
        new SnapshotRelationshipExtractor(
            textSanitizer,
            semanticDetailExtractor,
            new AssociationEndDetailExtractor(textSanitizer),
            bpmnDetailExtractor,
            activityDetailExtractor,
            stateMachineDetailExtractor,
            componentDetailExtractor,
            deploymentDetailExtractor,
            new TraceabilityService(textSanitizer, labelResolver));
    this.maxElements = maxElements;
    this.maxRelationships = maxRelationships;
    this.maxDiagrams = maxDiagrams;
  }

  @Override
  public SnapshotWireDto exportProjectSnapshot(boolean includeDocs, boolean includeTaggedValues) {
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          SnapshotMetadataDto metadata = buildMetadata(project);
          if (project == null) {
            return new SnapshotWireDto(
                SnapshotScopeDto.project(), metadata, List.of(), List.of(), List.of());
          }
          Index index = indexProject(project);
          List<SnapshotElementDto> elements = new ArrayList<>();
          for (IModelElement element : index.allElementsById.values()) {
            String modelType = sanitizePlain(element.getModelType());
            if (SnapshotNoiseFilter.isExcluded(element, modelType, index.attachedBehaviorIds)) {
              continue;
            }
            if (elements.size() >= maxElements) {
              throw new VpSnapshotLimitExceededException(
                  "Snapshot element count exceeds safety limit of " + maxElements);
            }
            elements.add(
                elementMapper.toElementDto(
                    element,
                    modelType,
                    index.attachedBehaviorIds,
                    index.partitionByContainedId,
                    includeDocs,
                    includeTaggedValues));
          }
          elements.sort(ELEMENT_COMPARATOR);

          List<SnapshotRelationshipDto> relationships =
              relationshipExtractor.collectProjectRelationships(
                  project,
                  index.allElementsById,
                  includeDocs,
                  includeTaggedValues,
                  maxRelationships);

          List<SnapshotDiagramDto> diagrams =
              extractAllDiagrams(project, index.attachedBehaviorIds, includeDocs);
          return new SnapshotWireDto(
              SnapshotScopeDto.project(), metadata, elements, relationships, diagrams);
        },
        SNAPSHOT_EDT_TIMEOUT_SECONDS,
        TimeUnit.SECONDS);
  }

  @Override
  public Optional<SnapshotWireDto> exportDiagramSnapshot(
      String diagramId, boolean includeDocs, boolean includeTaggedValues) {
    Objects.requireNonNull(diagramId, "diagramId must not be null");
    return edtExecutor.supply(
        () -> {
          IProject project = resolveActiveProject();
          if (project == null) {
            return Optional.empty();
          }
          IDiagramUIModel targetDiagram = project.getDiagramById(diagramId);
          if (targetDiagram == null) {
            return Optional.empty();
          }
          SnapshotMetadataDto metadata = buildMetadata(project);
          Index index = indexProject(project);
          SnapshotDiagramExtractor.ExtractedDiagram extracted =
              diagramExtractor.extract(targetDiagram, index.attachedBehaviorIds, includeDocs);

          Map<String, SnapshotRelationshipDto> relsById = new LinkedHashMap<>();
          Set<String> pendingElementIds = new LinkedHashSet<>(extracted.referencedElementIds);
          for (IRelationship rel : extracted.referencedRelationships) {
            String relId = sanitizePlain(rel.getId());
            if (relId.isEmpty() || relsById.containsKey(relId)) {
              continue;
            }
            if (relsById.size() >= maxRelationships) {
              throw new VpSnapshotLimitExceededException(
                  "Snapshot relationship count exceeds safety limit of " + maxRelationships);
            }
            SnapshotRelationshipDto relDto =
                relationshipExtractor.toDto(rel, includeDocs, includeTaggedValues);
            relsById.put(relId, relDto);
            if (relDto.getSourceId() != null) {
              pendingElementIds.add(relDto.getSourceId());
            }
            if (relDto.getTargetId() != null) {
              pendingElementIds.add(relDto.getTargetId());
            }
            addReferenceIfPresent(
                pendingElementIds,
                relDto.getMessage() != null
                    ? relDto.getMessage().getOperationId().orElse(null)
                    : null,
                index);
            addExtendOwnerIfPresent(pendingElementIds, relDto.getExtend(), index);
            for (TaggedValueDto tv : relDto.getTaggedValues()) {
              addReferenceIfPresent(pendingElementIds, tv.getValueElementId().orElse(null), index);
            }
          }

          Map<String, SnapshotElementDto> closedElements =
              closeElements(pendingElementIds, index, includeDocs, includeTaggedValues);
          List<SnapshotElementDto> elements = new ArrayList<>(closedElements.values());
          elements.sort(ELEMENT_COMPARATOR);

          List<SnapshotRelationshipDto> relationships = new ArrayList<>(relsById.values());
          relationshipExtractor.collectTransitForSubset(
              project,
              index.allElementsById,
              closedElements.keySet(),
              new HashSet<>(),
              relationships,
              maxRelationships);
          relationships.sort(SnapshotRelationshipExtractor.RELATIONSHIP_COMPARATOR);

          List<SnapshotReferencedDiagramDto> referencedDiagrams =
              resolveReferencedDiagrams(project, extracted.diagram.getId(), elements);

          return Optional.of(
              new SnapshotWireDto(
                  SnapshotScopeDto.diagram(extracted.diagram.getId()),
                  metadata,
                  elements,
                  relationships,
                  List.of(extracted.diagram),
                  referencedDiagrams));
        },
        SNAPSHOT_EDT_TIMEOUT_SECONDS,
        TimeUnit.SECONDS);
  }

  private List<SnapshotReferencedDiagramDto> resolveReferencedDiagrams(
      IProject project, String rootDiagramId, List<SnapshotElementDto> elements) {
    Set<String> neededIds = new HashSet<>();
    for (SnapshotElementDto el : elements) {
      for (String subId : el.getSubDiagramIds()) {
        if (subId != null && !subId.isEmpty() && !subId.equals(rootDiagramId)) {
          neededIds.add(subId);
        }
      }
    }
    if (neededIds.isEmpty()) {
      return null;
    }
    IDiagramUIModel[] rawDiagrams = project.toDiagramArray();
    if (rawDiagrams == null || rawDiagrams.length == 0) {
      return null;
    }
    Map<String, SnapshotReferencedDiagramDto> byId = new TreeMap<>();
    for (IDiagramUIModel diag : rawDiagrams) {
      if (diag == null) {
        continue;
      }
      String id = sanitizePlain(diag.getId());
      if (neededIds.contains(id) && !byId.containsKey(id)) {
        byId.put(
            id,
            new SnapshotReferencedDiagramDto(
                id, sanitizePlain(diag.getType()), sanitizePlain(diag.getName())));
      }
    }
    return byId.isEmpty() ? null : List.copyOf(byId.values());
  }

  private Map<String, SnapshotElementDto> closeElements(
      Set<String> seedIds, Index index, boolean includeDocs, boolean includeTaggedValues) {
    Map<String, SnapshotElementDto> closed = new LinkedHashMap<>();
    Deque<String> queue = new ArrayDeque<>(seedIds);
    Set<String> queued = new HashSet<>(seedIds);
    while (!queue.isEmpty()) {
      String rawId = queue.poll();
      IModelElement element = resolveOwningElement(rawId, index);
      if (element == null) {
        continue;
      }
      String id = sanitizePlain(element.getId());
      if (id.isEmpty() || closed.containsKey(id)) {
        continue;
      }
      String modelType = sanitizePlain(element.getModelType());
      if (SnapshotNoiseFilter.isExcluded(element, modelType, index.attachedBehaviorIds)) {
        continue;
      }
      if (closed.size() >= maxElements) {
        throw new VpSnapshotLimitExceededException(
            "Snapshot element count exceeds safety limit of " + maxElements);
      }
      SnapshotElementDto dto =
          elementMapper.toElementDto(
              element,
              modelType,
              index.attachedBehaviorIds,
              index.partitionByContainedId,
              includeDocs,
              includeTaggedValues);
      closed.put(id, dto);
      for (String refId : SnapshotElementMapper.collectSemanticReferenceTargets(dto)) {
        if (refId != null && !refId.isEmpty() && queued.add(refId)) {
          queue.add(refId);
        }
      }
    }
    return closed;
  }

  private IModelElement resolveOwningElement(String id, Index index) {
    IModelElement element = index.allElementsById.get(id);
    if (element == null) {
      return null;
    }
    String type = sanitizePlain(element.getModelType());
    if (!SnapshotNoiseFilter.isExcluded(element, type, index.attachedBehaviorIds)) {
      return element;
    }
    String effectiveParentId =
        SnapshotNoiseFilter.resolveEffectiveParentId(element, index.attachedBehaviorIds);
    return effectiveParentId != null ? index.allElementsById.get(effectiveParentId) : null;
  }

  private void addReferenceIfPresent(Set<String> targets, String id, Index index) {
    if (id == null || id.isEmpty()) {
      return;
    }
    IModelElement owner = resolveOwningElement(id, index);
    if (owner != null) {
      String ownerId = sanitizePlain(owner.getId());
      if (!ownerId.isEmpty()) {
        targets.add(ownerId);
      }
    }
  }

  private void addExtendOwnerIfPresent(
      Set<String> targets, SnapshotExtendDetailsDto extend, Index index) {
    if (extend != null) {
      addReferenceIfPresent(targets, extend.getExtensionPointId(), index);
    }
  }

  private List<SnapshotDiagramDto> extractAllDiagrams(
      IProject project, Set<String> attachedBehaviorIds, boolean includeDocs) {
    IDiagramUIModel[] rawDiagrams = project.toDiagramArray();
    if (rawDiagrams == null || rawDiagrams.length == 0) {
      return List.of();
    }
    List<SnapshotDiagramDto> diagrams = new ArrayList<>();
    for (IDiagramUIModel diagram : rawDiagrams) {
      if (diagram == null) {
        continue;
      }
      if (diagrams.size() >= maxDiagrams) {
        throw new VpSnapshotLimitExceededException(
            "Snapshot diagram count exceeds safety limit of " + maxDiagrams);
      }
      diagrams.add(diagramExtractor.extract(diagram, attachedBehaviorIds, includeDocs).diagram);
    }
    diagrams.sort(DIAGRAM_COMPARATOR);
    return List.copyOf(diagrams);
  }

  private Index indexProject(IProject project) {
    Map<String, IModelElement> byId = new LinkedHashMap<>();
    Iterator<?> iter = project.allLevelModelElementIterator();
    if (iter != null) {
      while (iter.hasNext()) {
        Object next = iter.next();
        if (next instanceof IModelElement) {
          indexSubtree((IModelElement) next, byId);
        }
      }
    }
    if (byId.isEmpty()) {
      IModelElement[] roots = project.toModelElementArray();
      if (roots != null) {
        for (IModelElement root : roots) {
          indexSubtree(root, byId);
        }
      }
    }

    Set<String> attachedBehaviorIds = new HashSet<>();
    Map<String, String> partitionByContainedId = new HashMap<>();
    for (IModelElement element : byId.values()) {
      if (element instanceof IState2) {
        IState2 state = (IState2) element;
        recordBehaviorId(state.getEntry(), attachedBehaviorIds);
        recordBehaviorId(state.getDoActivity(), attachedBehaviorIds);
        recordBehaviorId(state.getExit(), attachedBehaviorIds);
      } else if (element instanceof ITransition2) {
        recordBehaviorId(((ITransition2) element).getEffect(), attachedBehaviorIds);
      } else if (element instanceof IActivityPartition) {
        String partId = sanitizePlain(element.getId());
        IModelElement[] contained = ((IActivityPartition) element).toContainedElementArray();
        if (!partId.isEmpty() && contained != null) {
          for (IModelElement child : contained) {
            if (child != null) {
              String childId = sanitizePlain(child.getId());
              if (!childId.isEmpty()) {
                partitionByContainedId.putIfAbsent(childId, partId);
              }
            }
          }
        }
      }
    }
    return new Index(byId, attachedBehaviorIds, partitionByContainedId);
  }

  private void indexSubtree(IModelElement element, Map<String, IModelElement> byId) {
    if (element == null) {
      return;
    }
    String id = sanitizePlain(element.getId());
    if (id.isEmpty() || byId.containsKey(id)) {
      return;
    }
    byId.put(id, element);
    IModelElement[] children = element.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        indexSubtree(child, byId);
      }
    }
  }

  private void recordBehaviorId(IModelElement behavior, Set<String> target) {
    if (behavior != null) {
      String id = sanitizePlain(behavior.getId());
      if (!id.isEmpty()) {
        target.add(id);
      }
    }
  }

  private SnapshotMetadataDto buildMetadata(IProject project) {
    String projectName = project != null ? sanitizePlain(project.getName()) : "";
    String vpVersion = safeReadVpVersion();
    String pluginVersion = PluginMetadata.getPluginVersion();
    return new SnapshotMetadataDto(projectName, vpVersion, pluginVersion);
  }

  private String safeReadVpVersion() {
    try {
      String raw = vpVersionSupplier.get();
      if (raw == null) {
        return null;
      }
      String cleaned = sanitizePlain(raw);
      return cleaned.isEmpty() ? null : cleaned;
    } catch (RuntimeException ignored) {
      return null;
    }
  }

  private IProject resolveActiveProject() {
    ProjectManager pm = projectManagerSupplier.get();
    return pm != null ? pm.getProject() : null;
  }

  private String sanitizePlain(String value) {
    return textSanitizer.sanitize(value, false);
  }

  private static String readVpVersion() {
    ApplicationManager app = ApplicationManager.instance();
    if (app == null) {
      return null;
    }
    VPProductInfo info = app.getProductInfo();
    return info != null ? info.getVersion() : null;
  }

  private static final class Index {
    final Map<String, IModelElement> allElementsById;
    final Set<String> attachedBehaviorIds;
    final Map<String, String> partitionByContainedId;

    Index(
        Map<String, IModelElement> allElementsById,
        Set<String> attachedBehaviorIds,
        Map<String, String> partitionByContainedId) {
      this.allElementsById = allElementsById;
      this.attachedBehaviorIds = attachedBehaviorIds;
      this.partitionByContainedId = partitionByContainedId;
    }
  }
}
