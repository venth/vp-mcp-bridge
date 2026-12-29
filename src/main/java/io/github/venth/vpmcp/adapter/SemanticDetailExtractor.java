package io.github.venth.vpmcp.adapter;

import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeCreate;
import com.vp.plugin.model.IActionTypeDestroy;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActionTypeTerminate;
import com.vp.plugin.model.IActionTypeUninterpreted;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.CombinedFragmentDetailsDto;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandDto;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.ParameterDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class SemanticDetailExtractor {

  public static final int MAX_TAGGED_VALUES = 50;

  private final TextSanitizer textSanitizer;

  public SemanticDetailExtractor() {
    this(new TextSanitizer());
  }

  public SemanticDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public TaggedValuesResult extractTaggedValues(IModelElement element) {
    return extractTaggedValuesInternal(element, MAX_TAGGED_VALUES);
  }

  public List<TaggedValueDto> extractAllTaggedValues(IModelElement element) {
    return extractTaggedValuesInternal(element, 0).items();
  }

  private TaggedValuesResult extractTaggedValuesInternal(IModelElement element, int maxItems) {
    if (element == null) {
      return TaggedValuesResult.EMPTY;
    }
    ITaggedValueContainer container = element.getTaggedValues();
    if (container == null) {
      return TaggedValuesResult.EMPTY;
    }
    ITaggedValue[] rawTaggedValues = container.toTaggedValueArray();
    if (rawTaggedValues == null || rawTaggedValues.length == 0) {
      return TaggedValuesResult.EMPTY;
    }

    int initialCapacity =
        maxItems > 0 ? Math.min(rawTaggedValues.length, maxItems) : rawTaggedValues.length;
    List<TaggedValueDto> items = new ArrayList<>(initialCapacity);
    boolean truncated = false;
    for (ITaggedValue taggedValue : rawTaggedValues) {
      if (taggedValue == null) {
        continue;
      }
      String name = sanitizePlain(taggedValue.getName());
      if (name.isEmpty()) {
        continue;
      }

      IModelElement valueElement = taggedValue.getValueAsElement();
      if (valueElement == null) {
        valueElement = taggedValue.getValueAsModel();
      }
      String valueElementId = valueElement != null ? sanitizePlain(valueElement.getId()) : "";
      String value = extractTaggedValueText(taggedValue, valueElement);

      if (value.isEmpty() && valueElementId.isEmpty()) {
        continue;
      }

      if (maxItems > 0 && items.size() >= maxItems) {
        truncated = true;
        break;
      }

      String typeName = mapTaggedValueType(taggedValue.getType());
      IStereotype tagStereotype = taggedValue.getTagDefinitionStereotype();
      Optional<String> stereotype =
          tagStereotype != null ? sanitizeOptionalPlain(tagStereotype.getName()) : Optional.empty();

      items.add(
          new TaggedValueDto(name, value, typeName, optionalNonEmpty(valueElementId), stereotype));
    }

    return new TaggedValuesResult(items, truncated);
  }

  public Optional<OperationDetailsDto> extractOperationDetails(IModelElement element) {
    if (!(element instanceof IOperation)) {
      return Optional.empty();
    }
    IOperation op = (IOperation) element;

    Optional<String> visibility = normalizeVisibility(op.getVisibility());
    IModelElement returnTypeElement = op.getReturnTypeAsElement();
    if (returnTypeElement == null) {
      returnTypeElement = op.getReturnTypeAsModel();
    }
    Optional<String> returnTypeElementId =
        returnTypeElement != null
            ? sanitizeOptionalPlain(returnTypeElement.getId())
            : Optional.empty();
    String baseReturnType =
        firstNonEmpty(
            sanitizePlain(op.getReturnTypeAsText()),
            sanitizePlain(op.getReturnTypeAsString()),
            returnTypeElement != null ? sanitizePlain(returnTypeElement.getName()) : "");
    Optional<String> returnType =
        optionalNonEmpty(applyTypeModifier(baseReturnType, op.getTypeModifier()));

    List<ParameterDto> parameters = extractParameters(op.toParameterArray());
    String scopeStr = sanitizePlain(op.getScope());
    boolean isStatic = op.isStatic() || IOperation.SCOPE_CLASSIFIER.equals(scopeStr);

    return Optional.of(
        new OperationDetailsDto(
            visibility,
            returnType,
            returnTypeElementId,
            parameters,
            op.isAbstract(),
            isStatic,
            op.isLeaf(),
            op.isQuery(),
            optionalNonEmpty(scopeStr)));
  }

  public Optional<AttributeDetailsDto> extractAttributeDetails(IModelElement element) {
    if (!(element instanceof IAttribute)) {
      return Optional.empty();
    }
    IAttribute attr = (IAttribute) element;

    Optional<String> visibility = normalizeVisibility(attr.getVisibility());
    IModelElement typeElement = attr.getTypeAsElement();
    if (typeElement == null) {
      typeElement = attr.getTypeAsModel();
    }
    Optional<String> typeElementId =
        typeElement != null ? sanitizeOptionalPlain(typeElement.getId()) : Optional.empty();
    String baseType =
        firstNonEmpty(
            sanitizePlain(attr.getTypeAsText()),
            sanitizePlain(attr.getTypeAsString()),
            typeElement != null ? sanitizePlain(typeElement.getName()) : "");
    Optional<String> type = optionalNonEmpty(applyTypeModifier(baseType, attr.getTypeModifier()));

    Optional<String> multiplicity = normalizeMultiplicity(attr.getMultiplicity());
    Optional<String> initialValue =
        optionalNonEmpty(
            firstNonEmpty(
                sanitizePlain(attr.getInitialValueAsText()),
                sanitizePlain(attr.getInitialValueAsString()),
                sanitizePlain(attr.getInitialValue())));

    String scopeStr = sanitizePlain(attr.getScope());
    boolean isStatic = IAttribute.SCOPE_CLASSIFIER.equals(scopeStr);

    return Optional.of(
        new AttributeDetailsDto(
            visibility,
            type,
            typeElementId,
            multiplicity,
            initialValue,
            optionalNonEmpty(scopeStr),
            isStatic,
            attr.isReadOnly(),
            attr.isDerived()));
  }

  public Optional<MessageDetailsDto> extractMessageDetails(IModelElement element) {
    if (!(element instanceof IMessage)) {
      return Optional.empty();
    }
    IMessage msg = (IMessage) element;
    IModelElement actionType = msg.getActionType();

    String messageKind = resolveMessageKind(msg, actionType);
    Optional<String> sequenceNumber = sanitizeOptionalPlain(msg.getSequenceNumber());
    Optional<String> guard = extractMessageGuard(actionType);

    Optional<String> operationId = Optional.empty();
    Optional<String> operationName = Optional.empty();
    if (actionType instanceof IActionTypeCall) {
      IActionTypeCall callAction = (IActionTypeCall) actionType;
      IModelElement op = callAction.getOperation();
      if (op == null) {
        op = callAction.getTextReferenceAsElement();
      }
      if (op == null) {
        op = callAction.getTextReferenceAsModel();
      }
      if (op != null) {
        operationId = sanitizeOptionalPlain(op.getId());
        operationName = sanitizeOptionalPlain(op.getName());
      }
      if (operationName.isEmpty()) {
        operationName =
            optionalNonEmpty(
                firstNonEmpty(
                    sanitizePlain(callAction.getTextReferenceAsText()),
                    sanitizePlain(callAction.getTextReferenceAsString())));
      }
    }

    return Optional.of(
        new MessageDetailsDto(
            Optional.of(messageKind), sequenceNumber, guard, operationId, operationName));
  }

  public Optional<CombinedFragmentDetailsDto> extractCombinedFragmentDetails(
      IModelElement element) {
    if (!(element instanceof ICombinedFragment)) {
      return Optional.empty();
    }
    ICombinedFragment fragment = (ICombinedFragment) element;
    Optional<String> operator = sanitizeOptionalPlain(fragment.getInteractionOperator());

    IInteractionOperand[] rawOperands = fragment.toOperandArray();
    if (rawOperands == null || rawOperands.length == 0) {
      rawOperands = fragment.toInteractionOperandArray();
    }
    List<CombinedFragmentOperandDto> operands = new ArrayList<>();
    if (rawOperands != null) {
      for (IInteractionOperand operand : rawOperands) {
        if (operand == null) {
          continue;
        }
        String operandId = sanitizePlain(operand.getId());
        String operandName = sanitizePlain(operand.getName());
        IInteractionConstraint guardConstraint = operand.getGuard();
        Optional<String> guard =
            guardConstraint != null
                ? sanitizeOptionalPlain(guardConstraint.getConstraint())
                : Optional.empty();
        operands.add(new CombinedFragmentOperandDto(operandId, operandName, guard));
      }
    }

    IModelElement[] rawCovered = fragment.toCoveredLifeLineArray();
    List<String> coveredLifelineIds = new ArrayList<>();
    if (rawCovered != null) {
      for (IModelElement covered : rawCovered) {
        if (covered == null) {
          continue;
        }
        String coveredId = sanitizePlain(covered.getId());
        if (!coveredId.isEmpty()) {
          coveredLifelineIds.add(coveredId);
        }
      }
    }

    return Optional.of(new CombinedFragmentDetailsDto(operator, operands, coveredLifelineIds));
  }

  private List<ParameterDto> extractParameters(IParameter[] rawParameters) {
    if (rawParameters == null || rawParameters.length == 0) {
      return List.of();
    }
    List<ParameterDto> parameters = new ArrayList<>(rawParameters.length);
    for (IParameter param : rawParameters) {
      if (param == null) {
        continue;
      }
      String name = sanitizePlain(param.getName());
      IModelElement typeElement = param.getTypeAsElement();
      if (typeElement == null) {
        typeElement = param.getTypeAsModel();
      }
      Optional<String> typeElementId =
          typeElement != null ? sanitizeOptionalPlain(typeElement.getId()) : Optional.empty();
      String baseType =
          firstNonEmpty(
              sanitizePlain(param.getTypeAsText()),
              sanitizePlain(param.getTypeAsString()),
              typeElement != null ? sanitizePlain(typeElement.getName()) : "");
      String type = applyTypeModifier(baseType, param.getTypeModifier());
      Optional<String> direction = sanitizeOptionalPlain(param.getDirection());
      Optional<String> multiplicity = normalizeMultiplicity(param.getMultiplicity());
      Optional<String> defaultValue =
          optionalNonEmpty(
              firstNonEmpty(
                  sanitizePlain(param.getDefaultValueAsText()),
                  sanitizePlain(param.getDefaultValueAsString())));

      parameters.add(
          new ParameterDto(name, type, typeElementId, direction, multiplicity, defaultValue));
    }
    return List.copyOf(parameters);
  }

  private String extractTaggedValueText(ITaggedValue taggedValue, IModelElement valueElement) {
    int type = taggedValue.getType();
    if (type == ITaggedValue.TYPE_HTML) {
      String fromHtml = sanitizeHtml(taggedValue.getHtmlValue());
      if (!fromHtml.isEmpty()) {
        return fromHtml;
      }
    }
    if (type == ITaggedValue.TYPE_MODEL_ELEMENT && valueElement != null) {
      String elementName = sanitizePlain(valueElement.getName());
      if (!elementName.isEmpty()) {
        return elementName;
      }
    }

    String text =
        firstNonEmpty(
            sanitizePlain(taggedValue.getValueAsText()),
            sanitizePlain(taggedValue.getValueAsString()));
    if (!text.isEmpty()) {
      return text;
    }

    String htmlFallback = sanitizeHtml(taggedValue.getHtmlValue());
    if (!htmlFallback.isEmpty()) {
      return htmlFallback;
    }

    Object rawValue = taggedValue.getValue();
    if (rawValue instanceof IModelElement) {
      return sanitizePlain(((IModelElement) rawValue).getName());
    }
    if (rawValue != null) {
      return sanitizePlain(String.valueOf(rawValue));
    }
    return "";
  }

  private static String mapTaggedValueType(int type) {
    switch (type) {
      case ITaggedValue.TYPE_STRING:
        return "string";
      case ITaggedValue.TYPE_MODEL_ELEMENT:
        return "modelElement";
      case ITaggedValue.TYPE_HTML:
        return "html";
      case ITaggedValue.TYPE_MULTI_LINE_TEXT:
        return "multiLineText";
      case ITaggedValue.TYPE_INTEGER:
        return "integer";
      case ITaggedValue.TYPE_FLOATING_POINT_NUMBER:
        return "floatingPointNumber";
      case ITaggedValue.TYPE_BOOLEAN:
        return "boolean";
      case ITaggedValue.TYPE_DATE:
        return "date";
      case ITaggedValue.TYPE_TIME:
        return "time";
      case ITaggedValue.TYPE_CURRENCY:
        return "currency";
      default:
        return "unknown";
    }
  }

  private static String resolveMessageKind(IMessage msg, IModelElement actionType) {
    if (actionType instanceof IActionTypeReturn) {
      return "reply";
    }
    if (actionType instanceof IActionTypeCreate || msg.getType() == IMessage.TYPE_CREATE_MESSAGE) {
      return "create";
    }
    if (actionType instanceof IActionTypeDestroy) {
      return "destroy";
    }
    if (actionType instanceof IActionTypeSend) {
      return msg.isAsynchronous() ? "asynch" : "send";
    }
    return msg.isAsynchronous() ? "asynch" : "synch";
  }

  private Optional<String> extractMessageGuard(IModelElement actionType) {
    if (actionType == null) {
      return Optional.empty();
    }
    String raw = null;
    if (actionType instanceof IActionTypeCall) {
      raw = ((IActionTypeCall) actionType).getRecurrenceCondition();
    } else if (actionType instanceof IActionTypeCreate) {
      raw = ((IActionTypeCreate) actionType).getRecurrenceCondition();
    } else if (actionType instanceof IActionTypeDestroy) {
      raw = ((IActionTypeDestroy) actionType).getRecurrenceCondition();
    } else if (actionType instanceof IActionTypeReturn) {
      raw = ((IActionTypeReturn) actionType).getRecurrenceCondition();
    } else if (actionType instanceof IActionTypeSend) {
      raw = ((IActionTypeSend) actionType).getRecurrenceCondition();
    } else if (actionType instanceof IActionTypeTerminate) {
      raw = ((IActionTypeTerminate) actionType).getRecurrenceCondition();
    } else if (actionType instanceof IActionTypeUninterpreted) {
      raw = ((IActionTypeUninterpreted) actionType).getRecurrenceCondition();
    }
    return sanitizeOptionalPlain(raw);
  }

  private Optional<String> normalizeVisibility(String rawVisibility) {
    String clean = sanitizePlain(rawVisibility);
    if (clean.isEmpty() || IOperation.VISIBILITY_UNSPECIFIED.equalsIgnoreCase(clean)) {
      return Optional.empty();
    }
    return Optional.of(clean);
  }

  private Optional<String> normalizeMultiplicity(String rawMultiplicity) {
    String clean = sanitizePlain(rawMultiplicity);
    if (clean.isEmpty() || ITaggedValue.MULTIPLICITY_UNSPECIFIED.equalsIgnoreCase(clean)) {
      return Optional.empty();
    }
    return Optional.of(clean);
  }

  private String applyTypeModifier(String baseType, String rawModifier) {
    if (baseType.isEmpty()) {
      return "";
    }
    String modifier = sanitizePlain(rawModifier);
    if (modifier.isEmpty() || baseType.endsWith(modifier)) {
      return baseType;
    }
    return baseType + modifier;
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }

  private String sanitizeHtml(String input) {
    return textSanitizer.sanitize(input, true);
  }

  private Optional<String> sanitizeOptionalPlain(String input) {
    return optionalNonEmpty(sanitizePlain(input));
  }

  private static Optional<String> optionalNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? Optional.empty() : Optional.of(value);
  }

  private static String firstNonEmpty(String... candidates) {
    for (String candidate : candidates) {
      if (candidate != null && !candidate.isEmpty()) {
        return candidate;
      }
    }
    return "";
  }

  public static final class TaggedValuesResult {

    public static final TaggedValuesResult EMPTY = new TaggedValuesResult(List.of(), false);

    private final List<TaggedValueDto> items;
    private final boolean truncated;

    public TaggedValuesResult(List<TaggedValueDto> items, boolean truncated) {
      this.items = List.copyOf(Objects.requireNonNull(items, "items must not be null"));
      this.truncated = truncated;
    }

    public List<TaggedValueDto> items() {
      return items;
    }

    public boolean truncated() {
      return truncated;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }
      if (!(o instanceof TaggedValuesResult)) {
        return false;
      }
      TaggedValuesResult that = (TaggedValuesResult) o;
      return truncated == that.truncated && items.equals(that.items);
    }

    @Override
    public int hashCode() {
      return Objects.hash(items, truncated);
    }

    @Override
    public String toString() {
      return "TaggedValuesResult{items=" + items + ", truncated=" + truncated + "}";
    }
  }
}
