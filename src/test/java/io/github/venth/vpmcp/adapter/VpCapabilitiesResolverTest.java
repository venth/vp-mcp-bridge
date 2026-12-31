package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.VPProductInfo;
import io.github.venth.vpmcp.domain.CapabilitiesDto;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VpCapabilitiesResolverTest {

  private static final List<String> CORE_UML_DIAGRAMS =
      List.of(
          "ActivityDiagram",
          "ClassDiagram",
          "ComponentDiagram",
          "DeploymentDiagram",
          "InteractionDiagram",
          "StateDiagram",
          "UseCaseDiagram");

  private static final List<String> BPMN_DIAGRAMS =
      List.of(
          "ActivityDiagram",
          "BusinessProcessDiagram",
          "ClassDiagram",
          "ComponentDiagram",
          "DeploymentDiagram",
          "InteractionDiagram",
          "StateDiagram",
          "UseCaseDiagram");

  private static final List<String> EXTENDED_DIAGRAMS =
      List.of(
          "ActivityDiagram",
          "BusinessProcessDiagram",
          "ClassDiagram",
          "ComponentDiagram",
          "DeploymentDiagram",
          "InteractionDiagram",
          "RequirementDiagram",
          "StateDiagram",
          "UseCaseDiagram");

  private final VpCapabilitiesResolver resolver = new VpCapabilitiesResolver();

  @ParameterizedTest
  @CsvSource({
    "'Visual Paradigm Community Edition', '', community",
    "'  visual paradigm community  ', '', community",
    "'Visual Paradigm Community Edition (Evaluation)', '', community",
    "'Visual Paradigm Modeler', '', modeler",
    "'Visual Paradigm Modeler Edition', '', modeler",
    "'Visual Paradigm Standard', '', standard",
    "'  VISUAL PARADIGM STANDARD (Trial)  ', '', standard",
    "'Visual Paradigm Professional', '', professional",
    "'Visual Paradigm Professional Evaluation', '', professional",
    "'Visual Paradigm Enterprise', '', enterprise",
    "'  Visual Paradigm Enterprise Evaluation  ', '', enterprise",
    "'Visual Paradigm Trial', '', enterprise",
    "'Visual Paradigm Evaluation', '', enterprise",
    "'Visual Paradigm', 'VP Enterprise', enterprise",
    "'Visual Paradigm', 'VP Standard', standard",
    "'Visual Paradigm', 'VP Modeler', modeler",
    "'Visual Paradigm', 'VP Community', community",
    "'Visual Paradigm', '', unknown",
    "'', '', unknown",
    "'   ', '   ', unknown",
    "'Visual Paradigm Viewer', 'VP Viewer', unknown"
  })
  void shouldResolveEditionTierAcrossVariants(
      String productName, String shortName, String expectedTier) {
    CapabilitiesDto capabilities = resolver.resolveFromNames(productName, shortName);

    assertThat(capabilities.getEditionTier()).isEqualTo(expectedTier);
    assertThat(capabilities.getResolutionSource()).isEqualTo("product_info");
    assertThat(capabilities.getDiagramTypes()).doesNotContain("DTBDecisionTableEditorDiagram");
    assertThat(capabilities.getExportFormats()).doesNotContain("xmi");

    if ("community".equals(expectedTier) || "unknown".equals(expectedTier)) {
      assertThat(capabilities.getDiagramTypes()).containsExactlyElementsOf(CORE_UML_DIAGRAMS);
      assertThat(capabilities.getExportFormats()).containsExactly("png", "svg");
    } else if ("modeler".equals(expectedTier)) {
      assertThat(capabilities.getDiagramTypes()).containsExactlyElementsOf(BPMN_DIAGRAMS);
      assertThat(capabilities.getExportFormats()).containsExactly("bpmn_xml", "png", "svg");
    } else {
      assertThat(capabilities.getDiagramTypes()).containsExactlyElementsOf(EXTENDED_DIAGRAMS);
      assertThat(capabilities.getExportFormats()).containsExactly("bpmn_xml", "png", "svg");
    }
  }

  @Test
  void shouldFallbackConservativelyOnNullMetadataOrThrowingSuppliers() {
    CapabilitiesDto fromNullMeta = resolver.resolve((VpProductMetadata) null);
    assertThat(fromNullMeta.getEditionTier()).isEqualTo("unknown");
    assertThat(fromNullMeta.getDiagramTypes()).containsExactlyElementsOf(CORE_UML_DIAGRAMS);
    assertThat(fromNullMeta.getExportFormats()).containsExactly("png", "svg");
    assertThat(fromNullMeta.getResolutionSource()).isEqualTo("product_info");

    CapabilitiesDto fromNullInfo = resolver.resolve((VPProductInfo) null);
    assertThat(fromNullInfo).isEqualTo(fromNullMeta);

    VpProductMetadata throwingMeta =
        new VpProductMetadata(
            () -> {
              throw new IllegalStateException("no edition");
            },
            () -> {
              throw new IllegalStateException("no shortName");
            },
            () -> "18.1",
            () -> "20260914");
    assertThat(resolver.resolve(throwingMeta)).isEqualTo(fromNullMeta);
  }

  @Test
  void shouldResolveFromVpProductInfoWithoutCallingToString() {
    AtomicBoolean toStringCalled = new AtomicBoolean(false);
    VPProductInfo productInfo =
        (VPProductInfo)
            Proxy.newProxyInstance(
                VPProductInfo.class.getClassLoader(),
                new Class<?>[] {VPProductInfo.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getName":
                      return "Visual Paradigm Enterprise";
                    case "getShortName":
                      return "Visual Paradigm Enterprise";
                    case "getVersion":
                      return "18.1";
                    case "getBuildNumber":
                      return "20260914";
                    case "toString":
                      toStringCalled.set(true);
                      return "OBFUSCATED@1234";
                    default:
                      throw new UnsupportedOperationException(method.getName());
                  }
                });

    CapabilitiesDto capabilities = resolver.resolve(productInfo);

    assertThat(toStringCalled.get()).isFalse();
    assertThat(capabilities.getEditionTier()).isEqualTo("enterprise");
    assertThat(capabilities.getDiagramTypes()).containsExactlyElementsOf(EXTENDED_DIAGRAMS);
    assertThat(capabilities.getExportFormats()).containsExactly("bpmn_xml", "png", "svg");
  }
}
