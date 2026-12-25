package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Modifier;
import org.junit.jupiter.api.Test;

class DiagramLifecycleDtosTest {

  private final Gson gson = new Gson();

  @Test
  void allDiagramLifecycleClassesShouldBeFinal() {
    assertThat(Modifier.isFinal(CreateDiagramRequest.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(LinkSubdiagramRequest.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(SubdiagramLinkDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(UpdateDiagramElementRequest.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(LayoutDiagramRequest.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(DiagramLayoutResultDto.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(ExportDiagramImageRequest.class.getModifiers())).isTrue();
    assertThat(Modifier.isFinal(DiagramImageExportDto.class.getModifiers())).isTrue();
  }

  @Test
  void createDiagramRequestShouldNormalizeAliasesValidateSupportedTypesAndSupportEquality() {
    assertThat(CreateDiagramRequest.SUPPORTED_DIAGRAM_TYPES)
        .containsExactly(
            "ClassDiagram",
            "InteractionDiagram",
            "UseCaseDiagram",
            "ComponentDiagram",
            "ActivityDiagram",
            "StateDiagram",
            "DeploymentDiagram",
            "PackageDiagram",
            "CompositeStructureDiagram",
            "CommunicationDiagram",
            "TimingDiagram",
            "BusinessProcessDiagram",
            "ERDiagram",
            "RequirementDiagram");

    assertThat(CreateDiagramRequest.normalizeDiagramType("BPMNDiagram"))
        .isEqualTo("BusinessProcessDiagram");
    assertThat(CreateDiagramRequest.normalizeDiagramType("SequenceDiagram"))
        .isEqualTo("InteractionDiagram");
    assertThat(CreateDiagramRequest.normalizeDiagramType("  ClassDiagram  "))
        .isEqualTo("ClassDiagram");
    assertThat(CreateDiagramRequest.normalizeDiagramType(null)).isNull();

    assertThat(CreateDiagramRequest.isSupportedDiagramType("ClassDiagram")).isTrue();
    assertThat(CreateDiagramRequest.isSupportedDiagramType("BPMNDiagram")).isTrue();
    assertThat(CreateDiagramRequest.isSupportedDiagramType("SequenceDiagram")).isTrue();
    assertThat(CreateDiagramRequest.isSupportedDiagramType("UnknownDiagram")).isFalse();
    assertThat(CreateDiagramRequest.isSupportedDiagramType("")).isFalse();
    assertThat(CreateDiagramRequest.isSupportedDiagramType(null)).isFalse();

    CreateDiagramRequest request =
        new CreateDiagramRequest("ClassDiagram", "Domain Model", "Core entities");
    CreateDiagramRequest same =
        new CreateDiagramRequest("ClassDiagram", "Domain Model", "Core entities");
    CreateDiagramRequest withoutDoc =
        new CreateDiagramRequest("ClassDiagram", "Domain Model", null);

    assertThat(request.getDiagramType()).isEqualTo("ClassDiagram");
    assertThat(request.getName()).isEqualTo("Domain Model");
    assertThat(request.getDocumentation()).isEqualTo("Core entities");
    assertThat(withoutDoc.getDocumentation()).isNull();
    assertThat(request).isEqualTo(same);
    assertThat(request.hashCode()).isEqualTo(same.hashCode());
    assertThat(request).isNotEqualTo(withoutDoc);
    assertThat(request.toString())
        .contains("ClassDiagram")
        .contains("Domain Model")
        .contains("Core entities");
  }

  @Test
  void linkSubdiagramRequestAndDtoShouldValidateAndSerializeWithExpectedJsonFields() {
    LinkSubdiagramRequest req = new LinkSubdiagramRequest("diag-2");
    assertThat(req.getDiagramId()).isEqualTo("diag-2");
    assertThat(req).isEqualTo(new LinkSubdiagramRequest("diag-2"));
    assertThat(req.hashCode()).isEqualTo(new LinkSubdiagramRequest("diag-2").hashCode());
    assertThat(req.toString()).contains("diag-2");

    SubdiagramLinkDto dto =
        new SubdiagramLinkDto(
            "elem-1", "diag-2", "Order Subprocess", "BusinessProcessDiagram", true);
    SubdiagramLinkDto same =
        new SubdiagramLinkDto(
            "elem-1", "diag-2", "Order Subprocess", "BusinessProcessDiagram", true);

    assertThat(dto.getElementId()).isEqualTo("elem-1");
    assertThat(dto.getDiagramId()).isEqualTo("diag-2");
    assertThat(dto.getDiagramName()).isEqualTo("Order Subprocess");
    assertThat(dto.getDiagramType()).isEqualTo("BusinessProcessDiagram");
    assertThat(dto.isAlreadyLinked()).isTrue();
    assertThat(dto).isEqualTo(same);
    assertThat(dto.hashCode()).isEqualTo(same.hashCode());
    assertThat(dto.toString()).contains("elem-1").contains("diag-2").contains("alreadyLinked=true");

    JsonObject json = JsonParser.parseString(gson.toJson(dto)).getAsJsonObject();
    assertThat(json.get("elementId").getAsString()).isEqualTo("elem-1");
    assertThat(json.get("diagramId").getAsString()).isEqualTo("diag-2");
    assertThat(json.get("diagramName").getAsString()).isEqualTo("Order Subprocess");
    assertThat(json.get("diagramType").getAsString()).isEqualTo("BusinessProcessDiagram");
    assertThat(json.get("alreadyLinked").getAsBoolean()).isTrue();

    assertThatThrownBy(() -> new SubdiagramLinkDto(null, "d", "n", "t", false))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new SubdiagramLinkDto("e", null, "n", "t", false))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new SubdiagramLinkDto("e", "d", null, "t", false))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new SubdiagramLinkDto("e", "d", "n", null, false))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void updateDiagramElementRequestShouldHandleThreeStateParentingAndMutations() {
    UpdateDiagramElementRequest noOp =
        UpdateDiagramElementRequest.boundsOnly(null, null, null, null);
    assertThat(noOp.hasAnyMutation()).isFalse();
    assertThat(noOp.isParentChangeRequested()).isFalse();
    assertThat(noOp.isDetachToRoot()).isFalse();
    assertThat(noOp.getParentDiagramElementId()).isNull();

    // Even if a caller passes a parentId when parentChangeRequested is false, it is ignored.
    UpdateDiagramElementRequest unchangedParent =
        new UpdateDiagramElementRequest(10, 20, null, null, false, "pkg-shape-1");
    assertThat(unchangedParent.hasAnyMutation()).isTrue();
    assertThat(unchangedParent.isParentChangeRequested()).isFalse();
    assertThat(unchangedParent.isDetachToRoot()).isFalse();
    assertThat(unchangedParent.getParentDiagramElementId()).isNull();
    assertThat(unchangedParent.getX()).isEqualTo(10);
    assertThat(unchangedParent.getY()).isEqualTo(20);

    UpdateDiagramElementRequest attach =
        UpdateDiagramElementRequest.attachToParent(null, null, 200, 120, "pkg-shape-1");
    assertThat(attach.hasAnyMutation()).isTrue();
    assertThat(attach.isParentChangeRequested()).isTrue();
    assertThat(attach.isDetachToRoot()).isFalse();
    assertThat(attach.getParentDiagramElementId()).isEqualTo("pkg-shape-1");
    assertThat(attach.getWidth()).isEqualTo(200);
    assertThat(attach.getHeight()).isEqualTo(120);

    UpdateDiagramElementRequest detachNull =
        UpdateDiagramElementRequest.detachToRoot(null, null, null, null);
    UpdateDiagramElementRequest detachEmpty =
        new UpdateDiagramElementRequest(null, null, null, null, true, "");
    assertThat(detachNull.hasAnyMutation()).isTrue();
    assertThat(detachNull.isParentChangeRequested()).isTrue();
    assertThat(detachNull.isDetachToRoot()).isTrue();
    assertThat(detachNull.getParentDiagramElementId()).isNull();
    assertThat(detachEmpty.isDetachToRoot()).isTrue();
    assertThat(detachEmpty.getParentDiagramElementId()).isNull();
    assertThat(detachNull).isEqualTo(detachEmpty);
    assertThat(detachNull.hashCode()).isEqualTo(detachEmpty.hashCode());
    assertThat(attach.toString()).contains("pkg-shape-1").contains("parentChangeRequested=true");
  }

  @Test
  void layoutDiagramRequestAndResultDtoShouldNormalizeValidateAndSerialize() {
    assertThat(LayoutDiagramRequest.SUPPORTED_LAYOUT_TYPES)
        .containsExactly(
            "auto",
            "hierarchical",
            "orthogonal",
            "organic",
            "circular",
            "tree",
            "compact",
            "balloon_tree",
            "compact_tree",
            "directed_tree",
            "hv_tree",
            "smart_organic");
    assertThat(LayoutDiagramRequest.SUPPORTED_ORIENTATIONS)
        .containsExactly("top_to_bottom", "left_to_right", "bottom_to_top", "right_to_left");

    LayoutDiagramRequest defaultReq = new LayoutDiagramRequest(null, null);
    assertThat(defaultReq.getLayoutType()).isEqualTo("auto");
    assertThat(defaultReq.getOrientation()).isNull();

    LayoutDiagramRequest blankReq = new LayoutDiagramRequest("   ", "  ");
    assertThat(blankReq).isEqualTo(defaultReq);
    assertThat(blankReq.hashCode()).isEqualTo(defaultReq.hashCode());

    LayoutDiagramRequest normalizedReq =
        new LayoutDiagramRequest(" HIERARCHICAL ", " LEFT_TO_RIGHT ");
    assertThat(normalizedReq.getLayoutType()).isEqualTo("hierarchical");
    assertThat(normalizedReq.getOrientation()).isEqualTo("left_to_right");
    assertThat(LayoutDiagramRequest.isSupportedLayoutType(normalizedReq.getLayoutType())).isTrue();
    assertThat(LayoutDiagramRequest.isSupportedOrientation(normalizedReq.getOrientation()))
        .isTrue();
    assertThat(LayoutDiagramRequest.isSupportedLayoutType("bogus")).isFalse();
    assertThat(LayoutDiagramRequest.isSupportedOrientation("diagonal")).isFalse();
    assertThat(LayoutDiagramRequest.isSupportedOrientation(null)).isFalse();
    assertThat(normalizedReq.toString()).contains("hierarchical").contains("left_to_right");

    DiagramLayoutResultDto withOrientation =
        new DiagramLayoutResultDto("diag-1", "hierarchical", "left_to_right", 14);
    JsonObject jsonWithOrientation =
        JsonParser.parseString(gson.toJson(withOrientation)).getAsJsonObject();
    assertThat(jsonWithOrientation.get("diagramId").getAsString()).isEqualTo("diag-1");
    assertThat(jsonWithOrientation.get("layoutType").getAsString()).isEqualTo("hierarchical");
    assertThat(jsonWithOrientation.get("orientation").getAsString()).isEqualTo("left_to_right");
    assertThat(jsonWithOrientation.get("elementCount").getAsInt()).isEqualTo(14);

    DiagramLayoutResultDto withoutOrientation =
        new DiagramLayoutResultDto("diag-1", "auto", null, 0);
    JsonObject jsonWithoutOrientation =
        JsonParser.parseString(gson.toJson(withoutOrientation)).getAsJsonObject();
    assertThat(jsonWithoutOrientation.has("orientation")).isFalse();
    assertThat(jsonWithoutOrientation.get("elementCount").getAsInt()).isEqualTo(0);

    assertThat(withOrientation)
        .isEqualTo(new DiagramLayoutResultDto("diag-1", "hierarchical", "left_to_right", 14));
    assertThat(withOrientation.hashCode())
        .isEqualTo(
            new DiagramLayoutResultDto("diag-1", "hierarchical", "left_to_right", 14).hashCode());
    assertThat(withOrientation.toString()).contains("diag-1").contains("elementCount=14");

    assertThatThrownBy(() -> new DiagramLayoutResultDto(null, "auto", null, 1))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new DiagramLayoutResultDto("diag-1", null, null, 1))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new DiagramLayoutResultDto("diag-1", "auto", null, -1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void exportDiagramImageRequestAndDtoShouldNormalizeValidateAndSerialize() {
    ExportDiagramImageRequest defaultReq = new ExportDiagramImageRequest(null, null);
    assertThat(defaultReq.getFormat()).isEqualTo("png");
    assertThat(defaultReq.getScale()).isNull();
    assertThat(defaultReq.getEffectiveScale()).isEqualTo(1.0);

    ExportDiagramImageRequest svgReq = new ExportDiagramImageRequest(" SVG ", 2.0);
    assertThat(svgReq.getFormat()).isEqualTo("svg");
    assertThat(svgReq.getScale()).isEqualTo(2.0);
    assertThat(svgReq.getEffectiveScale()).isEqualTo(2.0);
    assertThat(svgReq).isEqualTo(new ExportDiagramImageRequest("svg", 2.0));
    assertThat(svgReq.hashCode()).isEqualTo(new ExportDiagramImageRequest("svg", 2.0).hashCode());
    assertThat(svgReq.toString()).contains("svg").contains("2.0");

    assertThat(ExportDiagramImageRequest.isSupportedFormat("png")).isTrue();
    assertThat(ExportDiagramImageRequest.isSupportedFormat("SVG")).isTrue();
    assertThat(ExportDiagramImageRequest.isSupportedFormat(null)).isTrue();
    assertThat(ExportDiagramImageRequest.isSupportedFormat("jpeg")).isFalse();

    assertThat(ExportDiagramImageRequest.isValidScale(0.25)).isTrue();
    assertThat(ExportDiagramImageRequest.isValidScale(1.0)).isTrue();
    assertThat(ExportDiagramImageRequest.isValidScale(4.0)).isTrue();
    assertThat(ExportDiagramImageRequest.isValidScale(0.24)).isFalse();
    assertThat(ExportDiagramImageRequest.isValidScale(4.01)).isFalse();
    assertThat(ExportDiagramImageRequest.isValidScale(Double.NaN)).isFalse();
    assertThat(ExportDiagramImageRequest.isValidScale(Double.POSITIVE_INFINITY)).isFalse();

    DiagramImageExportDto pngDto = DiagramImageExportDto.png("diag-1", 800, 600, "iVBORw0KGgo=");
    JsonObject pngJson = JsonParser.parseString(gson.toJson(pngDto)).getAsJsonObject();
    assertThat(pngJson.get("diagramId").getAsString()).isEqualTo("diag-1");
    assertThat(pngJson.get("format").getAsString()).isEqualTo("png");
    assertThat(pngJson.get("mimeType").getAsString()).isEqualTo("image/png");
    assertThat(pngJson.get("width").getAsInt()).isEqualTo(800);
    assertThat(pngJson.get("height").getAsInt()).isEqualTo(600);
    assertThat(pngJson.get("dataBase64").getAsString()).isEqualTo("iVBORw0KGgo=");
    assertThat(pngJson.has("svg")).isFalse();

    DiagramImageExportDto svgDto = DiagramImageExportDto.svg("diag-2", null, null, "<svg/>");
    JsonObject svgJson = JsonParser.parseString(gson.toJson(svgDto)).getAsJsonObject();
    assertThat(svgJson.get("diagramId").getAsString()).isEqualTo("diag-2");
    assertThat(svgJson.get("format").getAsString()).isEqualTo("svg");
    assertThat(svgJson.get("mimeType").getAsString()).isEqualTo("image/svg+xml");
    assertThat(svgJson.has("width")).isFalse();
    assertThat(svgJson.has("height")).isFalse();
    assertThat(svgJson.has("dataBase64")).isFalse();
    assertThat(svgJson.get("svg").getAsString()).isEqualTo("<svg/>");

    assertThat(pngDto).isEqualTo(DiagramImageExportDto.png("diag-1", 800, 600, "iVBORw0KGgo="));
    assertThat(pngDto.hashCode())
        .isEqualTo(DiagramImageExportDto.png("diag-1", 800, 600, "iVBORw0KGgo=").hashCode());
    assertThat(pngDto.toString()).contains("diag-1").contains("image/png").contains("12 chars");

    assertThatThrownBy(() -> DiagramImageExportDto.png("diag-1", 10, 10, null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> DiagramImageExportDto.svg("diag-1", 10, 10, null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new DiagramImageExportDto(null, "png", "image/png", 1, 1, "a", null))
        .isInstanceOf(NullPointerException.class);
  }
}
