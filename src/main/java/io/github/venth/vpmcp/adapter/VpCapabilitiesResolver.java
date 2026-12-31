package io.github.venth.vpmcp.adapter;

import com.vp.plugin.VPProductInfo;
import io.github.venth.vpmcp.domain.CapabilitiesDto;
import java.util.List;
import java.util.Locale;

/**
 * Non-mutating capability resolver derived strictly from {@link VPProductInfo} metadata.
 *
 * <p>Informational only: write operations continue to rely on the Visual Paradigm Open API as
 * ground truth. Never invokes {@link VPProductInfo#toString()}, never creates probe diagrams, and
 * never mutates {@code IProject.isModified()}.
 */
public final class VpCapabilitiesResolver {

  public static final String TIER_COMMUNITY = "community";
  public static final String TIER_MODELER = "modeler";
  public static final String TIER_STANDARD = "standard";
  public static final String TIER_PROFESSIONAL = "professional";
  public static final String TIER_ENTERPRISE = "enterprise";
  public static final String TIER_UNKNOWN = "unknown";
  public static final String RESOLUTION_SOURCE_PRODUCT_INFO = "product_info";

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

  private static final List<String> CORE_EXPORT_FORMATS = List.of("png", "svg");
  private static final List<String> EXTENDED_EXPORT_FORMATS = List.of("bpmn_xml", "png", "svg");

  public CapabilitiesDto resolve(VpProductMetadata metadata) {
    if (metadata == null) {
      return resolveFromNames(null, null);
    }
    return resolveFromNames(metadata.readEdition(), metadata.readShortName());
  }

  public CapabilitiesDto resolve(VPProductInfo productInfo) {
    if (productInfo == null) {
      return resolveFromNames(null, null);
    }
    String name = readSafely(productInfo::getName);
    String shortName = readSafely(productInfo::getShortName);
    return resolveFromNames(name, shortName);
  }

  public CapabilitiesDto resolveFromNames(String name, String shortName) {
    String tier = resolveEditionTier(name, shortName);
    boolean supportsBpmn = supportsBpmn(tier);
    boolean supportsRequirements = supportsRequirements(tier);
    List<String> diagrams =
        supportsRequirements
            ? EXTENDED_DIAGRAMS
            : (supportsBpmn ? BPMN_DIAGRAMS : CORE_UML_DIAGRAMS);
    return new CapabilitiesDto(
        tier,
        diagrams,
        supportsBpmn ? EXTENDED_EXPORT_FORMATS : CORE_EXPORT_FORMATS,
        RESOLUTION_SOURCE_PRODUCT_INFO);
  }

  public String resolveEditionTier(String name, String shortName) {
    String explicit = matchExplicitTier(name);
    if (explicit != null) {
      return explicit;
    }
    explicit = matchExplicitTier(shortName);
    if (explicit != null) {
      return explicit;
    }
    if (isTrialOrEvaluation(name) || isTrialOrEvaluation(shortName)) {
      return TIER_ENTERPRISE;
    }
    return TIER_UNKNOWN;
  }

  private static boolean supportsBpmn(String tier) {
    return TIER_MODELER.equals(tier)
        || TIER_STANDARD.equals(tier)
        || TIER_PROFESSIONAL.equals(tier)
        || TIER_ENTERPRISE.equals(tier);
  }

  private static boolean supportsRequirements(String tier) {
    // Modeler SysML RequirementDiagram support is unverified; keep it conservative here while
    // Visual Paradigm runtime remains ground truth for actual diagram creation.
    return TIER_STANDARD.equals(tier)
        || TIER_PROFESSIONAL.equals(tier)
        || TIER_ENTERPRISE.equals(tier);
  }

  private static String matchExplicitTier(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String lower = raw.trim().toLowerCase(Locale.ROOT);
    if (lower.contains("enterprise")) {
      return TIER_ENTERPRISE;
    }
    if (lower.contains("professional")) {
      return TIER_PROFESSIONAL;
    }
    if (lower.contains("standard")) {
      return TIER_STANDARD;
    }
    if (lower.contains("modeler")) {
      return TIER_MODELER;
    }
    if (lower.contains("community")) {
      return TIER_COMMUNITY;
    }
    return null;
  }

  private static boolean isTrialOrEvaluation(String raw) {
    if (raw == null || raw.isBlank()) {
      return false;
    }
    String lower = raw.trim().toLowerCase(Locale.ROOT);
    return lower.contains("evaluation") || lower.contains("trial");
  }

  private static String readSafely(java.util.function.Supplier<String> supplier) {
    try {
      String value = supplier.get();
      return value == null || value.isBlank() ? null : value.trim();
    } catch (RuntimeException ignored) {
      return null;
    }
  }
}
