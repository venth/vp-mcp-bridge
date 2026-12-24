package io.github.venth.vpmcp.adapter;

import com.vp.plugin.model.IAbstraction;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenBaseModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRQTrace;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.property.IModelProperty;
import com.vp.plugin.model.property.ITransitProperty;
import io.github.venth.vpmcp.domain.ElementTraceabilityDto;
import io.github.venth.vpmcp.domain.ElementTraceabilityLinkDto;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.TraceabilityGraphDto;
import io.github.venth.vpmcp.domain.TraceabilityLinkDto;
import io.github.venth.vpmcp.domain.TraceabilityNodeDto;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class TraceabilityService {

  public static final String KIND_TRANSIT = "transit";
  public static final String KIND_TRACE = "trace";
  public static final String TRACE_STEREOTYPE = "trace";

  public static final String DIRECTION_UPSTREAM = "upstream";
  public static final String DIRECTION_DOWNSTREAM = "downstream";
  public static final String DIRECTION_BOTH = "both";

  public static final int DEFAULT_MAX_DEPTH = 1;
  public static final int MIN_MAX_DEPTH = 1;
  public static final int MAX_MAX_DEPTH = 5;

  public static final int DEFAULT_MAX_NODES = 200;
  public static final int MIN_MAX_NODES = 1;
  public static final int MAX_MAX_NODES = 1000;

  static final String PROP_TRANSIT_FROM = "transitFrom";
  static final String PROP_TRANSIT_TO = "transitTo";

  private final TextSanitizer sanitizer;
  private final ModelLabelResolver labelResolver;

  public TraceabilityService(TextSanitizer sanitizer) {
    this(sanitizer, new ModelLabelResolver());
  }

  public TraceabilityService(TextSanitizer sanitizer, ModelLabelResolver labelResolver) {
    this.sanitizer = Objects.requireNonNull(sanitizer, "sanitizer must not be null");
    this.labelResolver = Objects.requireNonNull(labelResolver, "labelResolver must not be null");
  }

  public Optional<TraceabilityGraphDto> getTraceability(
      IProject project,
      String elementId,
      String direction,
      int maxDepth,
      List<String> linkKinds,
      int maxNodes) {
    if (!IdValidator.isValid(elementId)) {
      throw new VpValidationException("Invalid element_id");
    }
    String normalizedDirection = normalizeDirection(direction);
    if (maxDepth < MIN_MAX_DEPTH || maxDepth > MAX_MAX_DEPTH) {
      throw new VpValidationException(
          "max_depth must be between " + MIN_MAX_DEPTH + " and " + MAX_MAX_DEPTH);
    }
    if (maxNodes < MIN_MAX_NODES || maxNodes > MAX_MAX_NODES) {
      throw new VpValidationException(
          "max_nodes must be between " + MIN_MAX_NODES + " and " + MAX_MAX_NODES);
    }
    Set<String> allowedKinds = normalizeLinkKinds(linkKinds);
    if (project == null) {
      return Optional.empty();
    }

    IModelElement root = findModelElementById(project, elementId);
    if (root == null) {
      return Optional.empty();
    }

    String rootId = sanitizeTrim(root.getId());
    if (rootId.isEmpty()) {
      rootId = elementId;
    }

    boolean includeUpstream =
        DIRECTION_UPSTREAM.equals(normalizedDirection)
            || DIRECTION_BOTH.equals(normalizedDirection);
    boolean includeDownstream =
        DIRECTION_DOWNSTREAM.equals(normalizedDirection)
            || DIRECTION_BOTH.equals(normalizedDirection);
    boolean includeTransit = allowedKinds.contains(KIND_TRANSIT);
    boolean includeTrace = allowedKinds.contains(KIND_TRACE);

    Map<String, Integer> nodeDepths = new LinkedHashMap<>();
    Map<String, IModelElement> discovered = new LinkedHashMap<>();
    Deque<String> queue = new ArrayDeque<>();
    Map<String, TraceabilityLinkDto> uniqueLinks = new LinkedHashMap<>();

    nodeDepths.put(rootId, 0);
    discovered.put(rootId, root);
    queue.add(rootId);

    boolean truncated = false;

    while (!queue.isEmpty()) {
      String currentId = queue.poll();
      int depth = nodeDepths.get(currentId);
      IModelElement current = discovered.get(currentId);

      List<IncidentLink> incidentLinks =
          collectIncidentLinks(
              project,
              current,
              currentId,
              includeUpstream,
              includeDownstream,
              includeTransit,
              includeTrace);

      for (IncidentLink incident : incidentLinks) {
        String neighborId = incident.neighborId;
        if (neighborId.isEmpty() || neighborId.equals(currentId)) {
          continue;
        }

        if (depth < maxDepth) {
          if (nodeDepths.containsKey(neighborId)) {
            putUniqueLink(uniqueLinks, incident.link);
          } else if (discovered.size() >= maxNodes) {
            truncated = true;
          } else {
            nodeDepths.put(neighborId, depth + 1);
            discovered.put(neighborId, incident.neighbor);
            queue.add(neighborId);
            putUniqueLink(uniqueLinks, incident.link);
          }
        } else {
          // At depth == maxDepth: check if further undiscovered nodes exist beyond max_depth.
          if (!nodeDepths.containsKey(neighborId)) {
            truncated = true;
          }
        }
      }
    }

    List<TraceabilityNodeDto> nodes = new ArrayList<>(discovered.size());
    for (Map.Entry<String, IModelElement> entry : discovered.entrySet()) {
      String id = entry.getKey();
      IModelElement elem = entry.getValue();
      nodes.add(
          new TraceabilityNodeDto(
              id,
              resolveElementName(elem),
              sanitizeTrim(elem.getModelType()),
              computePackagePath(elem),
              nodeDepths.get(id)));
    }
    nodes.sort(
        Comparator.comparingInt(TraceabilityNodeDto::getDepth)
            .thenComparing(n -> n.getPackagePath().toLowerCase(Locale.ROOT))
            .thenComparing(n -> n.getName().toLowerCase(Locale.ROOT))
            .thenComparing(TraceabilityNodeDto::getId));

    List<TraceabilityLinkDto> links = new ArrayList<>(uniqueLinks.values());
    links.sort(
        Comparator.comparing(TraceabilityLinkDto::getKind)
            .thenComparing(TraceabilityLinkDto::getSourceId)
            .thenComparing(TraceabilityLinkDto::getTargetId)
            .thenComparing(l -> l.getRelationshipId() != null ? l.getRelationshipId() : "")
            .thenComparing(l -> l.getName() != null ? l.getName() : ""));

    return Optional.of(
        new TraceabilityGraphDto(rootId, normalizedDirection, maxDepth, truncated, nodes, links));
  }

  public Optional<ElementTraceabilityDto> extractDirectTraceability(
      IProject project, IModelElement element) {
    if (project == null || element == null) {
      return Optional.empty();
    }
    String elementId = sanitizeTrim(element.getId());
    if (elementId.isEmpty()) {
      return Optional.empty();
    }

    Map<String, ElementTraceabilityLinkDto> upstreamMap = new LinkedHashMap<>();
    Map<String, ElementTraceabilityLinkDto> downstreamMap = new LinkedHashMap<>();

    // Transit upstream (source -> element)
    for (IModelElement source : resolveTransitNeighbors(project, element, PROP_TRANSIT_FROM)) {
      String sourceId = sanitizeTrim(source.getId());
      if (sourceId.isEmpty() || sourceId.equals(elementId)) {
        continue;
      }
      String key = KIND_TRANSIT + '\u0000' + sourceId;
      upstreamMap.putIfAbsent(
          key,
          new ElementTraceabilityLinkDto(
              KIND_TRANSIT,
              sourceId,
              resolveElementName(source),
              sanitizeTrim(source.getModelType()),
              null));
    }

    // Transit downstream (element -> target)
    for (IModelElement target : resolveTransitNeighbors(project, element, PROP_TRANSIT_TO)) {
      String targetId = sanitizeTrim(target.getId());
      if (targetId.isEmpty() || targetId.equals(elementId)) {
        continue;
      }
      String key = KIND_TRANSIT + '\u0000' + targetId;
      downstreamMap.putIfAbsent(
          key,
          new ElementTraceabilityLinkDto(
              KIND_TRANSIT,
              targetId,
              resolveElementName(target),
              sanitizeTrim(target.getModelType()),
              null));
    }

    // Trace upstream (incoming simple relationships where target == element)
    ISimpleRelationship[] incoming = safeToRelationships(element);
    if (incoming != null) {
      for (ISimpleRelationship rel : incoming) {
        if (!isTraceRelationship(rel)) {
          continue;
        }
        IModelElement source = rel.getFrom();
        if (source == null) {
          continue;
        }
        String sourceId = sanitizeTrim(source.getId());
        if (sourceId.isEmpty() || sourceId.equals(elementId)) {
          continue;
        }
        String relId = sanitizeTrim(rel.getId());
        String key = KIND_TRACE + '\u0000' + sourceId + '\u0000' + relId;
        upstreamMap.putIfAbsent(
            key,
            new ElementTraceabilityLinkDto(
                KIND_TRACE,
                sourceId,
                resolveElementName(source),
                sanitizeTrim(source.getModelType()),
                relId.isEmpty() ? null : relId));
      }
    }

    // Trace downstream (outgoing simple relationships where source == element)
    ISimpleRelationship[] outgoing = safeFromRelationships(element);
    if (outgoing != null) {
      for (ISimpleRelationship rel : outgoing) {
        if (!isTraceRelationship(rel)) {
          continue;
        }
        IModelElement target = rel.getTo();
        if (target == null) {
          continue;
        }
        String targetId = sanitizeTrim(target.getId());
        if (targetId.isEmpty() || targetId.equals(elementId)) {
          continue;
        }
        String relId = sanitizeTrim(rel.getId());
        String key = KIND_TRACE + '\u0000' + targetId + '\u0000' + relId;
        downstreamMap.putIfAbsent(
            key,
            new ElementTraceabilityLinkDto(
                KIND_TRACE,
                targetId,
                resolveElementName(target),
                sanitizeTrim(target.getModelType()),
                relId.isEmpty() ? null : relId));
      }
    }

    if (upstreamMap.isEmpty() && downstreamMap.isEmpty()) {
      return Optional.empty();
    }

    List<ElementTraceabilityLinkDto> upstream = new ArrayList<>(upstreamMap.values());
    List<ElementTraceabilityLinkDto> downstream = new ArrayList<>(downstreamMap.values());
    Comparator<ElementTraceabilityLinkDto> linkOrder =
        Comparator.comparing(ElementTraceabilityLinkDto::getKind)
            .thenComparing(l -> l.getElementName().toLowerCase(Locale.ROOT))
            .thenComparing(ElementTraceabilityLinkDto::getElementId)
            .thenComparing(l -> l.getRelationshipId() != null ? l.getRelationshipId() : "");
    upstream.sort(linkOrder);
    downstream.sort(linkOrder);

    return Optional.of(new ElementTraceabilityDto(upstream, downstream));
  }

  List<IModelElement> resolveTransitNeighbors(
      IProject project, IModelElement element, String propertyName) {
    if (element == null) {
      return List.of();
    }
    Map<String, IModelElement> resolved = new LinkedHashMap<>();

    // 1. Official Model Transitor property (ITransitProperty / IModelProperty)
    IModelProperty prop = element.getModelPropertyByName(propertyName);
    if (prop instanceof ITransitProperty) {
      IModelElement[] models = ((ITransitProperty) prop).getValueAsModelArray();
      if (models != null) {
        for (IModelElement neighbor : models) {
          addResolvedElement(resolved, neighbor);
        }
      }
    } else if (prop != null
        && (prop.getType() == IModelProperty.TYPE_TRANSIT_FROM
            || prop.getType() == IModelProperty.TYPE_TRANSIT_TO)) {
      IModelElement[] models = prop.getValueAsModelCollection();
      if (models != null) {
        for (IModelElement neighbor : models) {
          addResolvedElement(resolved, neighbor);
        }
      }
    }

    // 2. String-based transit getter fallback (supports legacy stubs and string-backed properties)
    String rawIds = readRawTransitString(element, propertyName);
    if (rawIds != null && !rawIds.isBlank()) {
      for (String rawToken : rawIds.split("[,;]")) {
        String id = sanitizeTrim(rawToken);
        if (id.isEmpty() || resolved.containsKey(id)) {
          continue;
        }
        IModelElement target = project != null ? findModelElementById(project, id) : null;
        if (target != null) {
          addResolvedElement(resolved, target);
        }
      }
    }

    return new ArrayList<>(resolved.values());
  }

  static String readRawTransitString(IModelElement element, String propertyName) {
    boolean isFrom = PROP_TRANSIT_FROM.equals(propertyName);
    try {
      if (element instanceof IHasChildrenBaseModelElement) {
        IHasChildrenBaseModelElement elem = (IHasChildrenBaseModelElement) element;
        return isFrom ? elem.getTransitFrom() : elem.getTransitTo();
      }
      if (element instanceof INoChildrenBaseModelElement) {
        INoChildrenBaseModelElement elem = (INoChildrenBaseModelElement) element;
        return isFrom ? elem.getTransitFrom() : elem.getTransitTo();
      }
      if (element instanceof INoChildrenNoRelationshipBaseModelElement) {
        INoChildrenNoRelationshipBaseModelElement elem =
            (INoChildrenNoRelationshipBaseModelElement) element;
        return isFrom ? elem.getTransitFrom() : elem.getTransitTo();
      }
    } catch (UnsupportedOperationException ignored) {
      return null;
    }
    return null;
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

  boolean isTraceRelationship(ISimpleRelationship rel) {
    if (rel == null) {
      return false;
    }
    String modelType = sanitizeTrim(rel.getModelType());
    if (rel instanceof IRQTrace || "RQTrace".equalsIgnoreCase(modelType)) {
      return true;
    }
    if (rel instanceof IDependency
        || rel instanceof IAbstraction
        || "Dependency".equalsIgnoreCase(modelType)
        || "Abstraction".equalsIgnoreCase(modelType)) {
      return extractTraceStereotype(rel) != null;
    }
    return false;
  }

  String extractTraceStereotype(IModelElement rel) {
    if (rel == null) {
      return null;
    }
    IStereotype[] stereotypes = rel.toStereotypeModelArray();
    if (stereotypes != null) {
      for (IStereotype st : stereotypes) {
        if (st == null) {
          continue;
        }
        String name = sanitizeTrim(st.getName());
        if (TRACE_STEREOTYPE.equalsIgnoreCase(name)) {
          return name;
        }
      }
      return null;
    }
    try {
      if (rel.hasStereotype(TRACE_STEREOTYPE)) {
        return TRACE_STEREOTYPE;
      }
      if (rel.hasStereotype("Trace")) {
        return "Trace";
      }
    } catch (UnsupportedOperationException ignored) {
      return null;
    }
    return null;
  }

  public static String normalizeDirection(String direction) {
    if (direction == null || direction.isBlank()) {
      return DIRECTION_BOTH;
    }
    String normalized = direction.trim().toLowerCase(Locale.ROOT);
    if (DIRECTION_UPSTREAM.equals(normalized)
        || DIRECTION_DOWNSTREAM.equals(normalized)
        || DIRECTION_BOTH.equals(normalized)) {
      return normalized;
    }
    throw new VpValidationException(
        "direction must be \"upstream\", \"downstream\", or \"both\", got: " + direction);
  }

  public static Set<String> normalizeLinkKinds(List<String> linkKinds) {
    if (linkKinds == null || linkKinds.isEmpty()) {
      return Set.of(KIND_TRANSIT, KIND_TRACE);
    }
    Set<String> result = new LinkedHashSet<>();
    for (String raw : linkKinds) {
      if (raw == null || raw.isBlank()) {
        throw new VpValidationException("link_kinds entries must be \"transit\" or \"trace\"");
      }
      String normalized = raw.trim().toLowerCase(Locale.ROOT);
      if (!KIND_TRANSIT.equals(normalized) && !KIND_TRACE.equals(normalized)) {
        throw new VpValidationException(
            "Unsupported link kind: " + raw + " (allowed: \"transit\", \"trace\")");
      }
      result.add(normalized);
    }
    if (result.isEmpty()) {
      return Set.of(KIND_TRANSIT, KIND_TRACE);
    }
    return Collections.unmodifiableSet(result);
  }

  public static String normalizeLinkKind(String kind) {
    if (kind == null || kind.isBlank()) {
      throw new VpValidationException("kind is required and must be \"transit\" or \"trace\"");
    }
    String normalized = kind.trim().toLowerCase(Locale.ROOT);
    if (!KIND_TRANSIT.equals(normalized) && !KIND_TRACE.equals(normalized)) {
      throw new VpValidationException("kind must be \"transit\" or \"trace\", got: " + kind);
    }
    return normalized;
  }

  private List<IncidentLink> collectIncidentLinks(
      IProject project,
      IModelElement element,
      String elementId,
      boolean includeUpstream,
      boolean includeDownstream,
      boolean includeTransit,
      boolean includeTrace) {
    List<IncidentLink> result = new ArrayList<>();

    if (includeUpstream) {
      if (includeTransit) {
        for (IModelElement source : resolveTransitNeighbors(project, element, PROP_TRANSIT_FROM)) {
          String sourceId = sanitizeTrim(source.getId());
          if (!sourceId.isEmpty() && !sourceId.equals(elementId)) {
            result.add(
                new IncidentLink(
                    sourceId,
                    source,
                    new TraceabilityLinkDto(KIND_TRANSIT, sourceId, elementId, null, null, null)));
          }
        }
      }
      if (includeTrace) {
        ISimpleRelationship[] incoming = element.toToRelationshipArray();
        if (incoming != null) {
          for (ISimpleRelationship rel : incoming) {
            if (!isTraceRelationship(rel)) {
              continue;
            }
            IModelElement source = rel.getFrom();
            if (source == null) {
              continue;
            }
            String sourceId = sanitizeTrim(source.getId());
            if (!sourceId.isEmpty() && !sourceId.equals(elementId)) {
              String relId = sanitizeTrim(rel.getId());
              String relName = sanitizeTrim(rel.getName());
              String stereotype = extractTraceStereotype(rel);
              result.add(
                  new IncidentLink(
                      sourceId,
                      source,
                      new TraceabilityLinkDto(
                          KIND_TRACE,
                          sourceId,
                          elementId,
                          relId.isEmpty() ? null : relId,
                          relName.isEmpty() ? null : relName,
                          stereotype)));
            }
          }
        }
      }
    }

    if (includeDownstream) {
      if (includeTransit) {
        for (IModelElement target : resolveTransitNeighbors(project, element, PROP_TRANSIT_TO)) {
          String targetId = sanitizeTrim(target.getId());
          if (!targetId.isEmpty() && !targetId.equals(elementId)) {
            result.add(
                new IncidentLink(
                    targetId,
                    target,
                    new TraceabilityLinkDto(KIND_TRANSIT, elementId, targetId, null, null, null)));
          }
        }
      }
      if (includeTrace) {
        ISimpleRelationship[] outgoing = element.toFromRelationshipArray();
        if (outgoing != null) {
          for (ISimpleRelationship rel : outgoing) {
            if (!isTraceRelationship(rel)) {
              continue;
            }
            IModelElement target = rel.getTo();
            if (target == null) {
              continue;
            }
            String targetId = sanitizeTrim(target.getId());
            if (!targetId.isEmpty() && !targetId.equals(elementId)) {
              String relId = sanitizeTrim(rel.getId());
              String relName = sanitizeTrim(rel.getName());
              String stereotype = extractTraceStereotype(rel);
              result.add(
                  new IncidentLink(
                      targetId,
                      target,
                      new TraceabilityLinkDto(
                          KIND_TRACE,
                          elementId,
                          targetId,
                          relId.isEmpty() ? null : relId,
                          relName.isEmpty() ? null : relName,
                          stereotype)));
            }
          }
        }
      }
    }

    return result;
  }

  private static void putUniqueLink(
      Map<String, TraceabilityLinkDto> uniqueLinks, TraceabilityLinkDto link) {
    String key =
        link.getKind()
            + '\u0000'
            + link.getSourceId()
            + '\u0000'
            + link.getTargetId()
            + '\u0000'
            + (link.getRelationshipId() != null ? link.getRelationshipId() : "");
    uniqueLinks.putIfAbsent(key, link);
  }

  private void addResolvedElement(Map<String, IModelElement> resolved, IModelElement element) {
    if (element == null) {
      return;
    }
    String id = sanitizeTrim(element.getId());
    if (!id.isEmpty()) {
      resolved.putIfAbsent(id, element);
    }
  }

  private String resolveElementName(IModelElement element) {
    String rawName = sanitizeTrim(element.getName());
    if (!rawName.isEmpty()) {
      return rawName;
    }
    return sanitizeTrim(labelResolver.resolve(element).name());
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

  private IModelElement findInSubtree(
      IModelElement current, String targetId, Set<IModelElement> visited) {
    if (current == null || !visited.add(current)) {
      return null;
    }
    if (targetId.equals(sanitizeTrim(current.getId()))) {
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

  private String sanitizeTrim(String value) {
    return sanitizer.sanitize(value, false).trim();
  }

  private static final class IncidentLink {
    final String neighborId;
    final IModelElement neighbor;
    final TraceabilityLinkDto link;

    IncidentLink(String neighborId, IModelElement neighbor, TraceabilityLinkDto link) {
      this.neighborId = neighborId;
      this.neighbor = neighbor;
      this.link = link;
    }
  }
}
