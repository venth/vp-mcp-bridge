package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.connector.IMessageUIModel;
import com.vp.plugin.diagram.shape.IInteractionActorUIModel;
import com.vp.plugin.diagram.shape.IInteractionLifeLineUIModel;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import java.awt.Point;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Deterministic geometry helpers for UML {@code InteractionDiagram} (Sequence Diagram) lifelines,
 * messages, self-message loops, height auto-extension, and layout-rejection messaging.
 */
public final class SequenceGeometrySupport {

  private static final int MAX_SHAPE_TREE_DEPTH = 64;

  static final int DEFAULT_LIFELINE_HEIGHT = 300;
  static final int LIFELINE_AUTO_PLACE_GAP = 100;
  static final int FIRST_MESSAGE_TOP_OFFSET = 80;
  static final int FIRST_MESSAGE_MIN_Y = 120;
  static final int MESSAGE_STEP_Y = 50;
  static final int SELF_MESSAGE_LOOP_WIDTH = 55;
  static final int SELF_MESSAGE_LOOP_HEIGHT = 30;
  static final int LIFELINE_BOTTOM_MARGIN = 60;

  static final String INTERACTION_LAYOUT_UNSUPPORTED_MESSAGE =
      "Automatic diagram layout is not supported for InteractionDiagram (Sequence Diagram): Visual"
          + " Paradigm 18.1 has no sequence-safe auto-layout algorithm, and generic layout corrupts"
          + " lifeline order and message vertical stacking. Suggested action: rely on automatic"
          + " vertical stacking when creating Message relationships via vp_create_relationship (or"
          + " pass explicit message_y when inserting/restructuring messages), and use"
          + " vp_update_diagram_element for targeted lifeline or CombinedFragment position"
          + " adjustments.";

  private SequenceGeometrySupport() {}

  static boolean isInteractionDiagram(IDiagramUIModel diagram) {
    return diagram != null
        && (diagram instanceof IInteractionDiagramUIModel
            || IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(diagram.getType()));
  }

  static boolean isInteractionParticipantModel(IModelElement element) {
    return element instanceof IInteractionLifeLine || element instanceof IInteractionActor;
  }

  static boolean isInteractionParticipantShape(IDiagramElement element) {
    if (!(element instanceof IShapeUIModel)) {
      return false;
    }
    if (element instanceof IInteractionLifeLineUIModel
        || element instanceof IInteractionActorUIModel) {
      return true;
    }
    return isInteractionParticipantModel(element.getModelElement());
  }

  static int resolveParticipantDefaultHeight(
      IDiagramUIModel diagram,
      IModelElement modelElement,
      IDiagramElement shape,
      int fallbackDefaultHeight) {
    if (isInteractionDiagram(diagram) && isInteractionParticipantModel(modelElement)) {
      return Math.max(shape.getHeight(), DEFAULT_LIFELINE_HEIGHT);
    }
    return shape.getHeight() > 0 ? shape.getHeight() : fallbackDefaultHeight;
  }

  static int resolveAutoPlaceGap(
      IDiagramUIModel diagram, IModelElement modelElement, int defaultGap) {
    if (isInteractionDiagram(diagram) && isInteractionParticipantModel(modelElement)) {
      return LIFELINE_AUTO_PLACE_GAP;
    }
    return defaultGap;
  }

  static void rejectInteractionDiagramLayout(IDiagramUIModel diagram) {
    if (isInteractionDiagram(diagram)) {
      throw new VpUnsupportedFeatureException(INTERACTION_LAYOUT_UNSUPPORTED_MESSAGE);
    }
  }

