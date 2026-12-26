package io.github.venth.vpmcp.adapter.write;

import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IRelationship;
import io.github.venth.vpmcp.adapter.ActivityDetailExtractor;
import io.github.venth.vpmcp.adapter.BpmnDetailExtractor;
import io.github.venth.vpmcp.adapter.ComponentDetailExtractor;
import io.github.venth.vpmcp.adapter.DeploymentDetailExtractor;
import io.github.venth.vpmcp.adapter.ModelLabelResolver;
import io.github.venth.vpmcp.adapter.RequirementDetailExtractor;
import io.github.venth.vpmcp.adapter.SemanticDetailExtractor;
import io.github.venth.vpmcp.adapter.StateMachineDetailExtractor;
import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.CombinedFragmentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.TestCaseNodeSummaryDto;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Assembles write-operation DTO responses from mutated Visual Paradigm elements and shapes. */
public final class VpWriteDtoAssembler {

  private final VpWriteSupport support;
  private final ModelLabelResolver modelLabelResolver;
  private final SemanticDetailExtractor semanticDetailExtractor;
  private final BpmnDetailExtractor bpmnDetailExtractor;
  private final ActivityDetailExtractor activityDetailExtractor;
  private final StateMachineDetailExtractor stateMachineDetailExtractor;
  private final ComponentDetailExtractor componentDetailExtractor;
  private final DeploymentDetailExtractor deploymentDetailExtractor;
  private final RequirementDetailExtractor requirementDetailExtractor;

  public VpWriteDtoAssembler(
      VpWriteSupport support,
      ModelLabelResolver modelLabelResolver,
      SemanticDetailExtractor semanticDetailExtractor,
      BpmnDetailExtractor bpmnDetailExtractor,
      ActivityDetailExtractor activityDetailExtractor,
      StateMachineDetailExtractor stateMachineDetailExtractor,
      ComponentDetailExtractor componentDetailExtractor,
      DeploymentDetailExtractor deploymentDetailExtractor,
      RequirementDetailExtractor requirementDetailExtractor) {
    this.support = Objects.requireNonNull(support, "support must not be null");
    this.modelLabelResolver =
        Objects.requireNonNull(modelLabelResolver, "modelLabelResolver must not be null");
    this.semanticDetailExtractor =
        Objects.requireNonNull(semanticDetailExtractor, "semanticDetailExtractor must not be null");
    this.bpmnDetailExtractor =
        Objects.requireNonNull(bpmnDetailExtractor, "bpmnDetailExtractor must not be null");
    this.activityDetailExtractor =
        Objects.requireNonNull(activityDetailExtractor, "activityDetailExtractor must not be null");
    this.stateMachineDetailExtractor =
        Objects.requireNonNull(
            stateMachineDetailExtractor, "stateMachineDetailExtractor must not be null");
    this.componentDetailExtractor =
        Objects.requireNonNull(
            componentDetailExtractor, "componentDetailExtractor must not be null");
    this.deploymentDetailExtractor =
        Objects.requireNonNull(
            deploymentDetailExtractor, "deploymentDetailExtractor must not be null");
    this.requirementDetailExtractor =
        Objects.requireNonNull(
            requirementDetailExtractor, "requirementDetailExtractor must not be null");
  }

