package io.github.venth.vpmcp.domain;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public final class OrphanAuditResultDto {

  @SerializedName("scanned_count")
  private final int scannedCount;

  @SerializedName("orphan_count")
  private final int orphanCount;

  @SerializedName("orphans")
  private final List<OrphanElementDto> orphans;

  @SerializedName("duplicate_groups")
  private final List<DuplicateGroupDto> duplicateGroups;

  public OrphanAuditResultDto(
      int scannedCount,
      int orphanCount,
      List<OrphanElementDto> orphans,
      List<DuplicateGroupDto> duplicateGroups) {
    this.scannedCount = Math.max(0, scannedCount);
    this.orphanCount = Math.max(0, orphanCount);
    this.orphans = orphans == null ? List.of() : List.copyOf(orphans);
    this.duplicateGroups = duplicateGroups == null ? null : List.copyOf(duplicateGroups);
  }

  public int getScannedCount() {
    return scannedCount;
  }

  public int getOrphanCount() {
    return orphanCount;
  }

  public List<OrphanElementDto> getOrphans() {
    return orphans;
  }

  public List<DuplicateGroupDto> getDuplicateGroups() {
    return duplicateGroups;
  }
}
