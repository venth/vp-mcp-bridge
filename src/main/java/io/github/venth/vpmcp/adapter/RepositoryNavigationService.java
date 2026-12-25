package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IAbstraction;
import com.vp.plugin.model.IActivity;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.ICompositeValueSpecification;
import com.vp.plugin.model.IConstraintElement;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRQTrace;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITransition2;
import com.vp.plugin.model.ITrigger;
import com.vp.plugin.model.IVerify;
import io.github.venth.vpmcp.domain.DuplicateElementRefDto;
import io.github.venth.vpmcp.domain.DuplicateGroupDto;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.ModelTreeDto;
import io.github.venth.vpmcp.domain.ModelTreeNodeDto;
import io.github.venth.vpmcp.domain.OrphanAuditResultDto;
import io.github.venth.vpmcp.domain.OrphanElementDto;
import io.github.venth.vpmcp.domain.PackageListDto;
import io.github.venth.vpmcp.domain.PackageNodeDto;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

public final class RepositoryNavigationService {

  public static final int DEFAULT_PACKAGE_MAX_DEPTH = 5;
  public static final int MIN_PACKAGE_MAX_DEPTH = 1;
  public static final int MAX_PACKAGE_MAX_DEPTH = 20;

  public static final int DEFAULT_TREE_MAX_DEPTH = 3;
  public static final int MIN_TREE_MAX_DEPTH = 1;
  public static final int MAX_TREE_MAX_DEPTH = 10;

  public static final int DEFAULT_TREE_MAX_NODES = 500;
  public static final int MIN_TREE_MAX_NODES = 1;
  public static final int MAX_TREE_MAX_NODES = 2000;

  public static final String DUPLICATE_SCOPE_SAME_PACKAGE = "same_package";
  public static final String DUPLICATE_SCOPE_GLOBAL = "global";

  private static final Set<String> PACKAGE_CONTAINER_TYPES =
      Set.of("Package", "Model", "Subsystem");

  private static final Set<String> EXCLUDED_ORPHAN_TYPES =
      Set.of(
          // Logical containers / repository folders
          "Package",
          "Model",
          "Subsystem",
          "ModelRelationshipContainer",
          "Frame",
          // UML structural sub-elements & metadata
          "Attribute",
          "Operation",
          "Parameter",
          "InteractionOperand",
          "InteractionConstraint",
          "ExecutionOccurrence",
          "OccurrenceSpecification",
          "MessageOccurrenceSpecification",
          "TaggedValue",
          "TaggedValueContainer",
          "TaggedValueDefinition",
          "Stereotype",
          "Profile",
          "ExtensionPoint",
          "Step",
          "StepContainer",
          "Extension",
          "UseCaseDescription",
          "UseCaseDescriptionItemContainer",
          "FlowOfEventItem",
          "FlowOfEventItemContainer",
          "Reference",
          "DiagramOverview",
          "Glossary",
          "DataType",
          "PrimitiveType",
          "Constraint",
          "Comment",
          "TemplateParameter",
          "EnumerationLiteral",
          "Region",
          "ActivityParameterNode",
          "Pin",
          "InputPin",
          "OutputPin",
          "Slot",
          "LiteralSpecification",
          "OpaqueExpression",
          "ValueSpecification",
          "TestCaseStep",
          // Relationships / connectors
          "Association",
          "AssociationClass",
          "AssociationEnd",
          "Abstraction",
          "Dependency",
          "RQTrace",
          "RequirementDerive",
          "RQRefine",
          "Satisfy",
          "Verify",
          "SysMLCopy",
          "Generalization",
          "GeneralizationSet",
          "Realization",
          "Usage",
          "Connector",
          "ConnectorEnd",
          "Deployment",
          "Message",
          "Include",
          "Extend",
          "Anchor",
          "NoteLink",
          "Relationship",
          "ControlFlow",
          "ObjectFlow",
          "ActivityObjectFlow",
          "Transition2",
          "BPSequenceFlow",
          "BPMessageFlow",
          "BPAssociation",
          "BPDataAssociation",
          "BPDataInputAssociation",
          "BPDataOutputAssociation",
          // BPMN 2.0 internal sub-elements & metadata
          "BPServiceTask",
          "BPUserTask",
          "BPScriptTask",
          "BPManualTask",
          "BPSendTask",
          "BPReceiveTask",
          "BPBusinessRuleTask",
          "BPEmbeddedSubProcess",
          "BPIndependentSubProcess",
          "BPReferenceSubProcess",
          "BPAdHocSubProcess",
          "BPTransaction",
          "BPLoopStandard",
          "BPLoopMultiInstance",
          "BPMIOrderingParallel",
          "BPMIOrderingSequential",
          "BPGatewayDataBasedXOR",
          "BPGatewayEventBasedXOR",
          "BPGatewayAND",
          "BPGatewayOR",
          "BPGatewayComplex",
          "BPParticipant",
          "BPParticipantMultiplicity",
          "BPMessage",
          "BPLaneSet",
          "BPItemDefinition",
          "BPProperty",
          "BPDataState",
          "BPIO",
          "BPInputSet",
          "BPOutputSet",
          "BPCategory",
          "BPCategoryValue",
          "BPResourceRole",
          "BPPerformer",
          "BPHumanPerformer",
          "BPPotentialOwner",
          "BPFormalExpression",
          "BPExpression",
          "BPTimeCycle",
          "BPTimeDate",
          "BPTimeDuration");

