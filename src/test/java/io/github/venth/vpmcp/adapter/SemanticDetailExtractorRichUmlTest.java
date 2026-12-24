package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.domain.CombinedFragmentDetailsDto;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandDto;
import java.lang.reflect.Proxy;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SemanticDetailExtractorRichUmlTest {

  private final SemanticDetailExtractor extractor = new SemanticDetailExtractor();

  @Test
  void extractsCombinedFragmentOperatorOperandsGuardsAndCoveredLifelines() {
    IInteractionConstraint guard1 =
        proxy(
            IInteractionConstraint.class,
            (name, args) -> "getConstraint".equals(name) ? "amount > 0" : null);
    IInteractionOperand op1 =
        proxy(
            IInteractionOperand.class,
            (name, args) -> {
              switch (name) {
                case "getId":
                  return "op_1";
                case "getName":
                  return "Approved";
                case "getGuard":
                  return guard1;
                default:
                  return null;
              }
            });
    IInteractionOperand op2 =
        proxy(
            IInteractionOperand.class,
            (name, args) -> {
              switch (name) {
                case "getId":
                  return "op_2";
                case "getName":
                  return "Else";
                case "getGuard":
                  return null;
                default:
                  return null;
              }
            });
    IInteractionLifeLine ll1 =
        proxy(IInteractionLifeLine.class, (name, args) -> "getId".equals(name) ? "ll_1" : null);

    ICombinedFragment cf =
        proxy(
            ICombinedFragment.class,
            (name, args) -> {
              switch (name) {
                case "getInteractionOperator":
                  return "alt";
                case "toOperandArray":
                  return new IInteractionOperand[] {op1, op2};
                case "toCoveredLifeLineArray":
                  return new IModelElement[] {ll1};
                default:
                  return null;
              }
            });

    Optional<CombinedFragmentDetailsDto> result = extractor.extractCombinedFragmentDetails(cf);
    assertThat(result).isPresent();
    CombinedFragmentDetailsDto dto = result.get();
    assertThat(dto.getOperator()).contains("alt");
    assertThat(dto.getOperands())
        .containsExactly(
            new CombinedFragmentOperandDto("op_1", "Approved", Optional.of("amount > 0")),
            new CombinedFragmentOperandDto("op_2", "Else", Optional.empty()));
    assertThat(dto.getCoveredLifelineIds()).containsExactly("ll_1");

    IModelElement plain = proxy(IModelElement.class, (name, args) -> null);
    assertThat(extractor.extractCombinedFragmentDetails(plain)).isEmpty();
    assertThat(extractor.extractCombinedFragmentDetails(null)).isEmpty();
  }

  @FunctionalInterface
  private interface MethodHandler {
    Object handle(String methodName, Object[] args);
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> iface, MethodHandler handler) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, method, args) -> {
              String name = method.getName();
              if ("equals".equals(name)) {
                return p == args[0];
              }
              if ("hashCode".equals(name)) {
                return System.identityHashCode(p);
              }
              if ("toString".equals(name)) {
                return iface.getSimpleName() + "Proxy";
              }
              return handler.handle(name, args);
            });
  }
}
