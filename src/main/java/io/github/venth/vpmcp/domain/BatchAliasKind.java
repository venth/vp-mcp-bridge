package io.github.venth.vpmcp.domain;

public enum BatchAliasKind {
  DIAGRAM("diagram"),
  ELEMENT("element"),
  DIAGRAM_ELEMENT("diagram_element"),
  RELATIONSHIP("relationship");

  private final String wireName;

  BatchAliasKind(String wireName) {
    this.wireName = wireName;
  }

  public String getWireName() {
    return wireName;
  }
}
