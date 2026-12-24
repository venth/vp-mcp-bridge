package io.github.venth.vpmcp.domain;

import java.util.List;
import java.util.Objects;

public final class DiagramGraph {

  private final String id;
  private final String name;
  private final String type;
  private final String documentation;
  private final List<NodeDto> nodes;
  private final List<EdgeDto> edges;

  public DiagramGraph(
      String id,
      String name,
      String type,
      String documentation,
      List<NodeDto> nodes,
      List<EdgeDto> edges) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.type = Objects.requireNonNull(type, "type must not be null");
    this.documentation = Objects.requireNonNull(documentation, "documentation must not be null");
    this.nodes = List.copyOf(Objects.requireNonNull(nodes, "nodes must not be null"));
    this.edges = List.copyOf(Objects.requireNonNull(edges, "edges must not be null"));
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getType() {
    return type;
  }

  public String getDocumentation() {
    return documentation;
  }

  public List<NodeDto> getNodes() {
    return nodes;
  }

  public List<EdgeDto> getEdges() {
    return edges;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramGraph)) {
      return false;
    }
    DiagramGraph that = (DiagramGraph) o;
    return id.equals(that.id)
        && name.equals(that.name)
        && type.equals(that.type)
        && documentation.equals(that.documentation)
        && nodes.equals(that.nodes)
        && edges.equals(that.edges);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, type, documentation, nodes, edges);
  }

  @Override
  public String toString() {
    return "DiagramGraph{id='"
        + id
        + "', name='"
        + name
        + "', type='"
        + type
        + "', documentation='"
        + documentation
        + "', nodes="
        + nodes
        + ", edges="
        + edges
        + "}";
  }
}
