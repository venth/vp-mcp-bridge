package io.github.venth.vpmcp.adapter;

import com.vp.plugin.ApplicationManager;
import com.vp.plugin.VPProductInfo;
import java.util.Objects;
import java.util.function.Supplier;

final class VpProductMetadata {

  private final Supplier<String> editionSupplier;
  private final Supplier<String> shortNameSupplier;
  private final Supplier<String> versionSupplier;
  private final Supplier<String> buildNumberSupplier;

  VpProductMetadata() {
    this(
        VpProductMetadata::readRuntimeEdition,
        VpProductMetadata::readRuntimeShortName,
        VpProductMetadata::readRuntimeVersion,
        VpProductMetadata::readRuntimeBuildNumber);
  }

  VpProductMetadata(Supplier<String> editionSupplier, Supplier<String> versionSupplier) {
    this(editionSupplier, () -> null, versionSupplier, () -> null);
  }

  VpProductMetadata(
      Supplier<String> editionSupplier,
      Supplier<String> shortNameSupplier,
      Supplier<String> versionSupplier,
      Supplier<String> buildNumberSupplier) {
    this.editionSupplier =
        Objects.requireNonNull(editionSupplier, "editionSupplier must not be null");
    this.shortNameSupplier =
        Objects.requireNonNull(shortNameSupplier, "shortNameSupplier must not be null");
    this.versionSupplier =
        Objects.requireNonNull(versionSupplier, "versionSupplier must not be null");
    this.buildNumberSupplier =
        Objects.requireNonNull(buildNumberSupplier, "buildNumberSupplier must not be null");
  }

  String readEdition() {
    return readSafely(editionSupplier);
  }

  String readShortName() {
    return readSafely(shortNameSupplier);
  }

  String readVersion() {
    return readSafely(versionSupplier);
  }

  String readBuildNumber() {
    return readSafely(buildNumberSupplier);
  }

  private static String readSafely(Supplier<String> supplier) {
    try {
      String value = supplier.get();
      if (value == null || value.isBlank()) {
        return null;
      }
      return value.trim();
    } catch (RuntimeException ignored) {
      return null;
    }
  }

  private static String readRuntimeEdition() {
    VPProductInfo info = readProductInfo();
    return info != null ? info.getName() : null;
  }

  private static String readRuntimeShortName() {
    VPProductInfo info = readProductInfo();
    return info != null ? info.getShortName() : null;
  }

  private static String readRuntimeVersion() {
    VPProductInfo info = readProductInfo();
    return info != null ? info.getVersion() : null;
  }

  private static String readRuntimeBuildNumber() {
    VPProductInfo info = readProductInfo();
    return info != null ? info.getBuildNumber() : null;
  }

  private static VPProductInfo readProductInfo() {
    ApplicationManager appManager = ApplicationManager.instance();
    return appManager != null ? appManager.getProductInfo() : null;
  }
}
