package io.github.venth.vpmcp.sanitizer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TextSanitizerTest {

  private TextSanitizer sanitizer;

  @BeforeEach
  void setUp() {
    sanitizer = new TextSanitizer();
  }

  @Test
  void shouldConvertNullToEmptyString() {
    assertThat(sanitizer.sanitize(null)).isEmpty();
    assertThat(sanitizer.sanitize(null, false)).isEmpty();
    assertThat(sanitizer.sanitize(null, true)).isEmpty();
  }

  @Test
  void shouldPreserveValidUnicodeCharsAndAllowedXmlWhitespace() {
    String input = "Café naïve résumé\tline 1\nline 2\r\nend";

    assertThat(sanitizer.sanitize(input)).isEqualTo(input);
  }

  @Test
  void shouldRemoveIllegalXml10ControlCharactersAndNonCharacters() {
    StringBuilder dirty = new StringBuilder();
    dirty.append("A");
    for (char c = 0x00; c <= 0x08; c++) {
      dirty.append(c);
    }
    dirty.append('\t');
    dirty.append('\n');
    dirty.append((char) 0x0B);
    dirty.append((char) 0x0C);
    dirty.append('\r');
    for (char c = 0x0E; c <= 0x1F; c++) {
      dirty.append(c);
    }
    dirty.append("B");
    dirty.append('\uFFFE');
    dirty.append('\uFFFF');
    dirty.append("C");

    assertThat(sanitizer.sanitize(dirty.toString())).isEqualTo("A\t\n\rBC");
  }

  @Test
  void shouldPreserveValidUtf16SurrogatePairs() {
    String emojiText = "Diagram \uD83D\uDE80 Architecture \uD83D\uDD27";

    assertThat(sanitizer.sanitize(emojiText)).isEqualTo(emojiText);
  }

  @Test
  void shouldStripUnpairedAndReversedUtf16Surrogates() {
    String lonelyHighAtEnd = "Start\uD83D";
    String lonelyHighInMiddle = "Start\uD83DMiddle";
    String lonelyLowAtStart = "\uDE80End";
    String reversedPair = "X\uDE80\uD83DY";
    String highFollowedByValidPair = "A\uD83D\uD83D\uDE80B";

    assertThat(sanitizer.sanitize(lonelyHighAtEnd)).isEqualTo("Start");
    assertThat(sanitizer.sanitize(lonelyHighInMiddle)).isEqualTo("StartMiddle");
    assertThat(sanitizer.sanitize(lonelyLowAtStart)).isEqualTo("End");
    assertThat(sanitizer.sanitize(reversedPair)).isEqualTo("XY");
    assertThat(sanitizer.sanitize(highFollowedByValidPair)).isEqualTo("A\uD83D\uDE80B");
  }

  @Test
  void shouldKeepHtmlTagsWhenStripHtmlIsFalse() {
    String html = "<p>Hello &amp; <b>World</b></p>";

    assertThat(sanitizer.sanitize(html, false)).isEqualTo(html);
  }

  @Test
  void shouldStripVisualParadigmHtmlDocumentationWhenRequested() {
    String vpHtml =
        "<html>\n"
            + "  <head>\n"
            + "    <style type=\"text/css\">body { font-family: Dialog; font-size: 12px; }</style>\n"
            + "    <script>alert('x');</script>\n"
            + "  </head>\n"
            + "  <body>\n"
            + "    <!-- VP comment -->\n"
            + "    <p>First paragraph &amp; <b>bold text</b>.</p>\n"
            + "    <p>Second&nbsp;paragraph with &lt;tag&gt; and &quot;quote&quot;<br/>new line.</p>\n"
            + "  </body>\n"
            + "</html>";

    String cleaned = sanitizer.sanitize(vpHtml, true);

    assertThat(cleaned)
        .isEqualTo(
            "First paragraph & bold text.\nSecond paragraph with <tag> and \"quote\"\nnew line.");
  }

  @Test
  void shouldSanitizeIllegalCharactersDecodedFromNumericHtmlEntities() {
    String sneakyHtml = "<p>Safe&#0;&#x0B;&#xD800;&#xFFFF;&#65;&#x42;&amp;lt;</p>";

    assertThat(sanitizer.sanitize(sneakyHtml, true)).isEqualTo("SafeAB&lt;");
  }
}
