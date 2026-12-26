package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IBPIntermediateEvent;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.ITestCase;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.adapter.ModelLabelResolver;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport.DiagramViewImpact;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Create, update, and confirmed-delete write operations for Visual Paradigm model elements. */
public final class ElementWriteDelegate {

  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final Supplier<VpModelElementFactory> factorySupplier;
  private final VpWriteSupport support;
  private final VpWriteDtoAssembler dtoAssembler;
  private final ModelLabelResolver modelLabelResolver;
  private final BpmnWriteValidator bpmnWriteValidator;
  private final ActivityStateWriteDelegate activityStateWriteDelegate;
  private final ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate;
  private final RequirementWriteDelegate requirementWriteDelegate;
  private final RichUmlWriteDelegate richUmlWriteDelegate;

  public ElementWriteDelegate(
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<VpModelElementFactory> factorySupplier,
      VpWriteSupport support,
      VpWriteDtoAssembler dtoAssembler,
      ModelLabelResolver modelLabelResolver,
      BpmnWriteValidator bpmnWriteValidator,
      ActivityStateWriteDelegate activityStateWriteDelegate,
      ComponentDeploymentWriteDelegate componentDeploymentWriteDelegate,
      RequirementWriteDelegate requirementWriteDelegate,
      RichUmlWriteDelegate richUmlWriteDelegate) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.factorySupplier =
        Objects.requireNonNull(factorySupplier, "factorySupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.dtoAssembler = Objects.requireNonNull(dtoAssembler, "dtoAssembler must not be null");
    this.modelLabelResolver =
        Objects.requireNonNull(modelLabelResolver, "modelLabelResolver must not be null");
    this.bpmnWriteValidator =
        Objects.requireNonNull(bpmnWriteValidator, "bpmnWriteValidator must not be null");
    this.activityStateWriteDelegate =
        Objects.requireNonNull(
            activityStateWriteDelegate, "activityStateWriteDelegate must not be null");
    this.componentDeploymentWriteDelegate =
        Objects.requireNonNull(
            componentDeploymentWriteDelegate, "componentDeploymentWriteDelegate must not be null");
    this.requirementWriteDelegate =
        Objects.requireNonNull(
            requirementWriteDelegate, "requirementWriteDelegate must not be null");
    this.richUmlWriteDelegate =
        Objects.requireNonNull(richUmlWriteDelegate, "richUmlWriteDelegate must not be null");
  }