  private final TextSanitizer sanitizer;
  private final ModelLabelResolver labelResolver;

  public RepositoryNavigationService(TextSanitizer sanitizer) {
    this(sanitizer, new ModelLabelResolver());
  }

  public RepositoryNavigationService(TextSanitizer sanitizer, ModelLabelResolver labelResolver) {
    this.sanitizer = Objects.requireNonNull(sanitizer, "sanitizer must not be null");
    this.labelResolver = Objects.requireNonNull(labelResolver, "labelResolver must not be null");
  }

  public ProjectInfoDto getProjectInfo(IProject project, String vpEdition) {
    if (project == null) {
      return new ProjectInfoDto("", false, null, false, 0, Collections.emptyMap(), 0, vpEdition);
    }

    String projectName = sanitizeTrim(project.getName());
    File projectFile = project.getProjectFile();
    boolean hasProjectFile = projectFile != null;
    String projectFileName = hasProjectFile ? sanitizeTrim(projectFile.getName()) : null;
    boolean dirty = project.isModified();

    IDiagramUIModel[] diagrams = project.toDiagramArray();
    Map<String, Integer> countsByType = new TreeMap<>();
    int diagramCount = 0;
    if (diagrams != null) {
      for (IDiagramUIModel diagram : diagrams) {
        if (diagram == null) {
          continue;
        }
        diagramCount++;
        String type = sanitizeTrim(diagram.getType());
        if (type.isEmpty()) {
          type = "Unknown";
        }
        countsByType.merge(type, 1, Integer::sum);
      }
    }

    int modelElementCount = countAllModelElements(project);
    String safeEdition = vpEdition != null ? sanitizeTrim(vpEdition) : null;
    return new ProjectInfoDto(
        projectName,
        hasProjectFile,
        projectFileName,
        dirty,
        diagramCount,
        countsByType,
        modelElementCount,
        safeEdition);
  }

  public PackageListDto listPackages(IProject project, String rootElementId, int maxDepth) {
    if (maxDepth < MIN_PACKAGE_MAX_DEPTH || maxDepth > MAX_PACKAGE_MAX_DEPTH) {
      throw new VpValidationException(
          "max_depth must be between " + MIN_PACKAGE_MAX_DEPTH + " and " + MAX_PACKAGE_MAX_DEPTH);
    }
    String normalizedRootId = normalizeOptionalId(rootElementId, "root_element_id");
    if (project == null) {
      return new PackageListDto(normalizedRootId, maxDepth, false, List.of());
    }

    List<IModelElement> startChildren;
    Set<String> visited = new HashSet<>();
    if (normalizedRootId != null) {
      IModelElement root = findModelElementById(project, normalizedRootId);
      if (root == null) {
        throw new VpNotFoundException("Root element not found: " + normalizedRootId);
      }
      visited.add(normalizedRootId);
      startChildren = getDirectChildren(root);
    } else {
      startChildren = getRootElements(project);
    }

    boolean[] truncatedFlag = new boolean[] {false};
    List<PackageNodeDto> packages =
        collectPackages(startChildren, 1, maxDepth, visited, truncatedFlag);
    return new PackageListDto(normalizedRootId, maxDepth, truncatedFlag[0], packages);
  }

