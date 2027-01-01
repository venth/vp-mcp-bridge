package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ModelConvertionManager;
import com.vp.plugin.diagram.IBusinessProcessDiagramUIModel;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.BpmnXmlExportDto;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpPayloadTooLargeException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Pure pass-through BPMN 2.0 XML exporter delegating directly to Visual Paradigm's {@link
 * ModelConvertionManager#exportBPMN(java.io.File, boolean, IBusinessProcessDiagramUIModel[])}.
 *
 * <p>Always writes to a unique temporary file and cleans it up in a {@code finally} block. Never
 * rewrites or post-processes the exported XML payload.
 */
final class BpmnXmlExportService {

  static final long DEFAULT_MAX_EXPORT_XML_BYTES = 10L * 1024L * 1024L;

  private static final BpmnXmlExportService DEFAULT_INSTANCE =
      new BpmnXmlExportService(new TextSanitizer(), DEFAULT_MAX_EXPORT_XML_BYTES);

  private final TextSanitizer textSanitizer;
  private final long maxExportXmlBytes;

  BpmnXmlExportService(TextSanitizer textSanitizer) {
    this(textSanitizer, DEFAULT_MAX_EXPORT_XML_BYTES);
  }

  BpmnXmlExportService(TextSanitizer textSanitizer, long maxExportXmlBytes) {
    if (maxExportXmlBytes <= 0L) {
      throw new IllegalArgumentException("maxExportXmlBytes must be positive");
    }
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
    this.maxExportXmlBytes = maxExportXmlBytes;
  }

  static Optional<BpmnXmlExportDto> export(
      IProject project,
      Supplier<ModelConvertionManager> managerSupplier,
      String diagramId,
      boolean includeVpExtensions) {
    return DEFAULT_INSTANCE.exportBpmnXml(
        project,
        managerSupplier != null ? managerSupplier.get() : null,
        diagramId,
        includeVpExtensions);
  }

  Optional<BpmnXmlExportDto> exportBpmnXml(
      IProject project,
      ModelConvertionManager modelConvertionManager,
      String diagramId,
      boolean includeVpExtensions) {
    if (!IdValidator.isValid(diagramId)) {
      throw new VpValidationException("Invalid diagramId");
    }
    if (project == null) {
      return Optional.empty();
    }
    IDiagramUIModel diagram = project.getDiagramById(diagramId);
    if (diagram == null) {
      return Optional.empty();
    }
    String safeDiagramId = sanitizePlain(diagram.getId());
    if (safeDiagramId.isEmpty()) {
      safeDiagramId = diagramId;
    }
    if (!(diagram instanceof IBusinessProcessDiagramUIModel)) {
      String actualType = sanitizePlain(diagram.getType());
      String typeLabel = actualType.isEmpty() ? "unknown" : actualType;
      throw new VpUnsupportedFeatureException(
          "Diagram '"
              + safeDiagramId
              + "' has diagramType '"
              + typeLabel
              + "'; BPMN XML export applies only to BusinessProcessDiagram");
    }
    if (modelConvertionManager == null) {
      throw new IllegalStateException("Visual Paradigm ModelConvertionManager is unavailable");
    }

    IBusinessProcessDiagramUIModel bpmnDiagram = (IBusinessProcessDiagramUIModel) diagram;
    Path tempFile = null;
    try {
      tempFile = Files.createTempFile("vp-mcp-bpmn-", ".bpmn");
      try {
        modelConvertionManager.exportBPMN(
            tempFile.toFile(),
            includeVpExtensions,
            new IBusinessProcessDiagramUIModel[] {bpmnDiagram});
      } catch (VpUnsupportedFeatureException e) {
        throw e;
      } catch (UnsupportedOperationException e) {
        String detail = sanitizePlain(e.getMessage());
        String suffix = detail.isEmpty() ? "" : ": " + detail;
        throw new VpUnsupportedFeatureException(
            "BPMN 2.0 XML export is not supported by the active Visual Paradigm edition"
                + suffix
                + ". Check GET /health capabilities to verify supported export formats.",
            e);
      }

      long fileSize = Files.size(tempFile);
      if (fileSize == 0L) {
        throw new IllegalStateException(
            "Visual Paradigm produced an empty BPMN XML export for diagram " + safeDiagramId);
      }
      if (fileSize > maxExportXmlBytes) {
        throw new VpPayloadTooLargeException(
            "Exported BPMN XML exceeds maximum allowed size of "
                + maxExportXmlBytes
                + " bytes (got "
                + fileSize
                + " bytes)");
      }
      String rawXml = Files.readString(tempFile, StandardCharsets.UTF_8);
      return Optional.of(BpmnXmlExportDto.of(safeDiagramId, includeVpExtensions, rawXml));
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to export BPMN XML for diagram " + safeDiagramId, e);
    } finally {
      if (tempFile != null) {
        try {
          Files.deleteIfExists(tempFile);
        } catch (IOException ignored) {
          // Best-effort temp file cleanup
        }
      }
    }
  }

  private String sanitizePlain(String raw) {
    return textSanitizer.sanitize(raw == null ? "" : raw, false);
  }
}
