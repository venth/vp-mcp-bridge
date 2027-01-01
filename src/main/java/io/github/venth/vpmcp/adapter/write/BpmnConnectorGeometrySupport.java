package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IBusinessProcessDiagramUIModel;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import java.awt.Point;

/**
 * Computes deterministic border-to-border waypoints (and 4-point external self-loops) for BPMN 2.0
 * connectors ({@code BPSequenceFlow}, {@code BPMessageFlow}).
 *
 * <p>In Visual Paradigm 18.1 headless mode, {@code DiagramManager.createConnector(..., null)}
 * leaves BPMN {@link IConnectorUIModel#getPoints()} empty, causing {@code
 * ModelConvertionManager.exportBPMN} to emit {@code <bpmndi:BPMNEdge/>} without the {@code
 * <omgdi:waypoint>} children required by OMG {@code DI.xsd} ({@code minOccurs="2"}). Supplying
 * explicit waypoints on creation and refreshing empty or detached stale BPMN connectors after
 * layout ensures valid BPMN 2.0 DI waypoints while preserving genuine post-layout routes and
 * keeping XML export a pure pass-through.
 */
public final class BpmnConnectorGeometrySupport {

  private static final int ENDPOINT_ATTACHMENT_TOLERANCE_PX = 2;
  private static final int SELF_LOOP_OFFSET_PX = 30;

  private BpmnConnectorGeometrySupport() {}

  public static boolean isBpmnDiagram(IDiagramUIModel diagram) {
    return diagram instanceof IBusinessProcessDiagramUIModel;
  }

  /**
   * Plans border-to-border waypoints between {@code fromShape} and {@code toShape} (or a 4-point
   * external loop for self-loops), returning {@code null} if either endpoint lacks valid shape
   * bounds.
   */
  public static Point[] planDirectWaypoints(IDiagramElement fromShape, IDiagramElement toShape) {
    if (!(fromShape instanceof IShapeUIModel) || !(toShape instanceof IShapeUIModel)) {
      return null;
    }
    IShapeUIModel from = (IShapeUIModel) fromShape;
    IShapeUIModel to = (IShapeUIModel) toShape;
    int fw = from.getWidth();
    int fh = from.getHeight();
    int tw = to.getWidth();
    int th = to.getHeight();
    if (fw <= 0 || fh <= 0 || tw <= 0 || th <= 0) {
      return null;
    }

    int fx = from.getX();
    int fy = from.getY();
    if (isSameShape(from, to)) {
      return planSelfLoopWaypoints(fx, fy, fw, fh);
    }

    int tx = to.getX();
    int ty = to.getY();

    // Prefer actual bounding-box separation with overlapping orthogonal spans so wide containers
    // (e.g. black-box BPPool above a BPTask) anchor cleanly along the facing border rather than a
    // far side edge.
    int overlapMinX = Math.max(fx, tx);
    int overlapMaxX = Math.min(fx + fw, tx + tw);
    boolean verticallySeparated = ty >= fy + fh || fy >= ty + th;
    if (verticallySeparated
        && overlapMinX <= overlapMaxX
        && (ty > fy + fh || fy > ty + th || overlapMinX < overlapMaxX)) {
      int anchorX = Math.max(0, (overlapMinX + overlapMaxX) / 2);
      if (ty >= fy + fh) {
        return new Point[] {
          new Point(anchorX, Math.max(0, fy + fh)), new Point(anchorX, Math.max(0, ty))
        };
      }
      return new Point[] {
        new Point(anchorX, Math.max(0, fy)), new Point(anchorX, Math.max(0, ty + th))
      };
    }

    int overlapMinY = Math.max(fy, ty);
    int overlapMaxY = Math.min(fy + fh, ty + th);
    boolean horizontallySeparated = tx >= fx + fw || fx >= tx + tw;
    if (horizontallySeparated
        && overlapMinY <= overlapMaxY
        && (tx > fx + fw || fx > tx + tw || overlapMinY < overlapMaxY)) {
      int anchorY = Math.max(0, (overlapMinY + overlapMaxY) / 2);
      if (tx >= fx + fw) {
        return new Point[] {
          new Point(Math.max(0, fx + fw), anchorY), new Point(Math.max(0, tx), anchorY)
        };
      }
      return new Point[] {
        new Point(Math.max(0, fx), anchorY), new Point(Math.max(0, tx + tw), anchorY)
      };
    }

    // Fallback for diagonally separated or overlapping boxes: center-delta border anchoring.
    int fcx = fx + fw / 2;
    int fcy = fy + fh / 2;
    int tcx = tx + tw / 2;
    int tcy = ty + th / 2;

    int dx = tcx - fcx;
    int dy = tcy - fcy;

    Point start;
    Point end;
    if (Math.abs(dx) >= Math.abs(dy)) {
      if (dx >= 0) {
        start = new Point(Math.max(0, fx + fw), Math.max(0, fcy));
        end = new Point(Math.max(0, tx), Math.max(0, tcy));
      } else {
        start = new Point(Math.max(0, fx), Math.max(0, fcy));
        end = new Point(Math.max(0, tx + tw), Math.max(0, tcy));
      }
    } else if (dy >= 0) {
      start = new Point(Math.max(0, fcx), Math.max(0, fy + fh));
      end = new Point(Math.max(0, tcx), Math.max(0, ty));
    } else {
      start = new Point(Math.max(0, fcx), Math.max(0, fy));
      end = new Point(Math.max(0, tcx), Math.max(0, ty + th));
    }
    return new Point[] {start, end};
  }

