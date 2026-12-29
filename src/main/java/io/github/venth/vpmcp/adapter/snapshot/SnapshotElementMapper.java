package io.github.venth.vpmcp.adapter.snapshot;

import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IStereotype;
import io.github.venth.vpmcp.adapter.ActivityDetailExtractor;
import io.github.venth.vpmcp.adapter.BpmnDetailExtractor;
import io.github.venth.vpmcp.adapter.ComponentDetailExtractor;
import io.github.venth.vpmcp.adapter.DeploymentDetailExtractor;
import io.github.venth.vpmcp.adapter.ModelLabelResolver;
import io.github.venth.vpmcp.adapter.RequirementDetailExtractor;
import io.github.venth.vpmcp.adapter.SemanticDetailExtractor;
import io.github.venth.vpmcp.adapter.StateMachineDetailExtractor;
import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.CombinedFragmentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.ParameterDto;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotAttributeDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotElementDto;
import io.github.venth.vpmcp.domain.snapshot.SnapshotOperationDto;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

final class SnapshotElementMapper {

  private final TextSanitizer textSanitizer;
  private final ModelLabelResolver labelResolver;
  private final SemanticDetailExtractor semanticDetailExtractor;
  private final ClassifierDetailExtractor classifierDetailExtractor;
  private final BpmnDetailExtractor bpmnDetailExtractor;
  private final ActivityDetailExtractor activityDetailExtractor;
  private final StateMachineDetailExtractor stateMachineDetailExtractor;
  private final ComponentDetailExtractor componentDetailExtractor;
  private final DeploymentDetailExtractor deploymentDetailExtractor;
  private final RequirementDetailExtractor requirementDetailExtractor;

  SnapshotElementMapper(
      TextSanitizer textSanitizer,
      ModelLabelResolver labelResolver,
      SemanticDetailExtractor semanticDetailExtractor,
      ClassifierDetailExtractor classifierDetailExtractor,
      BpmnDetailExtractor bpmnDetailExtractor,
      ActivityDetailExtractor activityDetailExtractor,
      StateMachineDetailExtractor stateMachineDetailExtractor,
      ComponentDetailExtractor componentDetailExtractor,
      DeploymentDetailExtractor deploymentDetailExtractor,
      RequirementDetailExtractor requirementDetailExtractor) {
    this.textSanitizer = textSanitizer;
    this.labelResolver = labelResolver;
    this.semanticDetailExtractor = semanticDetailExtractor;
    this.classifierDetailExtractor = classifierDetailExtractor;
    this.bpmnDetailExtractor = bpmnDetailExtractor;
    this.activityDetailExtractor = activityDetailExtractor;
    this.stateMachineDetailExtractor = stateMachineDetailExtractor;
    this.componentDetailExtractor = componentDetailExtractor;
    this.deploymentDetailExtractor = deploymentDetailExtractor;
    this.requirementDetailExtractor = requirementDetailExtractor;
  }

  SnapshotElementDto toElementDto(
      IModelElement element,
      String modelType,
      Set<String> attachedBehaviorIds,
      Map<String, String> partitionByContainedId,
      boolean includeDocs,
      boolean includeTaggedValues) {
    String id = sanitizePlain(element.getId());
    String name = sanitizePlain(element.getName());
    String parentId = SnapshotNoiseFilter.resolveEffectiveParentId(element, attachedBehaviorIds);
    String documentation = includeDocs ? extractDocumentation(element) : null;
    List<String> stereotypes = extractSortedStereotypes(element);
    List<TaggedValueDto> taggedValues =
        includeTaggedValues ? semanticDetailExtractor.extractAllTaggedValues(element) : List.of();
    String classifierId =
        normalizeNonEmpty(sanitizePlain(labelResolver.resolve(element).classifierId()));
    List<String> subDiagramIds = extractSortedSubDiagramIds(element);

    List<SnapshotAttributeDto> attributes = null;
    List<SnapshotOperationDto> operations = null;
    if (element instanceof IClass) {
      IClass cls = (IClass) element;
      attributes = extractAttributes(cls, includeDocs, includeTaggedValues);
      operations = extractOperations(cls, includeDocs, includeTaggedValues);
    }

    ActivityDetailsDto activity =
        activityDetailExtractor.extractDetails(element, null).orElse(null);
    if (activity == null) {
      String partitionId = partitionByContainedId.get(id);
      if (partitionId != null && !partitionId.isEmpty()) {
        activity = new ActivityDetailsDto(partitionId, null, null, null);
      }
    }

    return SnapshotElementDto.builder(id, modelType)
        .name(name)
        .parentId(parentId)
        .documentation(documentation)
        .stereotypes(stereotypes)
        .taggedValues(taggedValues)
        .classifierId(classifierId)
        .subDiagramIds(subDiagramIds)
        .classifier(classifierDetailExtractor.extract(element).orElse(null))
        .attributes(attributes)
        .operations(operations)
        .combinedFragment(
            semanticDetailExtractor.extractCombinedFragmentDetails(element).orElse(null))
        .bpmn(bpmnDetailExtractor.extractDetails(element).orElse(null))
        .activity(activity)
        .stateMachine(stateMachineDetailExtractor.extractDetails(element).orElse(null))
        .component(componentDetailExtractor.extractDetails(element).orElse(null))
        .deployment(deploymentDetailExtractor.extractDetails(element).orElse(null))
        .requirement(requirementDetailExtractor.extractRequirementDetails(element).orElse(null))
        .testCase(requirementDetailExtractor.extractTestCaseDetails(element).orElse(null))
        .build();
  }