  public ModelTreeDto getModelTree(
      IProject project,
      String rootElementId,
      int maxDepth,
      List<String> types,
      boolean offDiagramOnly,
      int maxNodes) {
    if (maxDepth < MIN_TREE_MAX_DEPTH || maxDepth > MAX_TREE_MAX_DEPTH) {
      throw new VpValidationException(
          "max_depth must be between " + MIN_TREE_MAX_DEPTH + " and " + MAX_TREE_MAX_DEPTH);
    }
    if (maxNodes < MIN_TREE_MAX_NODES || maxNodes > MAX_TREE_MAX_NODES) {
      throw new VpValidationException(
          "max_nodes must be between " + MIN_TREE_MAX_NODES + " and " + MAX_TREE_MAX_NODES);
    }
    String normalizedRootId = normalizeOptionalId(rootElementId, "root_element_id");
    Set<String> typeFilter = normalizeTypeFilter(types);
    if (project == null) {
      return new ModelTreeDto(normalizedRootId, maxDepth, maxNodes, 0, false, List.of());
    }

    List<IModelElement> startChildren;
    Set<String> visited = new HashSet<>();
    if (normalizedRootId != null) {
      IModelElement root = findModelElementById(project, normalizedRootId);
      if (root == null) {
        throw new VpNotFoundException("Root element not found: " + normalizedRootId);
      }
      visited.add(normalizedRootId);
      startChildren = getDirectChildren(root);
    } else {
      startChildren = getRootElements(project);
    }

    boolean filterActive = !typeFilter.isEmpty() || offDiagramOnly;
    TreeBuildState state = new TreeBuildState(maxDepth, maxNodes, typeFilter, offDiagramOnly);
    List<ModelTreeNodeDto> nodes = new ArrayList<>();
    List<IModelElement> sortedRoots = sortElements(startChildren);

    for (IModelElement element : sortedRoots) {
      String id = sanitizeTrim(element.getId());
      if (id.isEmpty() || !visited.add(id)) {
        continue;
      }
      if (state.returnedNodes >= state.maxNodes) {
        state.truncated = true;
        break;
      }
      ModelTreeNodeDto node = buildTreeNode(element, 1, visited, state, filterActive);
      if (node != null) {
        nodes.add(node);
      }
    }

    return new ModelTreeDto(
        normalizedRootId, maxDepth, maxNodes, state.returnedNodes, state.truncated, nodes);
  }

  public OrphanAuditResultDto findOrphanElements(
      IProject project,
      String rootElementId,
      List<String> types,
      boolean includeDuplicates,
      String duplicateScope) {
    String normalizedRootId = normalizeOptionalId(rootElementId, "root_element_id");
    String normalizedScope = normalizeDuplicateScope(duplicateScope);
    Set<String> typeFilter = normalizeTypeFilter(types);
    if (project == null) {
      return new OrphanAuditResultDto(0, 0, List.of(), includeDuplicates ? List.of() : null);
    }

    List<IModelElement> allProjectElements = collectAllElements(project);
    Set<String> attachedBehavioralSubElementIds =
        collectAttachedBehavioralSubElementIds(allProjectElements);

    List<IModelElement> candidates;
    if (normalizedRootId != null) {
      IModelElement root = findModelElementById(project, normalizedRootId);
      if (root == null) {
        throw new VpNotFoundException("Root element not found: " + normalizedRootId);
      }
      candidates = collectSubtreeElements(root);
    } else {
      candidates = allProjectElements;
    }

    int scannedCount = 0;
    List<OrphanElementDto> orphans = new ArrayList<>();
    Map<String, List<DuplicateElementRefDto>> duplicateBuckets = new LinkedHashMap<>();
    Map<String, String[]> duplicateBucketMeta = new HashMap<>();

    for (IModelElement element : candidates) {
      String id = sanitizeTrim(element.getId());
      if (id.isEmpty()) {
        continue;
      }
      String modelType = sanitizeTrim(element.getModelType());
      if (!typeFilter.isEmpty()) {
        if (!typeFilter.contains(modelType)) {
          continue;
        }
      } else if (attachedBehavioralSubElementIds.contains(id)
          || isExcludedFromOrphanAudit(element, modelType)) {
        continue;
      }

      scannedCount++;
      int viewCount = countDiagramViews(element);
      String rawName = sanitizeTrim(element.getName());
      String resolvedName =
          rawName.isEmpty() ? sanitizeTrim(labelResolver.resolve(element).name()) : rawName;
      IModelElement parent = element.getParent();
      String parentId = parent != null ? sanitizeTrim(parent.getId()) : null;
      String parentName = parent != null ? sanitizeTrim(parent.getName()) : null;
      String packagePath = computePackagePath(element);

      if (viewCount == 0) {
        orphans.add(
            new OrphanElementDto(id, resolvedName, modelType, parentId, parentName, packagePath));
      }

      if (includeDuplicates && !rawName.isEmpty()) {
        String scopeKey =
            DUPLICATE_SCOPE_GLOBAL.equals(normalizedScope)
                ? DUPLICATE_SCOPE_GLOBAL
                : (packagePath.isEmpty() ? "/" : packagePath);
        String bucketKey =
            rawName.toLowerCase(Locale.ROOT) + "\u0000" + modelType + "\u0000" + scopeKey;
        duplicateBuckets
            .computeIfAbsent(bucketKey, k -> new ArrayList<>())
            .add(
                new DuplicateElementRefDto(
                    id, rawName, modelType, parentId, packagePath, viewCount));
        duplicateBucketMeta.putIfAbsent(bucketKey, new String[] {rawName, modelType, scopeKey});
      }
    }

    orphans.sort(
        Comparator.comparing((OrphanElementDto o) -> o.getPackagePath().toLowerCase(Locale.ROOT))
            .thenComparing(o -> o.getName().toLowerCase(Locale.ROOT))
            .thenComparing(OrphanElementDto::getModelType)
            .thenComparing(OrphanElementDto::getId));

    List<DuplicateGroupDto> duplicateGroups = null;
    if (includeDuplicates) {
      duplicateGroups = new ArrayList<>();
      for (Map.Entry<String, List<DuplicateElementRefDto>> entry : duplicateBuckets.entrySet()) {
        List<DuplicateElementRefDto> refs = entry.getValue();
        if (refs.size() < 2) {
          continue;
        }
        refs.sort(
            Comparator.comparing(
                    (DuplicateElementRefDto r) -> r.getPackagePath().toLowerCase(Locale.ROOT))
                .thenComparing(DuplicateElementRefDto::getId));
        String[] meta = duplicateBucketMeta.get(entry.getKey());
        duplicateGroups.add(new DuplicateGroupDto(meta[0], meta[1], meta[2], refs));
      }
      duplicateGroups.sort(
          Comparator.comparing((DuplicateGroupDto g) -> g.getScopeKey().toLowerCase(Locale.ROOT))
              .thenComparing(g -> g.getName().toLowerCase(Locale.ROOT))
              .thenComparing(DuplicateGroupDto::getModelType));
    }

    return new OrphanAuditResultDto(scannedCount, orphans.size(), orphans, duplicateGroups);
  }

