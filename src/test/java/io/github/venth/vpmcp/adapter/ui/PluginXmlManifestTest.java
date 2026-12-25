package io.github.venth.vpmcp.adapter.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.vp.plugin.VPPlugin;
import com.vp.plugin.action.VPAction;
import com.vp.plugin.action.VPActionController;
import com.vp.plugin.action.VPContext;
import com.vp.plugin.action.VPContextActionController;
import com.vp.plugin.diagram.IDiagramUIModel;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

class PluginXmlManifestTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void allDeclaredClassesInPluginXmlMustResolveAndInstantiateHeadlessly() throws Exception {
    Path pluginXml = Paths.get("plugin.xml");
    assertThat(pluginXml).exists();

    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    Document document = factory.newDocumentBuilder().parse(Files.newInputStream(pluginXml));
    document.getDocumentElement().normalize();

    Element root = document.getDocumentElement();
    assertThat(root.getTagName()).isEqualTo("plugin");

    String pluginClassName = root.getAttribute("class");
    assertThat(pluginClassName).isEqualTo("io.github.venth.vpmcp.adapter.VpBridgePlugin");
    assertPublicNoArgConstructorAndType(pluginClassName, VPPlugin.class);

    List<String> declaredControllers = new ArrayList<>();
    NodeList controllers = document.getElementsByTagName("actionController");
    assertThat(controllers.getLength()).isEqualTo(2);

    for (int i = 0; i < controllers.getLength(); i++) {
      Element controllerElement = (Element) controllers.item(i);
      String className = controllerElement.getAttribute("class");
      assertThat(className).isNotBlank();
      declaredControllers.add(className);

      Element actionElement = (Element) controllerElement.getParentNode();
      Element actionSetElement = (Element) actionElement.getParentNode();
      String setTag = actionSetElement.getTagName();

      if ("actionSet".equals(setTag)) {
        Object instance = assertPublicNoArgConstructorAndType(className, VPActionController.class);
        assertThat(instance).isInstanceOf(VPActionController.class);
      } else if ("contextSensitiveActionSet".equals(setTag)) {
        Object instance =
            assertPublicNoArgConstructorAndType(className, VPContextActionController.class);
        assertThat(instance).isInstanceOf(VPContextActionController.class);
      } else {
        throw new AssertionError("Unexpected parent action set tag: " + setTag);
      }
    }

    assertThat(declaredControllers)
        .containsExactlyInAnyOrder(
            "io.github.venth.vpmcp.adapter.ui.LintActiveDiagramAction",
            "io.github.venth.vpmcp.adapter.ui.LintDiagramContextAction");

    Element toolbar = (Element) document.getElementsByTagName("toolbar").item(0);
    assertThat(toolbar.getAttribute("label")).isEqualTo("MCP Linter");

    NodeList includeNodes = document.getElementsByTagName("include");
    List<String> contextTypes = new ArrayList<>();
    for (int i = 0; i < includeNodes.getLength(); i++) {
      contextTypes.add(((Element) includeNodes.item(i)).getAttribute("type"));
    }
    assertThat(contextTypes)
        .containsExactlyInAnyOrder(
            "BusinessProcessDiagram",
            "ActivityDiagram",
            "StateDiagram",
            "ClassDiagram",
            "InteractionDiagram",
            "UseCaseDiagram",
            "ComponentDiagram",
            "DeploymentDiagram",
            "RequirementDiagram");

    Element contextSet =
        (Element) document.getElementsByTagName("contextSensitiveActionSet").item(0);
    Element contextAction = (Element) contextSet.getElementsByTagName("action").item(0);
    assertThat(contextAction.getAttribute("menuPath")).isEqualTo("OpenSpecification");
  }

  @Test
  void contextActionUpdateShouldEnableOnlyWhenDiagramPresent() {
    LintDiagramContextAction controller = new LintDiagramContextAction();
    AtomicBoolean enabled = new AtomicBoolean(true);
    VPAction action = stubVpAction(enabled);

    controller.update(action, null);
    assertThat(enabled.get()).isFalse();

    VPContext emptyContext = new VPContext("Diagram", null, null);
    controller.update(action, emptyContext);
    assertThat(enabled.get()).isFalse();

    IDiagramUIModel diagram =
        (IDiagramUIModel)
            Proxy.newProxyInstance(
                IDiagramUIModel.class.getClassLoader(),
                new Class<?>[] {IDiagramUIModel.class},
                (proxy, method, args) -> "diag-1");
    VPContext diagramContext = new VPContext("Diagram", diagram, null);
    controller.update(action, diagramContext);
    assertThat(enabled.get()).isTrue();
  }

  @Test
  void activeDiagramActionUpdateShouldNotThrowWhenApplicationManagerUnavailable() {
    LintActiveDiagramAction controller = new LintActiveDiagramAction();
    AtomicBoolean enabled = new AtomicBoolean(true);
    VPAction action = stubVpAction(enabled);

    assertThatCode(() -> controller.update(action)).doesNotThrowAnyException();
    assertThat(enabled.get()).isFalse();
  }

  private static Object assertPublicNoArgConstructorAndType(
      String className, Class<?> expectedInterface) throws Exception {
    Class<?> clazz = Class.forName(className);
    assertThat(expectedInterface.isAssignableFrom(clazz))
        .as("%s must implement %s", className, expectedInterface.getName())
        .isTrue();

    Constructor<?> constructor = clazz.getDeclaredConstructor();
    assertThat(Modifier.isPublic(constructor.getModifiers()))
        .as("%s must have a public no-arg constructor", className)
        .isTrue();

    return constructor.newInstance();
  }

  private static VPAction stubVpAction(AtomicBoolean enabled) {
    return (VPAction)
        Proxy.newProxyInstance(
            VPAction.class.getClassLoader(),
            new Class<?>[] {VPAction.class},
            (proxy, method, args) -> {
              if ("setEnabled".equals(method.getName())) {
                enabled.set((Boolean) args[0]);
                return null;
              }
              if ("isEnabled".equals(method.getName())) {
                return enabled.get();
              }
              return null;
            });
  }
}
