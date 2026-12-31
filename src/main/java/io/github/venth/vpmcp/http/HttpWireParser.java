package io.github.venth.vpmcp.http;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Minimal HTTP/1.x request-line, header, and fixed-length body parser for the loopback server. */
final class HttpWireParser {

  private HttpWireParser() {}

  static ParsedHttpRequest parseRequest(BufferedInputStream in, int maxHeaderBytes)
      throws IOException {
    HeaderByteBudget budget = new HeaderByteBudget(maxHeaderBytes);
    String requestLine = readHeaderLine(in, budget, true);
    if (requestLine == null) {
      return null;
    }

    int firstSpace = requestLine.indexOf(' ');
    int secondSpace = firstSpace > 0 ? requestLine.indexOf(' ', firstSpace + 1) : -1;
    int extraSpace = secondSpace > 0 ? requestLine.indexOf(' ', secondSpace + 1) : -1;
    if (firstSpace <= 0
        || secondSpace <= firstSpace + 1
        || secondSpace >= requestLine.length() - 1
        || extraSpace != -1) {
      throw new BadRequestException("Malformed HTTP request line");
    }

    String method = requestLine.substring(0, firstSpace);
    String rawTarget = requestLine.substring(firstSpace + 1, secondSpace);
    String version = requestLine.substring(secondSpace + 1);

    if (!isValidHttpToken(method)) {
      throw new BadRequestException("Invalid HTTP method");
    }
    if (!"HTTP/1.1".equals(version) && !"HTTP/1.0".equals(version)) {
      throw new BadRequestException("Unsupported HTTP version");
    }
    if (!rawTarget.startsWith("/")) {
      throw new BadRequestException("Request target must start with '/'");
    }

    String rawPath;
    String rawQuery;
    try {
      URI uri = new URI(rawTarget);
      rawPath = uri.getRawPath();
      rawQuery = uri.getRawQuery() != null ? uri.getRawQuery() : "";
    } catch (URISyntaxException e) {
      throw new BadRequestException("Malformed request URI");
    }
    if (rawPath == null || rawPath.isEmpty()) {
      throw new BadRequestException("Missing request path");
    }

    Map<String, List<String>> headers = new LinkedHashMap<>();
    while (true) {
      String line = readHeaderLine(in, budget, false);
      if (line == null) {
        throw new BadRequestException("Incomplete HTTP headers");
      }
      if (line.isEmpty()) {
        break;
      }
      int colon = line.indexOf(':');
      if (colon <= 0) {
        throw new BadRequestException("Malformed HTTP header");
      }
      String rawName = line.substring(0, colon);
      if (!isValidHttpToken(rawName)) {
        throw new BadRequestException("Invalid HTTP header name");
      }
      String name = rawName.toLowerCase(Locale.ROOT);
      String value = line.substring(colon + 1).trim();
      headers.computeIfAbsent(name, k -> new ArrayList<>(1)).add(value);
    }

    long contentLength = parseContentLength(headers.get("content-length"));
    return new ParsedHttpRequest(method, rawPath, rawQuery, headers, contentLength);
  }

  static String readRequestBody(InputStream in, ParsedHttpRequest request) throws IOException {
    if (request.headers.containsKey("transfer-encoding")) {
      throw new BadRequestException("Transfer-Encoding is not supported; provide Content-Length");
    }
    int length = (int) request.contentLength;
    if (length == 0) {
      return "";
    }
    byte[] buffer = new byte[length];
    int offset = 0;
    while (offset < length) {
      int read = in.read(buffer, offset, length - offset);
      if (read == -1) {
        throw new BadRequestException("Incomplete HTTP request body");
      }
      offset += read;
    }
    return new String(buffer, StandardCharsets.UTF_8);
  }

  private static long parseContentLength(List<String> values) {
    if (values == null || values.isEmpty()) {
      return 0L;
    }
    if (values.size() > 1) {
      throw new BadRequestException("Multiple Content-Length headers are not allowed");
    }
    String raw = values.get(0);
    if (raw.isEmpty()) {
      throw new BadRequestException("Empty Content-Length header");
    }
    try {
      long parsed = Long.parseLong(raw);
      if (parsed < 0) {
        throw new BadRequestException("Negative Content-Length header");
      }
      return parsed;
    } catch (NumberFormatException e) {
      throw new BadRequestException("Invalid Content-Length header");
    }
  }

  private static String readHeaderLine(
      InputStream in, HeaderByteBudget budget, boolean allowImmediateEof) throws IOException {
    ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream(128);
    boolean readAny = false;
    while (true) {
      int b = in.read();
      if (b == -1) {
        if (!readAny && allowImmediateEof) {
          return null;
        }
        throw new BadRequestException("Unexpected EOF while reading HTTP headers");
      }
      readAny = true;
      budget.consumeByte();
      if (b == '\n') {
        break;
      }
      lineBuffer.write(b);
    }

    byte[] raw = lineBuffer.toByteArray();
    int len = raw.length;
    if (len > 0 && raw[len - 1] == '\r') {
      len--;
    }
    return new String(raw, 0, len, StandardCharsets.ISO_8859_1);
  }

  private static boolean isValidHttpToken(String token) {
    if (token.isEmpty()) {
      return false;
    }
    for (int i = 0; i < token.length(); i++) {
      char c = token.charAt(i);
      boolean alphaNum = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
      boolean symbol = "!#$%&'*+-.^_`|~".indexOf(c) >= 0;
      if (!alphaNum && !symbol) {
        return false;
      }
    }
    return true;
  }

  private static final class HeaderByteBudget {

    private final int maxBytes;
    private int usedBytes;

    HeaderByteBudget(int maxBytes) {
      this.maxBytes = maxBytes;
    }

    void consumeByte() {
      usedBytes++;
      if (usedBytes > maxBytes) {
        throw new BadRequestException("HTTP headers exceed maximum allowed size");
      }
    }
  }

  static final class ParsedHttpRequest {

    final String method;
    final String rawPath;
    final String rawQuery;
    final Map<String, List<String>> headers;
    final long contentLength;

    ParsedHttpRequest(
        String method,
        String rawPath,
        String rawQuery,
        Map<String, List<String>> headers,
        long contentLength) {
      this.method = method;
      this.rawPath = rawPath;
      this.rawQuery = rawQuery;
      this.headers = headers;
      this.contentLength = contentLength;
    }
  }

  static final class BadRequestException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    BadRequestException(String message) {
      super(message);
    }
  }
}