  private List<PackageNodeDto> collectPackages(
      List<IModelElement> elements,
      int depth,
      int maxDepth,
      Set<String> visited,
      boolean[] truncatedFlag) {
    List<PackageNodeDto> result = new ArrayList<>();
    for (IModelElement element : sortElements(elements)) {
      String id = sanitizeTrim(element.getId());
      if (id.isEmpty() || !isPackageContainer(element)) {
        continue;
      }
      if (!visited.add(id)) {
        continue;
      }
      List<IModelElement> directChildren = getDirectChildren(element);
      List<IModelElement> childPackages = new ArrayList<>();
      for (IModelElement child : directChildren) {
        if (isPackageContainer(child)) {
          childPackages.add(child);
        }
      }

      boolean truncatedChildren = false;
      List<PackageNodeDto> nested = List.of();
      if (!childPackages.isEmpty()) {
        if (depth >= maxDepth) {
          truncatedChildren = true;
          truncatedFlag[0] = true;
        } else {
          nested = collectPackages(childPackages, depth + 1, maxDepth, visited, truncatedFlag);
        }
      }

      IModelElement parent = element.getParent();
      String parentId = parent != null ? sanitizeTrim(parent.getId()) : null;
      result.add(
          new PackageNodeDto(
              id,
              sanitizeTrim(element.getName()),
              sanitizeTrim(element.getModelType()),
              parentId,
              directChildren.size(),
              countDiagramViews(element),
              truncatedChildren,
              nested));
    }
    return result;
  }

