package io.github.venth.vpmcp.adapter.batch;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.shape.IBPPoolUIModel;
import com.vp.plugin.diagram.shape.IBPSubProcessUIModel;
import com.vp.plugin.model.IActivityObjectFlow;
import com.vp.plugin.model.IActivityPartition;
import com.vp.plugin.model.IArtifact;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IControlFlow;
import com.vp.plugin.model.IDeploymentSpecification;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INode;
import com.vp.plugin.model.IObjectFlow;
import com.vp.plugin.model.IPort;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRequirement;
import com.vp.plugin.model.IState2;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.ITestCase;
import com.vp.plugin.model.ITestCaseStep;
import com.vp.plugin.model.ITransition2;
import io.github.venth.vpmcp.adapter.StateMachineDetailExtractor;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ElementSnapshot;
import io.github.venth.vpmcp.adapter.batch.BatchSnapshots.ShapeSnapshot;
import io.github.venth.vpmcp.adapter.write.ActivityStateWriteDelegate;
import io.github.venth.vpmcp.adapter.write.RequirementWriteDelegate;
import io.github.venth.vpmcp.adapter.write.VpModelElementFactory;
import io.github.venth.vpmcp.adapter.write.VpParentAttachmentSupport;
import io.github.venth.vpmcp.adapter.write.VpWriteSupport;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/** Captures and restores pre-mutation element and shape snapshots for batch rollback. */
public final class BatchSnapshotManager {

  private final Supplier<VpModelElementFactory> factorySupplier;
  private final StateMachineDetailExtractor stateMachineDetailExtractor;

  public BatchSnapshotManager(
      Supplier<VpModelElementFactory> factorySupplier,
      StateMachineDetailExtractor stateMachineDetailExtractor) {
    this.factorySupplier =
        Objects.requireNonNull(factorySupplier, "factorySupplier must not be null");
    this.stateMachineDetailExtractor =
        Objects.requireNonNull(
            stateMachineDetailExtractor, "stateMachineDetailExtractor must not be null");
  }

