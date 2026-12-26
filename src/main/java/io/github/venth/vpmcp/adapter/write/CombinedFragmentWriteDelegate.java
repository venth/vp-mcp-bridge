package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.adapter.EdtExecutor;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandDto;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/** CombinedFragment creation and operand geometry/shape helpers for interaction diagrams. */
public final class CombinedFragmentWriteDelegate {

  private static final int AUTO_PLACE_PADDING = 40;
  private static final int DEFAULT_COMBINED_FRAGMENT_Y = 120;
  private static final int DEFAULT_COMBINED_FRAGMENT_WIDTH = 360;
  private static final int COMBINED_FRAGMENT_HEADER_HEIGHT = 28;
  private static final int DEFAULT_OPERAND_HEIGHT = 70;

  private final EdtExecutor edtExecutor;
  private final Supplier<IProject> projectSupplier;
  private final Supplier<DiagramManager> diagramManagerSupplier;
  private final Supplier<VpModelElementFactory> factorySupplier;
  private final VpWriteSupport support;

  public CombinedFragmentWriteDelegate(
      EdtExecutor edtExecutor,
      Supplier<IProject> projectSupplier,
      Supplier<DiagramManager> diagramManagerSupplier,
      Supplier<VpModelElementFactory> factorySupplier,
      VpWriteSupport support) {
    this.edtExecutor = Objects.requireNonNull(edtExecutor, "edtExecutor must not be null");
    this.projectSupplier =
        Objects.requireNonNull(projectSupplier, "projectSupplier must not be null");
    this.diagramManagerSupplier =
        Objects.requireNonNull(diagramManagerSupplier, "diagramManagerSupplier must not be null");
    this.factorySupplier =
        Objects.requireNonNull(factorySupplier, "factorySupplier must not be null");
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public CreatedCombinedFragmentDto createCombinedFragment(CreateCombinedFragmentRequest request) {
    if (request == null) {
      throw new VpValidationException("Create combined fragment request must not be null");
    }
    VpWriteSupport.requireValidId(request.getDiagramId(), "diagramId");
    VpWriteSupport.validateOptionalName(request.getName());
    VpWriteSupport.validateOptionalDocumentation(request.getDocumentation());
    if (!CreateCombinedFragmentRequest.isSupportedOperator(request.getOperator())) {
      throw new VpValidationException("Unsupported operator: " + request.getOperator());
    }
    List<CombinedFragmentOperandSpec> operandSpecs = request.getOperands();
    if (operandSpecs.isEmpty()) {
      throw new VpValidationException("operands must contain at least one operand");
    }
    for (CombinedFragmentOperandSpec operandSpec : operandSpecs) {
      if (operandSpec == null) {
        throw new VpValidationException("operands must not contain null entries");
      }
      if (operandSpec.getName() != null
          && operandSpec.getName().length() > VpWriteSupport.MAX_NAME_LENGTH) {
        throw new VpValidationException(
            "operand name must not exceed " + VpWriteSupport.MAX_NAME_LENGTH + " characters");
      }
    }
    if (request.getWidth() != null && request.getWidth() <= 0) {
      throw new VpValidationException("width must be positive");
    }
    if (request.getHeight() != null && request.getHeight() <= 0) {
      throw new VpValidationException("height must be positive");
    }
    for (String lifelineId : request.getCoveredLifelineIds()) {
      VpWriteSupport.requireValidId(lifelineId, "coveredLifelineIds");
    }

    return edtExecutor.supply(
        () -> {
          IProject project = projectSupplier.get();
          DiagramManager diagramManager = diagramManagerSupplier.get();
          IDiagramUIModel diagram = project.getDiagramById(request.getDiagramId());
          if (diagram == null) {
            throw new VpNotFoundException("Diagram not found: " + request.getDiagramId());
          }
          if (!(diagram instanceof IInteractionDiagramUIModel)
              && !IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM.equals(
                  diagram.getType())) {
            throw new VpValidationException(
                "CombinedFragment can only be placed on an InteractionDiagram, got: "
                    + support.sanitizePlain(diagram.getType()));
          }

          List<IModelElement> coveredLifelines = new ArrayList<>();
          for (String lifelineId : request.getCoveredLifelineIds()) {
            IModelElement lifeline = support.findModelElementById(project, lifelineId);
            if (lifeline == null) {
              throw new VpNotFoundException("Covered lifeline not found: " + lifelineId);
            }
            if (!(lifeline instanceof IInteractionLifeLine)
                && !(lifeline instanceof IInteractionActor)) {
              throw new VpValidationException(
                  "coveredLifelineIds must reference InteractionLifeLine or InteractionActor, got: "
                      + support.sanitizePlain(lifeline.getModelType()));
            }
            coveredLifelines.add(lifeline);
          }

          VpModelElementFactory factory = factorySupplier.get();
          int finalX = request.getX() != null ? request.getX() : AUTO_PLACE_PADDING;
          int finalY = request.getY() != null ? request.getY() : DEFAULT_COMBINED_FRAGMENT_Y;
          int finalW =
              request.getWidth() != null ? request.getWidth() : DEFAULT_COMBINED_FRAGMENT_WIDTH;
          int defaultHeight =
              Math.max(
                  120,
                  COMBINED_FRAGMENT_HEADER_HEIGHT + operandSpecs.size() * DEFAULT_OPERAND_HEIGHT);
          int finalH = request.getHeight() != null ? request.getHeight() : defaultHeight;

          return VpWriteSupport.inTransaction(
              project,
              () -> {
                ICombinedFragment fragment = factory.createCombinedFragment();
                if (request.getName() != null) {
                  fragment.setName(request.getName());
                }
                if (request.getDocumentation() != null) {
                  fragment.setDocumentation(request.getDocumentation());
                  fragment.setHTMLDocumentation("");
                }
                fragment.setInteractionOperator(mapInteractionOperator(request.getOperator()));

                clearDefaultOperands(fragment);

                List<IInteractionOperand> createdOperands = new ArrayList<>(operandSpecs.size());
                for (CombinedFragmentOperandSpec operandSpec : operandSpecs) {
                  IInteractionOperand operand = factory.createInteractionOperand();
                  if (operandSpec.getName() != null) {
                    operand.setName(operandSpec.getName());
                  }
                  if (operandSpec.getGuard() != null && !operandSpec.getGuard().isEmpty()) {
                    IInteractionConstraint guardConstraint = factory.createInteractionConstraint();
                    guardConstraint.setConstraint(operandSpec.getGuard());
                    operand.setGuard(guardConstraint);
                  }
                  fragment.addOperand(operand);
                  createdOperands.add(operand);
                }

                List<String> coveredIds = new ArrayList<>(coveredLifelines.size());
                for (IModelElement lifeline : coveredLifelines) {
                  fragment.addCoveredLifeLine(lifeline);
                  coveredIds.add(support.sanitizePlain(lifeline.getId()));
                }

                if (diagram instanceof IInteractionDiagramUIModel) {
                  IFrame rootFrame = ((IInteractionDiagramUIModel) diagram).getRootFrame(true);
                  if (rootFrame != null) {
                    rootFrame.addCombinedFragment(fragment);
                  }
                }

                IDiagramElement fragmentShape =
                    diagramManager.createDiagramElement(diagram, fragment);
                if (fragmentShape == null) {
                  throw new VpConflictException(
                      "Unable to place CombinedFragment on diagram " + request.getDiagramId());
                }
                fragmentShape.setBounds(finalX, finalY, finalW, finalH);

                int operandAreaHeight = Math.max(finalH - COMBINED_FRAGMENT_HEADER_HEIGHT, 1);
                int perOperandHeight = Math.max(operandAreaHeight / createdOperands.size(), 1);
                int currentY = finalY + COMBINED_FRAGMENT_HEADER_HEIGHT;
                for (int i = 0; i < createdOperands.size(); i++) {
                  IInteractionOperand operand = createdOperands.get(i);
                  int opHeight =
                      (i == createdOperands.size() - 1)
                          ? Math.max((finalY + finalH) - currentY, 1)
                          : perOperandHeight;
                  ensureOperandShape(
                      diagramManager,
                      diagram,
                      fragmentShape,
                      operand,
                      finalX,
                      currentY,
                      finalW,
                      opHeight);
                  currentY += opHeight;
                }

                List<CombinedFragmentOperandDto> operandDtos =
                    new ArrayList<>(createdOperands.size());
                for (IInteractionOperand operand : createdOperands) {
                  IInteractionConstraint guardConstraint = operand.getGuard();
                  Optional<String> guard =
                      guardConstraint != null
                          ? support.sanitizeOptionalPlain(guardConstraint.getConstraint())
                          : Optional.empty();
                  operandDtos.add(
                      new CombinedFragmentOperandDto(
                          support.sanitizePlain(operand.getId()),
                          support.sanitizePlain(operand.getName()),
                          guard));
                }

                return new CreatedCombinedFragmentDto(
                    support.sanitizePlain(diagram.getId()),
                    support.sanitizePlain(fragment.getId()),
                    support.sanitizePlain(fragmentShape.getId()),
                    support.sanitizePlain(fragment.getName()),
                    support.sanitizePlain(fragment.getInteractionOperator()),
                    operandDtos,
                    coveredIds);
              });
        });
  }

  private static void clearDefaultOperands(ICombinedFragment fragment) {
    IInteractionOperand[] existing = fragment.toOperandArray();
    if (existing == null || existing.length == 0) {
      existing = fragment.toInteractionOperandArray();
    }
    if (existing != null) {
      for (IInteractionOperand operand : existing) {
        if (operand != null) {
          fragment.removeOperand(operand);
          operand.delete();
        }
      }
    }
  }

  private static void ensureOperandShape(
      DiagramManager diagramManager,
      IDiagramUIModel diagram,
      IDiagramElement fragmentShape,
      IInteractionOperand operand,
      int x,
      int y,
      int width,
      int height) {
    IDiagramElement[] existing = operand.getDiagramElements();
    if (existing != null && existing.length > 0) {
      return;
    }
    IDiagramElement operandShape = diagramManager.createDiagramElement(diagram, operand);
    if (operandShape != null) {
      operandShape.setBounds(x, y, width, height);
      if (fragmentShape != null && operandShape instanceof IShapeUIModel) {
        fragmentShape.addChild((IShapeUIModel) operandShape);
      }
    }
  }

  private static String mapInteractionOperator(String operator) {
    switch (operator) {
      case "alt":
        return ICombinedFragment.INTERACTION_OPERATOR_ALT;
      case "opt":
        return ICombinedFragment.INTERACTION_OPERATOR_OPT;
      case "loop":
        return ICombinedFragment.INTERACTION_OPERATOR_LOOP;
      case "par":
        return ICombinedFragment.INTERACTION_OPERATOR_PAR;
      case "break":
        return ICombinedFragment.INTERACTION_OPERATOR_BREAK;
      case "critical":
        return ICombinedFragment.INTERACTION_OPERATOR_CRITICAL;
      case "neg":
        return ICombinedFragment.INTERACTION_OPERATOR_NEG;
      case "assert":
        return ICombinedFragment.INTERACTION_OPERATOR_ASSERT;
      case "ignore":
        return ICombinedFragment.INTERACTION_OPERATOR_IGNORE;
      case "consider":
        return ICombinedFragment.INTERACTION_OPERATOR_CONSIDER;
      case "strict":
        return ICombinedFragment.INTERACTION_OPERATOR_STRICT;
      case "seq":
        return ICombinedFragment.INTERACTION_OPERATOR_SEQ;
      default:
        throw new VpValidationException("Unsupported operator: " + operator);
    }
  }
}