  static Set<String> collectSemanticReferenceTargets(SnapshotElementDto dto) {
    Set<String> refs = new LinkedHashSet<>();
    addIfNonEmpty(refs, dto.getParentId());
    addIfNonEmpty(refs, dto.getClassifierId());
    for (TaggedValueDto tv : dto.getTaggedValues()) {
      tv.getValueElementId().ifPresent(id -> addIfNonEmpty(refs, id));
    }
    for (SnapshotAttributeDto attr : dto.getAttributes()) {
      addIfNonEmpty(refs, attr.getTypeElementId());
      for (TaggedValueDto tv : attr.getTaggedValues()) {
        tv.getValueElementId().ifPresent(id -> addIfNonEmpty(refs, id));
      }
    }
    for (SnapshotOperationDto op : dto.getOperations()) {
      addIfNonEmpty(refs, op.getReturnTypeElementId());
      for (ParameterDto param : op.getParameters()) {
        param.getTypeElementId().ifPresent(id -> addIfNonEmpty(refs, id));
      }
      for (TaggedValueDto tv : op.getTaggedValues()) {
        tv.getValueElementId().ifPresent(id -> addIfNonEmpty(refs, id));
      }
    }
    CombinedFragmentDetailsDto cf = dto.getCombinedFragment();
    if (cf != null) {
      refs.addAll(cf.getCoveredLifelineIds());
    }
    BpmnDetailsDto bpmn = dto.getBpmn();
    if (bpmn != null) {
      bpmn.getPoolId().ifPresent(refs::add);
      bpmn.getParentLaneId().ifPresent(refs::add);
      bpmn.getCalledElementId().ifPresent(refs::add);
      bpmn.getAttachedToId().ifPresent(refs::add);
    }
    ActivityDetailsDto act = dto.getActivity();
    if (act != null) {
      act.getPartitionId().ifPresent(refs::add);
      act.getRepresentsId().ifPresent(refs::add);
      refs.addAll(act.getContainedElementIds());
    }
    ComponentDetailsDto comp = dto.getComponent();
    if (comp != null) {
      comp.getTypeId().ifPresent(refs::add);
      comp.getOwnerId().ifPresent(refs::add);
    }
    RequirementDetailsDto req = dto.getRequirement();
    if (req != null) {
      req.getParentRequirementId().ifPresent(refs::add);
    }
    TestCaseDetailsDto tc = dto.getTestCase();
    if (tc != null) {
      tc.getModelId().ifPresent(refs::add);
    }
    return refs;
  }