  public ElementDetailsDto buildElementDetails(
      IProject project, IModelElement element, boolean includeTaggedValues) {
    String id = support.sanitizePlain(element.getId());
    ModelLabelResolver.ResolvedLabel resolved = modelLabelResolver.resolve(element);
    String name = support.sanitizePlain(resolved.name());
    Optional<String> classifierId = support.sanitizeOptionalPlain(resolved.classifierId());
    String modelType = support.sanitizePlain(element.getModelType());
    IModelElement parent = element.getParent();
    String parentId = parent != null ? support.sanitizePlain(parent.getId()) : "";
    List<String> childIds = support.extractChildIds(element.toChildArray());
    List<String> stereotypes = support.extractStereotypes(element);
    String documentation = support.extractElementDocumentation(element);

    Optional<List<TaggedValueDto>> taggedValuesOpt = Optional.empty();
    boolean taggedValuesTruncated = false;
    if (includeTaggedValues) {
      SemanticDetailExtractor.TaggedValuesResult tvResult =
          semanticDetailExtractor.extractTaggedValues(element);
      taggedValuesOpt = Optional.of(tvResult.items());
      taggedValuesTruncated = tvResult.truncated();
    }

    Optional<OperationDetailsDto> operationOpt =
        semanticDetailExtractor.extractOperationDetails(element);
    Optional<AttributeDetailsDto> attributeOpt =
        semanticDetailExtractor.extractAttributeDetails(element);
    Optional<MessageDetailsDto> messageOpt = semanticDetailExtractor.extractMessageDetails(element);
    Optional<CombinedFragmentDetailsDto> combinedFragmentOpt =
        semanticDetailExtractor.extractCombinedFragmentDetails(element);
    Optional<BpmnDetailsDto> bpmnOpt = bpmnDetailExtractor.extractDetails(element);
    Optional<ActivityDetailsDto> activityOpt =
        activityDetailExtractor.extractDetails(element, project);
    Optional<StateMachineDetailsDto> stateMachineOpt =
        stateMachineDetailExtractor.extractDetails(element);
    Optional<ComponentDetailsDto> componentOpt = componentDetailExtractor.extractDetails(element);
    Optional<DeploymentDetailsDto> deploymentOpt =
        deploymentDetailExtractor.extractDetails(element);
    Optional<RequirementDetailsDto> requirementOpt =
        requirementDetailExtractor.extractRequirementDetails(element);
    Optional<TestCaseDetailsDto> testCaseOpt =
        requirementDetailExtractor.extractTestCaseDetails(element);

    return new ElementDetailsDto(
        id,
        name,
        modelType,
        parentId,
        childIds,
        stereotypes,
        documentation,
        Optional.empty(),
        false,
        classifierId,
        Optional.empty(),
        false,
        Optional.empty(),
        false,
        Optional.empty(),
        false,
        taggedValuesOpt,
        taggedValuesTruncated,
        operationOpt,
        attributeOpt,
        messageOpt,
        Optional.empty(),
        combinedFragmentOpt,
        bpmnOpt,
        Optional.empty(),
        activityOpt,
        stateMachineOpt,
        componentOpt,
        deploymentOpt,
        requirementOpt,
        testCaseOpt);
  }

