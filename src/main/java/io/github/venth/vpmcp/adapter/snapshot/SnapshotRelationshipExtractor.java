package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IExtend;
import com.vp.plugin.model.IExtensionPoint;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.adapter.ActivityDetailExtractor;
import io.github.venth.vpmcp.adapter.BpmnDetailExtractor;
import io.github.venth.vpmcp.adapter.ComponentDetailExtractor;
import io.github.venth.vpmcp.adapter.DeploymentDetailExtractor;
import io.github.venth.vpmcp.adapter.SemanticDetailExtractor;
import io.github.venth.vpmcp.adapter.StateMachineDetailExtractor;
import io.github.venth.vpmcp.adapter.TraceabilityService;
import io.github.venth.vpmcp.adapter.VpRelationshipDirection;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotAssociationEndDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotExtendDetailsDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotRelationshipDto;
import io.github.venth.vpmcp.ports.VpSnapshotLimitExceededException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

final class SnapshotRelationshipExtractor {

  static final Comparator<SnapshotRelationshipDto> RELATIONSHIP_COMPARATOR =
      Comparator.comparing(
              SnapshotRelationshipDto::getModelType,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotRelationshipDto::getSourceId,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotRelationshipDto::getTargetId,
              Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotRelationshipDto::getName, Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(
              SnapshotRelationshipDto::getId, Comparator.nullsFirst(Comparator.naturalOrder()));

  private final TextSanitizer textSanitizer;
  private final SemanticDetailExtractor semanticDetailExtractor;
  private final AssociationEndDetailExtractor associationEndDetailExtractor;
  private final BpmnDetailExtractor bpmnDetailExtractor;
  private final ActivityDetailExtractor activityDetailExtractor;
  private final StateMachineDetailExtractor stateMachineDetailExtractor;
  private final ComponentDetailExtractor componentDetailExtractor;
  private final DeploymentDetailExtractor deploymentDetailExtractor;
  private final TraceabilityService traceabilityService;

  SnapshotRelationshipExtractor(
      TextSanitizer textSanitizer,
      SemanticDetailExtractor semanticDetailExtractor,
      AssociationEndDetailExtractor associationEndDetailExtractor,
      BpmnDetailExtractor bpmnDetailExtractor,
      ActivityDetailExtractor activityDetailExtractor,
      StateMachineDetailExtractor stateMachineDetailExtractor,
      ComponentDetailExtractor componentDetailExtractor,
      DeploymentDetailExtractor deploymentDetailExtractor,
      TraceabilityService traceabilityService) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
    this.semanticDetailExtractor = semanticDetailExtractor;
    this.associationEndDetailExtractor = associationEndDetailExtractor;
    this.bpmnDetailExtractor = bpmnDetailExtractor;
    this.activityDetailExtractor = activityDetailExtractor;
    this.stateMachineDetailExtractor = stateMachineDetailExtractor;
    this.componentDetailExtractor = componentDetailExtractor;
    this.deploymentDetailExtractor = deploymentDetailExtractor;
    this.traceabilityService = traceabilityService;
  }

  List<SnapshotRelationshipDto> collectProjectRelationships(
      IProject project,
      Map<String, IModelElement> allElementsById,
      boolean includeDocs,
      boolean includeTaggedValues,
      int maxRelationships) {
    Map<String, IRelationship> uniqueRels = new LinkedHashMap<>();
    Set<String> transitKeys = new HashSet<>();
    List<SnapshotRelationshipDto> result = new ArrayList<>();

    for (IModelElement element : allElementsById.values()) {
      if (element instanceof IRelationship) {
        registerRelationship(element, uniqueRels, maxRelationships);
      }
      collectEndpointRelationships(element, uniqueRels, maxRelationships);
    }

    for (IRelationship rel : uniqueRels.values()) {
      addWithLimit(toDto(rel, includeDocs, includeTaggedValues), result, maxRelationships);
    }

    for (IModelElement element : allElementsById.values()) {
      String elemId = sanitizePlain(element.getId());
      if (elemId.isEmpty()) {
        continue;
      }
      collectTransitFromElement(project, element, elemId, transitKeys, result, maxRelationships);
    }

    result.sort(RELATIONSHIP_COMPARATOR);
    return List.copyOf(result);
  }

