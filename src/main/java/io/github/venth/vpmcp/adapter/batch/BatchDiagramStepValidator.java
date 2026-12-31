package io.github.venth.vpmcp.adapter.batch;

import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Error;
import static io.github.venth.vpmcp.adapter.batch.BatchModels.phase1Unprocessable;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readCoveredLifelineIds;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalBoolean;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalInteger;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalOperands;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readOptionalString;
import static io.github.venth.vpmcp.adapter.batch.BatchParamParser.readRequiredString;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IBPPool;
import com.vp.plugin.model.IBPSubProcess;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.batch.BatchModels.AliasMeta;
import io.github.venth.vpmcp.adapter.batch.BatchModels.ResolvedRef;
import io.github.venth.vpmcp.adapter.write.DiagramWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.BatchAliasKind;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Phase 1 upfront validation for diagram-focused batch mutation steps. */
public final class BatchDiagramStepValidator {

  private final VpWriteSupport support;
  private final BatchRefResolver refResolver;

  public BatchDiagramStepValidator(VpWriteSupport support, BatchRefResolver refResolver) {
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.refResolver = Objects.requireNonNull(refResolver, "refResolver must not be null");
  }

  public AliasMeta validateCreateDiagram(
      Map<String, Object> params, int stepIndex, String op, boolean dryRun) {
    String diagramType = readOptionalString(params, "diagram_type");
    String name = readOptionalString(params, "name");
    String documentation = readOptionalString(params, "documentation");

    String normalized = CreateDiagramRequest.normalizeDiagramType(diagramType);
    if (!CreateDiagramRequest.isSupportedDiagramType(normalized)) {
      throw phase1Error(
          "validation_error", "Unsupported diagram_type: " + diagramType, stepIndex, op, dryRun);
    }
    if (name == null || name.isBlank()) {
      throw phase1Error("validation_error", "name is required", stepIndex, op, dryRun);
    }
    VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
    return new AliasMeta(BatchAliasKind.DIAGRAM, normalized, null);
  }

