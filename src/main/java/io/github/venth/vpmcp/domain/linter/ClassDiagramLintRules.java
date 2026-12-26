package io.github.venth.vpmcp.domain.linter;

import io.github.venth.vpmcp.domain.EdgeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

final class ClassDiagramLintRules {

  static final String CATEGORY = "class";
  private static final String DIAGRAM_TYPE = "ClassDiagram";

  private ClassDiagramLintRules() {}

  static List<DiagramLintRule> rules() {
    return List.of(cls001GeneralizationCycle(), cls002InterfaceMisuse());
  }

  private static boolean applies(String diagramType) {
    return DIAGRAM_TYPE.equals(diagramType);
  }

  private static DiagramLintRule cls001GeneralizationCycle() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-CLS-001";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        Map<String, NodeDto> canonicalNodeByKey = new LinkedHashMap<>();
        Map<String, String> shapeIdToKey = new HashMap<>();

        for (NodeDto node : ctx.nodes()) {
          String key =
              !node.getModelElementId().isEmpty()
                  ? "m:" + node.getModelElementId()
                  : "s:" + node.getId();
          canonicalNodeByKey.putIfAbsent(key, node);
          shapeIdToKey.put(node.getId(), key);
        }

        Map<String, Set<String>> adj = new LinkedHashMap<>();
        Set<String> selfLoops = new HashSet<>();
        for (EdgeDto edge : ctx.edges()) {
          if (!isGeneralization(edge)) {
            continue;
          }
          String u = shapeIdToKey.get(edge.getSourceId());
          String v = shapeIdToKey.get(edge.getTargetId());
          if (u == null || v == null) {
            continue;
          }
          adj.computeIfAbsent(u, k -> new LinkedHashSet<>()).add(v);
          adj.computeIfAbsent(v, k -> new LinkedHashSet<>());
          if (u.equals(v)) {
            selfLoops.add(u);
          }
        }

        if (adj.isEmpty()) {
          return;
        }

        List<List<String>> sccs = computeTarjanSccs(adj);
        Comparator<String> keyOrder =
            Comparator.comparing(
                    (String k) -> {
                      String name = canonicalNodeByKey.get(k).getName().trim();
                      return name.isEmpty() ? null : name;
                    },
                    Comparator.nullsLast(String::compareTo))
                .thenComparing(k -> canonicalNodeByKey.get(k).getId())
                .thenComparing(k -> canonicalNodeByKey.get(k).getModelElementId());

