package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class DiagramImageExportDto {

  public static final String MIME_PNG = "image/png";
  public static final String MIME_SVG = "image/svg+xml";

  private final String diagramId;
  private final String format;
  private final String mimeType;
  private final Integer width;
  private final Integer height;
  private final String dataBase64;
  private final String svg;

  public DiagramImageExportDto(
      String diagramId,
      String format,
      String mimeType,
      Integer width,
      Integer height,
      String dataBase64,
      String svg) {
    this.diagramId = Objects.requireNonNull(diagramId, "diagramId must not be null");
    this.format = Objects.requireNonNull(format, "format must not be null");
    this.mimeType = Objects.requireNonNull(mimeType, "mimeType must not be null");
    this.width = width;
    this.height = height;
    this.dataBase64 = dataBase64;
    this.svg = svg;
  }

  public static DiagramImageExportDto png(
      String diagramId, Integer width, Integer height, String dataBase64) {
    return new DiagramImageExportDto(
        diagramId,
        ExportDiagramImageRequest.FORMAT_PNG,
        MIME_PNG,
        width,
        height,
        Objects.requireNonNull(dataBase64, "dataBase64 must not be null"),
        null);
  }

  public static DiagramImageExportDto svg(
      String diagramId, Integer width, Integer height, String svg) {
    return new DiagramImageExportDto(
        diagramId,
        ExportDiagramImageRequest.FORMAT_SVG,
        MIME_SVG,
        width,
        height,
        null,
        Objects.requireNonNull(svg, "svg must not be null"));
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

  public Integer getWidth() {
    return width;
  }

  public Integer getHeight() {
    return height;
  }

  public String getDataBase64() {
    return dataBase64;
  }

  public String getSvg() {
    return svg;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramImageExportDto)) {
      return false;
    }
    DiagramImageExportDto that = (DiagramImageExportDto) o;
    return diagramId.equals(that.diagramId)
        && format.equals(that.format)
        && mimeType.equals(that.mimeType)
        && Objects.equals(width, that.width)
        && Objects.equals(height, that.height)
        && Objects.equals(dataBase64, that.dataBase64)
        && Objects.equals(svg, that.svg);
  }

  @Override
  public int hashCode() {
    return Objects.hash(diagramId, format, mimeType, width, height, dataBase64, svg);
  }

  @Override
  public String toString() {
    return "DiagramImageExportDto{diagramId='"
        + diagramId
        + "', format='"
        + format
        + "', mimeType='"
        + mimeType
        + "', width="
        + width
        + ", height="
        + height
        + ", dataBase64="
        + (dataBase64 != null ? "<" + dataBase64.length() + " chars>" : "null")
        + ", svg="
        + (svg != null ? "<" + svg.length() + " chars>" : "null")
        + "}";
  }
}
