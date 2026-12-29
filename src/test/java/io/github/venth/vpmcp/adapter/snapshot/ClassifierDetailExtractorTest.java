package io.github.venth.vpmcp.adapter.snapshot;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IEnumerationLiteral;
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.domain.snapshot.SnapshotClassifierDetailsDto;
import java.lang.reflect.Proxy;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ClassifierDetailExtractorTest {

  private final ClassifierDetailExtractor extractor = new ClassifierDetailExtractor();

  @Test
  void shouldExtractModifiersAndOrderedEnumerationLiterals() {
    IEnumerationLiteral lit1 = literal("PENDING");
    IEnumerationLiteral lit2 = literal("APPROVED");
    IEnumerationLiteral lit3 = literal("DECLINED");
    IClass enumCls =
        cls("public", true, true, true, new IEnumerationLiteral[] {lit1, null, lit2, lit3});

    Optional<SnapshotClassifierDetailsDto> dto = extractor.extract(enumCls);
    assertThat(dto).isPresent();
    assertThat(dto.get().getVisibility()).isEqualTo("public");
    assertThat(dto.get().getIsAbstract()).isTrue();
    assertThat(dto.get().getIsLeaf()).isTrue();
    assertThat(dto.get().getIsActive()).isTrue();
    assertThat(dto.get().getEnumerationLiterals())
        .containsExactly("PENDING", "APPROVED", "DECLINED");
  }

  @Test
  void shouldOmitDefaultClassifiersAndIgnoreNonClassElements() {
    IClass plainCls = cls("Unspecified", false, false, false, new IEnumerationLiteral[0]);
    assertThat(extractor.extract(plainCls)).isEmpty();

    IModelElement nonClass =
        (IModelElement)
            Proxy.newProxyInstance(
                IModelElement.class.getClassLoader(),
                new Class<?>[] {IModelElement.class},
                (p, m, a) -> null);
    assertThat(extractor.extract(nonClass)).isEmpty();
    assertThat(extractor.extract(null)).isEmpty();
  }

  private static IEnumerationLiteral literal(String name) {
    return (IEnumerationLiteral)
        Proxy.newProxyInstance(
            IEnumerationLiteral.class.getClassLoader(),
            new Class<?>[] {IEnumerationLiteral.class},
            (p, m, a) -> "getName".equals(m.getName()) ? name : null);
  }

  private static IClass cls(
      String visibility,
      boolean isAbstract,
      boolean isLeaf,
      boolean isActive,
      IEnumerationLiteral[] literals) {
    return (IClass)
        Proxy.newProxyInstance(
            IClass.class.getClassLoader(),
            new Class<?>[] {IClass.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getVisibility":
                  return visibility;
                case "isAbstract":
                  return isAbstract;
                case "isLeaf":
                  return isLeaf;
                case "isActive":
                  return isActive;
                case "toEnumerationLiteralArray":
                  return literals;
                default:
                  return null;
              }
            });
  }
}
