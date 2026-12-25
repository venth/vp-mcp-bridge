package io.github.venth.vpmcp.adapter;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.TestCaseNodeSummaryDto;
import io.github.venth.vpmcp.domain.TestCaseStepDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class RequirementDetailExtractor {

  private final TextSanitizer textSanitizer;

  public RequirementDetailExtractor() {
    this(new TextSanitizer());
  }

  public RequirementDetailExtractor(TextSanitizer textSanitizer) {
    this.textSanitizer = Objects.requireNonNull(textSanitizer, "textSanitizer must not be null");
  }

  public Optional<RequirementDetailsDto> extractRequirementDetails(IModelElement element) {
    if (!(element instanceof IRequirement)) {
      return Optional.empty();
    }
    IRequirement req = (IRequirement) element;
    String reqId = sanitizePlain(req.getRequirementId());
    String text = sanitizePlain(req.getText());
    String source = sanitizePlain(req.getSource());
    String kind = sanitizePlain(req.getKind());
    String verifyMethod = sanitizePlain(req.getVerifyMethod());
    String risk = sanitizePlain(req.getRisk());

    String parentRequirementId = null;
    IModelElement parent = req.getParent();
    if (parent instanceof IRequirement) {
      String id = sanitizePlain(parent.getId());
      if (!id.isEmpty()) {
        parentRequirementId = id;
      }
    }

    RequirementDetailsDto dto =
        new RequirementDetailsDto(
            reqId, text, source, kind, verifyMethod, risk, parentRequirementId);
    return dto.isEmpty() ? Optional.empty() : Optional.of(dto);
  }

  public Optional<TestCaseDetailsDto> extractTestCaseDetails(IModelElement element) {
    if (!(element instanceof ITestCase)) {
      return Optional.empty();
    }
    ITestCase testCase = (ITestCase) element;
    IModelElement targetModel = testCase.getModel();
    String modelId = targetModel != null ? sanitizePlain(targetModel.getId()) : null;
    String modelName = targetModel != null ? sanitizePlain(targetModel.getName()) : null;

    Set<ITestCaseStep> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    List<TestCaseStepDto> steps = extractSteps(testCase.toStepArray(), visited);

    TestCaseDetailsDto dto = new TestCaseDetailsDto(modelId, modelName, steps);
    return dto.isEmpty() ? Optional.empty() : Optional.of(dto);
  }

  public Optional<RequirementNodeSummaryDto> extractRequirementNodeSummary(
      IModelElement element, IShapeUIModel shape) {
    if (!(element instanceof IRequirement)) {
      return Optional.empty();
    }
    IRequirement req = (IRequirement) element;
    String parentId = resolveNestedRequirementParentId(req, shape);
    String reqId = sanitizePlain(req.getRequirementId());
    String text = sanitizePlain(req.getText());
    String kind = sanitizePlain(req.getKind());
    String verifyMethod = sanitizePlain(req.getVerifyMethod());
    String risk = sanitizePlain(req.getRisk());

    RequirementNodeSummaryDto summary =
        new RequirementNodeSummaryDto(parentId, reqId, text, kind, verifyMethod, risk);
    return summary.isEmpty() ? Optional.empty() : Optional.of(summary);
  }

  public Optional<TestCaseNodeSummaryDto> extractTestCaseNodeSummary(IModelElement element) {
    if (!(element instanceof ITestCase)) {
      return Optional.empty();
    }
    ITestCase testCase = (ITestCase) element;
    IModelElement targetModel = testCase.getModel();
    String modelId = targetModel != null ? sanitizePlain(targetModel.getId()) : null;
    if (modelId != null && modelId.isEmpty()) {
      modelId = null;
    }

    Set<ITestCaseStep> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    int stepCount = countStepsRecursive(testCase.toStepArray(), visited);

    if (modelId == null && stepCount == 0) {
      return Optional.empty();
    }
    return Optional.of(new TestCaseNodeSummaryDto(modelId, stepCount));
  }

  private List<TestCaseStepDto> extractSteps(ITestCaseStep[] rawSteps, Set<ITestCaseStep> visited) {
    if (rawSteps == null || rawSteps.length == 0) {
      return List.of();
    }
    List<TestCaseStepDto> result = new ArrayList<>(rawSteps.length);
    for (ITestCaseStep step : rawSteps) {
      if (step == null || !visited.add(step)) {
        continue;
      }
      String name = sanitizePlain(step.getName());
      String procedure = sanitizePlain(step.getProcedure());
      String expectedResults = sanitizePlain(step.getExpectedResults());
      List<TestCaseStepDto> subSteps = extractSteps(step.toStepArray(), visited);
      result.add(new TestCaseStepDto(name, procedure, expectedResults, subSteps));
    }
    return List.copyOf(result);
  }

  private static int countStepsRecursive(ITestCaseStep[] rawSteps, Set<ITestCaseStep> visited) {
    if (rawSteps == null || rawSteps.length == 0) {
      return 0;
    }
    int count = 0;
    for (ITestCaseStep step : rawSteps) {
      if (step == null || !visited.add(step)) {
        continue;
      }
      count++;
      count += countStepsRecursive(step.toStepArray(), visited);
    }
    return count;
  }

  private String resolveNestedRequirementParentId(IRequirement req, IShapeUIModel shape) {
    IModelElement parent = req.getParent();
    if (parent instanceof IRequirement) {
      String id = sanitizePlain(parent.getId());
      if (!id.isEmpty()) {
        return id;
      }
    }
    if (shape != null) {
      IDiagramElement shapeParent = shape.getParent();
      if (shapeParent != null) {
        IModelElement modelParent = shapeParent.getModelElement();
        if (modelParent instanceof IRequirement) {
          String id = sanitizePlain(modelParent.getId());
          if (!id.isEmpty()) {
            return id;
          }
        }
      }
    }
    return null;
  }

  private String sanitizePlain(String input) {
    return textSanitizer.sanitize(input, false);
  }
}
