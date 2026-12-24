package io.github.venth.vpmcp.adapter;

import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ElementSummaryDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public final class RepositorySearchService {

  public static final int DEFAULT_LIMIT = 50;
  public static final int MAX_LIMIT = 200;

  private static final Comparator<ElementSummaryDto> DETERMINISTIC_ORDER =
      Comparator.comparing((ElementSummaryDto e) -> e.getName().toLowerCase(Locale.ROOT))
          .thenComparing(ElementSummaryDto::getName)
          .thenComparing(ElementSummaryDto::getModelType)
          .thenComparing(ElementSummaryDto::getId);

  private final TextSanitizer sanitizer;
  private final ModelLabelResolver labelResolver;

  public RepositorySearchService(TextSanitizer sanitizer) {
    this(sanitizer, new ModelLabelResolver());
  }

  public RepositorySearchService(TextSanitizer sanitizer, ModelLabelResolver labelResolver) {
    this.sanitizer = Objects.requireNonNull(sanitizer, "sanitizer must not be null");
    this.labelResolver = Objects.requireNonNull(labelResolver, "labelResolver must not be null");
  }

  public ElementSearchResultDto search(
      IProject project, String query, String modelType, String stereotype, int limit, int offset) {
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
    }
    if (offset < 0) {
      throw new IllegalArgumentException("offset must be >= 0");
    }
    if (project == null) {
      return new ElementSearchResultDto(List.of(), 0, offset, limit, false);
    }

    String queryFilter = normalizeFilter(query);
    String queryLower = queryFilter != null ? queryFilter.toLowerCase(Locale.ROOT) : null;
    String modelTypeFilter = normalizeFilter(modelType);
    String stereotypeFilter = normalizeFilter(stereotype);

    Iterator<?> iterator = project.allLevelModelElementIterator();
    if (iterator == null) {
      return new ElementSearchResultDto(List.of(), 0, offset, limit, false);
    }

    List<ElementSummaryDto> matches = new ArrayList<>();
    while (iterator.hasNext()) {
      Object candidate = iterator.next();
      if (!(candidate instanceof IModelElement)) {
        continue;
      }
      IModelElement element = (IModelElement) candidate;
      String id = sanitizeTrim(element.getId());
      if (id.isEmpty()) {
        continue;
      }

      String elemModelType = sanitizeTrim(element.getModelType());
      if (modelTypeFilter != null && !elemModelType.equals(modelTypeFilter)) {
        continue;
      }

      List<String> stereotypes = extractStereotypes(element);
      if (stereotypeFilter != null && !matchesStereotype(stereotypes, stereotypeFilter)) {
        continue;
      }

      ModelLabelResolver.ResolvedLabel resolved = labelResolver.resolve(element);
      String rawName = sanitizeTrim(element.getName());
      String resolvedName = sanitizeTrim(resolved.name());
      if (queryLower != null
          && !rawName.toLowerCase(Locale.ROOT).contains(queryLower)
          && !resolvedName.toLowerCase(Locale.ROOT).contains(queryLower)) {
        continue;
      }

      IModelElement parent = element.getParent();
      String parentId = parent != null ? sanitizeTrim(parent.getId()) : "";
      String classifierId =
          resolved.classifierId() != null ? sanitizeTrim(resolved.classifierId()) : null;

      matches.add(
          new ElementSummaryDto(
              id,
              resolvedName,
              elemModelType,
              parentId,
              stereotypes,
              Optional.ofNullable(classifierId)));
    }

    matches.sort(DETERMINISTIC_ORDER);

    int total = matches.size();
    if (offset >= total) {
      return new ElementSearchResultDto(List.of(), total, offset, limit, false);
    }
    int end = Math.min(offset + limit, total);
    List<ElementSummaryDto> pageItems = matches.subList(offset, end);
    boolean hasMore = offset + pageItems.size() < total;
    return new ElementSearchResultDto(pageItems, total, offset, limit, hasMore);
  }

  private List<String> extractStereotypes(IModelElement element) {
    IStereotype[] raw = element.toStereotypeModelArray();
    if (raw == null || raw.length == 0) {
      return List.of();
    }
    List<String> result = new ArrayList<>(raw.length);
    for (IStereotype st : raw) {
      if (st == null) {
        continue;
      }
      String name = sanitizeTrim(st.getName());
      if (!name.isEmpty()) {
        result.add(name);
      }
    }
    return result;
  }

  private static boolean matchesStereotype(List<String> stereotypes, String filter) {
    for (String st : stereotypes) {
      if (st.equalsIgnoreCase(filter)) {
        return true;
      }
    }
    return false;
  }

  private String normalizeFilter(String value) {
    if (value == null) {
      return null;
    }
    String cleaned = sanitizeTrim(value);
    return cleaned.isEmpty() ? null : cleaned;
  }

  private String sanitizeTrim(String value) {
    return sanitizer.sanitize(value).trim();
  }
}
