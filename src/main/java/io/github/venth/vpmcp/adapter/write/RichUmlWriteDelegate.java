package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeCreate;
import com.vp.plugin.model.IActionTypeDestroy;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IDataType;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInterface;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Validation, type resolution, and mutation helpers for rich UML attributes, operations, lifelines,
 * and messages.
 */
public final class RichUmlWriteDelegate {

  private final VpWriteSupport support;

  public RichUmlWriteDelegate(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public static void validateAttributeSpec(AttributeSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getVisibility() != null
        && !AttributeSpec.isSupportedVisibility(spec.getVisibility())) {
      throw new VpValidationException("Unsupported attribute visibility: " + spec.getVisibility());
    }
    if (spec.getType() != null && spec.getTypeId() != null) {
      throw new VpValidationException("attribute.type and attribute.typeId are mutually exclusive");
    }
    if (spec.getTypeId() != null) {
      VpWriteSupport.requireValidId(spec.getTypeId(), "attribute.typeId");
    }
  }

  public static void validateOperationSpec(OperationSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getVisibility() != null
        && !AttributeSpec.isSupportedVisibility(spec.getVisibility())) {
      throw new VpValidationException("Unsupported operation visibility: " + spec.getVisibility());
    }
    if (spec.getReturnType() != null && spec.getReturnTypeId() != null) {
      throw new VpValidationException(
          "operation.returnType and operation.returnTypeId are mutually exclusive");
    }
    if (spec.getReturnTypeId() != null) {
      VpWriteSupport.requireValidId(spec.getReturnTypeId(), "operation.returnTypeId");
    }
    if (spec.hasParameters()) {
      for (ParameterSpec param : spec.getParameters()) {
        if (param == null) {
          throw new VpValidationException("operation.parameters must not contain null entries");
        }
        if (param.getName() == null || param.getName().isBlank()) {
          throw new VpValidationException("operation.parameters[].name is required");
        }
        VpWriteSupport.validateOptionalName(param.getName());
        if (param.getType() != null && param.getTypeId() != null) {
          throw new VpValidationException(
              "operation.parameters[].type and typeId are mutually exclusive");
        }
        if (param.getTypeId() != null) {
          VpWriteSupport.requireValidId(param.getTypeId(), "operation.parameters[].typeId");
        }
        if (param.getDirection() != null
            && !ParameterSpec.isSupportedDirection(param.getDirection())) {
          throw new VpValidationException(
              "Unsupported parameter direction: " + param.getDirection());
        }
      }
    }
  }

  public static void validateBaseClassifierId(String baseClassifierId, boolean allowEmptyDetach) {
    if (baseClassifierId == null) {
      return;
    }
    if (baseClassifierId.isEmpty()) {
      if (!allowEmptyDetach) {
        throw new VpValidationException("baseClassifierId must not be empty");
      }
      return;
    }
    VpWriteSupport.requireValidId(baseClassifierId, "baseClassifierId");
  }

  public IModelElement resolveOptionalTypeElement(
      IProject project, AttributeSpec spec, String fieldName) {
    if (spec == null || spec.getTypeId() == null) {
      return null;
    }
    return resolveTypeElement(project, spec.getTypeId(), fieldName);
  }

  public IModelElement resolveOptionalReturnTypeElement(
      IProject project, OperationSpec spec, String fieldName) {
    if (spec == null || spec.getReturnTypeId() == null) {
      return null;
    }
    return resolveTypeElement(project, spec.getReturnTypeId(), fieldName);
  }

  public List<IModelElement> resolveParameterTypeElements(IProject project, OperationSpec spec) {
    if (spec == null || !spec.hasParameters()) {
      return List.of();
    }
    List<IModelElement> resolved = new ArrayList<>(spec.getParameters().size());
    for (ParameterSpec param : spec.getParameters()) {
      if (param.getTypeId() != null) {
        resolved.add(
            resolveTypeElement(project, param.getTypeId(), "operation.parameters[].typeId"));
      } else {
        resolved.add(null);
      }
    }
    return resolved;
  }

  public IModelElement resolveTypeElement(IProject project, String typeId, String fieldName) {
    IModelElement target = support.findModelElementById(project, typeId);
    if (target == null) {
      throw new VpNotFoundException("Type element not found for " + fieldName + ": " + typeId);
    }
    if (!isSupportedTypeElement(target)) {
      throw new VpValidationException(
          fieldName
              + " must reference a Class, Interface, Component, Actor, or DataType, got: "
              + support.sanitizePlain(target.getModelType()));
    }
    return target;
  }

  public IModelElement resolveOptionalBaseClassifier(IProject project, String baseClassifierId) {
    if (baseClassifierId == null || baseClassifierId.isEmpty()) {
      return null;
    }
    IModelElement target = support.findModelElementById(project, baseClassifierId);
    if (target == null) {
      throw new VpNotFoundException("Base classifier not found: " + baseClassifierId);
    }
    if (!(target instanceof IClass)
        && !(target instanceof IInterface)
        && !(target instanceof IComponent)
        && !(target instanceof IActor)) {
      throw new VpValidationException(
          "baseClassifierId must reference a Class, Interface, Component, or Actor, got: "
              + support.sanitizePlain(target.getModelType()));
    }
    return target;
  }

  public static boolean isSupportedTypeElement(IModelElement target) {
    return target instanceof IClass
        || target instanceof IInterface
        || target instanceof IComponent
        || target instanceof IActor
        || target instanceof IDataType;
  }

  public static void applyAttributeSpec(
      IAttribute attr, AttributeSpec spec, IModelElement resolvedTypeElement) {
    if (spec.getVisibility() != null) {
      attr.setVisibility(mapAttributeVisibility(spec.getVisibility()));
    }
    if (spec.getType() != null) {
      if (spec.getType().isEmpty()) {
        attr.setType((IModelElement) null);
        attr.setType("");
      } else {
        attr.setType(spec.getType());
      }
    } else if (resolvedTypeElement != null) {
      attr.setType(resolvedTypeElement);
    }
    if (spec.getMultiplicity() != null) {
      if (spec.getMultiplicity().isEmpty()) {
        attr.setMultiplicity(IAttribute.MULTIPLICITY_UNSPECIFIED);
      } else {
        attr.setMultiplicity(spec.getMultiplicity());
      }
    }
    if (spec.getInitialValue() != null) {
      attr.setInitialValue(spec.getInitialValue());
    }
    if (spec.getIsStatic() != null) {
      attr.setScope(spec.getIsStatic() ? IAttribute.SCOPE_CLASSIFIER : IAttribute.SCOPE_INSTANCE);
    }
  }

  public static void applyOperationSpec(
      IOperation op,
      OperationSpec spec,
      IModelElement resolvedReturnType,
      List<IModelElement> resolvedParamTypes,
      VpModelElementFactory factory) {
    if (spec.getVisibility() != null) {
      op.setVisibility(mapOperationVisibility(spec.getVisibility()));
    }
    if (spec.getReturnType() != null) {
      if (spec.getReturnType().isEmpty()) {
        op.setReturnType((IModelElement) null);
        op.setReturnType("");
      } else {
        op.setReturnType(spec.getReturnType());
      }
    } else if (resolvedReturnType != null) {
      op.setReturnType(resolvedReturnType);
    }
    if (spec.getIsStatic() != null) {
      op.setStatic(spec.getIsStatic());
      op.setScope(spec.getIsStatic() ? IOperation.SCOPE_CLASSIFIER : IOperation.SCOPE_INSTANCE);
    }
    if (spec.getIsAbstract() != null) {
      op.setAbstract(spec.getIsAbstract());
    }
    if (spec.hasParameters()) {
      IParameter[] existing = op.toParameterArray();
      if (existing != null) {
        for (IParameter oldParam : existing) {
          if (oldParam != null) {
            op.removeParameter(oldParam);
            oldParam.delete();
          }
        }
      }
      List<ParameterSpec> params = spec.getParameters();
      for (int i = 0; i < params.size(); i++) {
        ParameterSpec paramSpec = params.get(i);
        IModelElement paramTypeElem =
            i < resolvedParamTypes.size() ? resolvedParamTypes.get(i) : null;
        IParameter param = factory.createParameter();
        param.setName(paramSpec.getName());
        if (paramSpec.getType() != null) {
          param.setType(paramSpec.getType());
        } else if (paramTypeElem != null) {
          param.setType(paramTypeElem);
        }
        if (paramSpec.getDirection() != null) {
          param.setDirection(mapParameterDirection(paramSpec.getDirection()));
        }
        if (paramSpec.getMultiplicity() != null) {
          if (paramSpec.getMultiplicity().isEmpty()) {
            param.setMultiplicity(IParameter.MULTIPLICITY_UNSPECIFIED);
          } else {
            param.setMultiplicity(paramSpec.getMultiplicity());
          }
        }
        if (paramSpec.getDefaultValue() != null) {
          param.setDefaultValue(paramSpec.getDefaultValue());
        }
        op.addParameter(param);
      }
    }
  }

  public static void applyBaseClassifier(
      IInteractionLifeLine lifeline,
      String baseClassifierId,
      IModelElement resolvedBaseClassifier) {
    if (baseClassifierId.isEmpty()) {
      lifeline.setBaseClassifier((IModelElement) null);
      lifeline.setBaseClassifier("");
    } else if (resolvedBaseClassifier != null) {
      lifeline.setBaseClassifier(resolvedBaseClassifier);
    }
  }

  public static void applyMessageOptions(
      IMessage message,
      String messageKind,
      IOperation operation,
      String guard,
      VpModelElementFactory factory) {
    switch (messageKind) {
      case "synch":
        {
          IActionTypeCall action = factory.createActionTypeCall();
          action.setAsynchronous(false);
          if (operation != null) {
            action.setOperation(operation);
          }
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "asynch":
        {
          IActionTypeCall action = factory.createActionTypeCall();
          action.setAsynchronous(true);
          if (operation != null) {
            action.setOperation(operation);
          }
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(true);
          message.setActionType(action);
          break;
        }
      case "reply":
        {
          IActionTypeReturn action = factory.createActionTypeReturn();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "create":
        {
          IActionTypeCreate action = factory.createActionTypeCreate();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setType(IMessage.TYPE_CREATE_MESSAGE);
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "destroy":
        {
          IActionTypeDestroy action = factory.createActionTypeDestroy();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      case "send":
        {
          IActionTypeSend action = factory.createActionTypeSend();
          action.setAsynchronous(false);
          if (guard != null) {
            action.setRecurrenceCondition(guard);
          }
          message.setAsynchronous(false);
          message.setActionType(action);
          break;
        }
      default:
        throw new VpValidationException("Unsupported messageKind: " + messageKind);
    }
  }

  private static String mapAttributeVisibility(String visibility) {
    switch (visibility) {
      case "public":
        return IAttribute.VISIBILITY_PUBLIC;
      case "private":
        return IAttribute.VISIBILITY_PRIVATE;
      case "protected":
        return IAttribute.VISIBILITY_PROTECTED;
      case "package":
        return IAttribute.VISIBILITY_PACKAGE;
      default:
        throw new VpValidationException("Unsupported attribute visibility: " + visibility);
    }
  }

  private static String mapOperationVisibility(String visibility) {
    switch (visibility) {
      case "public":
        return IOperation.VISIBILITY_PUBLIC;
      case "private":
        return IOperation.VISIBILITY_PRIVATE;
      case "protected":
        return IOperation.VISIBILITY_PROTECTED;
      case "package":
        return IOperation.VISIBILITY_PACKAGE;
      default:
        throw new VpValidationException("Unsupported operation visibility: " + visibility);
    }
  }

  private static String mapParameterDirection(String direction) {
    switch (direction) {
      case "in":
        return IParameter.DIRECTION_IN;
      case "out":
        return IParameter.DIRECTION_OUT;
      case "inout":
        return IParameter.DIRECTION_INOUT;
      case "return":
        return IParameter.DIRECTION_RETURN;
      default:
        throw new VpValidationException("Unsupported parameter direction: " + direction);
    }
  }
}
