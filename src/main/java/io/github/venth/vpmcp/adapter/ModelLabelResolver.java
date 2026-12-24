package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.property.IModelProperty;
import java.util.List;
import java.util.Objects;

public final class ModelLabelResolver {

  private static final List<String> CLASSIFIER_PROPERTY_NAMES =
      List.of("baseClassifier", "referencedActor", "classifier", "type");

  public static final class ResolvedLabel {
    private final String name;
    private final String classifierId;

    public ResolvedLabel(String name, String classifierId) {
      this.name = Objects.requireNonNull(name, "name must not be null");
      this.classifierId = classifierId;
    }

    public String name() {
      return name;
    }

    public String classifierId() {
      return classifierId;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }
      if (!(o instanceof ResolvedLabel)) {
        return false;
      }
      ResolvedLabel that = (ResolvedLabel) o;
      return name.equals(that.name) && Objects.equals(classifierId, that.classifierId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(name, classifierId);
    }

    @Override
    public String toString() {
      return "ResolvedLabel{name='" + name + "', classifierId='" + classifierId + "'}";
    }
  }

  public ResolvedLabel resolve(IModelElement element) {
    return resolve(element, null);
  }

  public ResolvedLabel resolve(IModelElement element, IShapeUIModel shape) {
    String rawName = element != null ? safeTrim(element.getName()) : "";
    ClassifierInfo classifier = element != null ? resolveClassifier(element) : ClassifierInfo.EMPTY;
    String classifierName = classifier.name;
    String classifierId = classifier.id;

    if (!rawName.isEmpty() && !classifierName.isEmpty()) {
      if (rawName.equals(classifierName) || rawName.contains(": " + classifierName)) {
        return new ResolvedLabel(rawName, classifierId);
      }
      return new ResolvedLabel(rawName + " : " + classifierName, classifierId);
    }
    if (!classifierName.isEmpty()) {
      return new ResolvedLabel(": " + classifierName, classifierId);
    }
    if (!rawName.isEmpty()) {
      return new ResolvedLabel(rawName, null);
    }
    String fallback = shape != null ? safeTrim(shape.getCustomText()) : "";
    return new ResolvedLabel(fallback, null);
  }

  private static ClassifierInfo resolveClassifier(IModelElement element) {
    for (String propName : CLASSIFIER_PROPERTY_NAMES) {
      IModelProperty prop = element.getModelPropertyByName(propName);
      if (prop == null) {
        continue;
      }
      Object val = prop.getValue();
      ClassifierInfo candidate = extractClassifier(val);
      if (!candidate.name.isEmpty()) {
        return candidate;
      }
    }
    return ClassifierInfo.EMPTY;
  }

  private static ClassifierInfo extractClassifier(Object val) {
    if (val instanceof IModelElement) {
      IModelElement ref = (IModelElement) val;
      String name = safeTrim(ref.getName());
      if (name.isEmpty()) {
        return ClassifierInfo.EMPTY;
      }
      String id = safeTrim(ref.getId());
      return new ClassifierInfo(name, id.isEmpty() ? null : id);
    }
    if (val instanceof String) {
      String name = safeTrim((String) val);
      return name.isEmpty() ? ClassifierInfo.EMPTY : new ClassifierInfo(name, null);
    }
    return ClassifierInfo.EMPTY;
  }

  private static String safeTrim(String value) {
    return value == null ? "" : value.trim();
  }

  private static final class ClassifierInfo {
    static final ClassifierInfo EMPTY = new ClassifierInfo("", null);

    final String name;
    final String id;

    ClassifierInfo(String name, String id) {
      this.name = name;
      this.id = id;
    }
  }
}
