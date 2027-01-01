package io.github.venth.vpmcp.domain;

import java.util.Objects;

/**
 * Read-only BPMN 2.0 XML export payload returned by {@code GET /diagrams/{id}/bpmn-xml}. Contains
 * the exact, unmodified UTF-8 XML emitted by Visual Paradigm's {@code exportBPMN} API.
 */
public final class BpmnXmlExportDto {

  public static final String FORMAT_BPMN_XML = "bpmn_xml";
  public static final String MIME_XML = "application/xml";

  private final String diagramId;
  private final String format;
  private final String mimeType;
  private final boolean includeVpExtensions;
  private final String xml;

  public BpmnXmlExportDto(
      String diagramId, String format, String mimeType, boolean includeVpExtensions, String xml) {
    this.diagramId = Objects.requireNonNull(diagramId, "diagramId must not be null");
    this.format = Objects.requireNonNull(format, "format must not be null");
    this.mimeType = Objects.requireNonNull(mimeType, "mimeType must not be null");
    this.includeVpExtensions = includeVpExtensions;
    this.xml = Objects.requireNonNull(xml, "xml must not be null");
  }

  public static BpmnXmlExportDto of(String diagramId, boolean includeVpExtensions, String xml) {
    return new BpmnXmlExportDto(diagramId, FORMAT_BPMN_XML, MIME_XML, includeVpExtensions, xml);
  }

  public String getDiagramId() {
    return diagramId;
  }

  public String getFormat() {
    return format;
  }

  public String getMimeType() {
    return mimeType;
  }

  public boolean isIncludeVpExtensions() {
    return includeVpExtensions;
  }

  public String getXml() {
    return xml;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof BpmnXmlExportDto)) {
      return false;
    }
    BpmnXmlExportDto that = (BpmnXmlExportDto) o;
    return includeVpExtensions == that.includeVpExtensions
        && diagramId.equals(that.diagramId)
        && format.equals(that.format)
        && mimeType.equals(that.mimeType)
        && xml.equals(that.xml);
  }

  @Override
  public int hashCode() {
    return Objects.hash(diagramId, format, mimeType, includeVpExtensions, xml);
  }

  @Override
  public String toString() {
    return "BpmnXmlExportDto{diagramId='"
        + diagramId
        + "', format='"
        + format
        + "', mimeType='"
        + mimeType
        + "', includeVpExtensions="
        + includeVpExtensions
        + ", xml=<"
        + xml.length()
        + " chars>}";
  }
}
