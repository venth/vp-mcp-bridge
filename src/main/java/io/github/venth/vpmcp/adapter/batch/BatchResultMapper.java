package io.github.venth.vpmcp.adapter.batch;

import io.github.venth.vpmcp.domain.ActivityDetailsDto;
import io.github.venth.vpmcp.domain.ActivityNodeSummaryDto;
import io.github.venth.vpmcp.domain.AttributeDetailsDto;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.BpmnDetailsDto;
import io.github.venth.vpmcp.domain.BpmnNodeSummaryDto;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandDto;
import io.github.venth.vpmcp.domain.ComponentDetailsDto;
import io.github.venth.vpmcp.domain.ComponentNodeSummaryDto;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeploymentDetailsDto;
import io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.MessageDetailsDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationDetailsDto;
import io.github.venth.vpmcp.domain.ParameterDto;
import io.github.venth.vpmcp.domain.RequirementDetailsDto;
import io.github.venth.vpmcp.domain.RequirementNodeSummaryDto;
import io.github.venth.vpmcp.domain.StateMachineDetailsDto;
import io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto;
import io.github.venth.vpmcp.domain.TestCaseDetailsDto;
import io.github.venth.vpmcp.domain.TestCaseNodeSummaryDto;
import io.github.venth.vpmcp.domain.TestCaseStepDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure DTO to snake_case map serializers for batch mutation step results. */
public final class BatchResultMapper {

  private BatchResultMapper() {}