  private ModelTreeNodeDto buildTreeNode(
      IModelElement element,
      int depth,
      Set<String> visited,
      TreeBuildState state,
      boolean filterActive) {
    String id = sanitizeTrim(element.getId());
    String modelType = sanitizeTrim(element.getModelType());
    String name = sanitizeTrim(element.getName());
    if (name.isEmpty()) {
      name = sanitizeTrim(labelResolver.resolve(element).name());
    }
    int viewCount = countDiagramViews(element);
    List<IModelElement> directChildren = getDirectChildren(element);

    boolean matches = matchesFilter(modelType, viewCount, state);

    if (!filterActive) {
      if (state.returnedNodes >= state.maxNodes) {
        state.truncated = true;
        return null;
      }
      state.returnedNodes++;

      boolean truncatedChildren = false;
      List<ModelTreeNodeDto> childDtos = new ArrayList<>();
      if (!directChildren.isEmpty()) {
        if (depth >= state.maxDepth) {
          truncatedChildren = true;
          state.truncated = true;
        } else {
          for (IModelElement child : sortElements(directChildren)) {
            String childId = sanitizeTrim(child.getId());
            if (childId.isEmpty() || !visited.add(childId)) {
              continue;
            }
            if (state.returnedNodes >= state.maxNodes) {
              truncatedChildren = true;
              state.truncated = true;
              break;
            }
            ModelTreeNodeDto childDto = buildTreeNode(child, depth + 1, visited, state, false);
            if (childDto != null) {
              childDtos.add(childDto);
            }
          }
        }
      }

      IModelElement parent = element.getParent();
      String parentId = parent != null ? sanitizeTrim(parent.getId()) : null;
      return new ModelTreeNodeDto(
          id,
          name,
          modelType,
          parentId,
          viewCount,
          directChildren.size(),
          truncatedChildren,
          null,
          childDtos);
    }

    // Filter-active mode: include node if it matches OR has matching descendants within maxDepth.
    boolean truncatedChildren = false;
    List<ModelTreeNodeDto> matchingChildren = new ArrayList<>();
    if (!directChildren.isEmpty()) {
      if (depth >= state.maxDepth) {
        if (hasMatchingDescendant(directChildren, new HashSet<>(visited), state)) {
          truncatedChildren = true;
          state.truncated = true;
        }
      } else {
        // Reserve 1 slot for this node if it turns out to be included; check budget before
        // descending.
        for (IModelElement child : sortElements(directChildren)) {
          String childId = sanitizeTrim(child.getId());
          if (childId.isEmpty() || !visited.add(childId)) {
            continue;
          }
          if (state.returnedNodes + 1 >= state.maxNodes) {
            if (matchesFilter(sanitizeTrim(child.getModelType()), countDiagramViews(child), state)
                || hasMatchingDescendant(getDirectChildren(child), new HashSet<>(visited), state)) {
              truncatedChildren = true;
              state.truncated = true;
              break;
            }
            continue;
          }
          ModelTreeNodeDto childDto = buildTreeNode(child, depth + 1, visited, state, true);
          if (childDto != null) {
            matchingChildren.add(childDto);
          }
        }
      }
    }

    if (!matches && matchingChildren.isEmpty() && !truncatedChildren) {
      return null;
    }

    if (state.returnedNodes >= state.maxNodes) {
      state.truncated = true;
      return null;
    }
    state.returnedNodes++;

    IModelElement parent = element.getParent();
    String parentId = parent != null ? sanitizeTrim(parent.getId()) : null;
    return new ModelTreeNodeDto(
        id,
        name,
        modelType,
        parentId,
        viewCount,
        directChildren.size(),
        truncatedChildren,
        matches,
        matchingChildren);
  }

  private boolean hasMatchingDescendant(
      List<IModelElement> elements, Set<String> visited, TreeBuildState state) {
    Deque<IModelElement> stack = new ArrayDeque<>(elements);
    while (!stack.isEmpty()) {
      IModelElement current = stack.pop();
      if (current == null) {
        continue;
      }
      String id = sanitizeTrim(current.getId());
      if (id.isEmpty() || !visited.add(id)) {
        continue;
      }
      if (matchesFilter(sanitizeTrim(current.getModelType()), countDiagramViews(current), state)) {
        return true;
      }
      for (IModelElement child : getDirectChildren(current)) {
        stack.push(child);
      }
    }
    return false;
  }

  private static boolean matchesFilter(
      String modelType, int diagramViewCount, TreeBuildState state) {
    if (!state.typeFilter.isEmpty() && !state.typeFilter.contains(modelType)) {
      return false;
    }
    if (state.offDiagramOnly && diagramViewCount != 0) {
      return false;
    }
    return true;
  }

  private static boolean isPackageContainer(IModelElement element) {
    if (element == null) {
      return false;
    }
    if (element instanceof IPackage || element instanceof IModel) {
      return true;
    }
    String type = element.getModelType();
    return type != null && PACKAGE_CONTAINER_TYPES.contains(type.trim());
  }

