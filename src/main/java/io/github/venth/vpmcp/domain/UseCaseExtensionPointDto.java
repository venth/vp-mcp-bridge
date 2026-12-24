package io.github.venth.vpmcp.domain;

import java.util.Objects;

public final class UseCaseExtensionPointDto {

  private final String id;
  private final String name;
  private final int sequenceNumber;

  public UseCaseExtensionPointDto(String id, String name, int sequenceNumber) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.name = Objects.requireNonNull(name, "name must not be null");
    this.sequenceNumber = sequenceNumber;
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public int getSequenceNumber() {
    return sequenceNumber;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof UseCaseExtensionPointDto)) {
      return false;
    }
    UseCaseExtensionPointDto that = (UseCaseExtensionPointDto) o;
    return sequenceNumber == that.sequenceNumber && id.equals(that.id) && name.equals(that.name);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, name, sequenceNumber);
  }

  @Override
  public String toString() {
    return "UseCaseExtensionPointDto{id='"
        + id
        + "', name='"
        + name
        + "', sequenceNumber="
        + sequenceNumber
        + "}";
  }
}