  public AliasMeta validateAddNodeToDiagram(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String modelElementId = readRequiredString(params, "model_element_id");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    readOptionalInteger(params, "x");
    readOptionalInteger(params, "y");
    String parentDiagramElementId = readOptionalString(params, "parent_diagram_element_id");
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    if (width != null && width <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (height != null && height <= 0) {
      throw new VpValidationException("height must be positive");
    }

    ResolvedRef diagRef =
        refResolver.resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    IDiagramUIModel literalDiagram = null;
    if (!diagRef.isAliasRef()) {
      literalDiagram = project.getDiagramById(diagRef.literalId());
      if (literalDiagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
      }
    }

    ResolvedRef elemRef =
        refResolver.resolveAndCheckRef(
            modelElementId,
            "model_element_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    String elementModelType;
    if (elemRef.isAliasRef()) {
      elementModelType = elemRef.aliasMeta().modelOrDiagramType();
      if (collapsed != null && !"BPSubProcess".equals(elementModelType)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + elementModelType);
      }
      if (blackBox != null && !"BPPool".equals(elementModelType)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + elementModelType);
      }
    } else {
      IModelElement modelElement = support.findModelElementById(project, elemRef.literalId());
      if (modelElement == null) {
        throw new VpNotFoundException("Element not found: " + elemRef.literalId());
      }
      elementModelType = support.sanitizePlain(modelElement.getModelType());
      if (collapsed != null && !(modelElement instanceof IBPSubProcess)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + elementModelType);
      }
      if (blackBox != null && !(modelElement instanceof IBPPool)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + elementModelType);
      }
    }

    String canonicalDiagKey = diagRef.canonicalKey();
    if (parentDiagramElementId != null && !parentDiagramElementId.isBlank()) {
      refResolver.validateDiagramElementRef(
          literalDiagram,
          canonicalDiagKey,
          parentDiagramElementId.trim(),
          "parent_diagram_element_id",
          true,
          stepIndex,
          op,
          declared,
          allDeclaredAliasSteps,
          dryRun);
    }

    return new AliasMeta(BatchAliasKind.DIAGRAM_ELEMENT, elementModelType, canonicalDiagKey);
  }

  public void validateUpdateDiagramElement(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String diagramElementId = readRequiredString(params, "diagram_element_id");
    Integer x = readOptionalInteger(params, "x");
    Integer y = readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    boolean parentChangeRequested = params.containsKey("parent_diagram_element_id");
    String parentDiagramElementId = readOptionalString(params, "parent_diagram_element_id");
    Boolean collapsed = readOptionalBoolean(params, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(params, "black_box").orElse(null);

    boolean hasMutation =
        x != null
            || y != null
            || width != null
            || height != null
            || parentChangeRequested
            || collapsed != null
            || blackBox != null;
    if (!hasMutation) {
      throw new VpValidationException(
          "At least one field must be provided for diagram element update");
    }
    if (width != null && width <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (height != null && height <= 0) {
      throw new VpValidationException("height must be positive");
    }

    ResolvedRef diagRef =
        refResolver.resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    IDiagramUIModel literalDiagram = null;
    if (!diagRef.isAliasRef()) {
      literalDiagram = project.getDiagramById(diagRef.literalId());
      if (literalDiagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
      }
    }

    String canonicalDiagKey = diagRef.canonicalKey();
    ResolvedRef shapeRef =
        refResolver.validateDiagramElementRef(
            literalDiagram,
            canonicalDiagKey,
            diagramElementId,
            "diagram_element_id",
            true,
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);

    IShapeUIModel literalShape = null;
    if (shapeRef.isAliasRef()) {
      String modelType = shapeRef.aliasMeta().modelOrDiagramType();
      if (collapsed != null && !"BPSubProcess".equals(modelType)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: " + modelType);
      }
      if (blackBox != null && !"BPPool".equals(modelType)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: " + modelType);
      }
    } else if (literalDiagram != null) {
      IDiagramElement elem = support.findDiagramElementById(literalDiagram, shapeRef.literalId());
      literalShape = (IShapeUIModel) elem;
      if (collapsed != null && !(literalShape instanceof IBPSubProcessUIModel)) {
        throw new VpValidationException(
            "collapsed is only valid for BPSubProcess shapes, got: "
                + support.sanitizePlain(literalShape.getShapeType()));
      }
      if (blackBox != null && !(literalShape instanceof IBPPoolUIModel)) {
        throw new VpValidationException(
            "black_box is only valid for BPPool shapes, got: "
                + support.sanitizePlain(literalShape.getShapeType()));
      }
    }

    if (parentChangeRequested
        && parentDiagramElementId != null
        && !parentDiagramElementId.isEmpty()) {
      ResolvedRef parentShapeRef =
          refResolver.validateDiagramElementRef(
              literalDiagram,
              canonicalDiagKey,
              parentDiagramElementId,
              "parent_diagram_element_id",
              true,
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (shapeRef.canonicalKey().equals(parentShapeRef.canonicalKey())) {
        throw new VpValidationException("A diagram element cannot be its own parent");
      }
      if (literalShape != null && !parentShapeRef.isAliasRef() && literalDiagram != null) {
        IDiagramElement rawParent =
            support.findDiagramElementById(literalDiagram, parentShapeRef.literalId());
        if (rawParent instanceof IShapeUIModel
            && support.wouldCreateReparentCycle(
                literalShape, shapeRef.literalId(), (IShapeUIModel) rawParent)) {
          throw new VpValidationException(
              "Cannot reparent diagram element into its own descendant");
        }
      }
    }
  }

  public AliasMeta validateCreateCombinedFragment(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String name = readOptionalString(params, "name");
    String operator = readOptionalString(params, "operator");
    List<CombinedFragmentOperandSpec> operands = readOptionalOperands(params, "operands");
    readOptionalInteger(params, "x");
    readOptionalInteger(params, "y");
    Integer width = readOptionalInteger(params, "width");
    Integer height = readOptionalInteger(params, "height");
    List<String> coveredLifelineIds = readCoveredLifelineIds(params);
    String documentation = readOptionalString(params, "documentation");

    VpWriteSupport.validateOptionalNameAndDocumentation(name, documentation);
    if (!CreateCombinedFragmentRequest.isSupportedOperator(operator)) {
      throw new VpValidationException("Unsupported operator: " + operator);
    }
    if (operands.isEmpty()) {
      throw new VpValidationException("operands must contain at least one operand");
    }
    for (CombinedFragmentOperandSpec operandSpec : operands) {
      if (operandSpec.getName() != null
          && operandSpec.getName().length() > VpWriteSupport.MAX_NAME_LENGTH) {
        throw new VpValidationException(
            "operand name must not exceed " + VpWriteSupport.MAX_NAME_LENGTH + " characters");
      }
    }
    if (width != null && width <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (height != null && height <= 0) {
      throw new VpValidationException("height must be positive");
    }

    ResolvedRef diagRef =
        refResolver.resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (diagRef.isAliasRef()) {
      if (!IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(
          diagRef.aliasMeta().modelOrDiagramType())) {
        throw new VpValidationException(
            "CombinedFragment can only be placed on an InteractionDiagram, got: "
                + diagRef.aliasMeta().modelOrDiagramType());
      }
    } else {
      IDiagramUIModel diagram = project.getDiagramById(diagRef.literalId());
      if (diagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
      }
      if (!(diagram instanceof IInteractionDiagramUIModel)
          && !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(diagram.getType())) {
        throw new VpValidationException(
            "CombinedFragment can only be placed on an InteractionDiagram, got: "
                + support.sanitizePlain(diagram.getType()));
      }
    }

    for (String lifelineId : coveredLifelineIds) {
      ResolvedRef lifelineRef =
          refResolver.resolveAndCheckRef(
              lifelineId,
              "covered_lifeline_ids",
              EnumSet.of(BatchAliasKind.ELEMENT),
              stepIndex,
              op,
              declared,
              allDeclaredAliasSteps,
              dryRun);
      if (lifelineRef.isAliasRef()) {
        String type = lifelineRef.aliasMeta().modelOrDiagramType();
        if (!"InteractionLifeLine".equals(type) && !"InteractionActor".equals(type)) {
          throw new VpValidationException(
              "covered_lifeline_ids must reference InteractionLifeLine or InteractionActor, got: "
                  + type);
        }
      } else {
        IModelElement lifeline = support.findModelElementById(project, lifelineRef.literalId());
        if (lifeline == null) {
          throw new VpNotFoundException("Covered lifeline not found: " + lifelineRef.literalId());
        }
        if (!(lifeline instanceof IInteractionLifeLine)
            && !(lifeline instanceof IInteractionActor)) {
          throw new VpValidationException(
              "covered_lifeline_ids must reference InteractionLifeLine or InteractionActor, got: "
                  + support.sanitizePlain(lifeline.getModelType()));
        }
      }
    }

    return new AliasMeta(BatchAliasKind.ELEMENT, "CombinedFragment", null);
  }

  public void validateLinkSubdiagram(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String elementId = readRequiredString(params, "element_id");
    String diagramId = readRequiredString(params, "diagram_id");

    ResolvedRef elemRef =
        refResolver.resolveAndCheckRef(
            elementId,
            "element_id",
            EnumSet.of(BatchAliasKind.ELEMENT),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!elemRef.isAliasRef()
        && support.findModelElementById(project, elemRef.literalId()) == null) {
      throw new VpNotFoundException("Element not found: " + elemRef.literalId());
    }

    ResolvedRef diagRef =
        refResolver.resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (!diagRef.isAliasRef() && project.getDiagramById(diagRef.literalId()) == null) {
      throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
    }
  }

  public void validateLayoutDiagram(
      IProject project,
      Map<String, Object> params,
      int stepIndex,
      String op,
      Map<String, AliasMeta> declared,
      Map<String, Integer> allDeclaredAliasSteps,
      boolean dryRun) {
    String diagramId = readRequiredString(params, "diagram_id");
    String layoutType = readOptionalString(params, "layout_type");
    String orientation = readOptionalString(params, "orientation");

    LayoutDiagramRequest effective = new LayoutDiagramRequest(layoutType, orientation);
    if (!LayoutDiagramRequest.isSupportedLayoutType(effective.getLayoutType())) {
      throw new VpValidationException("Unsupported layout_type: " + effective.getLayoutType());
    }
    if (effective.getOrientation() != null
        && !LayoutDiagramRequest.isSupportedOrientation(effective.getOrientation())) {
      throw new VpValidationException("Unsupported orientation: " + effective.getOrientation());
    }
    if (effective.getOrientation() != null
        && !("hierarchical".equals(effective.getLayoutType())
            || "directed_tree".equals(effective.getLayoutType()))) {
      throw new VpValidationException(
          "orientation is only supported for 'hierarchical' and 'directed_tree' layout types");
    }

    ResolvedRef diagRef =
        refResolver.resolveAndCheckRef(
            diagramId,
            "diagram_id",
            EnumSet.of(BatchAliasKind.DIAGRAM),
            stepIndex,
            op,
            declared,
            allDeclaredAliasSteps,
            dryRun);
    if (diagRef.isAliasRef()) {
      if (IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(
          diagRef.aliasMeta().modelOrDiagramType())) {
        throw phase1Unprocessable(
            DiagramWriteDelegate.interactionLayoutUnsupportedMessage(), stepIndex, op, dryRun);
      }
    } else {
      IDiagramUIModel diagram = project.getDiagramById(diagRef.literalId());
      if (diagram == null) {
        throw new VpNotFoundException("Diagram not found: " + diagRef.literalId());
      }
      if (DiagramWriteDelegate.isInteractionDiagram(diagram)) {
        throw phase1Unprocessable(
            DiagramWriteDelegate.interactionLayoutUnsupportedMessage(), stepIndex, op, dryRun);
      }
    }
  }
}