  private Set<String> collectAttachedBehavioralSubElementIds(List<IModelElement> elements) {
    Set<String> attachedIds = new HashSet<>();
    for (IModelElement elem : elements) {
      if (elem instanceof IState2) {
        IState2 state = (IState2) elem;
        recordAttached(attachedIds, state.getEntry());
        recordAttached(attachedIds, state.getDoActivity());
        recordAttached(attachedIds, state.getExit());
        IModelElement[] deferrables = state.toDeferrableTriggerArray();
        if (deferrables != null) {
          for (IModelElement t : deferrables) {
            recordAttached(attachedIds, t);
          }
        }
      } else if (elem instanceof ITransition2) {
        ITransition2 transition = (ITransition2) elem;
        IConstraintElement guard = transition.getGuard();
        if (guard != null) {
          recordAttached(attachedIds, guard);
          ICompositeValueSpecification spec = guard.getSpecification();
          recordAttached(attachedIds, spec);
        }
        recordAttached(attachedIds, transition.getEffect());
        ITrigger[] triggers2 = transition.toTriggers2Array();
        if (triggers2 != null) {
          for (ITrigger t : triggers2) {
            recordAttached(attachedIds, t);
            if (t != null) {
              recordAttached(attachedIds, t.getEvent());
            }
          }
        }
        IModelElement[] triggers = transition.toTriggerArray();
        if (triggers != null) {
          for (IModelElement t : triggers) {
            recordAttached(attachedIds, t);
          }
        }
      } else if (elem instanceof IObjectFlow) {
        IObjectFlow flow = (IObjectFlow) elem;
        IGuard guard = flow.getGuard();
        recordAttached(attachedIds, guard);
        recordAttached(attachedIds, flow.getTrigger());
        recordAttached(attachedIds, flow.getEffect());
      }
      if (elem instanceof IComponent) {
        recordAttachedArray(attachedIds, ((IComponent) elem).toPortArray());
      } else if (elem instanceof IClass) {
        recordAttachedArray(attachedIds, ((IClass) elem).toPortArray());
      } else if (elem instanceof INode) {
        INode node = (INode) elem;
        recordAttachedArray(attachedIds, node.toPortArray());
        recordAttachedArray(attachedIds, node.toDeploymentSpecificationArray());
      } else if (elem instanceof IPort) {
        recordAttachedArray(attachedIds, ((IPort) elem).toPortArray());
      } else if (elem instanceof IArtifact) {
        recordAttachedArray(attachedIds, ((IArtifact) elem).toDeploymentSpecificationArray());
      } else if (elem instanceof ITestCase) {
        ITestCase testCase = (ITestCase) elem;
        if (testCase.getModel() != null || hasTestCaseLinkingRelationship(testCase)) {
          recordAttached(attachedIds, elem);
        }
      }
    }
    return attachedIds;
  }

  private boolean hasTestCaseLinkingRelationship(ITestCase testCase) {
    if (hasTestCaseLinkIn(safeFromRelationships(testCase))) {
      return true;
    }
    return hasTestCaseLinkIn(safeToRelationships(testCase));
  }

  private boolean hasTestCaseLinkIn(ISimpleRelationship[] relationships) {
    if (relationships == null) {
      return false;
    }
    for (ISimpleRelationship rel : relationships) {
      if (rel == null || rel.getFrom() == null || rel.getTo() == null) {
        continue;
      }
      if (isTestCaseLinkingRelationship(rel)) {
        return true;
      }
    }
    return false;
  }

  private boolean isTestCaseLinkingRelationship(ISimpleRelationship rel) {
    if (rel instanceof IVerify || rel instanceof IRQTrace) {
      return true;
    }
    String modelType = sanitizeTrim(rel.getModelType());
    if ("Verify".equalsIgnoreCase(modelType) || "RQTrace".equalsIgnoreCase(modelType)) {
      return true;
    }
    if (rel instanceof IDependency
        || rel instanceof IAbstraction
        || "Dependency".equalsIgnoreCase(modelType)
        || "Abstraction".equalsIgnoreCase(modelType)) {
      return hasTraceStereotype(rel);
    }
    return false;
  }

  private boolean hasTraceStereotype(IModelElement rel) {
    IStereotype[] stereotypes = rel.toStereotypeModelArray();
    if (stereotypes != null) {
      for (IStereotype st : stereotypes) {
        if (st != null && "trace".equalsIgnoreCase(sanitizeTrim(st.getName()))) {
          return true;
        }
      }
      return false;
    }
    try {
      return rel.hasStereotype("trace") || rel.hasStereotype("Trace");
    } catch (UnsupportedOperationException ignored) {
      return false;
    }
  }

  private static ISimpleRelationship[] safeFromRelationships(IModelElement element) {
    try {
      return element.toFromRelationshipArray();
    } catch (UnsupportedOperationException ignored) {
      return null;
    }
  }

  private static ISimpleRelationship[] safeToRelationships(IModelElement element) {
    try {
      return element.toToRelationshipArray();
    } catch (UnsupportedOperationException ignored) {
      return null;
    }
  }

  private void recordAttachedArray(Set<String> attachedIds, IModelElement[] subElements) {
    if (subElements == null) {
      return;
    }
    for (IModelElement sub : subElements) {
      recordAttached(attachedIds, sub);
    }
  }

  private void recordAttached(Set<String> attachedIds, IModelElement subElement) {
    if (subElement == null) {
      return;
    }
    String id = sanitizeTrim(subElement.getId());
    if (!id.isEmpty()) {
      attachedIds.add(id);
    }
    if (subElement instanceof IActivity) {
      IModelElement[] children = subElement.toChildArray();
      if (children != null) {
        for (IModelElement child : children) {
          if (child != null) {
            String childId = sanitizeTrim(child.getId());
            if (!childId.isEmpty()) {
              attachedIds.add(childId);
            }
          }
        }
      }
    }
  }

