package io.github.venth.vpmcp.adapter.write;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.diagram.IBusinessProcessDiagramUIModel;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import java.awt.Point;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BpmnConnectorGeometrySupportTest {

  @Test
  void plansHorizontalAndVerticalBorderToBorderWaypoints() {
    IShapeUIModel left = shape(100, 100, 120, 60);
    IShapeUIModel right = shape(300, 110, 100, 40);
    Point[] lr = BpmnConnectorGeometrySupport.planDirectWaypoints(left, right);
    assertThat(lr).containsExactly(new Point(220, 130), new Point(300, 130));

    Point[] rl = BpmnConnectorGeometrySupport.planDirectWaypoints(right, left);
    assertThat(rl).containsExactly(new Point(300, 130), new Point(220, 130));

    IShapeUIModel top = shape(100, 50, 120, 60);
    IShapeUIModel bottom = shape(110, 250, 120, 60);
    Point[] tb = BpmnConnectorGeometrySupport.planDirectWaypoints(top, bottom);
    assertThat(tb).containsExactly(new Point(165, 110), new Point(165, 250));

    Point[] bt = BpmnConnectorGeometrySupport.planDirectWaypoints(bottom, top);
    assertThat(bt).containsExactly(new Point(165, 250), new Point(165, 110));
  }

  @Test
  void plansWideBlackBoxPoolAndTallContainerSpanMidpointWaypoints() {
    // Wide black-box BPPool above BPTask: must anchor Pool bottom edge (y=140, x=245) to Task top
    // edge (245, 368), never Pool far-left edge (40, 90).
    IShapeUIModel widePool = shape("pool-1", 40, 40, 1180, 100);
    IShapeUIModel task = shape("task-1", 180, 368, 130, 64);

    assertThat(BpmnConnectorGeometrySupport.planDirectWaypoints(widePool, task))
        .containsExactly(new Point(245, 140), new Point(245, 368));
    assertThat(BpmnConnectorGeometrySupport.planDirectWaypoints(task, widePool))
        .containsExactly(new Point(245, 368), new Point(245, 140));

    // Symmetric horizontal separation: tall narrow container beside smaller shape.
    IShapeUIModel tallContainer = shape("tall-1", 40, 40, 100, 600);
    IShapeUIModel sideTask = shape("task-2", 300, 120, 120, 60);

    assertThat(BpmnConnectorGeometrySupport.planDirectWaypoints(tallContainer, sideTask))
        .containsExactly(new Point(140, 150), new Point(300, 150));
    assertThat(BpmnConnectorGeometrySupport.planDirectWaypoints(sideTask, tallContainer))
        .containsExactly(new Point(300, 150), new Point(140, 150));
  }

  @Test
  void plansExternalFourPointSelfLoopForSameInstanceAndSameIdWrappers() {
    IShapeUIModel task = shape("task-self", 100, 100, 120, 60);
    IShapeUIModel taskWrapper = shape("task-self", 100, 100, 120, 60);

    for (Point[] loop :
        new Point[][] {
          BpmnConnectorGeometrySupport.planDirectWaypoints(task, task),
          BpmnConnectorGeometrySupport.planDirectWaypoints(task, taskWrapper)
        }) {
      assertThat(loop).hasSize(4);
      // Endpoints attach on the right border (x == 220, y within [100, 160]) and do not coincide.
      assertThat(loop[0].x).isEqualTo(220);
      assertThat(loop[3].x).isEqualTo(220);
      assertThat(loop[0].y).isBetween(100, 160);
      assertThat(loop[3].y).isBetween(100, 160);
      assertThat(loop[0].y).isNotEqualTo(loop[3].y);
      // Intermediate bends stay strictly outside the shape interior (never bisecting center/label).
      assertThat(loop[1].x).isGreaterThan(220);
      assertThat(loop[2].x).isGreaterThan(220);
      assertThat(loop[1].y).isEqualTo(loop[0].y);
      assertThat(loop[2].y).isEqualTo(loop[3].y);
    }
  }

  @Test
  void ensureConnectorWaypointsRefreshesEmptyAndDetachedButPreservesAttachedRoutes() {
    IShapeUIModel a = shape("a", 40, 40, 100, 50);
    IShapeUIModel b = shape("b", 220, 40, 100, 50);

    List<Point> emptyPoints = new ArrayList<>();
    IConnectorUIModel emptyConn = connector(a, b, emptyPoints);

    // Stale 2-point connector detached from relocated shapes -> must be recomputed.
    List<Point> staleTwoPoints = new ArrayList<>(List.of(new Point(1, 2), new Point(3, 4)));
    IConnectorUIModel staleTwoConn = connector(a, b, staleTwoPoints);

    // Stale 3-point connector with detached target endpoint -> must be recomputed.
    List<Point> staleThreePoints =
        new ArrayList<>(List.of(new Point(140, 65), new Point(180, 65), new Point(180, 200)));
    IConnectorUIModel staleThreeConn = connector(a, b, staleThreePoints);

    // Valid attached 2-point connector (within 2px tolerance, e.g. VP's 1px offset) -> preserved.
    List<Point> attachedTwoPoints =
        new ArrayList<>(List.of(new Point(140, 60), new Point(219, 60)));
    IConnectorUIModel attachedTwoConn = connector(a, b, attachedTwoPoints);

    // Valid attached 3+-point orthogonal connector -> preserved.
    List<Point> attachedOrthogonalPoints =
        new ArrayList<>(
            List.of(
                new Point(140, 55), new Point(180, 55), new Point(180, 75), new Point(220, 75)));
    IConnectorUIModel attachedOrthogonalConn = connector(a, b, attachedOrthogonalPoints);

    // Detached self-loop -> recomputed to 4-point external loop.
    List<Point> staleSelfLoopPoints = new ArrayList<>(List.of(new Point(5, 5), new Point(10, 10)));
    IConnectorUIModel staleSelfLoopConn = connector(a, a, staleSelfLoopPoints);

    IBusinessProcessDiagramUIModel bpmnDiag =
        bpmnDiagram(
            new IConnectorUIModel[] {
              emptyConn,
              staleTwoConn,
              staleThreeConn,
              attachedTwoConn,
              attachedOrthogonalConn,
              staleSelfLoopConn
            });

    BpmnConnectorGeometrySupport.ensureConnectorWaypoints(bpmnDiag);

    assertThat(emptyPoints).containsExactly(new Point(140, 65), new Point(220, 65));
    assertThat(staleTwoPoints).containsExactly(new Point(140, 65), new Point(220, 65));
    assertThat(staleThreePoints).containsExactly(new Point(140, 65), new Point(220, 65));
    assertThat(attachedTwoPoints).containsExactly(new Point(140, 60), new Point(219, 60));
    assertThat(attachedOrthogonalPoints)
        .containsExactly(
            new Point(140, 55), new Point(180, 55), new Point(180, 75), new Point(220, 75));
    assertThat(staleSelfLoopPoints).hasSize(4);
    assertThat(staleSelfLoopPoints.get(1).x).isGreaterThan(140);
  }

  @Test
  void ensureConnectorWaypointsSkipsNonBpmnDiagrams() {
    IShapeUIModel a = shape(40, 40, 100, 50);
    IShapeUIModel b = shape(220, 40, 100, 50);
    List<Point> emptyPoints = new ArrayList<>();
    IConnectorUIModel emptyConn = connector(a, b, emptyPoints);

    IDiagramUIModel umlDiag =
        (IDiagramUIModel)
            Proxy.newProxyInstance(
                IDiagramUIModel.class.getClassLoader(),
                new Class<?>[] {IDiagramUIModel.class},
                (p, m, args) -> {
                  if ("toConnectorUIModelArray".equals(m.getName())) {
                    return new IConnectorUIModel[] {emptyConn};
                  }
                  return null;
                });

    BpmnConnectorGeometrySupport.ensureConnectorWaypoints(umlDiag);
    assertThat(emptyPoints).isEmpty();
  }

  private static IShapeUIModel shape(int x, int y, int w, int h) {
    return shape(null, x, y, w, h);
  }

  private static IShapeUIModel shape(String id, int x, int y, int w, int h) {
    return (IShapeUIModel)
        Proxy.newProxyInstance(
            IShapeUIModel.class.getClassLoader(),
            new Class<?>[] {IShapeUIModel.class},
            (p, m, args) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getX":
                  return x;
                case "getY":
                  return y;
                case "getWidth":
                  return w;
                case "getHeight":
                  return h;
                default:
                  return 0;
              }
            });
  }

  private static IConnectorUIModel connector(
      IShapeUIModel from, IShapeUIModel to, List<Point> points) {
    return (IConnectorUIModel)
        Proxy.newProxyInstance(
            IConnectorUIModel.class.getClassLoader(),
            new Class<?>[] {IConnectorUIModel.class},
            (p, m, args) -> {
              switch (m.getName()) {
                case "getFromShape":
                  return from;
                case "getToShape":
                  return to;
                case "getPoints":
                  return points.isEmpty() ? null : points.toArray(new Point[0]);
                case "clearPoints":
                  points.clear();
                  return null;
                case "addPoint":
                  points.add((Point) args[0]);
                  return null;
                default:
                  return null;
              }
            });
  }

  private static IBusinessProcessDiagramUIModel bpmnDiagram(IConnectorUIModel[] connectors) {
    return (IBusinessProcessDiagramUIModel)
        Proxy.newProxyInstance(
            IBusinessProcessDiagramUIModel.class.getClassLoader(),
            new Class<?>[] {IBusinessProcessDiagramUIModel.class},
            (p, m, args) -> {
              if ("toConnectorUIModelArray".equals(m.getName())) {
                return connectors;
              }
              return null;
            });
  }
}
