package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAssociationEnd;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRelationshipEnd;
import io.github.venth.vpmcp.domain.snapshot.SnapshotAssociationEndDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public final class AssociationEndDetailExtractor {

  private final TextSanitizer textSanitizer;

  public AssociationEndDetailExtractor() {
    this(new TextSanitizer());
  }

  public AssociationEndDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public boolean isDerived(IModelElement relationship) {
    return relationship instanceof IAssociation && ((IAssociation) relationship).isDerived();
  }

  public Optional<SnapshotAssociationEndDto> extractEnd(IRelationshipEnd end) {
    if (!(end instanceof IAssociationEnd)) {
      return Optional.empty();
    }
    IAssociationEnd assocEnd = (IAssociationEnd) end;
    String name = normalizeNonEmpty(sanitizePlain(assocEnd.getName()));
    String multiplicity = normalizeUnspecified(sanitizePlain(assocEnd.getMultiplicity()));
    String aggregationKind = normalizeAggregationKind(sanitizePlain(assocEnd.getAggregationKind()));
    Boolean navigable = normalizeNavigable(assocEnd.getNavigable()).orElse(null);
    String visibility = normalizeUnspecified(sanitizePlain(assocEnd.getVisibility()));
    Boolean isLeaf = assocEnd.isLeaf() ? Boolean.TRUE : null;
    return Optional.of(
        new SnapshotAssociationEndDto(
            name, multiplicity, aggregationKind, navigable, visibility, isLeaf));
  }

  static String normalizeAggregationKind(String raw) {
    if (raw == null || raw.isBlank()) {
      return "none";
    }
    String lower = raw.trim().toLowerCase(Locale.ROOT);
    if ("composited".equals(lower) || "composite".equals(lower)) {
      return "composite";
    }
    if ("aggregation".equals(lower) || "shared".equals(lower)) {
      return "shared";
    }
    return "none";
  }

  static Optional<Boolean> normalizeNavigable(int raw) {
    if (raw == IAssociationEnd.NAVIGABLE_NAVIGABLE) {
      return Optional.of(Boolean.TRUE);
    }
    if (raw == IAssociationEnd.NAVIGABLE_NON_NAVIGABLE) {
      return Optional.of(Boolean.FALSE);
    }
    return Optional.empty();
  }

  private static String normalizeUnspecified(String value) {
    if (value == null || value.isEmpty()) {
      return null;
    }
    if ("unspecified".equalsIgnoreCase(value)) {
      return null;
    }
    return value;
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }
}
