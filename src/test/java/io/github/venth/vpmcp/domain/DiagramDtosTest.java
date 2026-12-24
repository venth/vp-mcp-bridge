package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DiagramDtosTest {

  private final Gson gson = new Gson();

  @Test
  void allPhase2DtoClassesShouldBeFinal() {
    assertThat(Modifier.isFinal(BoundsDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(DiagramSummary.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(NodeDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(EdgeDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(DiagramGraph.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(ElementDetailsDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(ElementChildSummary.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(ModelRelationshipDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(DiagramRefDto.class.getModifiers())).isTrue();
  }

  @Test
  void boundsDtoShouldStoreCoordinatesAndSupportValueEquality() {
    BoundsDto bounds = new BoundsDto(10, 20, 300, 150);
    assertThat(bounds.getX()).isEqualTo(10);
    assertThat(bounds.getY()).isEqualTo(20);
    assertThat(bounds.getWidth()).isEqualTo(300);
    assertThat(bounds.getHeight()).isEqualTo(150);
    assertThat(bounds).isEqualTo(new BoundsDto(10, 20, 300, 150));
    assertThat(bounds.hashCode()).isEqualTo(new BoundsDto(10, 20, 300, 150).hashCode());
  }

  @Test
  void diagramSummaryShouldRejectNullsAndHoldValues() {
    DiagramSummary summary = new DiagramSummary("d-1", "Order Flow", "ClassDiagram");
    assertThat(summary.getId()).isEqualTo("d-1");
    assertThat(summary.getName()).isEqualTo("Order Flow");
    assertThat(summary.getType()).isEqualTo("ClassDiagram");
    assertThat(summary).isEqualTo(new DiagramSummary("d-1", "Order Flow", "ClassDiagram"));

    assertThatThrownBy(() -> new DiagramSummary(null, "Order Flow", "ClassDiagram"))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new DiagramSummary("d-1", null, "ClassDiagram"))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new DiagramSummary("d-1", "Order Flow", null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void nodeDtoShouldEnforceImmutabilityNullSafetyAndOmitAbsentOptionalFieldsInJson() {
    List<String> mutableStereotypes = new ArrayList<>(List.of("service", " transactional "));
    NodeDto compactNode =
        new NodeDto(
            "shape-1",
            "model-1",
            "OrderService",
            "Class",
            "Class",
            "pkg-shape-1",
            mutableStereotypes,
            Optional.empty(),
            Optional.empty());

    mutableStereotypes.add("mutated");
    assertThat(compactNode.getStereotypes()).containsExactly("service", " transactional ");
    assertThatThrownBy(() -> compactNode.getStereotypes().add("x"))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(compactNode.getDocumentation()).isEmpty();
    assertThat(compactNode.getBounds()).isEmpty();

    JsonObject compactJson = JsonParser.parseString(gson.toJson(compactNode)).getAsJsonObject();
    assertThat(compactJson.get("id").getAsString()).isEqualTo("shape-1");
    assertThat(compactJson.get("modelElementId").getAsString()).isEqualTo("model-1");
    assertThat(compactJson.get("parentId").getAsString()).isEqualTo("pkg-shape-1");
    assertThat(compactJson.has("documentation")).isFalse();
    assertThat(compactJson.has("bounds")).isFalse();

    NodeDto fullNode =
        new NodeDto(
            "shape-1",
            "model-1",
            "OrderService",
            "Class",
            "Class",
            "",
            List.of("service"),
            Optional.of("Handles orders"),
            Optional.of(new BoundsDto(5, 15, 120, 80)));

    JsonObject fullJson = JsonParser.parseString(gson.toJson(fullNode)).getAsJsonObject();
    assertThat(fullJson.get("documentation").getAsString()).isEqualTo("Handles orders");
    assertThat(fullJson.getAsJsonObject("bounds").get("width").getAsInt()).isEqualTo(120);

    assertThatThrownBy(
            () ->
                new NodeDto(
                    "s",
                    "m",
                    "n",
                    "st",
                    "mt",
                    "",
                    Arrays.asList("ok", null),
                    Optional.empty(),
                    Optional.empty()))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(
            () -> new NodeDto("s", "m", "n", "st", "mt", "", List.of(), null, Optional.empty()))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void edgeDtoShouldOmitDocumentationWhenEmptyAndSerializeWhenPresent() {
    EdgeDto compactEdge =
        new EdgeDto(
            "conn-1",
            "rel-1",
            "uses",
            "Association",
            "Association",
            "shape-1",
            "shape-2",
            Optional.empty());
    JsonObject compactJson = JsonParser.parseString(gson.toJson(compactEdge)).getAsJsonObject();
    assertThat(compactJson.get("sourceId").getAsString()).isEqualTo("shape-1");
    assertThat(compactJson.get("targetId").getAsString()).isEqualTo("shape-2");
    assertThat(compactJson.has("documentation")).isFalse();

    EdgeDto documentedEdge =
        new EdgeDto(
            "conn-1",
            "rel-1",
            "uses",
            "Association",
            "Association",
            "shape-1",
            "shape-2",
            Optional.of("Sync HTTP call"));
    JsonObject fullJson = JsonParser.parseString(gson.toJson(documentedEdge)).getAsJsonObject();
    assertThat(fullJson.get("documentation").getAsString()).isEqualTo("Sync HTTP call");
  }

  @Test
  void diagramGraphAndElementDetailsShouldDefensivelyCopyListsAndRejectNulls() {
    NodeDto node =
        new NodeDto(
            "s1", "m1", "A", "Class", "Class", "", List.of(), Optional.empty(), Optional.empty());
    EdgeDto edge =
        new EdgeDto("e1", "r1", "", "Dependency", "Dependency", "s1", "s1", Optional.empty());

    List<NodeDto> nodes = new ArrayList<>(List.of(node));
    List<EdgeDto> edges = new ArrayList<>(List.of(edge));
    DiagramGraph graph = new DiagramGraph("d1", "Main", "ClassDiagram", "", nodes, edges);
    nodes.clear();
    edges.clear();

    assertThat(graph.getNodes()).containsExactly(node);
    assertThat(graph.getEdges()).containsExactly(edge);
    assertThatThrownBy(() -> graph.getNodes().clear())
        .isInstanceOf(UnsupportedOperationException.class);

    List<String> children = new ArrayList<>(List.of("c1", "c2"));
    List<String> stereotypes = new ArrayList<>(List.of("entity"));
    ElementDetailsDto details =
        new ElementDetailsDto("m1", "Order", "Class", "pkg1", children, stereotypes, "Clean docs");
    children.clear();
    stereotypes.clear();

    assertThat(details.getChildIds()).containsExactly("c1", "c2");
    assertThat(details.getStereotypes()).containsExactly("entity");
    assertThat(details.getDocumentation()).isEqualTo("Clean docs");
    assertThat(details.getChildren()).isEmpty();
    assertThat(details.isChildrenTruncated()).isFalse();

    JsonObject compactDetailsJson = JsonParser.parseString(gson.toJson(details)).getAsJsonObject();
    assertThat(compactDetailsJson.has("children")).isFalse();
    assertThat(compactDetailsJson.has("childrenTruncated")).isFalse();
  }

  @Test
  void nodeDtoShouldSerializeOperatorAndGuardOnlyWhenNonEmpty() {
    NodeDto fragmentNode =
        new NodeDto(
            "s-frag",
            "m-frag",
            "alt",
            "CombinedFragment",
            "CombinedFragment",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.of("alt"),
            Optional.empty());
    JsonObject fragJson = JsonParser.parseString(gson.toJson(fragmentNode)).getAsJsonObject();
    assertThat(fragJson.get("operator").getAsString()).isEqualTo("alt");
    assertThat(fragJson.has("guard")).isFalse();
    assertThat(fragmentNode.getOperator()).contains("alt");
    assertThat(fragmentNode.getGuard()).isEmpty();

    NodeDto operandNode =
        new NodeDto(
            "s-op",
            "m-op",
            "",
            "InteractionOperand",
            "InteractionOperand",
            "s-frag",
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(""),
            Optional.of("x > 0"));
    JsonObject opJson = JsonParser.parseString(gson.toJson(operandNode)).getAsJsonObject();
    assertThat(opJson.has("operator")).isFalse();
    assertThat(opJson.get("guard").getAsString()).isEqualTo("x > 0");
    assertThat(operandNode.getOperator()).isEmpty();
    assertThat(operandNode.getGuard()).contains("x > 0");
  }

  @Test
  void elementDetailsDtoShouldSerializeChildrenAndTruncatedFlagOnlyWhenApplicable() {
    ElementChildSummary child =
        new ElementChildSummary("c-1", "orderId", "Attribute", List.of("id"));
    assertThat(child.getId()).isEqualTo("c-1");
    assertThat(child.getName()).isEqualTo("orderId");
    assertThat(child.getModelType()).isEqualTo("Attribute");
    assertThat(child.getStereotypes()).containsExactly("id");

    ElementDetailsDto withChildren =
        new ElementDetailsDto(
            "m-1",
            "Order",
            "Class",
            "pkg-1",
            List.of("c-1"),
            List.of(),
            "",
            Optional.of(List.of(child)),
            false);
    JsonObject withChildrenJson =
        JsonParser.parseString(gson.toJson(withChildren)).getAsJsonObject();
    assertThat(withChildrenJson.getAsJsonArray("children")).hasSize(1);
    assertThat(withChildrenJson.has("childrenTruncated")).isFalse();

    ElementDetailsDto truncated =
        new ElementDetailsDto(
            "m-1",
            "Order",
            "Class",
            "pkg-1",
            List.of("c-1"),
            List.of(),
            "",
            Optional.of(List.of(child)),
            true);
    JsonObject truncatedJson = JsonParser.parseString(gson.toJson(truncated)).getAsJsonObject();
    assertThat(truncatedJson.getAsJsonArray("children")).hasSize(1);
    assertThat(truncatedJson.get("childrenTruncated").getAsBoolean()).isTrue();
    assertThat(truncated.isChildrenTruncated()).isTrue();
  }

  @Test
  void dtosShouldSerializeClassifierIdOnlyWhenNonEmpty() {
    NodeDto nodeWithClassifier =
        new NodeDto(
            "s-ll",
            "m-ll",
            ": EventBus",
            "InteractionLifeLine",
            "InteractionLifeLine",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of("cls-bus"));
    JsonObject nodeWithJson =
        JsonParser.parseString(gson.toJson(nodeWithClassifier)).getAsJsonObject();
    assertThat(nodeWithJson.get("classifierId").getAsString()).isEqualTo("cls-bus");
    assertThat(nodeWithClassifier.getClassifierId()).contains("cls-bus");

    NodeDto nodeEmptyClassifier =
        new NodeDto(
            "s-ll",
            "m-ll",
            "bus : EventBus",
            "InteractionLifeLine",
            "InteractionLifeLine",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(""));
    JsonObject nodeEmptyJson =
        JsonParser.parseString(gson.toJson(nodeEmptyClassifier)).getAsJsonObject();
    assertThat(nodeEmptyJson.has("classifierId")).isFalse();
    assertThat(nodeEmptyClassifier.getClassifierId()).isEmpty();

    ElementChildSummary childWithClassifier =
        new ElementChildSummary(
            "attr-1", "orderId : UUID", "Attribute", List.of(), Optional.of("cls-uuid"));
    JsonObject childWithJson =
        JsonParser.parseString(gson.toJson(childWithClassifier)).getAsJsonObject();
    assertThat(childWithJson.get("classifierId").getAsString()).isEqualTo("cls-uuid");
    assertThat(childWithClassifier.getClassifierId()).contains("cls-uuid");

    ElementChildSummary childWithoutClassifier =
        new ElementChildSummary("attr-2", "name", "Attribute", List.of(), Optional.of(""));
    JsonObject childWithoutJson =
        JsonParser.parseString(gson.toJson(childWithoutClassifier)).getAsJsonObject();
    assertThat(childWithoutJson.has("classifierId")).isFalse();
    assertThat(childWithoutClassifier.getClassifierId()).isEmpty();

    ElementDetailsDto detailsWithClassifier =
        new ElementDetailsDto(
            "m-ll",
            ": EventBus",
            "InteractionLifeLine",
            "pkg-1",
            List.of(),
            List.of(),
            "",
            Optional.empty(),
            false,
            Optional.of("cls-bus"));
    JsonObject detailsWithJson =
        JsonParser.parseString(gson.toJson(detailsWithClassifier)).getAsJsonObject();
    assertThat(detailsWithJson.get("classifierId").getAsString()).isEqualTo("cls-bus");
    assertThat(detailsWithClassifier.getClassifierId()).contains("cls-bus");

    ElementDetailsDto detailsWithoutClassifier =
        new ElementDetailsDto(
            "m-ll",
            "bus : EventBus",
            "InteractionLifeLine",
            "pkg-1",
            List.of(),
            List.of(),
            "",
            Optional.empty(),
            false,
            Optional.of(""));
    JsonObject detailsWithoutJson =
        JsonParser.parseString(gson.toJson(detailsWithoutClassifier)).getAsJsonObject();
    assertThat(detailsWithoutJson.has("classifierId")).isFalse();
    assertThat(detailsWithoutClassifier.getClassifierId()).isEmpty();
  }

  @Test
  void nodeDtoShouldSerializeSubDiagramIdsOnlyWhenNonEmpty() {
    NodeDto withoutSubs =
        new NodeDto(
            "s-1",
            "m-1",
            "Task",
            "Task",
            "BPTask",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty());
    JsonObject withoutJson = JsonParser.parseString(gson.toJson(withoutSubs)).getAsJsonObject();
    assertThat(withoutJson.has("subDiagramIds")).isFalse();
    assertThat(withoutSubs.getSubDiagramIds()).isEmpty();

    List<String> mutableSubs = new ArrayList<>(List.of("sub-1", "sub-2"));
    NodeDto withSubs =
        new NodeDto(
            "s-1",
            "m-1",
            "SubProcess",
            "SubProcess",
            "BPSubProcess",
            "",
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            mutableSubs);
    mutableSubs.add("mutated");

    assertThat(withSubs.getSubDiagramIds()).containsExactly("sub-1", "sub-2");
    JsonObject withJson = JsonParser.parseString(gson.toJson(withSubs)).getAsJsonObject();
    assertThat(withJson.getAsJsonArray("subDiagramIds")).hasSize(2);
    assertThat(withJson.getAsJsonArray("subDiagramIds").get(0).getAsString()).isEqualTo("sub-1");
  }

  @Test
  void modelRelationshipDtoAndDiagramRefDtoShouldSerializeAndOmitEmptyFields() {
    ModelRelationshipDto sparse =
        new ModelRelationshipDto("", "Transit", "", "TRANSIT_TO", "m-2", "", "", List.of());
    JsonObject sparseJson = JsonParser.parseString(gson.toJson(sparse)).getAsJsonObject();
    assertThat(sparseJson.has("id")).isFalse();
    assertThat(sparseJson.get("modelType").getAsString()).isEqualTo("Transit");
    assertThat(sparseJson.has("name")).isFalse();
    assertThat(sparseJson.get("direction").getAsString()).isEqualTo("TRANSIT_TO");
    assertThat(sparseJson.get("otherEndId").getAsString()).isEqualTo("m-2");
    assertThat(sparseJson.has("otherEndName")).isFalse();
    assertThat(sparseJson.has("otherEndModelType")).isFalse();
    assertThat(sparseJson.has("stereotypes")).isFalse();

    ModelRelationshipDto full =
        new ModelRelationshipDto(
            "rel-1",
            "Dependency",
            "uses",
            "OUTGOING",
            "m-target",
            "PaymentGateway",
            "Interface",
            List.of("call"));
    JsonObject fullJson = JsonParser.parseString(gson.toJson(full)).getAsJsonObject();
    assertThat(fullJson.get("id").getAsString()).isEqualTo("rel-1");
    assertThat(fullJson.get("name").getAsString()).isEqualTo("uses");
    assertThat(fullJson.get("otherEndName").getAsString()).isEqualTo("PaymentGateway");
    assertThat(fullJson.get("otherEndModelType").getAsString()).isEqualTo("Interface");
    assertThat(fullJson.getAsJsonArray("stereotypes").get(0).getAsString()).isEqualTo("call");

    DiagramRefDto ref = new DiagramRefDto("d-1", "Orders", "ClassDiagram");
    assertThat(ref).isEqualTo(new DiagramRefDto("d-1", "Orders", "ClassDiagram"));
    JsonObject refJson = JsonParser.parseString(gson.toJson(ref)).getAsJsonObject();
    assertThat(refJson.get("id").getAsString()).isEqualTo("d-1");
    assertThat(refJson.get("name").getAsString()).isEqualTo("Orders");
    assertThat(refJson.get("type").getAsString()).isEqualTo("ClassDiagram");
  }

  @Test
  void elementDetailsDtoShouldSerializeRelationshipsDiagramsAndSubDiagramsOnlyWhenPresent() {
    ElementDetailsDto base =
        new ElementDetailsDto("m-1", "Order", "Class", "pkg-1", List.of(), List.of(), "");
    JsonObject baseJson = JsonParser.parseString(gson.toJson(base)).getAsJsonObject();
    assertThat(baseJson.has("relationships")).isFalse();
    assertThat(baseJson.has("relationshipsTruncated")).isFalse();
    assertThat(baseJson.has("diagrams")).isFalse();
    assertThat(baseJson.has("diagramsTruncated")).isFalse();
    assertThat(baseJson.has("subDiagrams")).isFalse();
    assertThat(baseJson.has("subDiagramsTruncated")).isFalse();

    ElementDetailsDto full =
        new ElementDetailsDto(
            "m-1",
            "Order",
            "Class",
            "pkg-1",
            List.of(),
            List.of(),
            "",
            Optional.empty(),
            false,
            Optional.empty(),
            Optional.of(
                List.of(
                    new ModelRelationshipDto(
                        "rel-1",
                        "Dependency",
                        "uses",
                        "OUTGOING",
                        "m-2",
                        "Repo",
                        "Interface",
                        List.of()))),
            true,
            Optional.of(List.of(new DiagramRefDto("d-1", "Overview", "ClassDiagram"))),
            true,
            Optional.of(List.of(new DiagramRefDto("sub-1", "Order Flow", "ActivityDiagram"))),
            true);
    JsonObject fullJson = JsonParser.parseString(gson.toJson(full)).getAsJsonObject();
    assertThat(fullJson.getAsJsonArray("relationships")).hasSize(1);
    assertThat(fullJson.get("relationshipsTruncated").getAsBoolean()).isTrue();
    assertThat(fullJson.getAsJsonArray("diagrams")).hasSize(1);
    assertThat(fullJson.get("diagramsTruncated").getAsBoolean()).isTrue();
    assertThat(fullJson.getAsJsonArray("subDiagrams")).hasSize(1);
    assertThat(fullJson.get("subDiagramsTruncated").getAsBoolean()).isTrue();
  }
}