  private List<SnapshotAttributeDto> extractAttributes(
      IClass cls, boolean includeDocs, boolean includeTaggedValues) {
    Map<String, IAttribute> byId = new LinkedHashMap<>();
    addAttributes(cls.toAttributeArray(), byId);
    IModelElement[] children = cls.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        if (child instanceof IAttribute) {
          addAttribute((IAttribute) child, byId);
        }
      }
    }
    List<SnapshotAttributeDto> result = new ArrayList<>(byId.size());
    for (IAttribute attr : byId.values()) {
      Optional<AttributeDetailsDto> detailsOpt =
          semanticDetailExtractor.extractAttributeDetails(attr);
      if (detailsOpt.isEmpty()) {
        continue;
      }
      AttributeDetailsDto d = detailsOpt.get();
      result.add(
          new SnapshotAttributeDto(
              sanitizePlain(attr.getId()),
              sanitizePlain(attr.getName()),
              d.getVisibility().orElse(null),
              d.getType().orElse(null),
              d.getTypeElementId().orElse(null),
              d.getMultiplicity().orElse(null),
              d.getInitialValue().orElse(null),
              d.getScope().orElse(null),
              d.isStatic(),
              d.isReadOnly(),
              d.isDerived(),
              extractSortedStereotypes(attr),
              includeDocs ? extractDocumentation(attr) : null,
              includeTaggedValues
                  ? semanticDetailExtractor.extractAllTaggedValues(attr)
                  : List.of()));
    }
    return result;
  }

  private List<SnapshotOperationDto> extractOperations(
      IClass cls, boolean includeDocs, boolean includeTaggedValues) {
    Map<String, IOperation> byId = new LinkedHashMap<>();
    addOperations(cls.toOperationArray(), byId);
    IModelElement[] children = cls.toChildArray();
    if (children != null) {
      for (IModelElement child : children) {
        if (child instanceof IOperation) {
          addOperation((IOperation) child, byId);
        }
      }
    }
    List<SnapshotOperationDto> result = new ArrayList<>(byId.size());
    for (IOperation op : byId.values()) {
      Optional<OperationDetailsDto> detailsOpt =
          semanticDetailExtractor.extractOperationDetails(op);
      if (detailsOpt.isEmpty()) {
        continue;
      }
      OperationDetailsDto d = detailsOpt.get();
      result.add(
          new SnapshotOperationDto(
              sanitizePlain(op.getId()),
              sanitizePlain(op.getName()),
              d.getVisibility().orElse(null),
              d.getReturnType().orElse(null),
              d.getReturnTypeElementId().orElse(null),
              d.getParameters(),
              d.isAbstract(),
              d.isStatic(),
              d.isLeaf(),
              d.isQuery(),
              d.getScope().orElse(null),
              extractSortedStereotypes(op),
              includeDocs ? extractDocumentation(op) : null,
              includeTaggedValues
                  ? semanticDetailExtractor.extractAllTaggedValues(op)
                  : List.of()));
    }
    return result;
  }

  private void addAttributes(IAttribute[] attrs, Map<String, IAttribute> byId) {
    if (attrs != null) {
      for (IAttribute attr : attrs) {
        addAttribute(attr, byId);
      }
    }
  }

  private void addAttribute(IAttribute attr, Map<String, IAttribute> byId) {
    if (attr != null) {
      String id = sanitizePlain(attr.getId());
      if (!id.isEmpty()) {
        byId.putIfAbsent(id, attr);
      }
    }
  }

  private void addOperations(IOperation[] ops, Map<String, IOperation> byId) {
    if (ops != null) {
      for (IOperation op : ops) {
        addOperation(op, byId);
      }
    }
  }

  private void addOperation(IOperation op, Map<String, IOperation> byId) {
    if (op != null) {
      String id = sanitizePlain(op.getId());
      if (!id.isEmpty()) {
        byId.putIfAbsent(id, op);
      }
    }
  }

  private List<String> extractSortedStereotypes(IModelElement element) {
    IStereotype[] raw = element.toStereotypeModelArray();
    if (raw == null || raw.length == 0) {
      return List.of();
    }
    Set<String> names = new TreeSet<>();
    for (IStereotype st : raw) {
      if (st != null) {
        String s = sanitizePlain(st.getName());
        if (!s.isEmpty()) {
          names.add(s);
        }
      }
    }
    return List.copyOf(names);
  }

  private List<String> extractSortedSubDiagramIds(IModelElement element) {
    IDiagramUIModel[] subDiagrams = element.toSubDiagramArray();
    if (subDiagrams == null || subDiagrams.length == 0) {
      return List.of();
    }
    Set<String> ids = new TreeSet<>();
    for (IDiagramUIModel sub : subDiagrams) {
      if (sub != null) {
        String subId = sanitizePlain(sub.getId());
        if (!subId.isEmpty()) {
          ids.add(subId);
        }
      }
    }
    return List.copyOf(ids);
  }

  private String extractDocumentation(IModelElement element) {
    String plain = sanitizePlain(element.getDocumentation());
    if (!plain.isEmpty()) {
      return plain;
    }
    String html = textSanitizer.sanitize(element.getHTMLDocumentation(), true);
    return html.isEmpty() ? null : html;
  }

  private String sanitizePlain(String value) {
    return textSanitizer.sanitize(value, false);
  }

  private static String normalizeNonEmpty(String value) {
    return (value == null || value.isEmpty()) ? null : value;
  }

  private static void addIfNonEmpty(Set<String> target, String value) {
    if (value != null && !value.isEmpty()) {
      target.add(value);
    }
  }
}