  public ElementSnapshot captureElementSnapshot(
      IModelElement element,
      boolean nameChanging,
      boolean docChanging,
      List<String> addStereotypes,
      List<String> removeStereotypes,
      Map<String, String> setTaggedValues,
      List<String> removeTaggedValues,
      boolean baseClassifierChanging,
      boolean hasComplexSubObjectUpdate,
      boolean activityChanging,
      boolean stateMachineChanging,
      boolean componentChanging,
      boolean deploymentChanging,
      boolean requirementChanging,
      boolean testCaseChanging) {
    String oldName = nameChanging ? element.getName() : null;
    String oldDoc = docChanging ? element.getDocumentation() : null;
    String oldHtmlDoc = docChanging ? element.getHTMLDocumentation() : null;

    List<String> stereotypesToRemoveOnRollback = new ArrayList<>();
    for (String st : addStereotypes) {
      if (!element.hasStereotype(st)) {
        stereotypesToRemoveOnRollback.add(st);
      }
    }
    List<String> stereotypesToReAddOnRollback = new ArrayList<>();
    for (String st : removeStereotypes) {
      if (element.hasStereotype(st)) {
        stereotypesToReAddOnRollback.add(st);
      }
    }

    Map<String, String> prevTagValues = new LinkedHashMap<>();
    List<String> tagsToRemoveOnRollback = new ArrayList<>();
    ITaggedValueContainer container = element.getTaggedValues();
    for (String key : setTaggedValues.keySet()) {
      ITaggedValue existing = container != null ? container.getTaggedValueByName(key) : null;
      if (existing != null) {
        Object val = existing.getValueAsText();
        prevTagValues.put(key, val != null ? val.toString() : "");
      } else {
        tagsToRemoveOnRollback.add(key);
      }
    }
    for (String key : removeTaggedValues) {
      if (prevTagValues.containsKey(key) || tagsToRemoveOnRollback.contains(key)) {
        continue;
      }
      ITaggedValue existing = container != null ? container.getTaggedValueByName(key) : null;
      if (existing != null) {
        Object val = existing.getValueAsText();
        prevTagValues.put(key, val != null ? val.toString() : "");
      }
    }

    IModelElement oldBaseClassifierElem = null;
    String oldBaseClassifierStr = null;
    if (baseClassifierChanging && element instanceof IInteractionLifeLine) {
      IInteractionLifeLine lifeline = (IInteractionLifeLine) element;
      oldBaseClassifierElem = lifeline.getBaseClassifierAsModel();
      oldBaseClassifierStr = lifeline.getBaseClassifierAsString();
    }

    String oldActivityGuard = null;
    IModelElement oldPartitionRepresents = null;
    if (activityChanging) {
      if (element instanceof IControlFlow) {
        String g = ((IControlFlow) element).getGuard();
        oldActivityGuard = g != null ? g : "";
      } else if (element instanceof IActivityObjectFlow) {
        String g = ((IActivityObjectFlow) element).getGuard();
        oldActivityGuard = g != null ? g : "";
      } else if (element instanceof IObjectFlow) {
        com.vp.plugin.model.IGuard g = ((IObjectFlow) element).getGuard();
        oldActivityGuard = g != null && g.getExpression() != null ? g.getExpression() : "";
      } else if (element instanceof IActivityPartition) {
        oldPartitionRepresents = ((IActivityPartition) element).getRepresents();
      }
    }

    StateMachineElementSpec oldStateMachineSpec = null;
    if (stateMachineChanging) {
      if (element instanceof IState2) {
        IState2 st = (IState2) element;
        String entry = stateMachineDetailExtractor.extractBehaviorText(st.getEntry());
        String doAct = stateMachineDetailExtractor.extractBehaviorText(st.getDoActivity());
        String exit = stateMachineDetailExtractor.extractBehaviorText(st.getExit());
        oldStateMachineSpec =
            new StateMachineElementSpec(
                entry != null ? entry : "", doAct != null ? doAct : "", exit != null ? exit : "");
      } else if (element instanceof ITransition2) {
        ITransition2 tr = (ITransition2) element;
        String trigger = stateMachineDetailExtractor.extractTransitionTrigger(tr);
        String guard = stateMachineDetailExtractor.extractTransitionGuard(tr);
        String effect = stateMachineDetailExtractor.extractBehaviorText(tr.getEffect());
        String kind = StateMachineDetailExtractor.resolveTransitionKind(tr.getKind());
        oldStateMachineSpec =
            new StateMachineElementSpec(
                null,
                null,
                null,
                trigger != null ? trigger : "",
                guard != null ? guard : "",
                effect != null ? effect : "",
                kind);
      }
    }

    boolean oldPortIsService = false;
    boolean oldPortIsBehavior = false;
    boolean oldPortIsConjugated = false;
    IModelElement oldPortTypeModel = null;
    String oldPortTypeStr = null;
    String oldPortMultiplicity = null;
    String oldPortVisibility = null;
    boolean oldCompIndirectlyInstantiated = false;
    if (componentChanging) {
      if (element instanceof IPort) {
        IPort port = (IPort) element;
        oldPortIsService = port.isService();
        oldPortIsBehavior = port.isBehavior();
        oldPortIsConjugated = port.isConjugated();
        oldPortTypeModel = port.getTypeAsModel();
        oldPortTypeStr = port.getTypeAsString();
        oldPortMultiplicity = port.getMultiplicity();
        oldPortVisibility = port.getVisibility();
      } else if (element instanceof IComponent) {
        oldCompIndirectlyInstantiated = ((IComponent) element).isIndirectlyInstantiated();
      }
    }

    boolean oldNodeIsActive = false;
    String oldFileName = null;
    String oldDeploymentLocation = null;
    String oldExecutionLocation = null;
    if (deploymentChanging) {
      if (element instanceof INode) {
        oldNodeIsActive = ((INode) element).isActive();
      } else if (element instanceof IArtifact) {
        oldFileName = ((IArtifact) element).getFileName();
      } else if (element instanceof IDeploymentSpecification) {
        IDeploymentSpecification depSpec = (IDeploymentSpecification) element;
        oldFileName = depSpec.getFileName();
        oldDeploymentLocation = depSpec.getDeploymentLocation();
        oldExecutionLocation = depSpec.getExecutionLocation();
      }
    }

    RequirementElementSpec oldRequirementSpec = null;
    if (requirementChanging && element instanceof IRequirement) {
      IRequirement req = (IRequirement) element;
      oldRequirementSpec =
          new RequirementElementSpec(
              req.getRequirementId() != null ? req.getRequirementId() : "",
              req.getText() != null ? req.getText() : "",
              req.getSource() != null ? req.getSource() : "",
              req.getKind() != null ? req.getKind() : "",
              req.getVerifyMethod() != null ? req.getVerifyMethod() : "",
              req.getRisk() != null ? req.getRisk() : "");
    }

    List<TestCaseStepSpec> oldTestCaseSteps = null;
    if (testCaseChanging && element instanceof ITestCase) {
      ITestCase tc = (ITestCase) element;
      oldTestCaseSteps =
          snapshotTestCaseSteps(
              tc.toStepArray(), Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    return new ElementSnapshot(
        nameChanging,
        oldName,
        docChanging,
        oldDoc,
        oldHtmlDoc,
        stereotypesToRemoveOnRollback,
        stereotypesToReAddOnRollback,
        prevTagValues,
        tagsToRemoveOnRollback,
        baseClassifierChanging,
        oldBaseClassifierElem,
        oldBaseClassifierStr,
        hasComplexSubObjectUpdate,
        activityChanging,
        oldActivityGuard,
        oldPartitionRepresents,
        stateMachineChanging,
        oldStateMachineSpec,
        componentChanging,
        oldPortIsService,
        oldPortIsBehavior,
        oldPortIsConjugated,
        oldPortTypeModel,
        oldPortTypeStr,
        oldPortMultiplicity,
        oldPortVisibility,
        oldCompIndirectlyInstantiated,
        deploymentChanging,
        oldNodeIsActive,
        oldFileName,
        oldDeploymentLocation,
        oldExecutionLocation,
        requirementChanging,
        oldRequirementSpec,
        testCaseChanging,
        oldTestCaseSteps);
  }

  private static List<TestCaseStepSpec> snapshotTestCaseSteps(
      ITestCaseStep[] rawSteps, Set<ITestCaseStep> visited) {
    if (rawSteps == null || rawSteps.length == 0) {
      return List.of();
    }
    List<TestCaseStepSpec> result = new ArrayList<>(rawSteps.length);
    for (ITestCaseStep step : rawSteps) {
      if (step == null || !visited.add(step)) {
        continue;
      }
      result.add(
          new TestCaseStepSpec(
              step.getName() != null ? step.getName() : "",
              step.getProcedure() != null ? step.getProcedure() : "",
              step.getExpectedResults() != null ? step.getExpectedResults() : "",
              snapshotTestCaseSteps(step.toStepArray(), visited)));
    }
    return List.copyOf(result);
  }

  public void restoreElementSnapshot(
      IProject project, IModelElement element, ElementSnapshot snap) {
    VpWriteSupport.inTransaction(
        project,
        () -> {
          if (snap.nameChanging) {
            element.setName(snap.oldName != null ? snap.oldName : "");
          }
          if (snap.docChanging) {
            element.setDocumentation(snap.oldDoc != null ? snap.oldDoc : "");
            element.setHTMLDocumentation(snap.oldHtmlDoc != null ? snap.oldHtmlDoc : "");
          }
          for (String st : snap.stereotypesToRemoveOnRollback) {
            if (element.hasStereotype(st)) {
              element.removeStereotype(st);
            }
          }
          for (String st : snap.stereotypesToReAddOnRollback) {
            if (!element.hasStereotype(st)) {
              element.addStereotype(st);
            }
          }
          if (!snap.tagsToRemoveOnRollback.isEmpty() || !snap.prevTagValues.isEmpty()) {
            ITaggedValueContainer container = element.getTaggedValues();
            if (container != null) {
              for (String key : snap.tagsToRemoveOnRollback) {
                ITaggedValue tv = container.getTaggedValueByName(key);
                if (tv != null) {
                  container.removeTaggedValue(tv);
                }
              }
            }
            if (!snap.prevTagValues.isEmpty()) {
              if (container == null) {
                container = factorySupplier.get().createTaggedValueContainer();
                element.setTaggedValues(container);
              }
              for (Map.Entry<String, String> entry : snap.prevTagValues.entrySet()) {
                ITaggedValue tv = container.getTaggedValueByName(entry.getKey());
                if (tv == null) {
                  tv = container.createTaggedValue();
                  tv.setName(entry.getKey());
                }
                tv.setType(ITaggedValue.TYPE_STRING);
                tv.setValue(entry.getValue());
              }
            }
          }
          if (snap.baseClassifierChanging && element instanceof IInteractionLifeLine) {
            IInteractionLifeLine lifeline = (IInteractionLifeLine) element;
            if (snap.oldBaseClassifierElem != null) {
              lifeline.setBaseClassifier(snap.oldBaseClassifierElem);
            } else {
              lifeline.setBaseClassifier((IModelElement) null);
              lifeline.setBaseClassifier(
                  snap.oldBaseClassifierStr != null ? snap.oldBaseClassifierStr : "");
            }
          }
          if (snap.activityChanging) {
            if (element instanceof IActivityPartition) {
              ((IActivityPartition) element).setRepresents(snap.oldPartitionRepresents);
            } else if (snap.oldActivityGuard != null) {
              ActivityStateWriteDelegate.applyActivityFlowGuard(
                  element, snap.oldActivityGuard, factorySupplier.get());
            }
          }
          if (snap.stateMachineChanging && snap.oldStateMachineSpec != null) {
            ActivityStateWriteDelegate.applyStateMachineSpec(
                element, snap.oldStateMachineSpec, factorySupplier.get());
          }
          if (snap.componentChanging) {
            if (element instanceof IPort) {
              IPort port = (IPort) element;
              port.setService(snap.oldPortIsService);
              port.setBehavior(snap.oldPortIsBehavior);
              port.setConjugated(snap.oldPortIsConjugated);
              if (snap.oldPortTypeModel != null) {
                port.setType(snap.oldPortTypeModel);
              } else {
                port.setType((IModelElement) null);
                port.setType(snap.oldPortTypeStr != null ? snap.oldPortTypeStr : "");
              }
              port.setMultiplicity(
                  snap.oldPortMultiplicity != null
                      ? snap.oldPortMultiplicity
                      : IPort.MULTIPLICITY_UNSPECIFIED);
              port.setVisibility(
                  snap.oldPortVisibility != null
                      ? snap.oldPortVisibility
                      : IPort.VISIBILITY_UNSPECIFIED);
            } else if (element instanceof IComponent) {
              ((IComponent) element).setIndirectlyInstantiated(snap.oldCompIndirectlyInstantiated);
            }
          }
          if (snap.deploymentChanging) {
            if (element instanceof INode) {
              ((INode) element).setActive(snap.oldNodeIsActive);
            } else if (element instanceof IArtifact) {
              ((IArtifact) element).setFileName(snap.oldFileName != null ? snap.oldFileName : "");
            } else if (element instanceof IDeploymentSpecification) {
              IDeploymentSpecification depSpec = (IDeploymentSpecification) element;
              depSpec.setFileName(snap.oldFileName != null ? snap.oldFileName : "");
              depSpec.setDeploymentLocation(
                  snap.oldDeploymentLocation != null ? snap.oldDeploymentLocation : "");
              depSpec.setExecutionLocation(
                  snap.oldExecutionLocation != null ? snap.oldExecutionLocation : "");
            }
          }
          if (snap.requirementChanging
              && snap.oldRequirementSpec != null
              && element instanceof IRequirement) {
            RequirementWriteDelegate.applyRequirementSpec(
                (IRequirement) element, snap.oldRequirementSpec);
          }
          if (snap.testCaseChanging && element instanceof ITestCase) {
            ITestCase tc = (ITestCase) element;
            if (snap.oldTestCaseSteps != null) {
              RequirementWriteDelegate.applyTestCaseSpec(
                  tc, new TestCaseElementSpec(snap.oldTestCaseSteps), factorySupplier.get());
            }
          }
          return null;
        });
  }

  public ShapeSnapshot captureShapeSnapshot(
      IShapeUIModel shape,
      boolean boundsChanged,
      boolean parentChangeRequested,
      boolean collapsedChanged,
      boolean blackBoxChanged) {
    boolean oldExpanded =
        collapsedChanged
            && shape instanceof IBPSubProcessUIModel
            && ((IBPSubProcessUIModel) shape).isExpanded();
    int oldBlackBox =
        blackBoxChanged && shape instanceof IBPPoolUIModel
            ? ((IBPPoolUIModel) shape).getBlackBox()
            : IBPPoolUIModel.BLACK_BOX_FOLLOW_MODEL_ELEMENT;
    return new ShapeSnapshot(
        boundsChanged,
        shape.getX(),
        shape.getY(),
        shape.getWidth(),
        shape.getHeight(),
        parentChangeRequested,
        shape.getParent(),
        collapsedChanged,
        oldExpanded,
        blackBoxChanged,
        oldBlackBox);
  }

  public void restoreShapeSnapshot(IProject project, IShapeUIModel shape, ShapeSnapshot snapshot) {
    VpWriteSupport.inTransaction(
        project,
        () -> {
          if (snapshot.parentChangeRequested) {
            IDiagramElement currentParent = shape.getParent();
            if (currentParent != null && currentParent != snapshot.oldParent) {
              currentParent.removeChild(shape);
            }
            if (snapshot.oldParent != null && currentParent != snapshot.oldParent) {
              snapshot.oldParent.addChild(shape);
            }
            VpParentAttachmentSupport.syncDiagramContainment(
                currentParent, snapshot.oldParent, shape.getModelElement());
          }
          if (snapshot.boundsChanged) {
            shape.setBounds(snapshot.oldX, snapshot.oldY, snapshot.oldWidth, snapshot.oldHeight);
          }
          if (snapshot.collapsedChanged && shape instanceof IBPSubProcessUIModel) {
            ((IBPSubProcessUIModel) shape).setExpanded(snapshot.oldExpanded);
          }
          if (snapshot.blackBoxChanged && shape instanceof IBPPoolUIModel) {
            ((IBPPoolUIModel) shape).setBlackBox(snapshot.oldBlackBox);
          }
          return null;
        });
  }
}
