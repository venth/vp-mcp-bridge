package io.github.venth.vpmcp.adapter.snapshot;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAssociationEnd;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IRelationshipEnd;
import io.github.venth.vpmcp.domain.snapshot.SnapshotAssociationEndDto;
import java.lang.reflect.Proxy;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AssociationEndDetailExtractorTest {

  private final AssociationEndDetailExtractor extractor = new AssociationEndDetailExtractor();

  @Test
  void shouldExtractDerivedFlagAndNormalizedAssociationEndMetadata() {
    IAssociation derivedAssoc =
        proxy(
            IAssociation.class,
            (method, args) -> {
              if ("isDerived".equals(method)) {
                return true;
              }
              return null;
            });
    IClass nonAssoc = proxy(IClass.class, (method, args) -> null);

    assertThat(extractor.isDerived(derivedAssoc)).isTrue();
    assertThat(extractor.isDerived(nonAssoc)).isFalse();

    IAssociationEnd compositeEnd =
        assocEnd("items", "1..*", IAssociationEnd.AGGREGATION_KIND_COMPOSITED, 0, "public", true);
    Optional<SnapshotAssociationEndDto> dto = extractor.extractEnd(compositeEnd);
    assertThat(dto).isPresent();
    assertThat(dto.get().getName()).isEqualTo("items");
    assertThat(dto.get().getMultiplicity()).isEqualTo("1..*");
    assertThat(dto.get().getAggregationKind()).isEqualTo("composite");
    assertThat(dto.get().getNavigable()).isTrue();
    assertThat(dto.get().getVisibility()).isEqualTo("public");
    assertThat(dto.get().getIsLeaf()).isTrue();
  }

  @Test
  void shouldNormalizeAggregationKindsNavigabilityAndUnspecifiedValues() {
    assertThat(AssociationEndDetailExtractor.normalizeAggregationKind("None")).isEqualTo("none");
    assertThat(AssociationEndDetailExtractor.normalizeAggregationKind("none")).isEqualTo("none");
    assertThat(AssociationEndDetailExtractor.normalizeAggregationKind(null)).isEqualTo("none");
    assertThat(AssociationEndDetailExtractor.normalizeAggregationKind("Aggregation"))
        .isEqualTo("shared");
    assertThat(AssociationEndDetailExtractor.normalizeAggregationKind("shared"))
        .isEqualTo("shared");
    assertThat(AssociationEndDetailExtractor.normalizeAggregationKind("Composited"))
        .isEqualTo("composite");
    assertThat(AssociationEndDetailExtractor.normalizeAggregationKind("composite"))
        .isEqualTo("composite");

    IAssociationEnd unspecEnd =
        assocEnd(
            "",
            "Unspecified",
            IAssociationEnd.AGGREGATION_KIND_SHARED,
            IAssociationEnd.NAVIGABLE_UNSPECIFIED,
            "Unspecified",
            false);
    SnapshotAssociationEndDto dto = extractor.extractEnd(unspecEnd).orElseThrow();
    assertThat(dto.getName()).isNull();
    assertThat(dto.getMultiplicity()).isNull();
    assertThat(dto.getAggregationKind()).isEqualTo("shared");
    assertThat(dto.getNavigable()).isNull();
    assertThat(dto.getVisibility()).isNull();
    assertThat(dto.getIsLeaf()).isNull();

    IAssociationEnd nonNavEnd =
        assocEnd(
            "owner",
            "0..1",
            IAssociationEnd.AGGREGATION_KIND_NONE,
            IAssociationEnd.NAVIGABLE_NON_NAVIGABLE,
            "private",
            false);
    assertThat(extractor.extractEnd(nonNavEnd).orElseThrow().getNavigable()).isFalse();

    IRelationshipEnd plainEnd = proxy(IRelationshipEnd.class, (method, args) -> null);
    assertThat(extractor.extractEnd(plainEnd)).isEmpty();
  }

  private static IAssociationEnd assocEnd(
      String name,
      String multiplicity,
      String aggregationKind,
      int navigable,
      String visibility,
      boolean isLeaf) {
    return proxy(
        IAssociationEnd.class,
        (method, args) -> {
          switch (method) {
            case "getName":
              return name;
            case "getMultiplicity":
              return multiplicity;
            case "getAggregationKind":
              return aggregationKind;
            case "getNavigable":
              return navigable;
            case "getVisibility":
              return visibility;
            case "isLeaf":
              return isLeaf;
            default:
              return null;
          }
        });
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> type, MethodHandler handler) {
    return (T)
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (p, method, args) -> {
              if ("toString".equals(method.getName())) {
                return type.getSimpleName() + "@proxy";
              }
              if ("hashCode".equals(method.getName())) {
                return System.identityHashCode(p);
              }
              if ("equals".equals(method.getName())) {
                return p == args[0];
              }
              return handler.invoke(method.getName(), args);
            });
  }

  @FunctionalInterface
  private interface MethodHandler {
    Object invoke(String method, Object[] args);
  }
}
