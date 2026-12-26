package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INoChildrenBaseModelElement;
import com.vp.plugin.model.INoChildrenNoRelationshipBaseModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.property.IModelProperty;
import com.vp.plugin.model.property.ITransitProperty;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.adapter.TraceabilityService;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/** Create/delete write operations for Model Transitor and UML {@code <<trace>>} links. */
public final class TraceabilityWriteDelegate {

  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final Supplier<VpModelElementFactory> factorySupplier;
  private final VpWriteSupport support;
  private final TraceabilityService traceabilityService;

  public TraceabilityWriteDelegate(
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<VpModelElementFactory> factorySupplier,
      VpWriteSupport support,
      TraceabilityService traceabilityService) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.factorySupplier =
        Objects.requireNonNull(factorySupplier, "factorySupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.traceabilityService =
        Objects.requireNonNull(traceabilityService, "traceabilityService must not be null");
  }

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
      VpWriteSupport.validateOptionalName(request.getName());
      VpWriteSupport.validateOptionalDocumentation(request.getDocumentation());
    }

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IModelElement source = support.findModelElementById(project, sourceId);
          if (source == null) {
            throw new VpNotFoundException("Source element not found: " + sourceId);
          }
          IModelElement target = support.findModelElementById(project, targetId);
          if (target == null) {
            throw new VpNotFoundException("Target element not found: " + targetId);
          }

          if (TraceabilityService.KIND_TRANSIT.equals(kind)) {
            if (hasTransitLink(project, source, target, sourceId, targetId)) {
              return new CreateTraceabilityLinkResultDto(
                  false, true, kind, sourceId, targetId, null);
            }
            return VpWriteSupport.inTransaction(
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
                    + support.sanitizePlain(source.getModelType()));
          }
          if (target instanceof INoChildrenNoRelationshipBaseModelElement) {
            throw new VpConflictException(
                "Target element cannot participate in trace relationships: "
                    + support.sanitizePlain(target.getModelType()));
          }

          String wantedName = request.getName() != null ? request.getName().trim() : "";
          ISimpleRelationship existing =
              findExistingTraceRelationship(source, targetId, wantedName);
          if (existing != null) {
            return new CreateTraceabilityLinkResultDto(
                false, true, kind, sourceId, targetId, support.sanitizePlain(existing.getId()));
          }

          VpModelElementFactory factory = factorySupplier.get();
          return VpWriteSupport.inTransaction(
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
                    true, false, kind, sourceId, targetId, support.sanitizePlain(dep.getId()));
              });
        });
  }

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
          IProject project = projectSupplier.get();
          IModelElement source = support.findModelElementById(project, sourceId);
          if (source == null) {
            throw new VpNotFoundException("Source element not found: " + sourceId);
          }
          IModelElement target = support.findModelElementById(project, targetId);
          if (target == null) {
            throw new VpNotFoundException("Target element not found: " + targetId);
          }

          if (TraceabilityService.KIND_TRANSIT.equals(kind)) {
            if (!hasTransitLink(project, source, target, sourceId, targetId)) {
              throw new VpNotFoundException(
                  "No transit link found from " + sourceId + " to " + targetId);
            }
            return VpWriteSupport.inTransaction(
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
              if (relationshipId.equals(support.sanitizePlain(rel.getId()))) {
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
                ids.add(support.sanitizePlain(rel.getId()));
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

          String deletedId = support.sanitizePlain(toDelete.getId());
          ISimpleRelationship finalToDelete = toDelete;
          return VpWriteSupport.inTransaction(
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
      if (targetId.equals(support.sanitizePlain(neighbor.getId()))) {
        return true;
      }
    }
    for (IModelElement neighbor :
        traceabilityService.resolveTransitNeighbors(
            project, target, TraceabilityService.PROP_TRANSIT_FROM)) {
      if (sourceId.equals(support.sanitizePlain(neighbor.getId()))) {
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
        if (sourceId.equals(support.sanitizePlain(existing.getId()))) {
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
              + support.sanitizePlain(source.getModelType())
              + " -> "
              + support.sanitizePlain(target.getModelType()));
    }
  }

  public void removeTransitLink(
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
        if (sourceId.equals(support.sanitizePlain(existing.getId()))) {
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
        String trimmed = support.sanitizePlain(raw).trim();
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
      if (to != null && targetId.equals(support.sanitizePlain(to.getId()))) {
        matches.add(rel);
      }
    }
    return matches;
  }

  private ISimpleRelationship findExistingTraceRelationship(
      IModelElement source, String targetId, String wantedName) {
    for (ISimpleRelationship rel : findMatchingTraceRelationships(source, targetId)) {
      String existingName = support.sanitizePlain(rel.getName()).trim();
      if (wantedName.equals(existingName)) {
        return rel;
      }
    }
    return null;
  }
}
