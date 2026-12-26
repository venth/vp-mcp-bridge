package io.github.venth.vpmcp.domain;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

public final class PluginMetadata {

  public static final String UNKNOWN_VERSION = "unknown";

  private static final String METADATA_RESOURCE =
      "/io/github/venth/vpmcp/plugin-metadata.properties";
  private static final String VERSION_KEY = "plugin.version";
  private static final String PLUGIN_VERSION = loadFromClasspath();

  private PluginMetadata() {}

  public static String getPluginVersion() {
    return PLUGIN_VERSION;
  }

  private static String loadFromClasspath() {
    try (InputStream in = PluginMetadata.class.getResourceAsStream(METADATA_RESOURCE)) {
      return loadVersion(in);
    } catch (IOException ignored) {
      return UNKNOWN_VERSION;
    }
  }

  static String loadVersion(InputStream in) {
    if (in == null) {
      return UNKNOWN_VERSION;
    }
    Properties props = new Properties();
    try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
      props.load(reader);
    } catch (IOException ignored) {
      return UNKNOWN_VERSION;
    }
    return normalizeVersion(props.getProperty(VERSION_KEY));
  }

  private static String normalizeVersion(String raw) {
    if (raw == null) {
      return UNKNOWN_VERSION;
    }
    String trimmed = raw.trim();
    if (trimmed.isEmpty() || trimmed.contains("${")) {
      return UNKNOWN_VERSION;
    }
    return trimmed;
  }
}
