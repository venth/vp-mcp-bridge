package io.github.venth.vpmcp.domain;

import java.util.regex.Pattern;

public final class IdValidator {

  private static final Pattern ID_PATTERN = Pattern.compile("^[a-zA-Z0-9._:-]{1,128}$");

  private IdValidator() {}

  public static boolean isValid(String id) {
    return id != null && ID_PATTERN.matcher(id).matches();
  }

  public static String requireValid(String id) {
    if (!isValid(id)) {
      throw new IllegalArgumentException("Invalid identifier");
    }
    return id;
  }
}
