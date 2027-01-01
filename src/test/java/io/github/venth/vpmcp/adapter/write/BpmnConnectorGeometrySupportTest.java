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
    assertThat(tb).containsExactly(new Point(160, 110), new Point(170, 250));

    Point[] bt = BpmnConnectorGeometrySupport.planDirectWaypoints(bottom, top);
    assertThat(bt).containsExactly(new Point(170, 250), new Point(160, 110));
  }

  @Test
  void ensureConnectorWaypointsPopulatesEmptyBpmnConnectorsAndPreservesPopulatedOnes() {
    IShapeUIModel a = shape(40, 40, 100, 50);
    IShapeUIModel b = shape(220, 40, 100, 50);

    List<Point> emptyPoints = new ArrayList<>();
    IConnectorUIModel emptyConn = connector(a, b, emptyPoints);

    List<Point> existingPoints = new ArrayList<>(List.of(new Point(1, 2), new Point(3, 4)));
    IConnectorUIModel existingConn = connector(a, b, existingPoints);

    IBusinessProcessDiagramUIModel bpmnDiag =
        bpmnDiagram(new IConnectorUIModel[] {emptyConn, existingConn});

    BpmnConnectorGeometrySupport.ensureConnectorWaypoints(bpmnDiag);

    assertThat(emptyPoints).containsExactly(new Point(140, 65), new Point(220, 65));
    assertThat(existingPoints).containsExactly(new Point(1, 2), new Point(3, 4));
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
    return (IShapeUIModel)
        Proxy.newProxyInstance(
            IShapeUIModel.class.getClassLoader(),
            new Class<?>[] {IShapeUIModel.class},
            (p, m, args) -> {
              switch (m.getName()) {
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
