package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class ComponentDeploymentLintRules {

  static final String COMPONENT_CATEGORY = "component";
  static final String DEPLOYMENT_CATEGORY = "deployment";

  private ComponentDeploymentLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(comp001UnownedPort(), dep001UnlinkedArtifact());
  }

  private static DiagramLintRule comp001UnownedPort() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-COMP-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return "ComponentDiagram".equals(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto node : ctx.nodes()) {
          if (!DiagramLintContext.hasType(node, "Port")) {
            continue;
          }
          if (!hasValidPortContainer(ctx, node)) {
            out.add(
                DiagramViolationDto.forNode(
                    "UML-COMP-001",
                    ValidationSeverity.WARNING,
                    COMPONENT_CATEGORY,
                    node,
                    "Port",
                    "Port "
                        + DiagramLintContext.displayLabel(node)
                        + " has no parent container (Component, Class, Node, or Port).",
                    "In UML, a Port is an interaction point owned by an encapsulating"
                        + " structured classifier (Component, Class, Node, or enclosing Port)"
                        + " and cannot stand alone as an unowned top-level element.",
                    "Nest or parent the Port under its owning Component, Class, Node, or"
                        + " parent Port boundary on the ComponentDiagram."));
          }
        }
      }
    };
  }

  private static DiagramLintRule dep001UnlinkedArtifact() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-DEP-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return "DeploymentDiagram".equals(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (NodeDto artifact : ctx.nodes()) {
          if (!DiagramLintContext.hasType(artifact, "Artifact")) {
            continue;
          }
          if (isNestedInsideDeploymentTarget(ctx, artifact)
              || hasDeploymentRelationship(ctx, artifact)
              || hasManifestationRelationship(ctx, artifact)) {
            continue;
          }
          out.add(
              DiagramViolationDto.forNode(
                  "UML-DEP-001",
                  ValidationSeverity.WARNING,
                  DEPLOYMENT_CATEGORY,
                  artifact,
                  "Artifact",
                  "Artifact "
                      + DiagramLintContext.displayLabel(artifact)
                      + " is neither deployed to a Node nor manifesting a Component.",
                  "On a UML Deployment Diagram, an Artifact should show either where it is"
                      + " physically deployed (nested inside a Node or linked via Deployment)"
                      + " or which logical Component/element it manifests.",
                  "Deploy this Artifact to a target Node (nest it inside the Node shape or"
                      + " connect Node -> Artifact with a Deployment relationship) or link it"
                      + " to a Component via Manifestation."));
        }
      }
    };
  }

  private static boolean hasValidPortContainer(DiagramLintContext ctx, NodeDto port) {
    Optional<NodeDto> shapeParent = ctx.resolveParentNode(port);
    if (shapeParent.isPresent()) {
      return isPortContainer(shapeParent.get());
    }
    Optional<String> ownerId =
        port.getComponent()
            .flatMap(ComponentNodeSummaryDto::getParentId)
            .map(String::trim)
            .filter(s -> !s.isEmpty());
    if (ownerId.isPresent()) {
      Optional<NodeDto> ownerNode = ctx.findNodeByShapeOrModelId(ownerId.get());
      if (ownerNode.isPresent()) {
        return isPortContainer(ownerNode.get());
      }
      return true;
    }
    return !port.getParentId().trim().isEmpty();
  }

  private static boolean isPortContainer(NodeDto candidate) {
    return DiagramLintContext.hasType(
        candidate, "Component", "Class", "Node", "Port", "StructuredClassifier", "Part");
  }

  private static boolean isDeploymentNode(NodeDto candidate) {
    return DiagramLintContext.hasType(
        candidate, "Node", "Device", "ExecutionEnvironment", "InstanceSpecification");
  }

  private static boolean isNestedInsideDeploymentTarget(DiagramLintContext ctx, NodeDto artifact) {
    Set<String> visited = new HashSet<>();
    visited.add(artifact.getId());
    Optional<NodeDto> current = resolveDeploymentParent(ctx, artifact);
    while (current.isPresent() && visited.add(current.get().getId())) {
      NodeDto ancestor = current.get();
      if (isDeploymentNode(ancestor)) {
        return true;
      }
      current = resolveDeploymentParent(ctx, ancestor);
    }
    return false;
  }

  private static Optional<NodeDto> resolveDeploymentParent(
      DiagramLintContext ctx, NodeDto element) {
    Optional<NodeDto> shapeParent = ctx.resolveParentNode(element);
    if (shapeParent.isPresent()) {
      return shapeParent;
    }
    return element
        .getDeployment()
        .flatMap(DeploymentNodeSummaryDto::getParentId)
        .flatMap(ctx::findNodeByShapeOrModelId);
  }

  private static boolean hasDeploymentRelationship(DiagramLintContext ctx, NodeDto artifact) {
    // Visual Paradigm 18.1 IDeployment verified direction: from = Node, to = Artifact
    for (EdgeDto incoming : ctx.incomingEdges(artifact.getId())) {
      if (DiagramLintContext.hasType(incoming, "Deployment")) {
        Optional<NodeDto> src = ctx.findNodeById(incoming.getSourceId());
        if (src.isPresent()
            && (isDeploymentNode(src.get()) || DiagramLintContext.hasType(src.get(), "Artifact"))) {
          return true;
        }
      }
    }
    for (EdgeDto outgoing : ctx.outgoingEdges(artifact.getId())) {
      if (DiagramLintContext.hasType(outgoing, "Deployment")) {
        Optional<NodeDto> tgt = ctx.findNodeById(outgoing.getTargetId());
        if (tgt.isPresent() && isDeploymentNode(tgt.get())) {
          return true;
        }
      }
    }
    return false;
  }

  private static boolean hasManifestationRelationship(DiagramLintContext ctx, NodeDto artifact) {
    for (EdgeDto outgoing : ctx.outgoingEdges(artifact.getId())) {
      if (isManifestation(outgoing)) {
        return true;
      }
    }
    for (EdgeDto incoming : ctx.incomingEdges(artifact.getId())) {
      if (isManifestation(incoming)) {
        return true;
      }
    }
    return false;
  }

  private static boolean isManifestation(EdgeDto edge) {
    if (edge.getDeployment().flatMap(DeploymentEdgeSummaryDto::getIsManifestation).orElse(false)) {
      return true;
    }
    return DiagramLintContext.hasType(edge, "Manifestation");
  }
}