  public static Map<String, Object> elementDetailsToSnakeMap(ElementDetailsDto dto) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", dto.getId());
    out.put("name", dto.getName());
    out.put("model_type", dto.getModelType());
    out.put("parent_id", dto.getParentId());
    out.put("child_ids", dto.getChildIds());
    out.put("stereotypes", dto.getStereotypes());
    if (dto.getDocumentation() != null && !dto.getDocumentation().isEmpty()) {
      out.put("documentation", dto.getDocumentation());
    }
    dto.getClassifierId().ifPresent(v -> out.put("classifier_id", v));
    dto.getAttribute().ifPresent(a -> out.put("attribute", attributeDetailsToSnakeMap(a)));
    dto.getOperation().ifPresent(o -> out.put("operation", operationDetailsToSnakeMap(o)));
    dto.getBpmn().ifPresent(b -> out.put("bpmn", bpmnDetailsToSnakeMap(b)));
    dto.getActivity().ifPresent(a -> out.put("activity", activityDetailsToSnakeMap(a)));
    dto.getStateMachine()
        .ifPresent(s -> out.put("state_machine", stateMachineDetailsToSnakeMap(s)));
    dto.getComponent().ifPresent(c -> out.put("component", componentDetailsToSnakeMap(c)));
    dto.getDeployment().ifPresent(d -> out.put("deployment", deploymentDetailsToSnakeMap(d)));
    dto.getRequirement().ifPresent(r -> out.put("requirement", requirementDetailsToSnakeMap(r)));
    dto.getTestCase().ifPresent(t -> out.put("test_case", testCaseDetailsToSnakeMap(t)));
    return out;
  }

  private static Map<String, Object> requirementDetailsToSnakeMap(RequirementDetailsDto r) {
    Map<String, Object> out = new LinkedHashMap<>();
    r.getRequirementId().ifPresent(v -> out.put("requirement_id", v));
    r.getText().ifPresent(v -> out.put("text", v));
    r.getSource().ifPresent(v -> out.put("source", v));
    r.getKind().ifPresent(v -> out.put("kind", v));
    r.getVerifyMethod().ifPresent(v -> out.put("verify_method", v));
    r.getRisk().ifPresent(v -> out.put("risk", v));
    r.getParentRequirementId().ifPresent(v -> out.put("parent_requirement_id", v));
    return out;
  }

  private static Map<String, Object> testCaseDetailsToSnakeMap(TestCaseDetailsDto t) {
    Map<String, Object> out = new LinkedHashMap<>();
    t.getModelId().ifPresent(v -> out.put("model_id", v));
    t.getModelName().ifPresent(v -> out.put("model_name", v));
    if (!t.getSteps().isEmpty()) {
      List<Map<String, Object>> steps = new ArrayList<>(t.getSteps().size());
      for (TestCaseStepDto step : t.getSteps()) {
        steps.add(testCaseStepToSnakeMap(step));
      }
      out.put("steps", steps);
    }
    return out;
  }

  private static Map<String, Object> testCaseStepToSnakeMap(TestCaseStepDto s) {
    Map<String, Object> out = new LinkedHashMap<>();
    s.getName().ifPresent(v -> out.put("name", v));
    s.getProcedure().ifPresent(v -> out.put("procedure", v));
    s.getExpectedResults().ifPresent(v -> out.put("expected_results", v));
    if (!s.getSteps().isEmpty()) {
      List<Map<String, Object>> subSteps = new ArrayList<>(s.getSteps().size());
      for (TestCaseStepDto sub : s.getSteps()) {
        subSteps.add(testCaseStepToSnakeMap(sub));
      }
      out.put("steps", subSteps);
    }
    return out;
  }

  private static Map<String, Object> requirementNodeSummaryToSnakeMap(RequirementNodeSummaryDto r) {
    Map<String, Object> out = new LinkedHashMap<>();
    r.getParentId().ifPresent(v -> out.put("parent_id", v));
    r.getRequirementId().ifPresent(v -> out.put("requirement_id", v));
    r.getText().ifPresent(v -> out.put("text", v));
    r.getKind().ifPresent(v -> out.put("kind", v));
    r.getVerifyMethod().ifPresent(v -> out.put("verify_method", v));
    r.getRisk().ifPresent(v -> out.put("risk", v));
    return out;
  }

  private static Map<String, Object> testCaseNodeSummaryToSnakeMap(TestCaseNodeSummaryDto t) {
    Map<String, Object> out = new LinkedHashMap<>();
    t.getModelId().ifPresent(v -> out.put("model_id", v));
    t.getStepCount().ifPresent(v -> out.put("step_count", v));
    return out;
  }

  private static Map<String, Object> componentDetailsToSnakeMap(ComponentDetailsDto c) {
    Map<String, Object> out = new LinkedHashMap<>();
    c.getIsService().ifPresent(v -> out.put("is_service", v));
    c.getIsBehavior().ifPresent(v -> out.put("is_behavior", v));
    c.getIsConjugated().ifPresent(v -> out.put("is_conjugated", v));
    c.getTypeId().ifPresent(v -> out.put("type_id", v));
    c.getTypeName().ifPresent(v -> out.put("type_name", v));
    c.getOwnerId().ifPresent(v -> out.put("owner_id", v));
    c.getMultiplicity().ifPresent(v -> out.put("multiplicity", v));
    c.getVisibility().ifPresent(v -> out.put("visibility", v));
    c.getIndirectlyInstantiated().ifPresent(v -> out.put("indirectly_instantiated", v));
    return out;
  }

  private static Map<String, Object> componentNodeSummaryToSnakeMap(ComponentNodeSummaryDto c) {
    Map<String, Object> out = new LinkedHashMap<>();
    c.getParentId().ifPresent(v -> out.put("parent_id", v));
    c.getIsService().ifPresent(v -> out.put("is_service", v));
    c.getIsBehavior().ifPresent(v -> out.put("is_behavior", v));
    c.getIsConjugated().ifPresent(v -> out.put("is_conjugated", v));
    c.getTypeName().ifPresent(v -> out.put("type_name", v));
    c.getMultiplicity().ifPresent(v -> out.put("multiplicity", v));
    c.getIndirectlyInstantiated().ifPresent(v -> out.put("indirectly_instantiated", v));
    return out;
  }

  private static Map<String, Object> deploymentDetailsToSnakeMap(DeploymentDetailsDto d) {
    Map<String, Object> out = new LinkedHashMap<>();
    d.getFileName().ifPresent(v -> out.put("file_name", v));
    d.getDeploymentLocation().ifPresent(v -> out.put("deployment_location", v));
    d.getExecutionLocation().ifPresent(v -> out.put("execution_location", v));
    d.getIsActive().ifPresent(v -> out.put("is_active", v));
    d.getIsManifestation().ifPresent(v -> out.put("is_manifestation", v));
    return out;
  }

  private static Map<String, Object> deploymentNodeSummaryToSnakeMap(DeploymentNodeSummaryDto d) {
    Map<String, Object> out = new LinkedHashMap<>();
    d.getParentId().ifPresent(v -> out.put("parent_id", v));
    d.getFileName().ifPresent(v -> out.put("file_name", v));
    d.getDeploymentLocation().ifPresent(v -> out.put("deployment_location", v));
    d.getExecutionLocation().ifPresent(v -> out.put("execution_location", v));
    d.getIsActive().ifPresent(v -> out.put("is_active", v));
    return out;
  }

  private static Map<String, Object> activityDetailsToSnakeMap(ActivityDetailsDto a) {
    Map<String, Object> out = new LinkedHashMap<>();
    a.getPartitionId().ifPresent(v -> out.put("partition_id", v));
    a.getRepresentsId().ifPresent(v -> out.put("represents_id", v));
    if (!a.getContainedElementIds().isEmpty()) {
      out.put("contained_element_ids", a.getContainedElementIds());
    }
    a.getGuard().ifPresent(v -> out.put("guard", v));
    return out;
  }

  private static Map<String, Object> activityNodeSummaryToSnakeMap(ActivityNodeSummaryDto a) {
    Map<String, Object> out = new LinkedHashMap<>();
    a.getNodeKind().ifPresent(v -> out.put("node_kind", v));
    return out;
  }

  private static Map<String, Object> stateMachineDetailsToSnakeMap(StateMachineDetailsDto s) {
    Map<String, Object> out = new LinkedHashMap<>();
    s.getEntry().ifPresent(v -> out.put("entry", v));
    s.getDoActivity().ifPresent(v -> out.put("do_activity", v));
    s.getExit().ifPresent(v -> out.put("exit", v));
    s.getPseudoStateKind().ifPresent(v -> out.put("pseudo_state_kind", v));
    s.getIsComposite().ifPresent(v -> out.put("is_composite", v));
    s.getTrigger().ifPresent(v -> out.put("trigger", v));
    s.getGuard().ifPresent(v -> out.put("guard", v));
    s.getEffect().ifPresent(v -> out.put("effect", v));
    s.getKind().ifPresent(v -> out.put("kind", v));
    return out;
  }

  private static Map<String, Object> stateMachineNodeSummaryToSnakeMap(
      StateMachineNodeSummaryDto s) {
    Map<String, Object> out = new LinkedHashMap<>();
    s.getEntry().ifPresent(v -> out.put("entry", v));
    s.getDoActivity().ifPresent(v -> out.put("do_activity", v));
    s.getExit().ifPresent(v -> out.put("exit", v));
    s.getIsComposite().ifPresent(v -> out.put("is_composite", v));
    s.getPseudoStateKind().ifPresent(v -> out.put("pseudo_state_kind", v));
    return out;
  }

  private static Map<String, Object> attributeDetailsToSnakeMap(AttributeDetailsDto a) {
    Map<String, Object> out = new LinkedHashMap<>();
    a.getVisibility().ifPresent(v -> out.put("visibility", v));
    a.getType().ifPresent(v -> out.put("type", v));
    a.getTypeElementId().ifPresent(v -> out.put("type_element_id", v));
    a.getMultiplicity().ifPresent(v -> out.put("multiplicity", v));
    a.getInitialValue().ifPresent(v -> out.put("initial_value", v));
    if (a.isStatic()) {
      out.put("is_static", true);
    }
    return out;
  }

  private static Map<String, Object> operationDetailsToSnakeMap(OperationDetailsDto o) {
    Map<String, Object> out = new LinkedHashMap<>();
    o.getVisibility().ifPresent(v -> out.put("visibility", v));
    o.getReturnType().ifPresent(v -> out.put("return_type", v));
    o.getReturnTypeElementId().ifPresent(v -> out.put("return_type_element_id", v));
    if (o.isStatic()) {
      out.put("is_static", true);
    }
    if (o.isAbstract()) {
      out.put("is_abstract", true);
    }
    if (o.getParameters() != null && !o.getParameters().isEmpty()) {
      List<Map<String, Object>> params = new ArrayList<>(o.getParameters().size());
      for (ParameterDto p : o.getParameters()) {
        Map<String, Object> pm = new LinkedHashMap<>();
        pm.put("name", p.getName());
        if (p.getType() != null && !p.getType().isEmpty()) {
          pm.put("type", p.getType());
        }
        p.getTypeElementId().ifPresent(v -> pm.put("type_element_id", v));
        p.getDirection().ifPresent(v -> pm.put("direction", v));
        p.getMultiplicity().ifPresent(v -> pm.put("multiplicity", v));
        p.getDefaultValue().ifPresent(v -> pm.put("default_value", v));
        params.add(pm);
      }
      out.put("parameters", params);
    }
    return out;
  }

  public static Map<String, Object> nodeDtoToSnakeMap(NodeDto n) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", n.getId());
    out.put("model_element_id", n.getModelElementId());
    out.put("name", n.getName());
    out.put("shape_type", n.getShapeType());
    out.put("model_type", n.getModelType());
    out.put("parent_id", n.getParentId());
    out.put("stereotypes", n.getStereotypes());
    n.getBounds().ifPresent(b -> out.put("bounds", boundsToMap(b)));
    n.getBpmn().ifPresent(b -> out.put("bpmn", bpmnNodeSummaryToSnakeMap(b)));
    n.getActivity().ifPresent(a -> out.put("activity", activityNodeSummaryToSnakeMap(a)));
    n.getStateMachine()
        .ifPresent(s -> out.put("state_machine", stateMachineNodeSummaryToSnakeMap(s)));
    n.getComponent().ifPresent(c -> out.put("component", componentNodeSummaryToSnakeMap(c)));
    n.getDeployment().ifPresent(d -> out.put("deployment", deploymentNodeSummaryToSnakeMap(d)));
    n.getRequirement().ifPresent(r -> out.put("requirement", requirementNodeSummaryToSnakeMap(r)));
    n.getTestCase().ifPresent(t -> out.put("test_case", testCaseNodeSummaryToSnakeMap(t)));
    return out;
  }

  private static Map<String, Object> boundsToMap(BoundsDto b) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("x", b.getX());
    out.put("y", b.getY());
    out.put("width", b.getWidth());
    out.put("height", b.getHeight());
    return out;
  }

  private static Map<String, Object> bpmnNodeSummaryToSnakeMap(BpmnNodeSummaryDto b) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("element_kind", b.getElementKind());
    if (b.getBlackBox() != null) {
      out.put("black_box", b.getBlackBox());
    }
    if (b.getTaskType() != null) {
      out.put("task_type", b.getTaskType());
    }
    if (b.getSubProcessType() != null) {
      out.put("sub_process_type", b.getSubProcessType());
    }
    if (b.getLoopType() != null) {
      out.put("loop_type", b.getLoopType());
    }
    if (b.getCollapsed() != null) {
      out.put("collapsed", b.getCollapsed());
    }
    if (b.getEventTrigger() != null) {
      out.put("event_trigger", b.getEventTrigger());
    }
    if (b.getAttachedToId() != null) {
      out.put("attached_to_id", b.getAttachedToId());
    }
    if (b.getGatewayType() != null) {
      out.put("gateway_type", b.getGatewayType());
    }
    return out;
  }

  private static Map<String, Object> bpmnDetailsToSnakeMap(BpmnDetailsDto b) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("element_kind", b.getElementKind());
    if (b.getTaskType() != null) {
      out.put("task_type", b.getTaskType());
    }
    if (b.getSubProcessType() != null) {
      out.put("sub_process_type", b.getSubProcessType());
    }
    if (b.getLoopType() != null) {
      out.put("loop_type", b.getLoopType());
    }
    if (b.getAdHoc() != null) {
      out.put("ad_hoc", b.getAdHoc());
    }
    if (b.getEventTrigger() != null) {
      out.put("event_trigger", b.getEventTrigger());
    }
    if (b.getInterrupting() != null) {
      out.put("interrupting", b.getInterrupting());
    }
    if (b.getThrowing() != null) {
      out.put("throwing", b.getThrowing());
    }
    if (b.getAttachedToId() != null) {
      out.put("attached_to_id", b.getAttachedToId());
    }
    if (b.getGatewayType() != null) {
      out.put("gateway_type", b.getGatewayType());
    }
    if (b.getGatewayDirection() != null) {
      out.put("gateway_direction", b.getGatewayDirection());
    }
    if (b.getConditionType() != null) {
      out.put("condition_type", b.getConditionType());
    }
    if (b.getConditionExpression() != null) {
      out.put("condition_expression", b.getConditionExpression());
    }
    if (b.getIsDefault() != null) {
      out.put("is_default", b.getIsDefault());
    }
    if (b.getMessageName() != null) {
      out.put("message_name", b.getMessageName());
    }
    return out;
  }

  public static Map<String, Object> createdRelationshipToSnakeMap(CreatedRelationshipDto rel) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", rel.getId());
    out.put("model_type", rel.getModelType());
    out.put("name", rel.getName());
    out.put("from_id", rel.getFromId());
    out.put("to_id", rel.getToId());
    out.put("stereotypes", rel.getStereotypes());
    if (rel.getDocumentation() != null && !rel.getDocumentation().isEmpty()) {
      out.put("documentation", rel.getDocumentation());
    }
    if (rel.getDiagramId() != null && !rel.getDiagramId().isEmpty()) {
      out.put("diagram_id", rel.getDiagramId());
    }
    if (rel.getConnectorId() != null && !rel.getConnectorId().isEmpty()) {
      out.put("connector_id", rel.getConnectorId());
    }
    rel.getMessage().ifPresent(m -> out.put("message", messageDetailsToSnakeMap(m)));
    rel.getBpmn().ifPresent(b -> out.put("bpmn", bpmnDetailsToSnakeMap(b)));
    rel.getActivity().ifPresent(a -> out.put("activity", activityDetailsToSnakeMap(a)));
    rel.getStateMachine()
        .ifPresent(s -> out.put("state_machine", stateMachineDetailsToSnakeMap(s)));
    rel.getDeployment().ifPresent(d -> out.put("deployment", deploymentDetailsToSnakeMap(d)));
    return out;
  }

  private static Map<String, Object> messageDetailsToSnakeMap(MessageDetailsDto m) {
    Map<String, Object> out = new LinkedHashMap<>();
    m.getMessageKind().ifPresent(v -> out.put("message_kind", v));
    m.getGuard().ifPresent(v -> out.put("guard", v));
    m.getOperationId().ifPresent(v -> out.put("operation_id", v));
    m.getOperationName().ifPresent(v -> out.put("operation_name", v));
    return out;
  }

  public static Map<String, Object> createdCombinedFragmentToSnakeMap(
      CreatedCombinedFragmentDto cf) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("diagram_id", cf.getDiagramId());
    out.put("element_id", cf.getElementId());
    out.put("diagram_element_id", cf.getShapeId());
    out.put("name", cf.getName());
    out.put("operator", cf.getOperator());
    List<Map<String, Object>> operands = new ArrayList<>(cf.getOperands().size());
    for (CombinedFragmentOperandDto opDto : cf.getOperands()) {
      Map<String, Object> om = new LinkedHashMap<>();
      om.put("id", opDto.getId());
      if (opDto.getName() != null && !opDto.getName().isEmpty()) {
        om.put("name", opDto.getName());
      }
      opDto.getGuard().ifPresent(g -> om.put("guard", g));
      operands.add(om);
    }
    out.put("operands", operands);
    if (cf.getCoveredLifelineIds() != null && !cf.getCoveredLifelineIds().isEmpty()) {
      out.put("covered_lifeline_ids", cf.getCoveredLifelineIds());
    }
    return out;
  }
}