  public NodeDto buildNodeDto(
      IDiagramUIModel diagram,
      IDiagramElement shape,
      IModelElement modelElement,
      int fallbackX,
      int fallbackY,
      int fallbackW,
      int fallbackH,
      String expectedParentId) {
    String id = support.sanitizePlain(shape.getId());
    String shapeType = support.sanitizePlain(shape.getShapeType());
    String modelElementId = support.sanitizePlain(modelElement.getId());
    String modelType = support.sanitizePlain(modelElement.getModelType());
    IShapeUIModel shapeUi = shape instanceof IShapeUIModel ? (IShapeUIModel) shape : null;
    ModelLabelResolver.ResolvedLabel resolved =
        shapeUi != null
            ? modelLabelResolver.resolve(modelElement, shapeUi)
            : modelLabelResolver.resolve(modelElement);
    String name = support.sanitizePlain(resolved.name());
    Optional<String> classifierId = support.sanitizeOptionalPlain(resolved.classifierId());

    String parentId = "";
    if (shapeUi != null) {
      IDiagramElement parent = shapeUi.getParent();
      if (parent == null) {
        parent = shapeUi.getGroupParent();
      }
      if (parent != null) {
        parentId = support.sanitizePlain(parent.getId());
      } else if (expectedParentId != null) {
        parentId = expectedParentId;
      }
    } else if (expectedParentId != null) {
      parentId = expectedParentId;
    }

    int x = shape.getWidth() > 0 ? shape.getX() : fallbackX;
    int y = shape.getHeight() > 0 ? shape.getY() : fallbackY;
    int width = shape.getWidth() > 0 ? shape.getWidth() : fallbackW;
    int height = shape.getHeight() > 0 ? shape.getHeight() : fallbackH;
    Optional<BpmnNodeSummaryDto> bpmnSummary =
        bpmnDetailExtractor.extractNodeSummary(modelElement, shapeUi);
    String diagramType = diagram != null ? diagram.getType() : null;
    Optional<ActivityNodeSummaryDto> activitySummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM.equals(diagramType)
            ? activityDetailExtractor.extractNodeSummary(modelElement, shapeUi)
            : Optional.empty();
    Optional<StateMachineNodeSummaryDto> stateMachineSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_STATE_DIAGRAM.equals(diagramType)
            ? stateMachineDetailExtractor.extractNodeSummary(modelElement, shapeUi)
            : Optional.empty();
    Optional<ComponentNodeSummaryDto> componentSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_COMPONENT_DIAGRAM.equals(diagramType)
            ? componentDetailExtractor.extractNodeSummary(modelElement, shapeUi)
            : Optional.empty();
    Optional<DeploymentNodeSummaryDto> deploymentSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_DEPLOYMENT_DIAGRAM.equals(diagramType)
            ? deploymentDetailExtractor.extractNodeSummary(modelElement, shapeUi)
            : Optional.empty();
    Optional<RequirementNodeSummaryDto> requirementSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM.equals(diagramType)
            ? requirementDetailExtractor.extractRequirementNodeSummary(modelElement, shapeUi)
            : Optional.empty();
    Optional<TestCaseNodeSummaryDto> testCaseSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM.equals(diagramType)
            ? requirementDetailExtractor.extractTestCaseNodeSummary(modelElement)
            : Optional.empty();

    return new NodeDto(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        support.extractStereotypes(modelElement),
        Optional.empty(),
        Optional.of(new BoundsDto(x, y, width, height)),
        Optional.empty(),
        Optional.empty(),
        classifierId,
        List.of(),
        bpmnSummary,
        activitySummary,
        stateMachineSummary,
        componentSummary,
        deploymentSummary,
        requirementSummary,
        testCaseSummary);
  }

