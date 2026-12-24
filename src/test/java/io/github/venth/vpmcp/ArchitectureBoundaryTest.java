package io.github.venth.vpmcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ArchitectureBoundaryTest {

  private static final List<String> PURE_PACKAGES = List.of("domain", "ports", "sanitizer", "http");

  @Test
  void pureJavaPackagesMustNotDependOnVpOpenApiOrAwtSwing() throws IOException {
    Path baseDir = Paths.get("src", "main", "java", "io", "github", "venth", "vpmcp");
    for (String pkg : PURE_PACKAGES) {
      Path pkgDir = baseDir.resolve(pkg);
      assertThat(pkgDir).exists();
      try (Stream<Path> walk = Files.walk(pkgDir)) {
        List<Path> javaFiles =
            walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        assertThat(javaFiles).isNotEmpty();
        for (Path javaFile : javaFiles) {
          String source = Files.readString(javaFile, StandardCharsets.UTF_8);
          assertThat(source)
              .as("Forbidden SDK/UI/module import in %s", javaFile)
              .doesNotContain("import com.vp.")
              .doesNotContain("import java.awt.")
              .doesNotContain("import javax.swing.")
              .doesNotContain("com.sun.net.httpserver");
        }
      }
    }
  }

  @Test
  void entireMainSourceTreeMustNotUseJdkHttpServerModule() throws IOException {
    Path mainDir = Paths.get("src", "main", "java");
    try (Stream<Path> walk = Files.walk(mainDir)) {
      List<Path> javaFiles =
          walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
      assertThat(javaFiles).isNotEmpty();
      for (Path javaFile : javaFiles) {
        String source = Files.readString(javaFile, StandardCharsets.UTF_8);
        assertThat(source)
            .as("jdk.httpserver is unavailable in VP JRE (%s)", javaFile)
            .doesNotContain("com.sun.net.httpserver");
      }
    }
  }
}