  SnapshotRelationshipDto toDto(
      IRelationship rel, boolean includeDocs, boolean includeTaggedValues) {
    String id = normalizeNonEmpty(sanitizePlain(rel.getId()));
    String modelType = sanitizePlain(rel.getModelType());
    String name = sanitizePlain(rel.getName());
    String sourceId = resolveEndpointId(rel, true);
    String targetId = resolveEndpointId(rel, false);
    List<String> stereotypes = extractSortedStereotypes(rel);
    String documentation = includeDocs ? extractDocumentation(rel) : null;
    List<TaggedValueDto> taggedValues =
        includeTaggedValues ? semanticDetailExtractor.extractAllTaggedValues(rel) : List.of();

    Boolean isDerived = associationEndDetailExtractor.isDerived(rel) ? Boolean.TRUE : null;
    SnapshotAssociationEndDto fromEnd = null;
    SnapshotAssociationEndDto toEnd = null;
    if (rel instanceof IEndRelationship) {
      IEndRelationship endRel = (IEndRelationship) rel;
      fromEnd = associationEndDetailExtractor.extractEnd(endRel.getFromEnd()).orElse(null);
      toEnd = associationEndDetailExtractor.extractEnd(endRel.getToEnd()).orElse(null);
    }

    SnapshotExtendDetailsDto extend = extractExtendDetails(rel);

    return SnapshotRelationshipDto.builder(modelType)
        .id(id)
        .name(name)
        .sourceId(sourceId)
        .targetId(targetId)
        .stereotypes(stereotypes)
        .documentation(documentation)
        .taggedValues(taggedValues)
        .isDerived(isDerived)
        .fromEnd(fromEnd)
        .toEnd(toEnd)
        .extend(extend)
        .bpmn(bpmnDetailExtractor.extractDetails(rel).orElse(null))
        .activity(activityDetailExtractor.extractDetails(rel, null).orElse(null))
        .stateMachine(stateMachineDetailExtractor.extractDetails(rel).orElse(null))
        .message(semanticDetailExtractor.extractMessageDetails(rel).orElse(null))
        .component(componentDetailExtractor.extractEdgeSummary(rel).orElse(null))
        .deployment(deploymentDetailExtractor.extractDetails(rel).orElse(null))
        .build();
  }

  SnapshotExtendDetailsDto extractExtendDetails(IRelationship rel) {
    if (!(rel instanceof IExtend)) {
      return null;
    }
    IExtend extend = (IExtend) rel;
    String condition = normalizeNonEmpty(sanitizePlain(extend.getCondition()));
    IExtensionPoint ep = extend.getExtensionPoint();
    String epId = ep != null ? normalizeNonEmpty(sanitizePlain(ep.getId())) : null;
    String epName = ep != null ? normalizeNonEmpty(sanitizePlain(ep.getName())) : null;
    SnapshotExtendDetailsDto dto = new SnapshotExtendDetailsDto(condition, epId, epName);
    return dto.isEmpty() ? null : dto;
  }

  void collectTransitForSubset(
      IProject project,
      Map<String, IModelElement> allElementsById,
      Set<String> closedElementIds,
      Set<String> transitKeys,
      List<SnapshotRelationshipDto> result,
      int maxRelationships) {
    for (String elemId : new ArrayList<>(closedElementIds)) {
      IModelElement element = allElementsById.get(elemId);
      if (element == null) {
        continue;
      }
      List<IModelElement> downstream =
          traceabilityService.resolveTransitNeighbors(
              project, element, TraceabilityService.PROP_TRANSIT_TO);
      for (IModelElement target : downstream) {
        if (target == null) {
          continue;
        }
        String targetId = sanitizePlain(target.getId());
        if (closedElementIds.contains(targetId)) {
          addTransitPair(elemId, targetId, transitKeys, result, maxRelationships);
        }
      }
      List<IModelElement> upstream =
          traceabilityService.resolveTransitNeighbors(
              project, element, TraceabilityService.PROP_TRANSIT_FROM);
      for (IModelElement source : upstream) {
        if (source == null) {
          continue;
        }
        String sourceId = sanitizePlain(source.getId());
        if (closedElementIds.contains(sourceId)) {
          addTransitPair(sourceId, elemId, transitKeys, result, maxRelationships);
        }
      }
      if (element instanceof IHasChildrenBaseModelElement) {
        addRawTransitPairs(
            elemId,
            ((IHasChildrenBaseModelElement) element).getTransitTo(),
            true,
            closedElementIds,
            transitKeys,
            result,
            maxRelationships);
        addRawTransitPairs(
            elemId,
            ((IHasChildrenBaseModelElement) element).getTransitFrom(),
            false,
            closedElementIds,
            transitKeys,
            result,
            maxRelationships);
      }
    }
  }

  private void collectTransitFromElement(
      IProject project,
      IModelElement element,
      String elemId,
      Set<String> transitKeys,
      List<SnapshotRelationshipDto> result,
      int maxRelationships) {
    List<IModelElement> fromNeighbors =
        traceabilityService.resolveTransitNeighbors(
            project, element, TraceabilityService.PROP_TRANSIT_FROM);
    for (IModelElement src : fromNeighbors) {
      if (src != null) {
        addTransitPair(sanitizePlain(src.getId()), elemId, transitKeys, result, maxRelationships);
      }
    }
    List<IModelElement> toNeighbors =
        traceabilityService.resolveTransitNeighbors(
            project, element, TraceabilityService.PROP_TRANSIT_TO);
    for (IModelElement tgt : toNeighbors) {
      if (tgt != null) {
        addTransitPair(elemId, sanitizePlain(tgt.getId()), transitKeys, result, maxRelationships);
      }
    }
    if (element instanceof IHasChildrenBaseModelElement) {
      IHasChildrenBaseModelElement hc = (IHasChildrenBaseModelElement) element;
      addRawTransitPairs(
          elemId, hc.getTransitFrom(), false, null, transitKeys, result, maxRelationships);
      addRawTransitPairs(
          elemId, hc.getTransitTo(), true, null, transitKeys, result, maxRelationships);
    }
  }

