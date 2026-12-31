package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Conflict;

import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.VpRelationshipDirection;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.RelationshipWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Phase 1 cyclic {@code Generalization} detector combining existing repository inheritance edges
 * with pending batch edges declared in earlier steps.
 */
final class BatchGeneralizationCycleGuard {

  private final VpWriteSupport support;

  BatchGeneralizationCycleGuard(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  void guardAgainstCycle(
      IProject project,
      ResolvedRef fromRef,
      IModelElement literalFrom,
      ResolvedRef toRef,
      IModelElement literalTo,
      Map<String, AliasMeta> declared,
      Map<String, List<String>> pendingGeneralizations,
      int stepIndex,
      String op,
      boolean dryRun) {
    String fromKey = resolveBatchNodeKey(fromRef, literalFrom);
    String toKey = resolveBatchNodeKey(toRef, literalTo);
    Map<String, IModelElement> elementCache = new HashMap<>();
    if (literalFrom != null) {
      elementCache.put(fromKey, literalFrom);
    }
    if (literalTo != null) {
      elementCache.put(toKey, literalTo);
    }

    String fromLabel = formatBatchNodeLabel(project, fromKey, elementCache, declared);
    String toLabel = formatBatchNodeLabel(project, toKey, elementCache, declared);

    if (fromKey.equals(toKey) || (literalFrom != null && literalFrom == literalTo)) {
      String cyclePath = fromLabel + " -> " + fromLabel;
      throw phase1Conflict(
          RelationshipWriteDelegate.buildGeneralizationCycleConflictMessage(
              fromLabel, toLabel, cyclePath),
          stepIndex,
          op,
          dryRun);
    }

    Deque<String> queue = new ArrayDeque<>();
    Set<String> visited = new HashSet<>();
    Map<String, String> parentByKey = new LinkedHashMap<>();
    visited.add(toKey);
    queue.add(toKey);

    while (!queue.isEmpty()) {
      String currentKey = queue.poll();
      List<String> neighbors = new ArrayList<>();

      List<String> pendingTargets = pendingGeneralizations.get(currentKey);
      if (pendingTargets != null) {
        neighbors.addAll(pendingTargets);
      }

      if (currentKey.startsWith("id:")) {
        IModelElement currentElem = resolveCachedElement(project, currentKey, elementCache);
        if (currentElem != null) {
          com.vp.plugin.model.ISimpleRelationship[] outgoing =
              VpRelationshipDirection.outgoingGeneralizations(currentElem);
          if (outgoing != null) {
            for (com.vp.plugin.model.ISimpleRelationship rel : outgoing) {
              if (!(rel instanceof IGeneralization)) {
                continue;
              }
              IModelElement next =
                  VpRelationshipDirection.generalizationTarget((IGeneralization) rel);
              if (next == null) {
                continue;
              }
              String nextId = support.sanitizePlain(next.getId());
              if (!nextId.isEmpty()) {
                String nextKey = "id:" + nextId;
                elementCache.putIfAbsent(nextKey, next);
                neighbors.add(nextKey);
              }
            }
          }
        }
      }

      for (String nextKey : neighbors) {
        if (nextKey.equals(fromKey)) {
          String cyclePath =
              reconstructBatchCyclePath(
                  project, fromKey, toKey, currentKey, parentByKey, elementCache, declared);
          throw phase1Conflict(
              RelationshipWriteDelegate.buildGeneralizationCycleConflictMessage(
                  fromLabel, toLabel, cyclePath),
              stepIndex,
              op,
              dryRun);
        }
        if (visited.add(nextKey)) {
          parentByKey.put(nextKey, currentKey);
          queue.add(nextKey);
        }
      }
    }

    pendingGeneralizations.computeIfAbsent(fromKey, k -> new ArrayList<>()).add(toKey);
  }

  private String resolveBatchNodeKey(ResolvedRef ref, IModelElement literal) {
    if (ref.isAliasRef()) {
      return ref.canonicalKey();
    }
    String id = literal != null ? support.sanitizePlain(literal.getId()) : "";
    return "id:" + (!id.isEmpty() ? id : support.sanitizePlain(ref.literalId()));
  }

  private IModelElement resolveCachedElement(
      IProject project, String key, Map<String, IModelElement> elementCache) {
    if (elementCache.containsKey(key)) {
      return elementCache.get(key);
    }
    IModelElement found = support.findModelElementById(project, key.substring(3));
    elementCache.put(key, found);
    return found;
  }

  private String reconstructBatchCyclePath(
      IProject project,
      String fromKey,
      String toKey,
      String lastBeforeFrom,
      Map<String, String> parentByKey,
      Map<String, IModelElement> elementCache,
      Map<String, AliasMeta> declared) {
    List<String> chainFromTo = new ArrayList<>();
    String cursor = lastBeforeFrom;
    Set<String> guard = new HashSet<>();
    while (cursor != null && guard.add(cursor)) {
      chainFromTo.add(formatBatchNodeLabel(project, cursor, elementCache, declared));
      if (cursor.equals(toKey)) {
        break;
      }
      cursor = parentByKey.get(cursor);
    }
    Collections.reverse(chainFromTo);
    String fromLabel = formatBatchNodeLabel(project, fromKey, elementCache, declared);
    List<String> fullPath = new ArrayList<>(chainFromTo.size() + 2);
    fullPath.add(fromLabel);
    fullPath.addAll(chainFromTo);
    fullPath.add(fromLabel);
    return String.join(" -> ", fullPath);
  }

  private String formatBatchNodeLabel(
      IProject project,
      String key,
      Map<String, IModelElement> elementCache,
      Map<String, AliasMeta> declared) {
    if (key.startsWith("$ref:")) {
      String alias = key.substring(5);
      AliasMeta meta = declared.get(alias);
      String name =
          meta != null && meta.displayName() != null
              ? support.sanitizePlain(meta.displayName())
              : "";
      return !name.isEmpty() ? name + " (" + key + ")" : key;
    }
    if (key.startsWith("id:")) {
      String id = key.substring(3);
      IModelElement el = resolveCachedElement(project, key, elementCache);
      String name = el != null ? support.sanitizePlain(el.getName()) : "";
      if (!name.isEmpty() && !id.isEmpty()) {
        return name + " (" + id + ")";
      }
      if (!name.isEmpty()) {
        return name;
      }
      return !id.isEmpty() ? id : "<unnamed>";
    }
    return key;
  }
}