  /**
   * Ensures every connector on a {@link IBusinessProcessDiagramUIModel} has valid waypoints after
   * layout, preserving existing 2-point or 3+-point routes only when both endpoints remain within
   * {@value #ENDPOINT_ATTACHMENT_TOLERANCE_PX}px of their current {@code fromShape}/{@code toShape}
   * bounds, and recomputing empty or detached stale routes from current bounds.
   */
  public static void ensureConnectorWaypoints(IDiagramUIModel diagram) {
    if (!isBpmnDiagram(diagram)) {
      return;
    }
    IConnectorUIModel[] connectors = diagram.toConnectorUIModelArray();
    if (connectors == null) {
      return;
    }
    for (IConnectorUIModel connector : connectors) {
      if (connector == null) {
        continue;
      }
      IDiagramElement fromShape = connector.getFromShape();
      IDiagramElement toShape = connector.getToShape();
      Point[] existing = connector.getPoints();
      if (hasAttachedEndpoints(existing, fromShape, toShape)) {
        continue;
      }
      Point[] planned = planDirectWaypoints(fromShape, toShape);
      if (planned == null) {
        continue;
      }
      connector.clearPoints();
      for (Point p : planned) {
        connector.addPoint(p);
      }
    }
  }

  private static boolean isSameShape(IShapeUIModel from, IShapeUIModel to) {
    if (from == to) {
      return true;
    }
    String fromId = from.getId();
    String toId = to.getId();
    return fromId != null && !fromId.isBlank() && fromId.equals(toId);
  }

  private static Point[] planSelfLoopWaypoints(int fx, int fy, int fw, int fh) {
    int rightX = Math.max(0, fx + fw);
    int outerX = rightX + SELF_LOOP_OFFSET_PX;
    int upperY = Math.max(0, fy + fh / 4);
    int lowerY = Math.max(0, fy + fh - fh / 4);
    if (lowerY <= upperY) {
      upperY = Math.max(0, fy);
      lowerY = Math.max(upperY, fy + fh);
    }
    return new Point[] {
      new Point(rightX, upperY),
      new Point(outerX, upperY),
      new Point(outerX, lowerY),
      new Point(rightX, lowerY)
    };
  }

  private static boolean hasAttachedEndpoints(
      Point[] existing, IDiagramElement fromShape, IDiagramElement toShape) {
    if (existing == null || existing.length < 2) {
      return false;
    }
    for (Point p : existing) {
      if (p == null) {
        return false;
      }
    }
    if (!(fromShape instanceof IShapeUIModel) || !(toShape instanceof IShapeUIModel)) {
      return true;
    }
    return isWithinShapeBounds(existing[0], (IShapeUIModel) fromShape)
        && isWithinShapeBounds(existing[existing.length - 1], (IShapeUIModel) toShape);
  }

  private static boolean isWithinShapeBounds(Point point, IShapeUIModel shape) {
    int width = shape.getWidth();
    int height = shape.getHeight();
    if (width <= 0 || height <= 0) {
      return false;
    }
    int x = shape.getX();
    int y = shape.getY();
    return point.x >= x - ENDPOINT_ATTACHMENT_TOLERANCE_PX
        && point.x <= x + width + ENDPOINT_ATTACHMENT_TOLERANCE_PX
        && point.y >= y - ENDPOINT_ATTACHMENT_TOLERANCE_PX
        && point.y <= y + height + ENDPOINT_ATTACHMENT_TOLERANCE_PX;
  }
}
