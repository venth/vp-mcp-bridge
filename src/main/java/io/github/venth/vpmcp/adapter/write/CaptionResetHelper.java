package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.shape.IBPLaneUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.model.IModelElement;

/**
 * Resets Visual Paradigm 18.1 caption bounds on API-created or updated diagram elements so labels
 * render immediately without requiring manual UI double-clicks.
 *
 * <p>BPMN {@link IBPPoolUIModel} and {@link IBPLaneUIModel} shapes are intentionally excluded so
 * their vertical swimlane header captions remain intact and are not displaced. Deferred {@code
 * setRequestResetCaption*(true)} flags are intentionally NOT set because they break {@code
 * DiagramManager.openAndLayoutDiagram(...)} on {@code RequirementDiagram} (leaving shapes stuck at
 * pre-layout coordinates while connector caption bounds persist at post-layout coordinates).
 */
public final class CaptionResetHelper {

  private CaptionResetHelper() {}

  /**
   * Resets caption geometry on a single diagram element (shape or connector), skipping BPMN Pool
   * and Lane headers.
   */
  public static void resetCaption(IDiagramElement element) {
    if (element == null) {
      return;
    }
    if (element instanceof IBPPoolUIModel || element instanceof IBPLaneUIModel) {
      return;
    }
    element.resetCaption();
    element.resetCaptionSize();
  }

  /** Resets captions on all existing diagram views of a model element (e.g. after a rename). */
  public static void resetCaptionsForModelElement(IModelElement element) {
    if (element == null) {
      return;
    }
    IDiagramElement[] views = element.getDiagramElements();
    if (views == null) {
      return;
    }
    for (IDiagramElement view : views) {
      resetCaption(view);
    }
  }

  /** Resets captions on all diagram elements after a diagram layout pass. */
  public static void resetCaptionsOnDiagram(IDiagramUIModel diagram) {
    if (diagram == null) {
      return;
    }
    IDiagramElement[] elements = diagram.toDiagramElementArray();
    if (elements == null) {
      return;
    }
    for (IDiagramElement element : elements) {
      resetCaption(element);
    }
  }
}
