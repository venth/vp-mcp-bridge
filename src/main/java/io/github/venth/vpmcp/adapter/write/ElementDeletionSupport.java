package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.ISimpleRelationship;
import io.github.venth.vpmcp.ports.VpConflictException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Single quirk gateway for safe Visual Paradigm 18.1 model element deletion.
 *
 * <p>Collects and deletes incident model relationships ({@link ISimpleRelationship} and {@link
 * IEndRelationship}) connected to the target element or any of its owned descendants before calling
 * {@link IModelElement#delete()}, preventing dangling relationships in snapshots and guarding
 * defensively against pre-existing cyclic {@link IGeneralization} recursion.
 */
final class ElementDeletionSupport {

  private ElementDeletionSupport() {}

  static void deleteElementSafely(IModelElement target) {
    if (target == null) {
      return;
    }

    List<IModelElement> subtree = new ArrayList<>();
    Set<IModelElement> subtreeSet = Collections.newSetFromMap(new IdentityHashMap<>());
    collectSubtree(target, subtree, subtreeSet);

    List<IRelationship> incidentRelationships = new ArrayList<>();
    Set<IRelationship> seenRelationships = Collections.newSetFromMap(new IdentityHashMap<>());
    for (IModelElement node : subtree) {
      collectSimpleRelationships(
          node.toFromRelationshipArray(), subtreeSet, seenRelationships, incidentRelationships);
      collectSimpleRelationships(
          node.toToRelationshipArray(), subtreeSet, seenRelationships, incidentRelationships);
      collectEndRelationships(
          node.toFromRelationshipEndArray(), subtreeSet, seenRelationships, incidentRelationships);
      collectEndRelationships(
          node.toToRelationshipEndArray(), subtreeSet, seenRelationships, incidentRelationships);
    }

    for (IRelationship rel : incidentRelationships) {
      deleteRelationshipSafely(rel);
    }

    for (IModelElement node : subtree) {
      deleteAttachedMessageIfMessageFlow(node);
      ActivityStateWriteDelegate.deleteBehavioralSubElements(node);
    }

    try {
      target.delete();
    } catch (StackOverflowError err) {
      System.err.println(
          "[VP MCP Bridge] StackOverflowError during IModelElement.delete() on "
              + safeElementDescription(target)
              + ": "
              + err);
      throw new VpConflictException(
          "Unable to delete element "
              + safeElementLabel(target)
              + ": Visual Paradigm 18.1 threw StackOverflowError while deleting this element,"
              + " typically caused by a pre-existing cyclic Generalization hierarchy. Suggested"
              + " action: inspect and break the inheritance cycle manually in Visual Paradigm"
              + " Desktop GUI before retrying deletion.");
    }
  }

  private static void deleteRelationshipSafely(IRelationship rel) {
    if (rel == null) {
      return;
    }
    deleteAttachedMessageIfMessageFlow(rel);
    ActivityStateWriteDelegate.deleteBehavioralSubElements(rel);
    try {
      rel.delete();
    } catch (StackOverflowError err) {
      // Visual Paradigm 18.1 can recurse infinitely when deleting an IGeneralization in a
      // pre-existing inheritance cycle; log and continue deleting remaining relationships.
      String kind = rel instanceof IGeneralization ? "cyclic IGeneralization" : "relationship";
      System.err.println(
          "[VP MCP Bridge] StackOverflowError during pre-deletion of "
              + kind
              + " "
              + safeElementDescription(rel)
              + ": "
              + err);
    }
  }

  private static void collectSubtree(
      IModelElement current, List<IModelElement> out, Set<IModelElement> visited) {
    if (current == null || !visited.add(current)) {
      return;
    }
    out.add(current);
    IModelElement[] children = current.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        collectSubtree(child, out, visited);
      }
    }
  }

  private static void collectSimpleRelationships(
      ISimpleRelationship[] relationships,
      Set<IModelElement> subtreeSet,
      Set<IRelationship> seen,
      List<IRelationship> out) {
    if (relationships == null) {
      return;
    }
    for (ISimpleRelationship rel : relationships) {
      if (rel != null && !subtreeSet.contains(rel) && seen.add(rel)) {
        out.add(rel);
      }
    }
  }

  private static void collectEndRelationships(
      IRelationshipEnd[] ends,
      Set<IModelElement> subtreeSet,
      Set<IRelationship> seen,
      List<IRelationship> out) {
    if (ends == null) {
      return;
    }
    for (IRelationshipEnd end : ends) {
      if (end == null) {
        continue;
      }
      IEndRelationship rel = end.getEndRelationship();
      if (rel != null && !subtreeSet.contains(rel) && seen.add(rel)) {
        out.add(rel);
      }
    }
  }

  private static void deleteAttachedMessageIfMessageFlow(IModelElement element) {
    if (element instanceof IBPMessageFlow) {
      IBPMessageFlow flow = (IBPMessageFlow) element;
      IBPMessage msg = flow.getMessage();
      if (msg != null) {
        flow.setMessage(null);
        msg.delete();
      }
    }
  }

  private static String safeElementLabel(IModelElement element) {
    String name = "";
    String id = "";
    try {
      if (element.getName() != null) {
        name = element.getName().trim();
      }
    } catch (RuntimeException ignored) {
      // Fall back to ID or type description below.
    }
    try {
      if (element.getId() != null) {
        id = element.getId().trim();
      }
    } catch (RuntimeException ignored) {
      // Fall back to name or type description below.
    }
    if (!name.isEmpty() && !id.isEmpty()) {
      return name + " (" + id + ")";
    }
    if (!name.isEmpty()) {
      return name;
    }
    if (!id.isEmpty()) {
      return id;
    }
    return safeElementDescription(element);
  }

  private static String safeElementDescription(IModelElement element) {
    try {
      return element.getModelType() + "(" + element.getId() + ")";
    } catch (RuntimeException ignored) {
      return element.getClass().getSimpleName();
    }
  }
}