        for (List<String> scc : sccs) {
          boolean isCycle = scc.size() > 1 || (scc.size() == 1 && selfLoops.contains(scc.get(0)));
          if (!isCycle) {
            continue;
          }
          List<String> sortedScc = new ArrayList<>(scc);
          sortedScc.sort(keyOrder);
          String startKey = sortedScc.get(0);
          NodeDto anchor = canonicalNodeByKey.get(startKey);
          List<String> cyclePath =
              extractCyclePath(startKey, new HashSet<>(sortedScc), adj, keyOrder);
          String formattedPath =
              cyclePath.stream()
                  .map(k -> formatVertexLabel(canonicalNodeByKey.get(k)))
                  .collect(Collectors.joining(" -> "));

          out.add(
              DiagramViolationDto.forNode(
                  "UML-CLS-001",
                  ValidationSeverity.ERROR,
                  CATEGORY,
                  anchor,
                  resolveClassifierType(anchor),
                  "Cycle in Generalization hierarchy: " + formattedPath + ".",
                  "In UML, classifier Generalization defines a strict partial order (a"
                      + " directed acyclic graph); circular inheritance makes subtype"
                      + " substitutability and feature inheritance invalid.",
                  "Break the inheritance cycle by removing or reversing one of the"
                      + " Generalization relationships, or extract a shared supertype."));
        }
      }
    };
  }

  private static DiagramLintRule cls002InterfaceMisuse() {
    return new DiagramLintRule() {
      @Override
      public String ruleId() {
        return "UML-CLS-002";
      }

      @Override
      public boolean appliesTo(String diagramType) {
        return applies(diagramType);
      }

      @Override
      public void evaluate(DiagramLintContext ctx, List<DiagramViolationDto> out) {
        for (EdgeDto edge : ctx.edges()) {
          Optional<NodeDto> srcOpt = ctx.findNodeById(edge.getSourceId());
          Optional<NodeDto> tgtOpt = ctx.findNodeById(edge.getTargetId());
          if (srcOpt.isEmpty() || tgtOpt.isEmpty()) {
            continue;
          }
          NodeDto src = srcOpt.get();
          NodeDto tgt = tgtOpt.get();

          if (isRealization(edge) && isNonInterfaceClass(tgt)) {
            out.add(
                DiagramViolationDto.forEdge(
                    "UML-CLS-002",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    edge,
                    "Realization",
                    "Realization "
                        + DiagramLintContext.displayLabel(edge)
                        + " targets concrete Class "
                        + DiagramLintContext.displayLabel(tgt)
                        + " instead of an Interface.",
                    "In UML Class Diagrams, InterfaceRealization connects an implementing"
                        + " classifier to an Interface (in Visual Paradigm 18.1, an Interface"
                        + " or a Class carrying stereotype 'Interface'); realizing a concrete"
                        + " Class misuses UML realization semantics.",
                    "Change the relationship to Generalization if class inheritance was"
                        + " intended, or mark target "
                        + DiagramLintContext.displayLabel(tgt)
                        + " with stereotype 'Interface'."));
          } else if (isGeneralization(edge) && isInterfaceNode(src) && isNonInterfaceClass(tgt)) {
            out.add(
                DiagramViolationDto.forEdge(
                    "UML-CLS-002",
                    ValidationSeverity.WARNING,
                    CATEGORY,
                    edge,
                    "Generalization",
                    "Interface "
                        + DiagramLintContext.displayLabel(src)
                        + " generalizes non-Interface Class "
                        + DiagramLintContext.displayLabel(tgt)
                        + ".",
                    "In UML, an Interface may only specialize other Interfaces via"
                        + " Generalization and cannot inherit state or implementation from a"
                        + " concrete Class.",
                    "Remove this Generalization, mark "
                        + DiagramLintContext.displayLabel(tgt)
                        + " as an 'Interface', or reverse the relationship into a Realization"
                        + " from the Class to the Interface."));
          }
        }
      }
    };
  }

  static boolean isInterfaceNode(NodeDto node) {
    if (DiagramLintContext.hasType(node, "Interface", "InterfaceClass")) {
      return true;
    }
    if (DiagramLintContext.hasType(node, "Class")) {
      for (String st : node.getStereotypes()) {
        if ("interface".equalsIgnoreCase(st.trim())) {
          return true;
        }
      }
    }
    return false;
  }

  private static boolean isNonInterfaceClass(NodeDto node) {
    return DiagramLintContext.hasType(node, "Class") && !isInterfaceNode(node);
  }

  private static String resolveClassifierType(NodeDto node) {
    return isInterfaceNode(node) ? "Interface" : DiagramLintContext.effectiveType(node);
  }

  private static boolean isGeneralization(EdgeDto edge) {
    return DiagramLintContext.hasType(edge, "Generalization");
  }

  private static boolean isRealization(EdgeDto edge) {
    return DiagramLintContext.hasType(edge, "Realization", "InterfaceRealization");
  }

  private static String formatVertexLabel(NodeDto node) {
    String trimmed = node.getName().trim();
    return trimmed.isEmpty() ? "Unnamed " + DiagramLintContext.effectiveType(node) : trimmed;
  }

  private static List<List<String>> computeTarjanSccs(Map<String, Set<String>> adj) {
    Map<String, Integer> indexMap = new HashMap<>();
    Map<String, Integer> lowlinkMap = new HashMap<>();
    Deque<String> stack = new ArrayDeque<>();
    Set<String> onStack = new HashSet<>();
    List<List<String>> sccs = new ArrayList<>();
    int[] currentIndex = {0};

    for (String v : adj.keySet()) {
      if (!indexMap.containsKey(v)) {
        strongConnect(v, adj, indexMap, lowlinkMap, stack, onStack, sccs, currentIndex);
      }
    }
    return sccs;
  }

  private static void strongConnect(
      String v,
      Map<String, Set<String>> adj,
      Map<String, Integer> indexMap,
      Map<String, Integer> lowlinkMap,
      Deque<String> stack,
      Set<String> onStack,
      List<List<String>> sccs,
      int[] currentIndex) {
    indexMap.put(v, currentIndex[0]);
    lowlinkMap.put(v, currentIndex[0]);
    currentIndex[0]++;
    stack.push(v);
    onStack.add(v);

    for (String w : adj.getOrDefault(v, Set.of())) {
      if (!indexMap.containsKey(w)) {
        strongConnect(w, adj, indexMap, lowlinkMap, stack, onStack, sccs, currentIndex);
        lowlinkMap.put(v, Math.min(lowlinkMap.get(v), lowlinkMap.get(w)));
      } else if (onStack.contains(w)) {
        lowlinkMap.put(v, Math.min(lowlinkMap.get(v), indexMap.get(w)));
      }
    }

    if (lowlinkMap.get(v).equals(indexMap.get(v))) {
      List<String> component = new ArrayList<>();
      while (true) {
        String w = stack.pop();
        onStack.remove(w);
        component.add(w);
        if (w.equals(v)) {
          break;
        }
      }
      sccs.add(component);
    }
  }

  private static List<String> extractCyclePath(
      String startKey,
      Set<String> sccSet,
      Map<String, Set<String>> adj,
      Comparator<String> keyOrder) {
    if (adj.getOrDefault(startKey, Set.of()).contains(startKey)) {
      return List.of(startKey, startKey);
    }
    List<String> path = new ArrayList<>();
    path.add(startKey);
    Set<String> visited = new HashSet<>();
    visited.add(startKey);
    if (dfsCycle(startKey, startKey, sccSet, adj, keyOrder, visited, path)) {
      return path;
    }
    path.add(startKey);
    return path;
  }

  private static boolean dfsCycle(
      String current,
      String target,
      Set<String> sccSet,
      Map<String, Set<String>> adj,
      Comparator<String> keyOrder,
      Set<String> visited,
      List<String> path) {
    List<String> neighbors =
        adj.getOrDefault(current, Set.of()).stream()
            .filter(sccSet::contains)
            .sorted(keyOrder)
            .collect(Collectors.toList());
    for (String next : neighbors) {
      if (next.equals(target) && path.size() >= 2) {
        path.add(target);
        return true;
      }
      if (visited.add(next)) {
        path.add(next);
        if (dfsCycle(next, target, sccSet, adj, keyOrder, visited, path)) {
          return true;
        }
        path.remove(path.size() - 1);
      }
    }
    return false;
  }
}