  public ElementDetailsDto updateElement(String elementId, UpdateElementRequest request) {
    VpWriteSupport.requireValidId(elementId, "elementId");
    if (request == null || !request.hasAnyMutation()) {
      throw new VpValidationException("At least one field must be provided for update");
    }
    VpWriteSupport.validateOptionalName(request.getName());
    VpWriteSupport.validateOptionalDocumentation(request.getDocumentation());
    VpWriteSupport.validateNonBlankList(request.getAddStereotypes(), "addStereotypes");
    VpWriteSupport.validateNonBlankList(request.getRemoveStereotypes(), "removeStereotypes");
    VpWriteSupport.validateTaggedValues(request.getSetTaggedValues());
    VpWriteSupport.validateNonBlankList(request.getRemoveTaggedValues(), "removeTaggedValues");
    RichUmlWriteDelegate.validateAttributeSpec(request.getAttribute());
    RichUmlWriteDelegate.validateOperationSpec(request.getOperation());
    RichUmlWriteDelegate.validateBaseClassifierId(request.getBaseClassifierId(), true);
    BpmnWriteValidator.validateBpmnSpecEnums(request.getBpmn());
    ActivityStateWriteDelegate.validateStateMachineSpecEnums(request.getStateMachine());
    ComponentDeploymentWriteDelegate.validateComponentSpecBasic(request.getComponent());
    ComponentDeploymentWriteDelegate.validateDeploymentSpecBasic(request.getDeployment());
    RequirementWriteDelegate.validateRequirementSpecBasic(request.getRequirement());
    RequirementWriteDelegate.validateTestCaseSpecBasic(request.getTestCase());

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IModelElement element = support.findModelElementById(project, elementId);
          if (element == null) {
            throw new VpNotFoundException("Element not found: " + elementId);
          }

          if (request.getAttribute() != null && !(element instanceof IAttribute)) {
            throw new VpValidationException(
                "attribute payload is only valid for Attribute elements, got: "
                    + support.sanitizePlain(element.getModelType()));
          }
          if (request.getOperation() != null && !(element instanceof IOperation)) {
            throw new VpValidationException(
                "operation payload is only valid for Operation elements, got: "
                    + support.sanitizePlain(element.getModelType()));
          }
          if (request.getBaseClassifierId() != null && !(element instanceof IInteractionLifeLine)) {
            throw new VpValidationException(
                "baseClassifierId is only valid for InteractionLifeLine elements, got: "
                    + support.sanitizePlain(element.getModelType()));
          }
          if (request.getBpmn() != null) {
            bpmnWriteValidator.validateBpmnSpecForTargetElement(request.getBpmn(), element);
          }
          if (request.getActivity() != null) {
            activityStateWriteDelegate.validateActivitySpecForTargetElement(
                request.getActivity(), element, true);
          }
          if (request.getStateMachine() != null) {
            activityStateWriteDelegate.validateStateMachineSpecForTargetElement(
                request.getStateMachine(), element);
          }
          if (request.getComponent() != null) {
            componentDeploymentWriteDelegate.validateComponentSpecForTargetElement(
                request.getComponent(), element);
          }
          if (request.getDeployment() != null) {
            componentDeploymentWriteDelegate.validateDeploymentSpecForTargetElement(
                request.getDeployment(), element);
          }
          if (request.getRequirement() != null) {
            requirementWriteDelegate.validateRequirementSpecForTargetElement(
                request.getRequirement(), element);
          }
          if (request.getTestCase() != null) {
            requirementWriteDelegate.validateTestCaseSpecForTargetElement(
                request.getTestCase(), element);
          }

          IModelElement resolvedAttrType =
              richUmlWriteDelegate.resolveOptionalTypeElement(
                  project, request.getAttribute(), "attribute.typeId");
          IModelElement resolvedOpReturnType =
              richUmlWriteDelegate.resolveOptionalReturnTypeElement(
                  project, request.getOperation(), "operation.returnTypeId");
          List<IModelElement> resolvedParamTypes =
              richUmlWriteDelegate.resolveParameterTypeElements(project, request.getOperation());
          IModelElement resolvedBaseClassifier =
              richUmlWriteDelegate.resolveOptionalBaseClassifier(
                  project, request.getBaseClassifierId());
          IModelElement resolvedAttachedHost =
              bpmnWriteValidator.resolveOptionalAttachedHost(project, request.getBpmn());
          IModelElement resolvedRepresents =
              activityStateWriteDelegate.resolveOptionalRepresentsElement(
                  project, request.getActivity());
          IModelElement resolvedPortType =
              componentDeploymentWriteDelegate.resolveOptionalPortTypeElement(
                  project, request.getComponent(), richUmlWriteDelegate);

          VpModelElementFactory factory =
              needsFactoryForUpdate(request) ? factorySupplier.get() : null;

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                boolean captionAffected = false;
                if (request.getName() != null) {
                  element.setName(request.getName());
                  captionAffected = true;
                }
                if (request.getDocumentation() != null) {
                  element.setDocumentation(request.getDocumentation());
                  element.setHTMLDocumentation("");
                }
                for (String stereotype : request.getAddStereotypes()) {
                  if (!element.hasStereotype(stereotype)) {
                    element.addStereotype(stereotype);
                    captionAffected = true;
                  }
                }
                for (String stereotype : request.getRemoveStereotypes()) {
                  if (element.hasStereotype(stereotype)) {
                    element.removeStereotype(stereotype);
                    captionAffected = true;
                  }
                }
                if (!request.getSetTaggedValues().isEmpty()) {
                  ITaggedValueContainer container = element.getTaggedValues();
                  if (container == null) {
                    container = factory.createTaggedValueContainer();
                    element.setTaggedValues(container);
                  }
                  for (Map.Entry<String, String> entry : request.getSetTaggedValues().entrySet()) {
                    ITaggedValue tv = container.getTaggedValueByName(entry.getKey());
                    if (tv == null) {
                      tv = container.createTaggedValue();
                      tv.setName(entry.getKey());
                    }
                    tv.setType(ITaggedValue.TYPE_STRING);
                    tv.setValue(entry.getValue());
                  }
                }
                if (!request.getRemoveTaggedValues().isEmpty()) {
                  ITaggedValueContainer container = element.getTaggedValues();
                  if (container != null) {
                    for (String tagName : request.getRemoveTaggedValues()) {
                      ITaggedValue tv = container.getTaggedValueByName(tagName);
                      if (tv != null) {
                        container.removeTaggedValue(tv);
                      }
                    }
                  }
                }
                if (request.getAttribute() != null) {
                  RichUmlWriteDelegate.applyAttributeSpec(
                      (IAttribute) element, request.getAttribute(), resolvedAttrType);
                }
                if (request.getOperation() != null) {
                  RichUmlWriteDelegate.applyOperationSpec(
                      (IOperation) element,
                      request.getOperation(),
                      resolvedOpReturnType,
                      resolvedParamTypes,
                      factory);
                }
                if (request.getBaseClassifierId() != null) {
                  RichUmlWriteDelegate.applyBaseClassifier(
                      (IInteractionLifeLine) element,
                      request.getBaseClassifierId(),
                      resolvedBaseClassifier);
                  captionAffected = true;
                }
                if (request.getBpmn() != null) {
                  BpmnWriteApplier.applyBpmnSpec(
                      element, request.getBpmn(), factory, resolvedAttachedHost);
                }
                if (request.getActivity() != null) {
                  ActivityStateWriteDelegate.applyActivitySpec(
                      element, request.getActivity(), resolvedRepresents, factory);
                }
                if (request.getStateMachine() != null) {
                  ActivityStateWriteDelegate.applyStateMachineSpec(
                      element, request.getStateMachine(), factory);
                }
                if (request.getComponent() != null) {
                  ComponentDeploymentWriteDelegate.applyComponentSpec(
                      element, request.getComponent(), resolvedPortType);
                }
                if (request.getDeployment() != null) {
                  ComponentDeploymentWriteDelegate.applyDeploymentSpec(
                      element, request.getDeployment());
                }
                if (request.getRequirement() != null) {
                  RequirementWriteDelegate.applyRequirementSpec(
                      (IRequirement) element, request.getRequirement());
                }
                if (request.getTestCase() != null) {
                  RequirementWriteDelegate.applyTestCaseSpec(
                      (ITestCase) element, request.getTestCase(), factory);
                }
                if (captionAffected) {
                  CaptionResetHelper.resetCaptionsForModelElement(element);
                }
                return dtoAssembler.buildElementDetails(project, element, true);
              });
        });
  }

  public ElementDetailsDto createElement(CreateElementRequest request) {
    if (request == null) {
      throw new VpValidationException("Create element request must not be null");
    }
    String normalizedType = VpElementInstantiator.normalizeElementType(request.getModelType());
    VpWriteSupport.validateOptionalName(request.getName());
    VpWriteSupport.validateOptionalDocumentation(request.getDocumentation());
    VpWriteSupport.validateNonBlankList(request.getStereotypes(), "stereotypes");
    RichUmlWriteDelegate.validateAttributeSpec(request.getAttribute());
    RichUmlWriteDelegate.validateOperationSpec(request.getOperation());
    RichUmlWriteDelegate.validateBaseClassifierId(request.getBaseClassifierId(), false);
    BpmnWriteValidator.validateBpmnSpecForModelType(request.getBpmn(), normalizedType);
    ActivityStateWriteDelegate.validateActivitySpecForModelType(
        request.getActivity(), normalizedType);
    ActivityStateWriteDelegate.validateStateMachineSpecForModelType(
        request.getStateMachine(), normalizedType);
    ComponentDeploymentWriteDelegate.validateComponentSpecForModelType(
        request.getComponent(), normalizedType);
    ComponentDeploymentWriteDelegate.validateDeploymentSpecForModelType(
        request.getDeployment(), normalizedType);
    RequirementWriteDelegate.validateRequirementSpecForModelType(
        request.getRequirement(), normalizedType);
    RequirementWriteDelegate.validateTestCaseSpecForModelType(
        request.getTestCase(), normalizedType);

    if (request.getAttribute() != null && !"Attribute".equals(normalizedType)) {
      throw new VpValidationException(
          "attribute payload is only valid when modelType is Attribute");
    }
    if (request.getOperation() != null && !"Operation".equals(normalizedType)) {
      throw new VpValidationException(
          "operation payload is only valid when modelType is Operation");
    }
    if (request.getBaseClassifierId() != null && !"InteractionLifeLine".equals(normalizedType)) {
      throw new VpValidationException(
          "baseClassifierId is only valid when modelType is InteractionLifeLine");
    }

    boolean requiresUmlTypedParent =
        "Attribute".equals(normalizedType) || "Operation".equals(normalizedType);
    boolean isBpmnLane = "BPLane".equals(normalizedType);
    boolean isBpmnFlowNode =
        "BPTask".equals(normalizedType)
            || "BPSubProcess".equals(normalizedType)
            || "BPStartEvent".equals(normalizedType)
            || "BPIntermediateEvent".equals(normalizedType)
            || "BPEndEvent".equals(normalizedType)
            || "BPGateway".equals(normalizedType);
    String parentId = VpWriteSupport.normalizeOptionalId(request.getParentId(), "parentId");
    String attachedToId = request.getBpmn() != null ? request.getBpmn().getAttachedToId() : null;
    if ("BPIntermediateEvent".equals(normalizedType)
        && parentId != null
        && attachedToId != null
        && !parentId.equals(attachedToId)) {
      throw new VpValidationException(
          "parentId and bpmn.attachedToId must not specify different elements");
    }
    if ((requiresUmlTypedParent || isBpmnLane) && parentId == null) {
      throw new VpValidationException("parentId is required for " + normalizedType);
    }

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IModelElement resolvedAttachedHost =
              bpmnWriteValidator.resolveOptionalAttachedHost(project, request.getBpmn());
          IModelElement parent = null;
          if (parentId != null && resolvedAttachedHost == null) {
            parent = support.findModelElementById(project, parentId);
            if (parent == null) {
              throw new VpNotFoundException("Parent element not found: " + parentId);
            }
            VpParentAttachmentSupport.validateParentForCreate(
                parent,
                normalizedType,
                requiresUmlTypedParent,
                isBpmnLane,
                isBpmnFlowNode,
                support);
          }

          IModelElement resolvedAttrType =
              richUmlWriteDelegate.resolveOptionalTypeElement(
                  project, request.getAttribute(), "attribute.typeId");
          IModelElement resolvedOpReturnType =
              richUmlWriteDelegate.resolveOptionalReturnTypeElement(
                  project, request.getOperation(), "operation.returnTypeId");
          List<IModelElement> resolvedParamTypes =
              richUmlWriteDelegate.resolveParameterTypeElements(project, request.getOperation());
          IModelElement resolvedBaseClassifier =
              richUmlWriteDelegate.resolveOptionalBaseClassifier(
                  project, request.getBaseClassifierId());
          IModelElement resolvedRepresents =
              activityStateWriteDelegate.resolveOptionalRepresentsElement(
                  project, request.getActivity());
          IModelElement resolvedPortType =
              componentDeploymentWriteDelegate.resolveOptionalPortTypeElement(
                  project, request.getComponent(), richUmlWriteDelegate);

          VpModelElementFactory factory = factorySupplier.get();
          IModelElement resolvedParent = parent;
          return VpWriteSupport.inTransaction(
              project,
              () -> {
                IModelElement created =
                    VpElementInstantiator.instantiateElement(factory, normalizedType);
                if (request.getName() != null) {
                  created.setName(request.getName());
                }
                if (request.getDocumentation() != null) {
                  created.setDocumentation(request.getDocumentation());
                  created.setHTMLDocumentation("");
                }
                for (String stereotype : request.getStereotypes()) {
                  if (!created.hasStereotype(stereotype)) {
                    created.addStereotype(stereotype);
                  }
                }
                if ("Interface".equals(normalizedType) && !created.hasStereotype("Interface")) {
                  created.addStereotype("Interface");
                }
                if (resolvedAttachedHost != null && created instanceof IBPIntermediateEvent) {
                  BpmnWriteApplier.attachBoundaryEventToHost(
                      (IBPIntermediateEvent) created, resolvedAttachedHost);
                } else if (resolvedParent != null) {
                  VpParentAttachmentSupport.attachToParent(resolvedParent, created, normalizedType);
                }
                if (request.getAttribute() != null) {
                  RichUmlWriteDelegate.applyAttributeSpec(
                      (IAttribute) created, request.getAttribute(), resolvedAttrType);
                }
                if (request.getOperation() != null) {
                  RichUmlWriteDelegate.applyOperationSpec(
                      (IOperation) created,
                      request.getOperation(),
                      resolvedOpReturnType,
                      resolvedParamTypes,
                      factory);
                }
                if (request.getBaseClassifierId() != null) {
                  RichUmlWriteDelegate.applyBaseClassifier(
                      (IInteractionLifeLine) created,
                      request.getBaseClassifierId(),
                      resolvedBaseClassifier);
                }
                if (request.getBpmn() != null) {
                  BpmnWriteApplier.applyBpmnSpec(created, request.getBpmn(), factory, null);
                }
                if (request.getActivity() != null) {
                  ActivityStateWriteDelegate.applyActivitySpec(
                      created, request.getActivity(), resolvedRepresents, factory);
                }
                if (request.getStateMachine() != null) {
                  ActivityStateWriteDelegate.applyStateMachineSpec(
                      created, request.getStateMachine(), factory);
                }
                if (request.getComponent() != null) {
                  ComponentDeploymentWriteDelegate.applyComponentSpec(
                      created, request.getComponent(), resolvedPortType);
                }
                if (request.getDeployment() != null) {
                  ComponentDeploymentWriteDelegate.applyDeploymentSpec(
                      created, request.getDeployment());
                }
                if (request.getRequirement() != null) {
                  RequirementWriteDelegate.applyRequirementSpec(
                      (IRequirement) created, request.getRequirement());
                }
                if (request.getTestCase() != null) {
                  RequirementWriteDelegate.applyTestCaseSpec(
                      (ITestCase) created, request.getTestCase(), factory);
                }
                return dtoAssembler.buildElementDetails(project, created, false);
              });
        });
  }

  public ElementDeletionDto deleteElement(String elementId, boolean confirm) {
    VpWriteSupport.requireValidId(elementId, "elementId");

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          IModelElement element = support.findModelElementById(project, elementId);
          if (element == null) {
            throw new VpNotFoundException("Element not found: " + elementId);
          }

          String id = support.sanitizePlain(element.getId());
          String name = support.sanitizePlain(modelLabelResolver.resolve(element).name());
          String modelType = support.sanitizePlain(element.getModelType());

          int childCount = VpWriteSupport.countDescendants(element);
          DiagramViewImpact viewImpact = support.countDiagramViews(element);

          if (!confirm) {
            throw new VpValidationException(
                "Deletion requires confirm=true. Impact: "
                    + name
                    + " ("
                    + modelType
                    + ") has "
                    + childCount
                    + " child element(s) and appears on "
                    + viewImpact.diagramCount()
                    + " diagram(s) ("
                    + viewImpact.viewCount()
                    + " view(s)).");
          }

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                ActivityStateWriteDelegate.deleteBehavioralSubElements(element);
                element.delete();
                return new ElementDeletionDto(
                    id,
                    name,
                    modelType,
                    true,
                    childCount,
                    viewImpact.diagramCount(),
                    viewImpact.viewCount());
              });
        });
  }

  private static boolean needsFactoryForUpdate(UpdateElementRequest request) {
    return !request.getSetTaggedValues().isEmpty()
        || (request.getOperation() != null && request.getOperation().hasParameters())
        || (request.getBpmn() != null && request.getBpmn().hasAnyField())
        || (request.getActivity() != null && request.getActivity().hasFlowFields())
        || (request.getStateMachine() != null && request.getStateMachine().hasAnyField())
        || (request.getTestCase() != null && request.getTestCase().hasSteps());
  }
}
