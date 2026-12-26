package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Validation, containment sync, and step-tree mutation helpers for Requirement and TestCase
 * elements.
 */
public final class RequirementWriteDelegate {

  private final VpWriteSupport support;

  public RequirementWriteDelegate(VpWriteSupport support) {
    this.support = Objects.requireNonNull(support, "support must not be null");
  }

  public static void syncRequirementContainment(
      IDiagramElement oldParentShape, IDiagramElement newParentShape, IModelElement childModel) {
    if (!(childModel instanceof IRequirement)) {
      return;
    }
    IModelElement oldParentModel = oldParentShape != null ? oldParentShape.getModelElement() : null;
    IModelElement newParentModel = newParentShape != null ? newParentShape.getModelElement() : null;
    if (oldParentModel == newParentModel) {
      return;
    }
    IRequirement req = (IRequirement) childModel;
    if (oldParentModel instanceof IRequirement && req.getParent() == oldParentModel) {
      ((IRequirement) oldParentModel).removeRequirement(req);
    }
    if (newParentModel instanceof IRequirement && req.getParent() != newParentModel) {
      ((IRequirement) newParentModel).addRequirement(req);
    }
  }

  public static void validateRequirementSpecBasic(RequirementElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.getRequirementId() != null
        && spec.getRequirementId().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.requirementId exceeds maximum length of " + VpWriteSupport.MAX_NAME_LENGTH);
    }
    if (spec.getText() != null
        && spec.getText().length() > VpWriteSupport.MAX_DOCUMENTATION_LENGTH) {
      throw new VpValidationException(
          "requirement.text exceeds maximum length of " + VpWriteSupport.MAX_DOCUMENTATION_LENGTH);
    }
    if (spec.getSource() != null && spec.getSource().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.source exceeds maximum length of " + VpWriteSupport.MAX_NAME_LENGTH);
    }
    if (spec.getKind() != null && spec.getKind().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.kind exceeds maximum length of " + VpWriteSupport.MAX_NAME_LENGTH);
    }
    if (spec.getVerifyMethod() != null
        && spec.getVerifyMethod().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.verifyMethod exceeds maximum length of " + VpWriteSupport.MAX_NAME_LENGTH);
    }
    if (spec.getRisk() != null && spec.getRisk().length() > VpWriteSupport.MAX_NAME_LENGTH) {
      throw new VpValidationException(
          "requirement.risk exceeds maximum length of " + VpWriteSupport.MAX_NAME_LENGTH);
    }
  }

  public static void validateRequirementSpecForModelType(
      RequirementElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateRequirementSpecBasic(spec);
    if (!"Requirement".equals(normalizedType)) {
      throw new VpValidationException(
          "requirement payload is only valid for Requirement elements, got: " + normalizedType);
    }
  }

  public void validateRequirementSpecForTargetElement(
      RequirementElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateRequirementSpecBasic(spec);
    if (!(element instanceof IRequirement)) {
      throw new VpValidationException(
          "requirement payload is only valid for Requirement elements, got: "
              + support.sanitizePlain(element.getModelType()));
    }
  }

  public static void applyRequirementSpec(IRequirement req, RequirementElementSpec spec) {
    if (req == null || spec == null) {
      return;
    }
    if (spec.getRequirementId() != null) {
      req.setRequirementId(spec.getRequirementId());
    }
    if (spec.getText() != null) {
      req.setText(spec.getText());
    }
    if (spec.getSource() != null) {
      req.setSource(spec.getSource());
    }
    if (spec.getKind() != null) {
      req.setKind(spec.getKind());
    }
    if (spec.getVerifyMethod() != null) {
      req.setVerifyMethod(spec.getVerifyMethod());
    }
    if (spec.getRisk() != null) {
      req.setRisk(spec.getRisk());
    }
  }

  public static void validateTestCaseSpecBasic(TestCaseElementSpec spec) {
    if (spec == null) {
      return;
    }
    if (spec.hasSteps()) {
      validateTestCaseStepSpecs(spec.getSteps(), 1);
    }
  }

  private static void validateTestCaseStepSpecs(List<TestCaseStepSpec> steps, int depth) {
    if (depth > 10) {
      throw new VpValidationException("testCase.steps exceeds maximum nesting depth of 10");
    }
    for (TestCaseStepSpec step : steps) {
      if (step == null) {
        throw new VpValidationException("testCase.steps entries must not be null");
      }
      if (step.getName() != null && step.getName().length() > VpWriteSupport.MAX_NAME_LENGTH) {
        throw new VpValidationException(
            "testCase.steps[].name exceeds maximum length of " + VpWriteSupport.MAX_NAME_LENGTH);
      }
      if (step.getProcedure() != null
          && step.getProcedure().length() > VpWriteSupport.MAX_DOCUMENTATION_LENGTH) {
        throw new VpValidationException(
            "testCase.steps[].procedure exceeds maximum length of "
                + VpWriteSupport.MAX_DOCUMENTATION_LENGTH);
      }
      if (step.getExpectedResults() != null
          && step.getExpectedResults().length() > VpWriteSupport.MAX_DOCUMENTATION_LENGTH) {
        throw new VpValidationException(
            "testCase.steps[].expectedResults exceeds maximum length of "
                + VpWriteSupport.MAX_DOCUMENTATION_LENGTH);
      }
      if (!step.getSteps().isEmpty()) {
        validateTestCaseStepSpecs(step.getSteps(), depth + 1);
      }
    }
  }

  public static void validateTestCaseSpecForModelType(
      TestCaseElementSpec spec, String normalizedType) {
    if (spec == null) {
      return;
    }
    validateTestCaseSpecBasic(spec);
    if (!"TestCase".equals(normalizedType)) {
      throw new VpValidationException(
          "testCase payload is only valid for TestCase elements, got: " + normalizedType);
    }
  }

  public void validateTestCaseSpecForTargetElement(
      TestCaseElementSpec spec, IModelElement element) {
    if (spec == null) {
      return;
    }
    validateTestCaseSpecBasic(spec);
    if (!(element instanceof ITestCase)) {
      throw new VpValidationException(
          "testCase payload is only valid for TestCase elements, got: "
              + support.sanitizePlain(element.getModelType()));
    }
  }

  public static void applyTestCaseSpec(
      ITestCase testCase, TestCaseElementSpec spec, VpModelElementFactory factory) {
    if (testCase == null || spec == null) {
      return;
    }
    if (spec.hasSteps()) {
      clearTestCaseSteps(testCase);
      for (TestCaseStepSpec stepSpec : spec.getSteps()) {
        ITestCaseStep createdStep = buildTestCaseStepTree(stepSpec, factory);
        testCase.addStep(createdStep);
      }
    }
  }

  public static void clearTestCaseSteps(ITestCase testCase) {
    if (testCase == null) {
      return;
    }
    ITestCaseStep[] existing = testCase.toStepArray();
    if (existing == null || existing.length == 0) {
      return;
    }
    Set<ITestCaseStep> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    for (ITestCaseStep step : existing) {
      if (step == null) {
        continue;
      }
      testCase.removeStep(step);
      deleteTestCaseStepTree(step, visited);
    }
  }

  private static void deleteTestCaseStepTree(ITestCaseStep step, Set<ITestCaseStep> visited) {
    if (step == null || !visited.add(step)) {
      return;
    }
    ITestCaseStep[] subSteps = step.toStepArray();
    if (subSteps != null) {
      for (ITestCaseStep sub : subSteps) {
        if (sub == null) {
          continue;
        }
        step.removeStep(sub);
        deleteTestCaseStepTree(sub, visited);
      }
    }
    step.delete();
  }

  private static ITestCaseStep buildTestCaseStepTree(
      TestCaseStepSpec spec, VpModelElementFactory factory) {
    ITestCaseStep step = factory.createTestCaseStep();
    if (spec.getName() != null) {
      step.setName(spec.getName());
    }
    if (spec.getProcedure() != null) {
      step.setProcedure(spec.getProcedure());
    }
    if (spec.getExpectedResults() != null) {
      step.setExpectedResults(spec.getExpectedResults());
    }
    for (TestCaseStepSpec childSpec : spec.getSteps()) {
      ITestCaseStep childStep = buildTestCaseStepTree(childSpec, factory);
      step.addStep(childStep);
    }
    return step;
  }
}
