package io.github.venth.vpmcp.adapter.batch;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.model.IModelElement;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import java.util.List;
import java.util.Map;

/** Immutable pre-mutation snapshots used for reverse-order rollback in batch mutations. */
public final class BatchSnapshots {

  private BatchSnapshots() {}

  public static final class ElementSnapshot {
    final boolean nameChanging;
    final String oldName;
    final boolean docChanging;
    final String oldDoc;
    final String oldHtmlDoc;
    final List<String> stereotypesToRemoveOnRollback;
    final List<String> stereotypesToReAddOnRollback;
    final Map<String, String> prevTagValues;
    final List<String> tagsToRemoveOnRollback;
    final boolean baseClassifierChanging;
    final IModelElement oldBaseClassifierElem;
    final String oldBaseClassifierStr;
    final boolean hasComplexSubObjectUpdate;
    final boolean activityChanging;
    final String oldActivityGuard;
    final IModelElement oldPartitionRepresents;
    final boolean stateMachineChanging;
    final StateMachineElementSpec oldStateMachineSpec;
    final boolean componentChanging;
    final boolean oldPortIsService;
    final boolean oldPortIsBehavior;
    final boolean oldPortIsConjugated;
    final IModelElement oldPortTypeModel;
    final String oldPortTypeStr;
    final String oldPortMultiplicity;
    final String oldPortVisibility;
    final boolean oldCompIndirectlyInstantiated;
    final boolean deploymentChanging;
    final boolean oldNodeIsActive;
    final String oldFileName;
    final String oldDeploymentLocation;
    final String oldExecutionLocation;
    final boolean requirementChanging;
    final RequirementElementSpec oldRequirementSpec;
    final boolean testCaseChanging;
    final List<TestCaseStepSpec> oldTestCaseSteps;

    ElementSnapshot(
        boolean nameChanging,
        String oldName,
        boolean docChanging,
        String oldDoc,
        String oldHtmlDoc,
        List<String> stereotypesToRemoveOnRollback,
        List<String> stereotypesToReAddOnRollback,
        Map<String, String> prevTagValues,
        List<String> tagsToRemoveOnRollback,
        boolean baseClassifierChanging,
        IModelElement oldBaseClassifierElem,
        String oldBaseClassifierStr,
        boolean hasComplexSubObjectUpdate,
        boolean activityChanging,
        String oldActivityGuard,
        IModelElement oldPartitionRepresents,
        boolean stateMachineChanging,
        StateMachineElementSpec oldStateMachineSpec,
        boolean componentChanging,
        boolean oldPortIsService,
        boolean oldPortIsBehavior,
        boolean oldPortIsConjugated,
        IModelElement oldPortTypeModel,
        String oldPortTypeStr,
        String oldPortMultiplicity,
        String oldPortVisibility,
        boolean oldCompIndirectlyInstantiated,
        boolean deploymentChanging,
        boolean oldNodeIsActive,
        String oldFileName,
        String oldDeploymentLocation,
        String oldExecutionLocation,
        boolean requirementChanging,
        RequirementElementSpec oldRequirementSpec,
        boolean testCaseChanging,
        List<TestCaseStepSpec> oldTestCaseSteps) {
      this.nameChanging = nameChanging;
      this.oldName = oldName;
      this.docChanging = docChanging;
      this.oldDoc = oldDoc;
      this.oldHtmlDoc = oldHtmlDoc;
      this.stereotypesToRemoveOnRollback = List.copyOf(stereotypesToRemoveOnRollback);
      this.stereotypesToReAddOnRollback = List.copyOf(stereotypesToReAddOnRollback);
      this.prevTagValues = Map.copyOf(prevTagValues);
      this.tagsToRemoveOnRollback = List.copyOf(tagsToRemoveOnRollback);
      this.baseClassifierChanging = baseClassifierChanging;
      this.oldBaseClassifierElem = oldBaseClassifierElem;
      this.oldBaseClassifierStr = oldBaseClassifierStr;
      this.hasComplexSubObjectUpdate = hasComplexSubObjectUpdate;
      this.activityChanging = activityChanging;
      this.oldActivityGuard = oldActivityGuard;
      this.oldPartitionRepresents = oldPartitionRepresents;
      this.stateMachineChanging = stateMachineChanging;
      this.oldStateMachineSpec = oldStateMachineSpec;
      this.componentChanging = componentChanging;
      this.oldPortIsService = oldPortIsService;
      this.oldPortIsBehavior = oldPortIsBehavior;
      this.oldPortIsConjugated = oldPortIsConjugated;
      this.oldPortTypeModel = oldPortTypeModel;
      this.oldPortTypeStr = oldPortTypeStr;
      this.oldPortMultiplicity = oldPortMultiplicity;
      this.oldPortVisibility = oldPortVisibility;
      this.oldCompIndirectlyInstantiated = oldCompIndirectlyInstantiated;
      this.deploymentChanging = deploymentChanging;
      this.oldNodeIsActive = oldNodeIsActive;
      this.oldFileName = oldFileName;
      this.oldDeploymentLocation = oldDeploymentLocation;
      this.oldExecutionLocation = oldExecutionLocation;
      this.requirementChanging = requirementChanging;
      this.oldRequirementSpec = oldRequirementSpec;
      this.testCaseChanging = testCaseChanging;
      this.oldTestCaseSteps = oldTestCaseSteps == null ? null : List.copyOf(oldTestCaseSteps);
    }

    public boolean hasComplexSubObjectUpdate() {
      return hasComplexSubObjectUpdate;
    }
  }

  public static final class ShapeSnapshot {
    final boolean boundsChanged;
    final int oldX;
    final int oldY;
    final int oldWidth;
    final int oldHeight;
    final boolean parentChangeRequested;
    final IDiagramElement oldParent;
    final boolean collapsedChanged;
    final boolean oldExpanded;
    final boolean blackBoxChanged;
    final int oldBlackBox;

    ShapeSnapshot(
        boolean boundsChanged,
        int oldX,
        int oldY,
        int oldWidth,
        int oldHeight,
        boolean parentChangeRequested,
        IDiagramElement oldParent,
        boolean collapsedChanged,
        boolean oldExpanded,
        boolean blackBoxChanged,
        int oldBlackBox) {
      this.boundsChanged = boundsChanged;
      this.oldX = oldX;
      this.oldY = oldY;
      this.oldWidth = oldWidth;
      this.oldHeight = oldHeight;
      this.parentChangeRequested = parentChangeRequested;
      this.oldParent = oldParent;
      this.collapsedChanged = collapsedChanged;
      this.oldExpanded = oldExpanded;
      this.blackBoxChanged = blackBoxChanged;
      this.oldBlackBox = oldBlackBox;
    }
  }
}
