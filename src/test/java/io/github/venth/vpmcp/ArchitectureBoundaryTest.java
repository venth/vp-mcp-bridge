package io.github.venth.vpmcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ArchitectureBoundaryTest {

  private static final List<String> PURE_PACKAGES = List.of("domain", "ports", "sanitizer", "http");

  /** Default maximum line count for any production Java file under {@code src/main/java}. */
  private static final int MAX_PRODUCTION_FILE_LINES = 600;

  /**
   * Legacy line-count ratchet: pre-existing files that already exceeded {@link
   * #MAX_PRODUCTION_FILE_LINES} when the ratchet was introduced (v0.4.0, before Package 5). Each
   * entry is frozen at its exact measured line count so it cannot grow further. When a file is
   * refactored (planned for v0.4.1), lower its entry to the new count, or remove it once the file
   * fits under the default ceiling. Never raise an entry: extract a dedicated per-notation delegate
   * class instead.
   */
  private static final Map<String, Integer> LEGACY_LINE_COUNT_RATCHET =
      Map.ofEntries(
          Map.entry("io/github/venth/vpmcp/adapter/VpWriteApiGateway.java", 2660),
          Map.entry("io/github/venth/vpmcp/adapter/BatchMutationExecutor.java", 4283),
          Map.entry("io/github/venth/vpmcp/adapter/VpApiGateway.java", 1425),
          Map.entry("io/github/venth/vpmcp/http/LoopbackHttpServer.java", 1415),
          Map.entry("io/github/venth/vpmcp/adapter/SampleFixtureGenerator.java", 1039),
          Map.entry("io/github/venth/vpmcp/adapter/RepositoryNavigationService.java", 1163),
          Map.entry("io/github/venth/vpmcp/adapter/TraceabilityService.java", 996),
          Map.entry("io/github/venth/vpmcp/domain/ElementDetailsDto.java", 861),
          Map.entry("io/github/venth/vpmcp/http/WriteRequestHandler.java", 843),
          Map.entry("io/github/venth/vpmcp/domain/linter/BpmnLintRules.java", 707),
          Map.entry("io/github/venth/vpmcp/adapter/BpmnDetailExtractor.java", 661));

  @Test
  void productionJavaFilesMustRespectLineCountRatchet() throws IOException {
    Path mainDir = Paths.get("src", "main", "java");
    List<String> violations = new ArrayList<>();
    List<String> seenLegacy = new ArrayList<>();
    try (Stream<Path> walk = Files.walk(mainDir)) {
      List<Path> javaFiles =
          walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
      assertThat(javaFiles).isNotEmpty();
      for (Path javaFile : javaFiles) {
        String key = mainDir.relativize(javaFile).toString().replace('\\', '/');
        int lines = Files.readAllLines(javaFile, StandardCharsets.UTF_8).size();
        Integer legacyLimit = LEGACY_LINE_COUNT_RATCHET.get(key);
        if (legacyLimit != null) {
          seenLegacy.add(key);
        }
        int limit = legacyLimit != null ? legacyLimit : MAX_PRODUCTION_FILE_LINES;
        if (lines > limit) {
          violations.add(String.format("%s has %d lines (limit %d)", key, lines, limit));
        }
      }
    }
    assertThat(violations)
        .as(
            "Line-count ratchet exceeded (default %d lines). Do not grow monolithic classes:"
                + " extract a dedicated per-notation delegate/extractor/handler registered by a"
                + " thin coordinator. Never raise LEGACY_LINE_COUNT_RATCHET entries; lower them as"
                + " files are refactored (v0.4.1).",
            MAX_PRODUCTION_FILE_LINES)
        .isEmpty();
    assertThat(seenLegacy)
        .as("Stale LEGACY_LINE_COUNT_RATCHET entries (file moved or deleted): remove them")
        .containsExactlyInAnyOrderElementsOf(LEGACY_LINE_COUNT_RATCHET.keySet());
  }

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
