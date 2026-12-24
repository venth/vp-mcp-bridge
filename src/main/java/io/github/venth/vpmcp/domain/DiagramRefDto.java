package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class DiagramRefDto {

  private final String id;
  private final String name;
  private final String type;

  public DiagramRefDto(String id, String name, String type) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.type = Objects.requireNonNull(type, "type must not be null");
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getType() {
    return type;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof DiagramRefDto)) {
      return false;
    }
    DiagramRefDto that = (DiagramRefDto) o;
    return id.equals(that.id) && name.equals(that.name) && type.equals(that.type);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, type);
  }

  @Override
  public String toString() {
    return "DiagramRefDto{id='" + id + "', name='" + name + "', type='" + type + "'}";
  }
}