  static MessageRoutingPlan planMessageRouting(
      IDiagramUIModel diagram,
      IDiagramElement fromShape,
      IDiagramElement toShape,
      Integer explicitMessageY) {
    int y =
        explicitMessageY != null
            ? explicitMessageY
            : computeNextMessageY(diagram, fromShape, toShape);
    boolean selfMessage = isSameShape(fromShape, toShape);
    if (selfMessage) {
      int centerX = shapeCenterX(fromShape);
      int loopRightX = centerX + SELF_MESSAGE_LOOP_WIDTH;
      int bottomY = y + SELF_MESSAGE_LOOP_HEIGHT;
      Point[] points =
          new Point[] {
            new Point(centerX, y),
            new Point(loopRightX, y),
            new Point(loopRightX, bottomY),
            new Point(centerX, bottomY)
          };
      return new MessageRoutingPlan(y, bottomY, true, points);
    }
    int fromCenterX = shapeCenterX(fromShape);
    int toCenterX = shapeCenterX(toShape);
    Point[] points = new Point[] {new Point(fromCenterX, y), new Point(toCenterX, y)};
    return new MessageRoutingPlan(y, y, false, points);
  }

  static List<ShapeBoundsSnapshot> extendLifelinesToBottom(
      IDiagramUIModel diagram,
      IDiagramElement fromShape,
      IDiagramElement toShape,
      int bottomMessageY) {
    int requiredBottom = bottomMessageY + LIFELINE_BOTTOM_MARGIN;
    List<IShapeUIModel> participants = collectParticipantShapes(diagram, fromShape, toShape);
    List<ShapeBoundsSnapshot> modified = new ArrayList<>();
    for (IShapeUIModel shape : participants) {
      int x = shape.getX();
      int y = shape.getY();
      int width = shape.getWidth();
      int height = shape.getHeight();
      if (y + height < requiredBottom) {
        modified.add(new ShapeBoundsSnapshot(shape, x, y, width, height));
        shape.setBounds(x, y, width, requiredBottom - y);
      }
    }
    return modified;
  }

  static void extendLifelinesAfterConnectorIfNeeded(
      IDiagramUIModel diagram,
      IDiagramElement fromShape,
      IDiagramElement toShape,
      IDiagramElement connector,
      int plannedBottomMessageY) {
    int actualMaxY = extractMaxPointY(connector);
    if (actualMaxY > plannedBottomMessageY) {
      extendLifelinesToBottom(diagram, fromShape, toShape, actualMaxY);
    }
  }

  static void restoreShapeBounds(List<ShapeBoundsSnapshot> snapshots) {
    if (snapshots == null || snapshots.isEmpty()) {
      return;
    }
    for (ShapeBoundsSnapshot snap : snapshots) {
      snap.shape.setBounds(snap.x, snap.y, snap.width, snap.height);
    }
  }

  private static int computeNextMessageY(
      IDiagramUIModel diagram, IDiagramElement fromShape, IDiagramElement toShape) {
    int maxExistingY = Integer.MIN_VALUE;
    boolean foundExisting = false;
    IConnectorUIModel[] connectors = diagram != null ? diagram.toConnectorUIModelArray() : null;
    if (connectors != null) {
      for (IConnectorUIModel connector : connectors) {
        if (!isMessageConnector(connector)) {
          continue;
        }
        Point[] points = connector.getPoints();
        if (points == null || points.length == 0) {
          continue;
        }
        for (Point pt : points) {
          if (pt != null && (!foundExisting || pt.y > maxExistingY)) {
            maxExistingY = pt.y;
            foundExisting = true;
          }
        }
      }
    }
    if (foundExisting) {
      return maxExistingY + MESSAGE_STEP_Y;
    }
    int fromTop = fromShape != null ? fromShape.getY() : 0;
    int toTop = toShape != null ? toShape.getY() : 0;
    int lifelineTop = Math.max(fromTop, toTop);
    return Math.max(lifelineTop + FIRST_MESSAGE_TOP_OFFSET, FIRST_MESSAGE_MIN_Y);
  }

  private static boolean isMessageConnector(IConnectorUIModel connector) {
    if (connector == null) {
      return false;
    }
    if (connector instanceof IMessageUIModel || connector.getModelElement() instanceof IMessage) {
      return true;
    }
    return "Message".equals(connector.getShapeType());
  }

  private static int extractMaxPointY(IDiagramElement connector) {
    if (!(connector instanceof IConnectorUIModel)) {
      return Integer.MIN_VALUE;
    }
    Point[] points = ((IConnectorUIModel) connector).getPoints();
    if (points == null || points.length == 0) {
      return Integer.MIN_VALUE;
    }
    int maxY = Integer.MIN_VALUE;
    for (Point pt : points) {
      if (pt != null && pt.y > maxY) {
        maxY = pt.y;
      }
    }
    return maxY;
  }

