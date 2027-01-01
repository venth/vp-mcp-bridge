package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IBusinessProcessDiagramUIModel;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import java.awt.Point;

/**
 * Computes deterministic 2-point border-to-border waypoints for BPMN 2.0 connectors ({@code
 * BPSequenceFlow}, {@code BPMessageFlow}).
 *
 * <p>In Visual Paradigm 18.1 headless mode, {@code DiagramManager.createConnector(..., null)} and
 * {@code DiagramManager.autoLayout(diagram)} can leave BPMN {@link IConnectorUIModel#getPoints()}
 * empty, which causes {@code ModelConvertionManager.exportBPMN} to emit {@code <bpmndi:BPMNEdge/>}
 * without the {@code <omgdi:waypoint>} children required by OMG {@code DI.xsd} ({@code
 * minOccurs="2"}). Supplying explicit 2-point endpoints on creation and backfilling any empty BPMN
 * connector after layout ensures valid BPMN 2.0 DI waypoints while keeping XML export a pure
 * pass-through.
 */
public final class BpmnConnectorGeometrySupport {

  private BpmnConnectorGeometrySupport() {}

  public static boolean isBpmnDiagram(IDiagramUIModel diagram) {
    return diagram instanceof IBusinessProcessDiagramUIModel;
  }

  /**
   * Plans a 2-point border-to-border polyline between {@code fromShape} and {@code toShape}, or
   * returns {@code null} if either endpoint lacks valid shape bounds.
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
    int tx = to.getX();
    int ty = to.getY();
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
   * Ensures every connector on a {@link IBusinessProcessDiagramUIModel} has at least 2 waypoints
   * after layout, populating direct border-to-border waypoints only when {@link
   * IConnectorUIModel#getPoints()} is empty or has fewer than 2 points.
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
      Point[] existing = connector.getPoints();
      if (existing != null && existing.length >= 2) {
        continue;
      }
      Point[] planned = planDirectWaypoints(connector.getFromShape(), connector.getToShape());
      if (planned == null) {
        continue;
      }
      connector.clearPoints();
      for (Point p : planned) {
        connector.addPoint(p);
      }
    }
  }
}
