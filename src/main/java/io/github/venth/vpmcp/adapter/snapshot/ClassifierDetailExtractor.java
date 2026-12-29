package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IEnumerationLiteral;
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.domain.snapshot.SnapshotClassifierDetailsDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ClassifierDetailExtractor {

  private final TextSanitizer textSanitizer;

  public ClassifierDetailExtractor() {
    this(new TextSanitizer());
  }

  public ClassifierDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public Optional<SnapshotClassifierDetailsDto> extract(IModelElement element) {
    if (!(element instanceof IClass)) {
      return Optional.empty();
    }
    IClass cls = (IClass) element;
    String visibility = normalizeUnspecified(sanitizePlain(cls.getVisibility()));
    Boolean isAbstract = cls.isAbstract() ? Boolean.TRUE : null;
    Boolean isLeaf = cls.isLeaf() ? Boolean.TRUE : null;
    Boolean isActive = cls.isActive() ? Boolean.TRUE : null;
    List<String> literals = extractEnumerationLiterals(cls.toEnumerationLiteralArray());

    SnapshotClassifierDetailsDto dto =
        new SnapshotClassifierDetailsDto(visibility, isAbstract, isLeaf, isActive, literals);
    return dto.isEmpty() ? Optional.empty() : Optional.of(dto);
  }

  private List<String> extractEnumerationLiterals(IEnumerationLiteral[] rawLiterals) {
    if (rawLiterals == null || rawLiterals.length == 0) {
      return List.of();
    }
    List<String> literals = new ArrayList<>(rawLiterals.length);
    for (IEnumerationLiteral literal : rawLiterals) {
      if (literal == null) {
        continue;
      }
      String name = sanitizePlain(literal.getName());
      if (!name.isEmpty()) {
        literals.add(name);
      }
    }
    return List.copyOf(literals);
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

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }
}