  private static boolean isSameShape(IDiagramElement first, IDiagramElement second) {
    if (first == second) {
      return true;
    }
    if (first == null || second == null) {
      return false;
    }
    String firstId = first.getId();
    String secondId = second.getId();
    return firstId != null && !firstId.isBlank() && firstId.equals(secondId);
  }

  private static int shapeCenterX(IDiagramElement shape) {
    if (shape == null) {
      return 0;
    }
    return shape.getX() + Math.max(shape.getWidth(), 0) / 2;
  }

  public static List<IShapeUIModel> collectParticipantShapes(IDiagramUIModel diagram) {
    return collectParticipantShapes(diagram, null, null);
  }

  static List<IShapeUIModel> collectParticipantShapes(
      IDiagramUIModel diagram, IDiagramElement fromShape, IDiagramElement toShape) {
    List<IShapeUIModel> participants = new ArrayList<>();
    Set<String> seenIds = new HashSet<>();
    List<IShapeUIModel> seenAnonymous = new ArrayList<>();

    IShapeUIModel[] diagramShapes = diagram != null ? diagram.toShapeUIModelArray() : null;
    if (diagramShapes != null) {
      for (IShapeUIModel shape : diagramShapes) {
        collectParticipantShapesRecursive(shape, 0, participants, seenIds, seenAnonymous);
      }
    }
    addParticipantIfEligible(fromShape, participants, seenIds, seenAnonymous);
    addParticipantIfEligible(toShape, participants, seenIds, seenAnonymous);
    return participants;
  }

  private static void collectParticipantShapesRecursive(
      IShapeUIModel shape,
      int depth,
      List<IShapeUIModel> out,
      Set<String> seenIds,
      List<IShapeUIModel> seenAnonymous) {
    if (shape == null || depth > MAX_SHAPE_TREE_DEPTH) {
      return;
    }
    if (!markShapeVisited(shape, seenIds, seenAnonymous)) {
      return;
    }
    if (isInteractionParticipantShape(shape)) {
      out.add(shape);
    }
    IShapeUIModel[] children = shape.toChildArray();
    if (children != null) {
      for (IShapeUIModel child : children) {
        collectParticipantShapesRecursive(child, depth + 1, out, seenIds, seenAnonymous);
      }
    }
  }

  private static void addParticipantIfEligible(
      IDiagramElement candidate,
      List<IShapeUIModel> out,
      Set<String> seenIds,
      List<IShapeUIModel> seenAnonymous) {
    if (!isInteractionParticipantShape(candidate)) {
      return;
    }
    IShapeUIModel shape = (IShapeUIModel) candidate;
    if (!markShapeVisited(shape, seenIds, seenAnonymous)) {
      return;
    }
    out.add(shape);
  }

  private static boolean markShapeVisited(
      IShapeUIModel shape, Set<String> seenIds, List<IShapeUIModel> seenAnonymous) {
    String id = shape.getId();
    if (id != null && !id.isBlank()) {
      return seenIds.add(id);
    }
    for (IShapeUIModel seen : seenAnonymous) {
      if (seen == shape) {
        return false;
      }
    }
    seenAnonymous.add(shape);
    return true;
  }

  static final class MessageRoutingPlan {
    final int messageY;
    final int bottomMessageY;
    final boolean selfMessage;
    final Point[] points;

    MessageRoutingPlan(int messageY, int bottomMessageY, boolean selfMessage, Point[] points) {
      this.messageY = messageY;
      this.bottomMessageY = bottomMessageY;
      this.selfMessage = selfMessage;
      this.points = points;
    }
  }

  static final class ShapeBoundsSnapshot {
    final IShapeUIModel shape;
    final int x;
    final int y;
    final int width;
    final int height;

    ShapeBoundsSnapshot(IShapeUIModel shape, int x, int y, int width, int height) {
      this.shape = shape;
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
    }
  }
}
