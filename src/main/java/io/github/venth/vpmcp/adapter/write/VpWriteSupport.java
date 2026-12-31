package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IBPMessage;
import com.vp.plugin.model.IBPMessageFlow;
import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.adapter.VpRelationshipDirection;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Shared stateless validation, lookup, transaction, and sanitization helpers for write delegates.
 */
public final class VpWriteSupport {

  public static final int MAX_NAME_LENGTH = 255;
  public static final int MAX_DOCUMENTATION_LENGTH = 65_536;

  private final TextSanitizer textSanitizer;

  public VpWriteSupport(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public static <T> T inTransaction(IProject project, Supplier<T> action) {
    IProjectTransaction tx = project.startProjectTransaction();
    try {
      return action.get();
    } finally {
      if (tx != null) {
        tx.endTransaction();
      }
    }
  }

  public void attachRelationshipEndpoints(
      IRelationship rel,
      String relType,
      IModelElement fromElement,
      IModelElement toElement,
      String fromId,
      String toId) {
    try {
      IModelElement vpFrom = VpRelationshipDirection.toVpFrom(rel, fromElement, toElement);
      IModelElement vpTo = VpRelationshipDirection.toVpTo(rel, fromElement, toElement);
      rel.setFrom(vpFrom);
      rel.setTo(vpTo);
      if (rel instanceof IEndRelationship) {
        IEndRelationship endRel = (IEndRelationship) rel;
        IRelationshipEnd fromEnd = endRel.getFromEnd();
        if (fromEnd != null && fromEnd.getModelElement() == null) {
          fromEnd.setModelElement(vpFrom);
        }
        IRelationshipEnd toEnd = endRel.getToEnd();
        if (toEnd != null && toEnd.getModelElement() == null) {
          toEnd.setModelElement(vpTo);
        }
      }
    } catch (IllegalArgumentException | ClassCastException e) {
      String detail =
          e.getMessage() != null && !e.getMessage().isBlank()
              ? " (" + e.getClass().getSimpleName() + ": " + sanitizePlain(e.getMessage()) + ")"
              : " (" + e.getClass().getSimpleName() + ")";
      VpConflictException conflict =
          new VpConflictException(
              "Cannot create "
                  + relType
                  + " between "
                  + sanitizePlain(fromElement.getModelType())
                  + " ("
                  + fromId
                  + ") and "
                  + sanitizePlain(toElement.getModelType())
                  + " ("
                  + toId
                  + ")"
                  + detail);
      deleteOrphanRelationship(rel, conflict);
      throw conflict;
    }

    if (rel.getFrom() == null || rel.getTo() == null) {
      VpConflictException conflict =
          new VpConflictException(
              "Relationship "
                  + relType
                  + " rejected endpoints "
                  + sanitizePlain(fromElement.getModelType())
                  + " ("
                  + fromId
                  + ") -> "
                  + sanitizePlain(toElement.getModelType())
                  + " ("
                  + toId
                  + ")");
      deleteOrphanRelationship(rel, conflict);
      throw conflict;
    }
  }

  public static void deleteOrphanRelationship(IRelationship rel, RuntimeException primary) {
    if (rel == null) {
      return;
    }
    try {
      if (rel instanceof IBPMessageFlow) {
        IBPMessageFlow flow = (IBPMessageFlow) rel;
        IBPMessage msg = flow.getMessage();
        if (msg != null) {
          flow.setMessage(null);
          msg.delete();
        }
      }
      if (rel instanceof IMessage) {
        IMessage message = (IMessage) rel;
        IModelElement actionType = message.getActionType();
        if (actionType != null) {
          message.setActionType(null);
          actionType.delete();
        }
      }
      ActivityStateWriteDelegate.deleteBehavioralSubElements(rel);
      rel.delete();
    } catch (RuntimeException suppressed) {
      if (primary != null) {
        primary.addSuppressed(suppressed);
      }
    }
  }

  public IDiagramElement resolveEndpointShape(
      IDiagramUIModel diagram, String expectedModelId, String explicitShapeId, String role) {
    if (explicitShapeId != null) {
      IDiagramElement shape = findDiagramElementById(diagram, explicitShapeId);
      if (shape == null) {
        throw new VpNotFoundException(role + "ShapeId not found on diagram: " + explicitShapeId);
      }
      IModelElement model = shape.getModelElement();
      if (model == null || !expectedModelId.equals(model.getId())) {
        throw new VpConflictException(
            role + "ShapeId " + explicitShapeId + " does not represent element " + expectedModelId);
      }
      return shape;
    }

    List<IShapeUIModel> matches = new ArrayList<>();
    Set<IShapeUIModel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> matchedShapeIds = new HashSet<>();
    IShapeUIModel[] topShapes = diagram.toShapeUIModelArray();
    if (topShapes != null) {
      for (IShapeUIModel shape : topShapes) {
        collectMatchingShapes(shape, expectedModelId, matches, visited, matchedShapeIds);
      }
    }

    if (matches.isEmpty()) {
      throw new VpConflictException(
          "No shape on diagram "
              + sanitizePlain(diagram.getId())
              + " matches "
              + role
              + "Id "
              + expectedModelId);
    }
    if (matches.size() > 1) {
      throw new VpConflictException(
          "Ambiguous "
              + role
              + " shape on diagram "
              + sanitizePlain(diagram.getId())
              + " for element "
              + expectedModelId
              + "; specify "
              + role
              + "ShapeId");
    }
    return matches.get(0);
  }

  private void collectMatchingShapes(
      IShapeUIModel shape,
      String expectedModelId,
      List<IShapeUIModel> matches,
      Set<IShapeUIModel> visited,
      Set<String> matchedShapeIds) {
    if (shape == null || !visited.add(shape)) {
      return;
    }
    IModelElement model = shape.getModelElement();
    if (model != null && expectedModelId.equals(model.getId())) {
      String shapeId = sanitizePlain(shape.getId());
      if (shapeId.isEmpty() || matchedShapeIds.add(shapeId)) {
        matches.add(shape);
      }
    }
    IShapeUIModel[] children = shape.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        collectMatchingShapes(child, expectedModelId, matches, visited, matchedShapeIds);
      }
    }
  }

  public static int countDescendants(IModelElement root) {
    Set<IModelElement> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    visited.add(root);
    return countDescendantsRecursive(root, visited);
  }

  private static int countDescendantsRecursive(IModelElement current, Set<IModelElement> visited) {
    IModelElement[] children = current.toChildArray();
    if (children == null || children.length == 0) {
      return 0;
    }
    int count = 0;
    for (IModelElement child : children) {
      if (child == null || !visited.add(child)) {
        continue;
      }
      count++;
      count += countDescendantsRecursive(child, visited);
    }
    return count;
  }

  public DiagramViewImpact countDiagramViews(IModelElement element) {
    IDiagramElement[] views = element.getDiagramElements();
    if (views == null || views.length == 0) {
      return new DiagramViewImpact(0, 0);
    }
    int viewCount = 0;
    Set<String> diagramIds = new HashSet<>();
    for (IDiagramElement view : views) {
      if (view == null) {
        continue;
      }
      viewCount++;
      IDiagramUIModel diagram = view.getDiagramUIModel();
      if (diagram != null) {
        String diagId = sanitizePlain(diagram.getId());
        if (!diagId.isEmpty()) {
          diagramIds.add(diagId);
        }
      }
    }
    return new DiagramViewImpact(diagramIds.size(), viewCount);
  }

  public IModelElement findModelElementById(IProject project, String elementId) {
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

  public boolean isSubdiagramLinked(
      IModelElement element, IDiagramUIModel diagram, String diagramId) {
    if (element.indexOfSubDiagram(diagram) >= 0) {
      return true;
    }
    IDiagramUIModel[] existing = element.toSubDiagramArray();
    if (existing != null) {
      for (IDiagramUIModel sub : existing) {
        if (sub != null && diagramId.equals(sanitizePlain(sub.getId()))) {
          return true;
        }
      }
    }
    return false;
  }

  public IDiagramElement findDiagramElementById(IDiagramUIModel diagram, String targetId) {
    IDiagramElement direct = diagram.getDiagramElementById(targetId);
    if (direct != null) {
      return direct;
    }
    IShapeUIModel[] topShapes = diagram.toShapeUIModelArray();
    if (topShapes != null) {
      Set<IShapeUIModel> visited = Collections.newSetFromMap(new IdentityHashMap<>());
      for (IShapeUIModel shape : topShapes) {
        IShapeUIModel found = findShapeInSubtree(shape, targetId, visited);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  private IShapeUIModel findShapeInSubtree(
      IShapeUIModel current, String targetId, Set<IShapeUIModel> visited) {
    if (current == null || !visited.add(current)) {
      return null;
    }
    if (targetId.equals(sanitizePlain(current.getId()))) {
      return current;
    }
    IShapeUIModel[] children = current.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        IShapeUIModel found = findShapeInSubtree(child, targetId, visited);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  public boolean wouldCreateReparentCycle(
      IShapeUIModel shape, String shapeId, IShapeUIModel targetParent) {
    Set<IDiagramElement> visitedAncestors = Collections.newSetFromMap(new IdentityHashMap<>());
    IDiagramElement cursor = targetParent.getParent();
    while (cursor != null && visitedAncestors.add(cursor)) {
      if (cursor == shape || shapeId.equals(sanitizePlain(cursor.getId()))) {
        return true;
      }
      if (cursor instanceof IShapeUIModel) {
        cursor = ((IShapeUIModel) cursor).getParent();
      } else {
        break;
      }
    }
    String targetParentId = sanitizePlain(targetParent.getId());
    Set<IShapeUIModel> visitedDescendants = Collections.newSetFromMap(new IdentityHashMap<>());
    return isDescendantShape(shape, targetParent, targetParentId, visitedDescendants);
  }

  private boolean isDescendantShape(
      IShapeUIModel current, IShapeUIModel target, String targetId, Set<IShapeUIModel> visited) {
    if (current == null || !visited.add(current)) {
      return false;
    }
    IShapeUIModel[] children = current.toChildArray();
    if (children == null) {
      return false;
    }
    for (IShapeUIModel child : children) {
      if (child == null) {
        continue;
      }
      if (child == target
          || (!targetId.isEmpty() && targetId.equals(sanitizePlain(child.getId())))) {
        return true;
      }
      if (isDescendantShape(child, target, targetId, visited)) {
        return true;
      }
    }
    return false;
  }

  public List<String> extractChildIds(IModelElement[] children) {
    if (children == null || children.length == 0) {
      return List.of();
    }
    List<String> ids = new ArrayList<>(children.length);
    for (IModelElement child : children) {
      if (child == null) {
        continue;
      }
      String childId = sanitizePlain(child.getId());
      if (!childId.isEmpty()) {
        ids.add(childId);
      }
    }
    return List.copyOf(ids);
  }

  public List<String> extractStereotypes(IModelElement element) {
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

  public String extractElementDocumentation(IModelElement element) {
    String raw = element.getDocumentation();
    if (raw == null || raw.isBlank()) {
      raw = element.getHTMLDocumentation();
    }
    return textSanitizer.sanitize(raw, true);
  }

  public String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }

  public Optional<String> sanitizeOptionalPlain(String input) {
    if (input == null) {
      return Optional.empty();
    }
    String sanitized = sanitizePlain(input);
    return sanitized.isEmpty() ? Optional.empty() : Optional.of(sanitized);
  }

  public static void requireValidId(String id, String fieldName) {
    if (!IdValidator.isValid(id)) {
      throw new VpValidationException("Invalid " + fieldName);
    }
  }

  public static String normalizeOptionalId(String id, String fieldName) {
    if (id == null || id.isBlank()) {
      return null;
    }
    if (!IdValidator.isValid(id)) {
      throw new VpValidationException("Invalid " + fieldName);
    }
    return id;
  }

  public static void validateOptionalNameAndDocumentation(String name, String documentation) {
    validateOptionalName(name);
    validateOptionalDocumentation(documentation);
  }

  public static void validateOptionalName(String name) {
    if (name == null) {
      return;
    }
    if (name.isBlank()) {
      throw new VpValidationException("name must not be blank");
    }
    if (name.length() > MAX_NAME_LENGTH) {
      throw new VpValidationException("name must not exceed " + MAX_NAME_LENGTH + " characters");
    }
  }

  public static void validateOptionalDocumentation(String documentation) {
    if (documentation != null && documentation.length() > MAX_DOCUMENTATION_LENGTH) {
      throw new VpValidationException(
          "documentation must not exceed " + MAX_DOCUMENTATION_LENGTH + " characters");
    }
  }

  public static void validateNonBlankList(List<String> values, String fieldName) {
    if (values == null) {
      return;
    }
    for (String value : values) {
      if (value == null || value.isBlank()) {
        throw new VpValidationException(fieldName + " must not contain blank values");
      }
    }
  }

  public static void validateTaggedValues(Map<String, String> taggedValues) {
    if (taggedValues == null) {
      return;
    }
    for (Map.Entry<String, String> entry : taggedValues.entrySet()) {
      if (entry.getKey() == null || entry.getKey().isBlank()) {
        throw new VpValidationException("setTaggedValues keys must not be blank");
      }
      if (entry.getValue() == null) {
        throw new VpValidationException(
            "setTaggedValues value for key '" + entry.getKey() + "' must not be null");
      }
    }
  }

  public static final class DiagramViewImpact {
    private final int diagramCount;
    private final int viewCount;

    public DiagramViewImpact(int diagramCount, int viewCount) {
      this.diagramCount = diagramCount;
      this.viewCount = viewCount;
    }

    public int diagramCount() {
      return diagramCount;
    }

    public int viewCount() {
      return viewCount;
    }
  }
}