  public NodeDto buildUpdatedNodeDto(
      IDiagramUIModel diagram,
      IShapeUIModel shape,
      int finalX,
      int finalY,
      int finalW,
      int finalH,
      String expectedParentId) {
    String id = support.sanitizePlain(shape.getId());
    String shapeType = support.sanitizePlain(shape.getShapeType());
    IModelElement modelElement = shape.getModelElement();
    String modelElementId = modelElement != null ? support.sanitizePlain(modelElement.getId()) : "";
    String modelType =
        modelElement != null ? support.sanitizePlain(modelElement.getModelType()) : "";
    ModelLabelResolver.ResolvedLabel resolved = modelLabelResolver.resolve(modelElement, shape);
    String name = support.sanitizePlain(resolved.name());
    Optional<String> classifierId = support.sanitizeOptionalPlain(resolved.classifierId());

    String parentId;
    IDiagramElement actualParent = shape.getParent();
    if (actualParent != null) {
      parentId = support.sanitizePlain(actualParent.getId());
    } else if (expectedParentId != null) {
      parentId = expectedParentId;
    } else {
      IDiagramElement groupParent = shape.getGroupParent();
      parentId = groupParent != null ? support.sanitizePlain(groupParent.getId()) : "";
    }
    Optional<BpmnNodeSummaryDto> bpmnSummary =
        bpmnDetailExtractor.extractNodeSummary(modelElement, shape);
    String diagramType = diagram != null ? diagram.getType() : null;
    Optional<ActivityNodeSummaryDto> activitySummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_ACTIVITY_DIAGRAM.equals(diagramType)
            ? activityDetailExtractor.extractNodeSummary(modelElement, shape)
            : Optional.empty();
    Optional<StateMachineNodeSummaryDto> stateMachineSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_STATE_DIAGRAM.equals(diagramType)
            ? stateMachineDetailExtractor.extractNodeSummary(modelElement, shape)
            : Optional.empty();
    Optional<ComponentNodeSummaryDto> componentSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_COMPONENT_DIAGRAM.equals(diagramType)
            ? componentDetailExtractor.extractNodeSummary(modelElement, shape)
            : Optional.empty();
    Optional<DeploymentNodeSummaryDto> deploymentSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_DEPLOYMENT_DIAGRAM.equals(diagramType)
            ? deploymentDetailExtractor.extractNodeSummary(modelElement, shape)
            : Optional.empty();
    Optional<RequirementNodeSummaryDto> requirementSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM.equals(diagramType)
            ? requirementDetailExtractor.extractRequirementNodeSummary(modelElement, shape)
            : Optional.empty();
    Optional<TestCaseNodeSummaryDto> testCaseSummary =
        IDiagramTypeConstants.DIAGRAM_TYPE_REQUIREMENT_DIAGRAM.equals(diagramType)
            ? requirementDetailExtractor.extractTestCaseNodeSummary(modelElement)
            : Optional.empty();

    return new NodeDto(
        id,
        modelElementId,
        name,
        shapeType,
        modelType,
        parentId,
        support.extractStereotypes(modelElement),
        Optional.empty(),
        Optional.of(new BoundsDto(finalX, finalY, finalW, finalH)),
        Optional.empty(),
        Optional.empty(),
        classifierId,
        List.of(),
        bpmnSummary,
        activitySummary,
        stateMachineSummary,
        componentSummary,
        deploymentSummary,
        requirementSummary,
        testCaseSummary);
  }

  public CreatedRelationshipDto buildCreatedRelationshipDto(
      IProject project,
      IRelationship rel,
      String relType,
      IModelElement fromElement,
      IModelElement toElement,
      String diagramId,
      String connectorId) {
    Optional<MessageDetailsDto> messageDetails =
        "Message".equals(relType)
            ? semanticDetailExtractor.extractMessageDetails(rel)
            : Optional.empty();
    Optional<BpmnDetailsDto> bpmnDetails =
        ("BPSequenceFlow".equals(relType) || "BPMessageFlow".equals(relType))
            ? bpmnDetailExtractor.extractDetails(rel)
            : Optional.empty();
    Optional<ActivityDetailsDto> activityDetails =
        ("ControlFlow".equals(relType) || "ObjectFlow".equals(relType))
            ? activityDetailExtractor.extractDetails(rel, project)
            : Optional.empty();
    Optional<StateMachineDetailsDto> stateMachineDetails =
        "Transition2".equals(relType)
            ? stateMachineDetailExtractor.extractDetails(rel)
            : Optional.empty();
    Optional<DeploymentDetailsDto> deploymentDetails =
        ("Manifestation".equals(relType)
                || ("Dependency".equals(relType) && deploymentDetailExtractor.isManifestation(rel)))
            ? deploymentDetailExtractor.extractDetails(rel)
            : Optional.empty();

    return new CreatedRelationshipDto(
        support.sanitizePlain(rel.getId()),
        support.sanitizePlain(rel.getModelType()),
        support.sanitizePlain(rel.getName()),
        support.sanitizePlain(fromElement.getId()),
        support.sanitizePlain(toElement.getId()),
        support.extractStereotypes(rel),
        support.extractElementDocumentation(rel),
        diagramId,
        connectorId,
        messageDetails,
        bpmnDetails,
        activityDetails,
        stateMachineDetails,
        deploymentDetails);
  }
}