  private static boolean isExcludedFromOrphanAudit(IModelElement element, String modelType) {
    if (element == null) {
      return true;
    }
    if (element instanceof IRelationship || element instanceof IRelationshipEnd) {
      return true;
    }
    if (element instanceof IPackage || element instanceof IModel) {
      return true;
    }
    if (EXCLUDED_ORPHAN_TYPES.contains(modelType)) {
      return true;
    }
    if (isVpInternalMetadata(element, modelType)) {
      return true;
    }
    if (modelType.startsWith("BP")
        && (modelType.endsWith("Trigger")
            || modelType.endsWith("Result")
            || modelType.endsWith("Flow"))) {
      return true;
    }
    return false;
  }

  private static boolean isVpInternalMetadata(IModelElement element, String modelType) {
    if (isVpInternalMetadataType(modelType)) {
      return true;
    }
    Set<IModelElement> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    IModelElement ancestor = element.getParent();
    while (ancestor != null && seen.add(ancestor)) {
      String ancestorType = ancestor.getModelType();
      if (ancestorType != null && isVpInternalMetadataType(ancestorType.trim())) {
        return true;
      }
      ancestor = ancestor.getParent();
    }
    return false;
  }

  private static boolean isVpInternalMetadataType(String modelType) {
    if (modelType.isEmpty()) {
      return false;
    }
    if (modelType.endsWith("Container")) {
      return true;
    }
    if (modelType.equals("ProjectFormat")
        || modelType.startsWith("ProjectDefault")
        || modelType.startsWith("ProjectElement")
        || modelType.startsWith("ProjectFill")
        || modelType.startsWith("ProjectLine")
        || modelType.startsWith("Viewpoint")
        || modelType.startsWith("PMStatus")
        || modelType.startsWith("PMDifficulty")
        || modelType.startsWith("PMDiscipline")
        || modelType.startsWith("PMIteration")
        || modelType.startsWith("PMPhase")
        || modelType.startsWith("PMPriority")
        || modelType.startsWith("PMVersion")
        || modelType.startsWith("PMAuthor")
        || modelType.startsWith("BMMAssessment")
        || modelType.startsWith("BMMAsset")
        || modelType.startsWith("BMMBusinessRule")
        || modelType.startsWith("BMMInfluencer")
        || modelType.startsWith("BRKeyword")
        || modelType.startsWith("BrainstormNoteTag")
        || modelType.startsWith("BusinessRuleType")
        || modelType.startsWith("ChartType")
        || modelType.startsWith("StyleSet")
        || modelType.startsWith("DBLookup")
        || modelType.startsWith("WFScenario")
        || modelType.equals("ApiProfile")
        || modelType.equals("UeXcelerInfo")
        || modelType.equals("GenericModel")) {
      return true;
    }
    return false;
  }

  private int countAllModelElements(IProject project) {
    return collectAllElements(project).size();
  }

  private List<IModelElement> collectAllElements(IProject project) {
    Map<String, IModelElement> unique = new LinkedHashMap<>();
    Iterator<?> iter = project.allLevelModelElementIterator();
    if (iter != null) {
      while (iter.hasNext()) {
        Object next = iter.next();
        if (next instanceof IModelElement) {
          IModelElement elem = (IModelElement) next;
          String id = sanitizeTrim(elem.getId());
          if (!id.isEmpty()) {
            unique.putIfAbsent(id, elem);
          }
        }
      }
    }
    if (unique.isEmpty()) {
      for (IModelElement root : getRootElements(project)) {
        collectSubtreeInto(root, unique);
      }
    }
    return new ArrayList<>(unique.values());
  }

  private List<IModelElement> collectSubtreeElements(IModelElement root) {
    Map<String, IModelElement> unique = new LinkedHashMap<>();
    for (IModelElement child : getDirectChildren(root)) {
      collectSubtreeInto(child, unique);
    }
    return new ArrayList<>(unique.values());
  }

  private void collectSubtreeInto(IModelElement element, Map<String, IModelElement> unique) {
    if (element == null) {
      return;
    }
    String id = sanitizeTrim(element.getId());
    if (id.isEmpty() || unique.containsKey(id)) {
      return;
    }
    unique.put(id, element);
    for (IModelElement child : getDirectChildren(element)) {
      collectSubtreeInto(child, unique);
    }
  }

  private List<IModelElement> getRootElements(IProject project) {
    IModelElement[] roots = project.toModelElementArray();
    if (roots == null || roots.length == 0) {
      return List.of();
    }
    List<IModelElement> result = new ArrayList<>(roots.length);
    for (IModelElement elem : roots) {
      if (elem != null && !sanitizeTrim(elem.getId()).isEmpty()) {
        result.add(elem);
      }
    }
    return result;
  }

