package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivityAction;
import com.vp.plugin.model.IActivityFinalNode;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IDecisionNode;
import com.vp.plugin.model.IFlowFinalNode;
import com.vp.plugin.model.IForkNode;
import com.vp.plugin.model.IGuard;
import com.vp.plugin.model.IInitialNode;
import com.vp.plugin.model.IJoinNode;
import com.vp.plugin.model.IMergeNode;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IObjectNode;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.ActivityEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ActivityDetailExtractor {

  private final TextSanitizer textSanitizer;

  public ActivityDetailExtractor() {
    this(new TextSanitizer());
  }

  public ActivityDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public Optional<ActivityDetailsDto> extractDetails(IModelElement element, IProject project) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IActivityPartition) {
      IActivityPartition partition = (IActivityPartition) element;
      IModelElement represents = partition.getRepresents();
      String representsId = represents != null ? sanitizePlain(represents.getId()) : null;
      List<String> containedIds = extractContainedElementIds(partition);
      ActivityDetailsDto dto = new ActivityDetailsDto(null, representsId, containedIds, null);
      return dto.isEmpty() ? Optional.empty() : Optional.of(dto);
    }
    if (element instanceof IControlFlow) {
      String guard = sanitizePlain(((IControlFlow) element).getGuard());
      return guard.isEmpty()
          ? Optional.empty()
          : Optional.of(new ActivityDetailsDto(null, null, null, guard));
    }
    if (element instanceof IObjectFlow) {
      String guard = extractObjectFlowGuard((IObjectFlow) element);
      return guard.isEmpty()
          ? Optional.empty()
          : Optional.of(new ActivityDetailsDto(null, null, null, guard));
    }
    if (element instanceof IActivityObjectFlow) {
      String guard = sanitizePlain(((IActivityObjectFlow) element).getGuard());
      return guard.isEmpty()
          ? Optional.empty()
          : Optional.of(new ActivityDetailsDto(null, null, null, guard));
    }
    if (isActivityNode(element)) {
      String partitionId = resolvePartitionId(element, project);
      if (partitionId != null && !partitionId.isEmpty()) {
        return Optional.of(new ActivityDetailsDto(partitionId, null, null, null));
      }
      return Optional.empty();
    }
    return Optional.empty();
  }

  public Optional<ActivityNodeSummaryDto> extractNodeSummary(
      IModelElement element, IShapeUIModel shape) {
    String kind = resolveNodeKind(element);
    if (kind == null) {
      return Optional.empty();
    }
    return Optional.of(new ActivityNodeSummaryDto(kind));
  }

  public Optional<ActivityEdgeSummaryDto> extractEdgeSummary(IModelElement element) {
    if (element instanceof IControlFlow) {
      String guard = sanitizePlain(((IControlFlow) element).getGuard());
      return guard.isEmpty() ? Optional.empty() : Optional.of(new ActivityEdgeSummaryDto(guard));
    }
    if (element instanceof IObjectFlow) {
      String guard = extractObjectFlowGuard((IObjectFlow) element);
      return guard.isEmpty() ? Optional.empty() : Optional.of(new ActivityEdgeSummaryDto(guard));
    }
    if (element instanceof IActivityObjectFlow) {
      String guard = sanitizePlain(((IActivityObjectFlow) element).getGuard());
      return guard.isEmpty() ? Optional.empty() : Optional.of(new ActivityEdgeSummaryDto(guard));
    }
    return Optional.empty();
  }

  static boolean isActivityNode(IModelElement element) {
    return element instanceof IActivityAction
        || element instanceof IInitialNode
        || element instanceof IActivityFinalNode
        || element instanceof IFlowFinalNode
        || element instanceof IDecisionNode
        || element instanceof IMergeNode
        || element instanceof IForkNode
        || element instanceof IJoinNode
        || element instanceof IObjectNode;
  }

  static String resolveNodeKind(IModelElement element) {
    if (element == null) {
      return null;
    }
    if (element instanceof IActivityAction) {
      return "action";
    }
    if (element instanceof IInitialNode) {
      return "initial";
    }
    if (element instanceof IActivityFinalNode) {
      return "activity_final";
    }
    if (element instanceof IFlowFinalNode) {
      return "flow_final";
    }
    if (element instanceof IDecisionNode) {
      return "decision";
    }
    if (element instanceof IMergeNode) {
      return "merge";
    }
    if (element instanceof IForkNode) {
      return "fork";
    }
    if (element instanceof IJoinNode) {
      return "join";
    }
    if (element instanceof IActivityPartition) {
      return "partition";
    }
    if (element instanceof IObjectNode) {
      return "object";
    }
    return null;
  }

  private List<String> extractContainedElementIds(IActivityPartition partition) {
    IModelElement[] contained = partition.toContainedElementArray();
    if (contained == null || contained.length == 0) {
      return List.of();
    }
    List<String> ids = new ArrayList<>(contained.length);
    for (IModelElement child : contained) {
      if (child == null) {
        continue;
      }
      String id = sanitizePlain(child.getId());
      if (!id.isEmpty()) {
        ids.add(id);
      }
    }
    return List.copyOf(ids);
  }

  private String resolvePartitionId(IModelElement element, IProject project) {
    IModelElement parent = element.getParent();
    if (parent instanceof IActivityPartition) {
      String id = sanitizePlain(parent.getId());
      if (!id.isEmpty()) {
        return id;
      }
    }
    IDiagramElement[] views = element.getDiagramElements();
    if (views != null) {
      for (IDiagramElement view : views) {
        if (!(view instanceof IShapeUIModel)) {
          continue;
        }
        IDiagramElement shapeParent = ((IShapeUIModel) view).getParent();
        if (shapeParent != null) {
          IModelElement shapeParentModel = shapeParent.getModelElement();
          if (shapeParentModel instanceof IActivityPartition) {
            String id = sanitizePlain(shapeParentModel.getId());
            if (!id.isEmpty()) {
              return id;
            }
          }
        }
      }
    }
    if (project != null) {
      String targetId = sanitizePlain(element.getId());
      if (!targetId.isEmpty()) {
        Iterator<?> iter = project.allLevelModelElementIterator();
        if (iter != null) {
          while (iter.hasNext()) {
            Object next = iter.next();
            if (next instanceof IActivityPartition) {
              IActivityPartition partition = (IActivityPartition) next;
              IModelElement[] contained = partition.toContainedElementArray();
              if (contained != null) {
                for (IModelElement item : contained) {
                  if (item != null && targetId.equals(sanitizePlain(item.getId()))) {
                    String partId = sanitizePlain(partition.getId());
                    if (!partId.isEmpty()) {
                      return partId;
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
    return null;
  }

  private String extractObjectFlowGuard(IObjectFlow flow) {
    IGuard guard = flow.getGuard();
    if (guard == null) {
      return "";
    }
    String expr = sanitizePlain(guard.getExpression());
    if (!expr.isEmpty()) {
      return expr;
    }
    return sanitizePlain(guard.getName());
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }
}
