package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.ModelConvertionManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IBusinessProcessDiagramUIModel;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.BpmnXmlExportDto;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpPayloadTooLargeException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class BpmnXmlExportServiceTest {

  private final TextSanitizer sanitizer = new TextSanitizer();

  @Test
  void exportsRawUnmodifiedUtf8XmlAndCleansUpTempFile() throws Exception {
    IBusinessProcessDiagramUIModel bpmnDiag = bpmnDiagram("diag-bpmn-1");
    IProject project = projectWithDiagrams(Map.of("diag-bpmn-1", bpmnDiag));

    String rawXml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<definitions xmlns=\"http://www.omg.org/spec/BPMN/20100501/MODEL\">\n"
            + "  <collaboration id=\"c1\"><participant id=\"p1\" name=\"Customer\"/></collaboration>\n"
            + "  <!-- preserve exact whitespace & comments -->\n"
            + "</definitions>\n";

    AtomicReference<Path> seenTempFile = new AtomicReference<>();
    AtomicBoolean seenIncludeExt = new AtomicBoolean(true);
    AtomicReference<IBusinessProcessDiagramUIModel[]> seenDiagrams = new AtomicReference<>();

    ModelConvertionManager manager =
        conversionManager(
            (file, includeExt, diagrams) -> {
              seenTempFile.set(file.toPath());
              seenIncludeExt.set(includeExt);
              seenDiagrams.set(diagrams);
              Files.writeString(file.toPath(), rawXml, StandardCharsets.UTF_8);
            });

    BpmnXmlExportService service = new BpmnXmlExportService(sanitizer);
    Optional<BpmnXmlExportDto> result =
        service.exportBpmnXml(project, manager, "diag-bpmn-1", false);

    assertThat(result).isPresent();
    BpmnXmlExportDto dto = result.get();
    assertThat(dto.getDiagramId()).isEqualTo("diag-bpmn-1");
    assertThat(dto.getFormat()).isEqualTo("bpmn_xml");
    assertThat(dto.getMimeType()).isEqualTo("application/xml");
    assertThat(dto.isIncludeVpExtensions()).isFalse();
    assertThat(dto.getXml()).isEqualTo(rawXml);
    assertThat(seenIncludeExt.get()).isFalse();
    assertThat(seenDiagrams.get()).containsExactly(bpmnDiag);
    assertThat(seenTempFile.get()).isNotNull();
    assertThat(seenTempFile.get().getFileName().toString()).startsWith("vp-mcp-bpmn-");
    assertThat(seenTempFile.get().getFileName().toString()).endsWith(".bpmn");
    assertThat(Files.exists(seenTempFile.get())).isFalse();
  }

  @Test
  void delegatesThroughVpApiGatewayAndForwardsIncludeVpExtensionsTrue() {
    IBusinessProcessDiagramUIModel bpmnDiag = bpmnDiagram("diag-bpmn-ext");
    IProject project = projectWithDiagrams(Map.of("diag-bpmn-ext", bpmnDiag));
    ProjectManager projectManager = projectManagerOf(project);

    AtomicBoolean seenIncludeExt = new AtomicBoolean(false);
    ModelConvertionManager manager =
        conversionManager(
            (file, includeExt, diagrams) -> {
              seenIncludeExt.set(includeExt);
              Files.writeString(
                  file.toPath(), "<definitions xmlns:vp=\"http://vp\"/>", StandardCharsets.UTF_8);
            });

    VpApiGateway gateway =
        new VpApiGateway(
            new EdtExecutor(), () -> projectManager, () -> null, () -> manager, sanitizer);

    Optional<BpmnXmlExportDto> result = gateway.exportBpmnXml("diag-bpmn-ext", true);
    assertThat(result).isPresent();
    assertThat(seenIncludeExt.get()).isTrue();
    assertThat(result.get().isIncludeVpExtensions()).isTrue();
    assertThat(result.get().getXml()).isEqualTo("<definitions xmlns:vp=\"http://vp\"/>");
  }

  @Test
  void rejectsInvalidDiagramIdWithValidationException() {
    BpmnXmlExportService service = new BpmnXmlExportService(sanitizer);
    assertThatThrownBy(() -> service.exportBpmnXml(null, null, "../bad", false))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(() -> service.exportBpmnXml(null, null, "   ", false))
        .isInstanceOf(VpValidationException.class);
  }

  @Test
  void returnsEmptyWhenProjectOrDiagramMissing() {
    BpmnXmlExportService service = new BpmnXmlExportService(sanitizer);
    assertThat(service.exportBpmnXml(null, null, "diag-1", false)).isEmpty();

    IProject project = projectWithDiagrams(Map.of());
    ModelConvertionManager manager = conversionManager((f, ext, diags) -> {});
    assertThat(service.exportBpmnXml(project, manager, "missing", false)).isEmpty();
  }

  @Test
  void rejectsNonBpmnDiagramWithUnsupportedFeatureExceptionIncludingActualType() {
    IDiagramUIModel classDiag = genericDiagram("diag-class-1", "ClassDiagram");
    IProject project = projectWithDiagrams(Map.of("diag-class-1", classDiag));
    ModelConvertionManager manager = conversionManager((f, ext, diags) -> {});

    BpmnXmlExportService service = new BpmnXmlExportService(sanitizer);
    assertThatThrownBy(() -> service.exportBpmnXml(project, manager, "diag-class-1", false))
        .isInstanceOf(VpUnsupportedFeatureException.class)
        .hasMessageContaining("ClassDiagram")
        .hasMessageContaining("BusinessProcessDiagram");
  }

  @Test
  void translatesVpUnsupportedOperationExceptionToActionable422AndDeletesTempFile() {
    IBusinessProcessDiagramUIModel bpmnDiag = bpmnDiagram("diag-bpmn-ce");
    IProject project = projectWithDiagrams(Map.of("diag-bpmn-ce", bpmnDiag));
    AtomicReference<Path> seenTempFile = new AtomicReference<>();

    ModelConvertionManager manager =
        conversionManager(
            (file, includeExt, diagrams) -> {
              seenTempFile.set(file.toPath());
              throw new UnsupportedOperationException("BPMN export not available in Community");
            });

    BpmnXmlExportService service = new BpmnXmlExportService(sanitizer);
    assertThatThrownBy(() -> service.exportBpmnXml(project, manager, "diag-bpmn-ce", false))
        .isInstanceOf(VpUnsupportedFeatureException.class)
        .hasMessageContaining("GET /health")
        .hasMessageContaining("capabilities");
    assertThat(seenTempFile.get()).isNotNull();
    assertThat(Files.exists(seenTempFile.get())).isFalse();
  }

  @Test
  void rejectsEmptyExportOversizedPayloadAndMissingManagerWithTempCleanup() {
    IBusinessProcessDiagramUIModel bpmnDiag = bpmnDiagram("diag-bpmn-sz");
    IProject project = projectWithDiagrams(Map.of("diag-bpmn-sz", bpmnDiag));

    // Empty export
    ModelConvertionManager emptyMgr = conversionManager((file, includeExt, diagrams) -> {});
    assertThatThrownBy(
            () ->
                new BpmnXmlExportService(sanitizer)
                    .exportBpmnXml(project, emptyMgr, "diag-bpmn-sz", false))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("empty");

    // Oversized export
    AtomicReference<Path> bigTemp = new AtomicReference<>();
    ModelConvertionManager bigMgr =
        conversionManager(
            (file, includeExt, diagrams) -> {
              bigTemp.set(file.toPath());
              Files.writeString(file.toPath(), "<definitions>1234567890</definitions>");
            });

    assertThatThrownBy(
            () ->
                new BpmnXmlExportService(sanitizer, 10L)
                    .exportBpmnXml(project, bigMgr, "diag-bpmn-sz", false))
        .isInstanceOf(VpPayloadTooLargeException.class);
    assertThat(bigTemp.get()).isNotNull();
    assertThat(Files.exists(bigTemp.get())).isFalse();

    // Missing manager
    assertThatThrownBy(
            () ->
                new BpmnXmlExportService(sanitizer)
                    .exportBpmnXml(project, null, "diag-bpmn-sz", false))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ModelConvertionManager");
  }

  @FunctionalInterface
  private interface ExportBpmnCallback {
    void export(File file, boolean includeVpExtensions, IBusinessProcessDiagramUIModel[] diagrams)
        throws Exception;
  }

  private static IBusinessProcessDiagramUIModel bpmnDiagram(String id) {
    return (IBusinessProcessDiagramUIModel)
        Proxy.newProxyInstance(
            IBusinessProcessDiagramUIModel.class.getClassLoader(),
            new Class<?>[] {IBusinessProcessDiagramUIModel.class},
            (proxy, method, args) -> {
              if ("getId".equals(method.getName())) {
                return id;
              }
              if ("getType".equals(method.getName())) {
                return "BusinessProcessDiagram";
              }
              if ("equals".equals(method.getName())) {
                return proxy == args[0];
              }
              if ("hashCode".equals(method.getName())) {
                return System.identityHashCode(proxy);
              }
              return defaultValue(method.getReturnType());
            });
  }

  private static IDiagramUIModel genericDiagram(String id, String type) {
    return (IDiagramUIModel)
        Proxy.newProxyInstance(
            IDiagramUIModel.class.getClassLoader(),
            new Class<?>[] {IDiagramUIModel.class},
            (proxy, method, args) -> {
              if ("getId".equals(method.getName())) {
                return id;
              }
              if ("getType".equals(method.getName())) {
                return type;
              }
              return defaultValue(method.getReturnType());
            });
  }

  private static IProject projectWithDiagrams(Map<String, IDiagramUIModel> diagrams) {
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              if ("getDiagramById".equals(method.getName()) && args != null && args.length == 1) {
                return diagrams.get(args[0]);
              }
              return defaultValue(method.getReturnType());
            });
  }

  private static ProjectManager projectManagerOf(IProject project) {
    return (ProjectManager)
        Proxy.newProxyInstance(
            ProjectManager.class.getClassLoader(),
            new Class<?>[] {ProjectManager.class},
            (proxy, method, args) -> {
              if ("getProject".equals(method.getName())) {
                return project;
              }
              return defaultValue(method.getReturnType());
            });
  }

  private static ModelConvertionManager conversionManager(ExportBpmnCallback callback) {
    return (ModelConvertionManager)
        Proxy.newProxyInstance(
            ModelConvertionManager.class.getClassLoader(),
            new Class<?>[] {ModelConvertionManager.class},
            (proxy, method, args) -> {
              if ("exportBPMN".equals(method.getName()) && args != null && args.length == 3) {
                callback.export(
                    (File) args[0], (Boolean) args[1], (IBusinessProcessDiagramUIModel[]) args[2]);
                return null;
              }
              return defaultValue(method.getReturnType());
            });
  }

  private static Object defaultValue(Class<?> returnType) {
    if (returnType == boolean.class) {
      return false;
    }
    if (returnType == int.class) {
      return 0;
    }
    if (returnType == long.class) {
      return 0L;
    }
    if (returnType == double.class) {
      return 0.0;
    }
    return null;
  }
}