  private void addRawTransitPairs(
      String elemId,
      String rawIds,
      boolean outgoing,
      Set<String> allowedIds,
      Set<String> transitKeys,
      List<SnapshotRelationshipDto> result,
      int maxRelationships) {
    if (rawIds == null || rawIds.isBlank()) {
      return;
    }
    for (String token : rawIds.split("[,;]")) {
      String otherId = sanitizePlain(token).trim();
      if (otherId.isEmpty() || (allowedIds != null && !allowedIds.contains(otherId))) {
        continue;
      }
      String src = outgoing ? elemId : otherId;
      String tgt = outgoing ? otherId : elemId;
      addTransitPair(src, tgt, transitKeys, result, maxRelationships);
    }
  }

  private void addTransitPair(
      String sourceId,
      String targetId,
      Set<String> transitKeys,
      List<SnapshotRelationshipDto> result,
      int maxRelationships) {
    if (sourceId.isEmpty() || targetId.isEmpty()) {
      return;
    }
    String key = sourceId + '\u0000' + targetId;
    if (!transitKeys.add(key)) {
      return;
    }
    addWithLimit(
        SnapshotRelationshipDto.builder("Transit").sourceId(sourceId).targetId(targetId).build(),
        result,
        maxRelationships);
  }

  private void collectEndpointRelationships(
      IModelElement element, Map<String, IRelationship> uniqueRels, int maxRelationships) {
    registerSimpleArray(element.toFromRelationshipArray(), uniqueRels, maxRelationships);
    registerSimpleArray(element.toToRelationshipArray(), uniqueRels, maxRelationships);
    registerEndArray(element.toFromRelationshipEndArray(), uniqueRels, maxRelationships);
    registerEndArray(element.toToRelationshipEndArray(), uniqueRels, maxRelationships);
  }

  private void registerSimpleArray(
      ISimpleRelationship[] array, Map<String, IRelationship> uniqueRels, int maxRelationships) {
    if (array == null) {
      return;
    }
    for (ISimpleRelationship rel : array) {
      registerRelationship(rel, uniqueRels, maxRelationships);
    }
  }

  private void registerEndArray(
      IRelationshipEnd[] array, Map<String, IRelationship> uniqueRels, int maxRelationships) {
    if (array == null) {
      return;
    }
    for (IRelationshipEnd end : array) {
      if (end != null) {
        registerRelationship(end.getEndRelationship(), uniqueRels, maxRelationships);
      }
    }
  }

  private void registerRelationship(
      IModelElement candidate, Map<String, IRelationship> uniqueRels, int maxRelationships) {
    if (!(candidate instanceof IRelationship)) {
      return;
    }
    IRelationship rel = (IRelationship) candidate;
    String id = sanitizePlain(rel.getId());
    if (id.isEmpty()) {
      return;
    }
    if (!uniqueRels.containsKey(id)) {
      if (uniqueRels.size() >= maxRelationships) {
        throw new VpSnapshotLimitExceededException(
            "Snapshot relationship count exceeds safety limit of " + maxRelationships);
      }
      uniqueRels.put(id, rel);
    }
  }

  private static void addWithLimit(
      SnapshotRelationshipDto dto, List<SnapshotRelationshipDto> result, int maxRelationships) {
    if (result.size() >= maxRelationships) {
      throw new VpSnapshotLimitExceededException(
          "Snapshot relationship count exceeds safety limit of " + maxRelationships);
    }
    result.add(dto);
  }

  String resolveEndpointId(IRelationship rel, boolean source) {
    if (rel instanceof IEndRelationship) {
      IEndRelationship endRel = (IEndRelationship) rel;
      IRelationshipEnd end = source ? endRel.getFromEnd() : endRel.getToEnd();
      if (end != null && end.getModelElement() != null) {
        return normalizeNonEmpty(sanitizePlain(end.getModelElement().getId()));
      }
    }
    IModelElement endpoint =
        source
            ? VpRelationshipDirection.logicalSource(rel)
            : VpRelationshipDirection.logicalTarget(rel);
    return endpoint != null ? normalizeNonEmpty(sanitizePlain(endpoint.getId())) : null;
  }

  private List<String> extractSortedStereotypes(IModelElement model) {
    IStereotype[] raw = model.toStereotypeModelArray();
    if (raw == null || raw.length == 0) {
      return List.of();
    }
    Set<String> names = new TreeSet<>();
    for (IStereotype st : raw) {
      if (st != null) {
        String s = sanitizePlain(st.getName());
        if (!s.isEmpty()) {
          names.add(s);
        }
      }
    }
    return List.copyOf(names);
  }

  private String extractDocumentation(IModelElement element) {
    String plain = sanitizePlain(element.getDocumentation());
    if (!plain.isBlank()) {
      return plain;
    }
    String html = textSanitizer.sanitize(element.getHTMLDocumentation(), true);
    return html.isEmpty() ? null : html;
  }

  private String sanitizePlain(String value) {
    return textSanitizer.sanitize(value, false);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