  private List<IModelElement> getDirectChildren(IModelElement element) {
    if (element == null) {
      return List.of();
    }
    IModelElement[] children = element.toChildArray();
    if (children == null || children.length == 0) {
      return List.of();
    }
    List<IModelElement> result = new ArrayList<>(children.length);
    for (IModelElement child : children) {
      if (child != null && !sanitizeTrim(child.getId()).isEmpty()) {
        result.add(child);
      }
    }
    return result;
  }

  private List<IModelElement> sortElements(List<IModelElement> elements) {
    List<IModelElement> sorted = new ArrayList<>(elements);
    sorted.sort(
        Comparator.comparing(
                (IModelElement e) -> sanitizeTrim(e.getName()).toLowerCase(Locale.ROOT))
            .thenComparing(e -> sanitizeTrim(e.getName()))
            .thenComparing(e -> sanitizeTrim(e.getModelType()))
            .thenComparing(e -> sanitizeTrim(e.getId())));
    return sorted;
  }

  private int countDiagramViews(IModelElement element) {
    if (element == null) {
      return 0;
    }
    IDiagramElement[] views = element.getDiagramElements();
    if (views == null || views.length == 0) {
      return 0;
    }
    Set<String> seenIds = new HashSet<>();
    int anonymousCount = 0;
    for (IDiagramElement view : views) {
      if (view == null || view.getDiagramUIModel() == null) {
        continue;
      }
      String viewId = sanitizeTrim(view.getId());
      if (!viewId.isEmpty()) {
        seenIds.add(viewId);
      } else {
        anonymousCount++;
      }
    }
    return seenIds.size() + anonymousCount;
  }

  private String computePackagePath(IModelElement element) {
    List<String> segments = new ArrayList<>();
    Set<IModelElement> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> seenIds = new HashSet<>();
    IModelElement current = element.getParent();
    while (current != null && seen.add(current)) {
      String id = sanitizeTrim(current.getId());
      if (!id.isEmpty() && !seenIds.add(id)) {
        break;
      }
      String name = sanitizeTrim(current.getName());
      if (!name.isEmpty()) {
        segments.add(name);
      }
      current = current.getParent();
    }
    if (segments.isEmpty()) {
      return "";
    }
    Collections.reverse(segments);
    return String.join("/", segments);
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
      Object next = iterator.next();
      if (next instanceof IModelElement) {
        IModelElement found = findInSubtree((IModelElement) next, elementId, visited);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  private static IModelElement findInSubtree(
      IModelElement current, String targetId, Set<IModelElement> visited) {
    if (current == null || !visited.add(current)) {
      return null;
    }
    if (targetId.equals(current.getId())) {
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

  private static String normalizeOptionalId(String id, String fieldName) {
    if (id == null || id.isBlank()) {
      return null;
    }
    String trimmed = id.trim();
    if (!IdValidator.isValid(trimmed)) {
      throw new VpValidationException("Invalid " + fieldName);
    }
    return trimmed;
  }

  private static Set<String> normalizeTypeFilter(List<String> types) {
    if (types == null || types.isEmpty()) {
      return Set.of();
    }
    Set<String> result = new LinkedHashSet<>();
    for (String type : types) {
      if (type != null && !type.isBlank()) {
        result.add(type.trim());
      }
    }
    return result;
  }

  private static String normalizeDuplicateScope(String scope) {
    if (scope == null || scope.isBlank()) {
      return DUPLICATE_SCOPE_SAME_PACKAGE;
    }
    String normalized = scope.trim().toLowerCase(Locale.ROOT);
    if (DUPLICATE_SCOPE_SAME_PACKAGE.equals(normalized)
        || DUPLICATE_SCOPE_GLOBAL.equals(normalized)) {
      return normalized;
    }
    throw new VpValidationException(
        "duplicate_scope must be \"same_package\" or \"global\", got: " + scope);
  }

  private String sanitizeTrim(String value) {
    return sanitizer.sanitize(value).trim();
  }

  private static final class TreeBuildState {
    final int maxDepth;
    final int maxNodes;
    final Set<String> typeFilter;
    final boolean offDiagramOnly;
    int returnedNodes;
    boolean truncated;

    TreeBuildState(int maxDepth, int maxNodes, Set<String> typeFilter, boolean offDiagramOnly) {
      this.maxDepth = maxDepth;
      this.maxNodes = maxNodes;
      this.typeFilter = typeFilter;
      this.offDiagramOnly = offDiagramOnly;
    }
  }
}
