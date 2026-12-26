package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

final class SequenceLintRules {

  static final String CATEGORY = "sequence";
  private static final Set<String> UNLABELED_ALLOWED_KINDS = Set.of("reply", "create", "destroy");

  private SequenceLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(seq001IdleLifeline(), seq002UnnamedUnboundMessage());
  }

  private static boolean applies(String diagramType) {
    return "InteractionDiagram".equals(diagramType) || "SequenceDiagram".equals(diagramType);
  }

  private static DiagramLintRule seq001IdleLifeline() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-SEQ-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        long participantCount =
            ctx.nodes().stream().filter(SequenceLintRules::isLifelineParticipant).count();
        if (participantCount < 2) {
          return;
        }

        List<NodeDto> lifelines =
            ctx.nodes().stream()
                .filter(SequenceLintRules::isInteractionLifeLine)
                .collect(Collectors.toList());
        if (lifelines.isEmpty()) {
          return;
        }

        Set<String> activeLifelineIds = new HashSet<>();
        for (EdgeDto edge : ctx.edges()) {
          if (!isMessage(edge) || isUnlabeledAllowedKind(edge)) {
            continue;
          }
          resolveOwningLifelineId(ctx, edge.getSourceId()).ifPresent(activeLifelineIds::add);
          resolveOwningLifelineId(ctx, edge.getTargetId()).ifPresent(activeLifelineIds::add);
        }

        for (NodeDto lifeline : lifelines) {
          if (!activeLifelineIds.contains(lifeline.getId())) {
            out.add(
                DiagramViolationDto.forNode(
                    "UML-SEQ-001",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    lifeline,
                    "InteractionLifeLine",
                    "Idle InteractionLifeLine "
                        + DiagramLintContext.displayLabel(lifeline)
                        + " sends and receives zero Messages.",
                    "Every InteractionLifeLine placed on a Sequence Diagram should participate"
                        + " in at least one Message exchange; idle lifelines add visual clutter"
                        + " or indicate an incomplete interaction scenario.",
                    "Connect incoming or outgoing Messages to this lifeline, or remove the"
                        + " unused lifeline from the Sequence Diagram."));
          }
        }
      }
    };
  }

  private static DiagramLintRule seq002UnnamedUnboundMessage() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-SEQ-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (EdgeDto edge : ctx.edges()) {
          if (!isMessage(edge) || isUnlabeledAllowedKind(edge)) {
            continue;
          }
          if (edge.getName().trim().isEmpty() && !hasBoundOperation(edge)) {
            out.add(
                DiagramViolationDto.forEdge(
                    "UML-SEQ-002",
                    ValidationSeverity.INFO,
                    CATEGORY,
                    edge,
                    "Message",
                    formatUnnamedMessage(ctx, edge) + " has a blank name and no bound operation.",
                    "Sequence Diagram Messages document specific operation calls, signals, or"
                        + " return payloads between lifelines; leaving both the message label"
                        + " and bound operation empty hides what interaction occurs.",
                    "Bind the Message to an Operation on the target lifeline's base"
                        + " classifier, or give the Message a descriptive label."));
          }
        }
      }
    };
  }

  private static boolean isInteractionLifeLine(NodeDto node) {
    return DiagramLintContext.hasType(node, "InteractionLifeLine", "Lifeline");
  }

  private static boolean isLifelineParticipant(NodeDto node) {
    return isInteractionLifeLine(node) || DiagramLintContext.hasType(node, "InteractionActor");
  }

  private static boolean isMessage(EdgeDto edge) {
    return edge.getMessage().isPresent() || DiagramLintContext.hasType(edge, "Message");
  }

  private static boolean isUnlabeledAllowedKind(EdgeDto edge) {
    return edge.getMessage()
        .flatMap(MessageDetailsDto::getMessageKind)
        .map(String::trim)
        .map(s -> s.toLowerCase(Locale.ROOT))
        .filter(UNLABELED_ALLOWED_KINDS::contains)
        .isPresent();
  }

  private static boolean hasBoundOperation(EdgeDto edge) {
    Optional<MessageDetailsDto> msg = edge.getMessage();
    if (msg.isEmpty()) {
      return false;
    }
    boolean hasOpId =
        msg.get().getOperationId().map(String::trim).filter(s -> !s.isEmpty()).isPresent();
    boolean hasOpName =
        msg.get().getOperationName().map(String::trim).filter(s -> !s.isEmpty()).isPresent();
    return hasOpId || hasOpName;
  }

  private static String formatUnnamedMessage(DiagramLintContext ctx, EdgeDto edge) {
    Optional<String> srcName = resolveEndpointName(ctx, edge.getSourceId());
    Optional<String> tgtName = resolveEndpointName(ctx, edge.getTargetId());
    if (srcName.isPresent() || tgtName.isPresent()) {
      return "Unnamed Message ("
          + srcName.orElse("unnamed")
          + " -> "
          + tgtName.orElse("unnamed")
          + ")";
    }
    return "Unnamed Message";
  }

  private static Optional<String> resolveEndpointName(DiagramLintContext ctx, String endpointId) {
    Optional<NodeDto> participant =
        resolveOwningLifelineId(ctx, endpointId)
            .flatMap(ctx::findNodeById)
            .or(() -> ctx.findNodeById(endpointId));
    return participant.map(n -> n.getName().trim()).filter(s -> !s.isEmpty());
  }

  private static Optional<String> resolveOwningLifelineId(
      DiagramLintContext ctx, String endpointId) {
    Optional<NodeDto> start = ctx.findNodeById(endpointId);
    if (start.isEmpty()) {
      return Optional.empty();
    }
    Set<String> visited = new HashSet<>();
    Optional<NodeDto> current = start;
    while (current.isPresent() && visited.add(current.get().getId())) {
      NodeDto node = current.get();
      if (isLifelineParticipant(node)) {
        return Optional.of(node.getId());
      }
      current = ctx.resolveParentNode(node);
    }
    return Optional.empty();
  }
}
