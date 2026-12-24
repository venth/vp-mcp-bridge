package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.property.IModelProperty;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.ElementSummaryDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RepositorySearchServiceTest {

  private final RepositorySearchService service = new RepositorySearchService(new TextSanitizer());

  @Test
  void shouldSearchByQueryAgainstRawNameAndResolvedClassifierLabelCaseInsensitively() {
    IModelElement paymentCls =
        new ElementStubBuilder().id("cls-pay").name("PaymentGateway").modelType("Class").build();
    IModelElement lifeline =
        new ElementStubBuilder()
            .id("ll-1")
            .name("gw\u0000")
            .modelType("InteractionLifeLine")
            .property("baseClassifier", paymentCls)
            .build();
    IModelElement unnamedLifeline =
        new ElementStubBuilder()
            .id("ll-2")
            .name("")
            .modelType("InteractionLifeLine")
            .property("baseClassifier", paymentCls)
            .build();
    IModelElement unrelated =
        new ElementStubBuilder().id("cls-user").name("UserProfile").modelType("Class").build();

    IProject project = stubProject(paymentCls, lifeline, unnamedLifeline, unrelated);

    ElementSearchResultDto byClassifier = service.search(project, "paymentgate", null, null, 50, 0);
    assertThat(byClassifier.getTotal()).isEqualTo(3);
    assertThat(byClassifier.getItems())
        .extracting(ElementSummaryDto::getId)
        .containsExactly("ll-2", "ll-1", "cls-pay");
    assertThat(byClassifier.getItems().get(0).getName()).isEqualTo(": PaymentGateway");
    assertThat(byClassifier.getItems().get(0).getClassifierId()).contains("cls-pay");
    assertThat(byClassifier.getItems().get(1).getName()).isEqualTo("gw : PaymentGateway");
    assertThat(byClassifier.getItems().get(1).getClassifierId()).contains("cls-pay");

    ElementSearchResultDto byRawName = service.search(project, "GW", null, null, 50, 0);
    assertThat(byRawName.getItems()).extracting(ElementSummaryDto::getId).containsExactly("ll-1");
  }

  @Test
  void shouldFilterByModelTypeAndStereotypeCaseInsensitively() {
    IModelElement pkg =
        new ElementStubBuilder().id("pkg-1").name("domain").modelType("Package").build();
    IModelElement order =
        new ElementStubBuilder()
            .id("cls-1")
            .name("Order")
            .modelType("Class")
            .parent(pkg)
            .stereotypes(stubStereotype("AggregateRoot"), stubStereotype("Entity"))
            .build();
    IModelElement customer =
        new ElementStubBuilder()
            .id("cls-2")
            .name("Customer")
            .modelType("Class")
            .parent(pkg)
            .stereotypes(stubStereotype("Entity"))
            .build();
    IModelElement uc =
        new ElementStubBuilder()
            .id("uc-1")
            .name("Place Order")
            .modelType("UseCase")
            .stereotypes(stubStereotype("Entity"))
            .build();

    IProject project = stubProject(pkg, order, customer, uc);

    ElementSearchResultDto classesWithEntity =
        service.search(project, " ", "Class", "entity", 50, 0);
    assertThat(classesWithEntity.getTotal()).isEqualTo(2);
    assertThat(classesWithEntity.getItems())
        .containsExactly(
            new ElementSummaryDto(
                "cls-2", "Customer", "Class", "pkg-1", List.of("Entity"), Optional.empty()),
            new ElementSummaryDto(
                "cls-1",
                "Order",
                "Class",
                "pkg-1",
                List.of("AggregateRoot", "Entity"),
                Optional.empty()));

    ElementSearchResultDto exactStereotype =
        service.search(project, null, null, "AggregateRoot", 50, 0);
    assertThat(exactStereotype.getItems())
        .extracting(ElementSummaryDto::getId)
        .containsExactly("cls-1");

    ElementSearchResultDto wrongModelTypeCase = service.search(project, null, "class", null, 50, 0);
    assertThat(wrongModelTypeCase.getItems()).isEmpty();
  }

  @Test
  void shouldSortDeterministicallyPaginateAndSkipNullOrBlankIds() {
    IModelElement e1 = new ElementStubBuilder().id("id-b").name("alpha").modelType("Class").build();
    IModelElement e2 = new ElementStubBuilder().id("id-a").name("alpha").modelType("Class").build();
    IModelElement e3 = new ElementStubBuilder().id("id-c").name("Alpha").modelType("Class").build();
    IModelElement e4 = new ElementStubBuilder().id("id-d").name("alpha").modelType("Actor").build();
    IModelElement blankId =
        new ElementStubBuilder().id("   ").name("Ghost").modelType("Class").build();
    IModelElement nullId =
        new ElementStubBuilder().id(null).name("NullGhost").modelType("Class").build();

    IProject project = stubProject(e1, null, blankId, e2, nullId, e3, e4);

    // Order: "Alpha" (case-insensitive tie -> "Alpha" < "alpha"), then "alpha" Actor, then "alpha"
    // Class id-a, id-b
    ElementSearchResultDto page1 = service.search(project, null, null, null, 2, 0);
    assertThat(page1.getTotal()).isEqualTo(4);
    assertThat(page1.getOffset()).isEqualTo(0);
    assertThat(page1.getLimit()).isEqualTo(2);
    assertThat(page1.isHasMore()).isTrue();
    assertThat(page1.getItems())
        .extracting(ElementSummaryDto::getId)
        .containsExactly("id-c", "id-d");

    ElementSearchResultDto page2 = service.search(project, null, null, null, 2, 2);
    assertThat(page2.getTotal()).isEqualTo(4);
    assertThat(page2.isHasMore()).isFalse();
    assertThat(page2.getItems())
        .extracting(ElementSummaryDto::getId)
        .containsExactly("id-a", "id-b");

    ElementSearchResultDto pastEnd = service.search(project, null, null, null, 10, 10);
    assertThat(pastEnd.getTotal()).isEqualTo(4);
    assertThat(pastEnd.getItems()).isEmpty();
    assertThat(pastEnd.isHasMore()).isFalse();
  }

  @Test
  void shouldHandleNullProjectAndValidateLimitAndOffset() {
    ElementSearchResultDto empty = service.search(null, "test", null, null, 50, 0);
    assertThat(empty).isEqualTo(new ElementSearchResultDto(List.of(), 0, 0, 50, false));

    IProject project = stubProject();
    assertThatThrownBy(() -> service.search(project, null, null, null, 0, 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                service.search(project, null, null, null, RepositorySearchService.MAX_LIMIT + 1, 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.search(project, null, null, null, 10, -1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static IProject stubProject(Object... elements) {
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              if ("allLevelModelElementIterator".equals(method.getName())) {
                return Arrays.asList(elements).iterator();
              }
              return defaultReturn(method.getReturnType());
            });
  }

  private static IStereotype stubStereotype(String name) {
    return (IStereotype)
        Proxy.newProxyInstance(
            IStereotype.class.getClassLoader(),
            new Class<?>[] {IStereotype.class},
            (proxy, method, args) -> {
              if ("getName".equals(method.getName())) {
                return name;
              }
              return defaultReturn(method.getReturnType());
            });
  }

  private static IModelProperty stubProperty(String propName, Object value) {
    return new IModelProperty(propName, IModelProperty.TYPE_STRING, null) {
      @Override
      public void setValue(Object v) {
        throw new UnsupportedOperationException();
      }

      @Override
      public Object getValue() {
        return value;
      }

      @Override
      public boolean isAllowModify() {
        return false;
      }
    };
  }

  private static Object defaultReturn(Class<?> returnType) {
    if (returnType == boolean.class) {
      return false;
    }
    if (returnType == int.class) {
      return 0;
    }
    if (returnType == long.class) {
      return 0L;
    }
    return null;
  }

  private static final class ElementStubBuilder {
    private String id = "";
    private String name = "";
    private String modelType = "";
    private IModelElement parent;
    private IStereotype[] stereotypes = new IStereotype[0];
    private final Map<String, Object> properties = new HashMap<>();

    ElementStubBuilder id(String id) {
      this.id = id;
      return this;
    }

    ElementStubBuilder name(String name) {
      this.name = name;
      return this;
    }

    ElementStubBuilder modelType(String modelType) {
      this.modelType = modelType;
      return this;
    }

    ElementStubBuilder parent(IModelElement parent) {
      this.parent = parent;
      return this;
    }

    ElementStubBuilder stereotypes(IStereotype... stereotypes) {
      this.stereotypes = stereotypes;
      return this;
    }

    ElementStubBuilder property(String name, Object value) {
      this.properties.put(name, value);
      return this;
    }

    IModelElement build() {
      return (IModelElement)
          Proxy.newProxyInstance(
              IModelElement.class.getClassLoader(),
              new Class<?>[] {IModelElement.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getId":
                    return id;
                  case "getName":
                    return name;
                  case "getModelType":
                    return modelType;
                  case "getParent":
                    return parent;
                  case "toStereotypeModelArray":
                    return stereotypes;
                  case "getModelPropertyByName":
                    if (args != null && args.length == 1 && properties.containsKey(args[0])) {
                      String propName = (String) args[0];
                      return stubProperty(propName, properties.get(propName));
                    }
                    return null;
                  default:
                    return defaultReturn(method.getReturnType());
                }
              });
    }
  }
}
