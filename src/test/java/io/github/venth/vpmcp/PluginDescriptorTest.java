package io.github.venth.vpmcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.VPPlugin;
import java.io.File;
import java.lang.reflect.Modifier;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

class PluginDescriptorTest {

  @Test
  void pluginXmlShouldReferenceValidVpPluginClassAndShadedJar() throws Exception {
    File pluginXml = new File("plugin.xml");
    assertThat(pluginXml).exists();

    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    Document doc = factory.newDocumentBuilder().parse(pluginXml);

    Element pluginElement = doc.getDocumentElement();
    assertThat(pluginElement.getTagName()).isEqualTo("plugin");
    assertThat(pluginElement.getAttribute("id")).isNotBlank();

    String pluginClassName = pluginElement.getAttribute("class");
    Class<?> pluginClass = Class.forName(pluginClassName);
    assertThat(VPPlugin.class).isAssignableFrom(pluginClass);
    assertThat(Modifier.isPublic(pluginClass.getModifiers())).isTrue();
    assertThat(Modifier.isPublic(pluginClass.getDeclaredConstructor().getModifiers())).isTrue();

    NodeList libraries = pluginElement.getElementsByTagName("library");
    assertThat(libraries.getLength()).isEqualTo(1);
    Element library = (Element) libraries.item(0);
    assertThat(library.getAttribute("path")).isEqualTo("vp-mcp-bridge.jar");
    assertThat(library.getAttribute("relativePath")).isEqualTo("true");
  }
}
