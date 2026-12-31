package io.github.venth.vpmcp.adapter;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.IRelationship;
import com.vp.plugin.model.ISimpleRelationship;
import java.awt.Point;

/**
 * Single quirk gateway for Visual Paradigm 18.1's inverted Open API endpoints on UML {@link
 * IGeneralization} and {@link IRealization}.
 *
 * <p>In Visual Paradigm 18.1, the hollow UML triangle renders at the Open API {@code from} end
 * ({@code setFrom(supertypeOrInterface)}, {@code setTo(subtypeOrImplementer)}), which is the
 * inverse of UML 2.5 and this bridge's public MCP contract ({@code source = subtype/implementer ->
 * target = supertype/interface}). All adapter write, read, snapshot, and cycle-guard paths delegate
 * endpoint translation here so API-created and hand-drawn VP GUI diagrams behave symmetrically.
 */
public final class VpRelationshipDirection {

  private VpRelationshipDirection() {}

  /**
   * Returns {@code true} if Visual Paradigm's {@code from}/{@code to} endpoints are inverted
   * relative to intuitive UML {@code source -> target} direction.
   */
  public static boolean hasInvertedVpEndpoints(IModelElement element) {
    return element instanceof IGeneralization || element instanceof IRealization;
  }

  /** Returns {@code true} if a diagram connector represents an inverted VP relationship type. */
  public static boolean hasInvertedVpEndpoints(IConnectorUIModel connector) {
    if (connector == null) {
      return false;
    }
    IModelElement model = connector.getModelElement();
    if (model != null) {
      return hasInvertedVpEndpoints(model);
    }
    String shapeType = connector.getShapeType();
    return "Generalization".equals(shapeType) || "Realization".equals(shapeType);
  }

  /** Maps logical UML {@code (source, target)} to VP Open API {@code rel.setFrom(...)}. */
  public static IModelElement toVpFrom(
      IRelationship rel, IModelElement logicalSource, IModelElement logicalTarget) {
    return hasInvertedVpEndpoints(rel) ? logicalTarget : logicalSource;
  }

  /** Maps logical UML {@code (source, target)} to VP Open API {@code rel.setTo(...)}. */
  public static IModelElement toVpTo(
      IRelationship rel, IModelElement logicalSource, IModelElement logicalTarget) {
    return hasInvertedVpEndpoints(rel) ? logicalSource : logicalTarget;
  }

  /** Maps logical UML endpoint shapes to VP Open API {@code createConnector} {@code fromShape}. */
  public static IDiagramElement toVpFromShape(
      IRelationship rel, IDiagramElement logicalSourceShape, IDiagramElement logicalTargetShape) {
    return hasInvertedVpEndpoints(rel) ? logicalTargetShape : logicalSourceShape;
  }

  /** Maps logical UML endpoint shapes to VP Open API {@code createConnector} {@code toShape}. */
  public static IDiagramElement toVpToShape(
      IRelationship rel, IDiagramElement logicalSourceShape, IDiagramElement logicalTargetShape) {
    return hasInvertedVpEndpoints(rel) ? logicalSourceShape : logicalTargetShape;
  }

  /**
   * Creates a diagram connector translating logical UML endpoint shapes into VP Open API endpoint
   * order for inverted relationship types.
   */
  public static IDiagramElement createConnector(
      DiagramManager diagramManager,
      IDiagramUIModel diagram,
      IRelationship rel,
      IDiagramElement logicalSourceShape,
      IDiagramElement logicalTargetShape,
      Point[] points) {
    return diagramManager.createConnector(
        diagram,
        rel,
        toVpFromShape(rel, logicalSourceShape, logicalTargetShape),
        toVpToShape(rel, logicalSourceShape, logicalTargetShape),
        points);
  }

  /** Returns the logical UML source element ({@code subtype/implementer} for inverted types). */
  public static IModelElement logicalSource(IRelationship rel) {
    if (rel == null) {
      return null;
    }
    return hasInvertedVpEndpoints(rel) ? rel.getTo() : rel.getFrom();
  }

  /** Returns the logical UML target element ({@code supertype/interface} for inverted types). */
  public static IModelElement logicalTarget(IRelationship rel) {
    if (rel == null) {
      return null;
    }
    return hasInvertedVpEndpoints(rel) ? rel.getFrom() : rel.getTo();
  }

  /**
   * Translates a VP array enumeration direction ({@code vpOutgoing = true} for {@code
   * toFromRelationshipArray()}, {@code false} for {@code toToRelationshipArray()}) into the logical
   * UML direction ({@code "OUTGOING"} or {@code "INCOMING"}).
   */
  public static String logicalDirection(IRelationship rel, boolean vpOutgoing) {
    boolean logicalOutgoing = hasInvertedVpEndpoints(rel) ? !vpOutgoing : vpOutgoing;
    return logicalOutgoing ? "OUTGOING" : "INCOMING";
  }

  /**
   * Returns the opposite model element for a relationship enumerated from VP's {@code
   * toFromRelationshipArray()} ({@code vpOutgoing = true}) or {@code toToRelationshipArray()}
   * ({@code vpOutgoing = false}).
   */
  public static IModelElement oppositeElement(IRelationship rel, boolean vpOutgoing) {
    if (rel == null) {
      return null;
    }
    return vpOutgoing ? rel.getTo() : rel.getFrom();
  }

  /**
   * Returns VP's relationship array containing logically outgoing {@link IGeneralization} links
   * ({@code element -> supertype}). Because VP stores {@code from = supertype, to = subtype}, a
   * subtype's outgoing generalizations reside in {@code element.toToRelationshipArray()}.
   */
  public static ISimpleRelationship[] outgoingGeneralizations(IModelElement element) {
    return element != null ? element.toToRelationshipArray() : null;
  }

  /** Returns the logical supertype target of an {@link IGeneralization}. */
  public static IModelElement generalizationTarget(IGeneralization rel) {
    return logicalTarget(rel);
  }
}
