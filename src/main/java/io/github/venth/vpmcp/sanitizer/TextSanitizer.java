package io.github.venth.vpmcp.sanitizer;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TextSanitizer {

  private static final Pattern IGNORED_HTML_BLOCKS =
      Pattern.compile("(?is)<!--.*?-->|<(head|style|script)\\b[^>]*>.*?</\\1\\s*>");
  private static final Pattern LINE_BREAK_TAGS =
      Pattern.compile("(?i)<br\\s*/?>|</(p|div|li|tr|h[1-6]|blockquote|pre)\\s*>");
  private static final Pattern ANY_HTML_TAG = Pattern.compile("<[^>]+>");
  private static final Pattern HTML_ENTITY =
      Pattern.compile("&(#[0-9]{1,7}|#x[0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});");

  public String sanitize(String input) {
    return sanitize(input, false);
  }

  public String sanitize(String input, boolean stripHtml) {
    if (input == null || input.isEmpty()) {
      return "";
    }
    String cleaned = stripInvalidXmlAndSurrogates(input);
    if (!stripHtml) {
      return cleaned;
    }
    return stripInvalidXmlAndSurrogates(cleanHtml(cleaned));
  }

  private static String cleanHtml(String html) {
    String withoutBlocks = IGNORED_HTML_BLOCKS.matcher(html).replaceAll("");
    String withBreaks = LINE_BREAK_TAGS.matcher(withoutBlocks).replaceAll("\n");
    String withoutTags = ANY_HTML_TAG.matcher(withBreaks).replaceAll("");
    String decoded = decodeHtmlEntities(withoutTags);
    return normalizeLines(decoded);
  }

  private static String decodeHtmlEntities(String text) {
    Matcher matcher = HTML_ENTITY.matcher(text);
    StringBuffer sb = new StringBuffer(text.length());
    while (matcher.find()) {
      String entity = matcher.group(1);
      String replacement = resolveEntity(entity, matcher.group(0));
      matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
    }
    matcher.appendTail(sb);
    return sb.toString();
  }

  private static String resolveEntity(String entity, String fallback) {
    if (entity.startsWith("#x") || entity.startsWith("#X")) {
      return decodeCodePoint(entity.substring(2), 16);
    }
    if (entity.startsWith("#")) {
      return decodeCodePoint(entity.substring(1), 10);
    }
    switch (entity.toLowerCase(Locale.ROOT)) {
      case "nbsp":
        return " ";
      case "lt":
        return "<";
      case "gt":
        return ">";
      case "quot":
        return "\"";
      case "apos":
        return "'";
      case "amp":
        return "&";
      default:
        return fallback;
    }
  }

  private static String decodeCodePoint(String digits, int radix) {
    try {
      int codePoint = Integer.parseInt(digits, radix);
      if (!isValidXml10CodePoint(codePoint)) {
        return "";
      }
      return new String(Character.toChars(codePoint));
    } catch (IllegalArgumentException e) {
      return "";
    }
  }

  private static String normalizeLines(String text) {
    String[] rawLines = text.split("\r?\n");
    StringBuilder out = new StringBuilder(text.length());
    for (String rawLine : rawLines) {
      String trimmed = rawLine.trim();
      if (!trimmed.isEmpty()) {
        if (out.length() > 0) {
          out.append('\n');
        }
        out.append(trimmed);
      }
    }
    return out.toString();
  }

  private static String stripInvalidXmlAndSurrogates(String input) {
    int length = input.length();
    StringBuilder sb = new StringBuilder(length);
    for (int i = 0; i < length; i++) {
      char ch = input.charAt(i);
      if (Character.isHighSurrogate(ch)) {
        if (i + 1 < length && Character.isLowSurrogate(input.charAt(i + 1))) {
          sb.append(ch).append(input.charAt(i + 1));
          i++;
        }
      } else if (!Character.isLowSurrogate(ch) && isValidXml10CodePoint(ch)) {
        sb.append(ch);
      }
    }
    return sb.toString();
  }

  private static boolean isValidXml10CodePoint(int cp) {
    return cp == 0x09
        || cp == 0x0A
        || cp == 0x0D
        || (cp >= 0x20 && cp <= 0xD7FF)
        || (cp >= 0xE000 && cp <= 0xFFFD)
        || (cp >= 0x10000 && cp <= 0x10FFFF);
  }
}
