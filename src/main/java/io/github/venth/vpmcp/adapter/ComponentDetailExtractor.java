package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IConnector;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.IUsage;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentEdgeSummaryDto;
import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.Objects;
import java.util.Optional;

public final class ComponentDetailExtractor {

  private final TextSanitizer textSanitizer;

  public ComponentDetailExtractor() {
    this(new TextSanitizer());
  }

  public ComponentDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public Optional<ComponentDetailsDto> extractDetails(IModelElement element) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IPort) {
      IPort port = (IPort) element;
      TypeInfo typeInfo = extractPortType(port);
      IModelElement parent = port.getParent();
      String ownerId = parent != null ? sanitizePlain(parent.getId()) : null;
      String multiplicity = normalizeUnspecified(sanitizePlain(port.getMultiplicity()));
      String visibility = normalizeUnspecified(sanitizePlain(port.getVisibility()));
      ComponentDetailsDto dto =
          ComponentDetailsDto.port(
              port.isService(),
              port.isBehavior(),
              port.isConjugated(),
              typeInfo.typeId,
              typeInfo.typeName,
              ownerId,
              multiplicity,
              visibility);
      return Optional.of(dto);
    }
    if (element instanceof IComponent) {
      IComponent component = (IComponent) element;
      if (component.isIndirectlyInstantiated()) {
        return Optional.of(ComponentDetailsDto.component(true));
      }
      return Optional.empty();
    }
    return Optional.empty();
  }

  public Optional<ComponentNodeSummaryDto> extractNodeSummary(
      IModelElement element, IShapeUIModel shape) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IPort) {
      IPort port = (IPort) element;
      TypeInfo typeInfo = extractPortType(port);
      String parentId = resolveModelParentId(port, shape);
      String multiplicity = normalizeUnspecified(sanitizePlain(port.getMultiplicity()));
      ComponentNodeSummaryDto summary =
          new ComponentNodeSummaryDto(
              parentId,
              port.isService(),
              port.isBehavior(),
              port.isConjugated(),
              typeInfo.typeName,
              multiplicity,
              null);
      return Optional.of(summary);
    }
    if (element instanceof IComponent) {
      IComponent component = (IComponent) element;
      String parentId = resolveNestedComponentParentId(component, shape);
      Boolean indirectlyInstantiated = component.isIndirectlyInstantiated() ? Boolean.TRUE : null;
      ComponentNodeSummaryDto summary =
          new ComponentNodeSummaryDto(
              parentId, null, null, null, null, null, indirectlyInstantiated);
      return summary.isEmpty() ? Optional.empty() : Optional.of(summary);
    }
    return Optional.empty();
  }

  public Optional<ComponentEdgeSummaryDto> extractEdgeSummary(IModelElement element) {
    if (element == null) {
      return Optional.empty();
    }
    if (element instanceof IConnector) {
      return Optional.of(new ComponentEdgeSummaryDto("connector"));
    }
    if (element instanceof IRealization) {
      return Optional.of(new ComponentEdgeSummaryDto("provided_interface"));
    }
    if (element instanceof IUsage) {
      return Optional.of(new ComponentEdgeSummaryDto("required_interface"));
    }
    return Optional.empty();
  }

  private TypeInfo extractPortType(IPort port) {
    IModelElement typeModel = port.getTypeAsModel();
    if (typeModel == null) {
      typeModel = port.getTypeAsElement();
    }
    if (typeModel != null) {
      String typeId = sanitizePlain(typeModel.getId());
      String typeName = sanitizePlain(typeModel.getName());
      if (typeName.isEmpty()) {
        typeName = sanitizePlain(port.getTypeAsString());
      }
      return new TypeInfo(typeId.isEmpty() ? null : typeId, typeName.isEmpty() ? null : typeName);
    }
    String rawType = sanitizePlain(port.getTypeAsString());
    if (rawType.isEmpty()) {
      rawType = sanitizePlain(port.getTypeAsText());
    }
    return new TypeInfo(null, rawType.isEmpty() ? null : rawType);
  }

  private String resolveModelParentId(IPort port, IShapeUIModel shape) {
    IModelElement parent = port.getParent();
    if (isValidPortOwner(parent)) {
      String id = sanitizePlain(parent.getId());
      if (!id.isEmpty()) {
        return id;
      }
    }
    if (shape != null) {
      IDiagramElement shapeParent = shape.getParent();
      if (shapeParent != null && isValidPortOwner(shapeParent.getModelElement())) {
        String id = sanitizePlain(shapeParent.getModelElement().getId());
        if (!id.isEmpty()) {
          return id;
        }
      }
    }
    return null;
  }

  private static boolean isValidPortOwner(IModelElement candidate) {
    return candidate instanceof IComponent
        || candidate instanceof IClass
        || candidate instanceof INode
        || candidate instanceof IPort;
  }

  private String resolveNestedComponentParentId(IComponent component, IShapeUIModel shape) {
    IModelElement parent = component.getParent();
    if (parent instanceof IComponent || parent instanceof INode) {
      String id = sanitizePlain(parent.getId());
      if (!id.isEmpty()) {
        return id;
      }
    }
    if (shape != null) {
      IDiagramElement shapeParent = shape.getParent();
      if (shapeParent != null) {
        IModelElement modelParent = shapeParent.getModelElement();
        if (modelParent instanceof IComponent || modelParent instanceof INode) {
          String id = sanitizePlain(modelParent.getId());
          if (!id.isEmpty()) {
            return id;
          }
        }
      }
    }
    return null;
  }

  private static String normalizeUnspecified(String value) {
    if (value == null || value.isEmpty()) {
      return null;
    }
    if ("Unspecified".equalsIgnoreCase(value) || "unspecified".equalsIgnoreCase(value)) {
      return null;
    }
    return value;
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }

  private static final class TypeInfo {
    final String typeId;
    final String typeName;

    TypeInfo(String typeId, String typeName) {
      this.typeId = typeId;
      this.typeName = typeName;
    }
  }
}
