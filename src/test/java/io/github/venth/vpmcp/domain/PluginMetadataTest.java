package io.github.venth.vpmcp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PluginMetadataTest {

  @Test
  void shouldLoadFilteredVersionFromClasspathMetadata() {
    String version = PluginMetadata.getPluginVersion();

    assertThat(version).isNotBlank();
    assertThat(version).isNotEqualTo(PluginMetadata.UNKNOWN_VERSION);
    assertThat(version).doesNotContain("${");
  }

  @Test
  void shouldParseVersionFromPropertiesStream() {
    InputStream in =
        new ByteArrayInputStream("plugin.version=0.4.0\n".getBytes(StandardCharsets.UTF_8));

    assertThat(PluginMetadata.loadVersion(in)).isEqualTo("0.4.0");
  }

  @Test
  void shouldFallbackToUnknownWhenResourceIsMissingBlankOrUnfiltered() {
    assertThat(PluginMetadata.loadVersion(null)).isEqualTo(PluginMetadata.UNKNOWN_VERSION);
    assertThat(
            PluginMetadata.loadVersion(
                new ByteArrayInputStream("plugin.version=   \n".getBytes(StandardCharsets.UTF_8))))
        .isEqualTo(PluginMetadata.UNKNOWN_VERSION);
    assertThat(
            PluginMetadata.loadVersion(
                new ByteArrayInputStream(
                    "plugin.version=${project.version}\n".getBytes(StandardCharsets.UTF_8))))
        .isEqualTo(PluginMetadata.UNKNOWN_VERSION);
    assertThat(
            PluginMetadata.loadVersion(
                new ByteArrayInputStream("other.key=1.0.0\n".getBytes(StandardCharsets.UTF_8))))
        .isEqualTo(PluginMetadata.UNKNOWN_VERSION);
  }

  @Test
  void shouldFallbackToUnknownOnIoException() {
    InputStream failing =
        new InputStream() {
          @Override
          public int read() throws IOException {
            throw new IOException("boom");
          }
        };

    assertThat(PluginMetadata.loadVersion(failing)).isEqualTo(PluginMetadata.UNKNOWN_VERSION);
  }
}
