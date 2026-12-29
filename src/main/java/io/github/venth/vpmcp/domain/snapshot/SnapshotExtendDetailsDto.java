package io.github.venth.vpmcp.domain.snapshot;

public final class SnapshotExtendDetailsDto {

  private final String condition;
  private final String extensionPointId;
  private final String extensionPointName;

  public SnapshotExtendDetailsDto(
      String condition, String extensionPointId, String extensionPointName) {
    this.condition = normalizeNonEmpty(condition);
    this.extensionPointId = normalizeNonEmpty(extensionPointId);
    this.extensionPointName = normalizeNonEmpty(extensionPointName);
  }

  public String getCondition() {
    return condition;
  }

  public String getExtensionPointId() {
    return extensionPointId;
  }

  public String getExtensionPointName() {
    return extensionPointName;
  }

  public boolean isEmpty() {
    return condition == null && extensionPointId == null && extensionPointName == null;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }
}
