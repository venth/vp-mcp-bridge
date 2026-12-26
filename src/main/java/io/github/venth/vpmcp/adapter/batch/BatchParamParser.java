package io.github.venth.vpmcp.adapter.batch;

import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import io.github.venth.vpmcp.ports.VpValidationException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Pure snake_case parameter parsing helpers for batch mutation steps. */
public final class BatchParamParser {

  private BatchParamParser() {}

  public static String readRequiredString(Map<String, Object> map, String field) {
    String val = readOptionalString(map, field);
    if (val == null || val.isBlank()) {
      throw new VpValidationException("Field '" + field + "' is required");
    }
    return val;
  }

  public static String readOptionalString(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return null;
    }
    Object raw = map.get(field);
    if (!(raw instanceof String)) {
      throw new VpValidationException("Field '" + field + "' must be a string");
    }
    return (String) raw;
  }

  public static Integer readOptionalInteger(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return null;
    }
    Object raw = map.get(field);
    if (raw instanceof Integer) {
      return (Integer) raw;
    }
    if (raw instanceof Number) {
      try {
        return new BigDecimal(raw.toString()).intValueExact();
      } catch (ArithmeticException | NumberFormatException e) {
        throw new VpValidationException("Field '" + field + "' must be an integer", e);
      }
    }
    throw new VpValidationException("Field '" + field + "' must be an integer");
  }

  public static Optional<Boolean> readOptionalBoolean(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return Optional.empty();
    }
    Object raw = map.get(field);
    if (!(raw instanceof Boolean)) {
      throw new VpValidationException("Field '" + field + "' must be a boolean");
    }
    return Optional.of((Boolean) raw);
  }

  public static List<String> readOptionalStringList(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return List.of();
    }
    Object raw = map.get(field);
    if (!(raw instanceof List)) {
      throw new VpValidationException("Field '" + field + "' must be an array of strings");
    }
    List<?> list = (List<?>) raw;
    List<String> out = new ArrayList<>(list.size());
    for (Object item : list) {
      if (!(item instanceof String)) {
        throw new VpValidationException("Field '" + field + "' must contain only strings");
      }
      out.add((String) item);
    }
    return List.copyOf(out);
  }

  public static List<String> readCoveredLifelineIds(Map<String, Object> params) {
    if (params.containsKey("covered_lifeline_ids") && params.get("covered_lifeline_ids") != null) {
      return readOptionalStringList(params, "covered_lifeline_ids");
    }
    if (params.containsKey("lifeline_ids") && params.get("lifeline_ids") != null) {
      return readOptionalStringList(params, "lifeline_ids");
    }
    return List.of();
  }

  @SuppressWarnings("unchecked")
  public static Map<String, Object> readOptionalMap(Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return null;
    }
    Object raw = map.get(field);
    if (!(raw instanceof Map)) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    return (Map<String, Object>) raw;
  }

  public static Map<String, String> readOptionalStringMap(Map<String, Object> map, String field) {
    Map<String, Object> raw = readOptionalMap(map, field);
    if (raw == null) {
      return Map.of();
    }
    Map<String, String> out = new LinkedHashMap<>();
    for (Map.Entry<String, Object> entry : raw.entrySet()) {
      if (!(entry.getValue() instanceof String)) {
        throw new VpValidationException(
            "Field '" + field + "." + entry.getKey() + "' must be a string");
      }
      out.put(entry.getKey(), (String) entry.getValue());
    }
    return out;
  }

  public static AttributeSpec readOptionalAttributeSpec(Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new AttributeSpec(
        readOptionalString(obj, "visibility"),
        readOptionalString(obj, "type"),
        readOptionalString(obj, "type_id"),
        readOptionalString(obj, "multiplicity"),
        readOptionalString(obj, "initial_value"),
        readOptionalBoolean(obj, "is_static").orElse(null));
  }

  @SuppressWarnings("unchecked")
  public static OperationSpec readOptionalOperationSpec(Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    List<ParameterSpec> parameters = null;
    if (obj.containsKey("parameters") && obj.get("parameters") != null) {
      Object rawParams = obj.get("parameters");
      if (!(rawParams instanceof List)) {
        throw new VpValidationException("Field 'operation.parameters' must be an array");
      }
      List<?> rawList = (List<?>) rawParams;
      List<ParameterSpec> parsed = new ArrayList<>(rawList.size());
      for (Object item : rawList) {
        if (!(item instanceof Map)) {
          throw new VpValidationException(
              "Field 'operation.parameters' must contain only JSON objects");
        }
        Map<String, Object> pObj = (Map<String, Object>) item;
        parsed.add(
            new ParameterSpec(
                readOptionalString(pObj, "name"),
                readOptionalString(pObj, "type"),
                readOptionalString(pObj, "type_id"),
                readOptionalString(pObj, "direction"),
                readOptionalString(pObj, "multiplicity"),
                readOptionalString(pObj, "default_value")));
      }
      parameters = List.copyOf(parsed);
    }
    return new OperationSpec(
        readOptionalString(obj, "visibility"),
        readOptionalString(obj, "return_type"),
        readOptionalString(obj, "return_type_id"),
        readOptionalBoolean(obj, "is_static").orElse(null),
        readOptionalBoolean(obj, "is_abstract").orElse(null),
        parameters);
  }

  public static BpmnElementSpec readOptionalBpmnSpec(Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new BpmnElementSpec(
        readOptionalString(obj, "task_type"),
        readOptionalString(obj, "sub_process_type"),
        readOptionalString(obj, "loop_type"),
        readOptionalBoolean(obj, "ad_hoc").orElse(null),
        readOptionalBoolean(obj, "triggered_by_event").orElse(null),
        readOptionalBoolean(obj, "is_transaction").orElse(null),
        readOptionalBoolean(obj, "is_for_compensation").orElse(null),
        readOptionalString(obj, "event_trigger"),
        readOptionalBoolean(obj, "interrupting").orElse(null),
        readOptionalBoolean(obj, "throwing").orElse(null),
        readOptionalString(obj, "attached_to_id"),
        readOptionalString(obj, "gateway_type"),
        readOptionalString(obj, "gateway_direction"),
        readOptionalString(obj, "condition_type"),
        readOptionalString(obj, "condition_expression"),
        readOptionalBoolean(obj, "is_default").orElse(null),
        readOptionalString(obj, "message_name"));
  }

  public static ActivityElementSpec readOptionalActivitySpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new ActivityElementSpec(
        readOptionalString(obj, "guard"), readOptionalString(obj, "represents_id"));
  }

  public static StateMachineElementSpec readOptionalStateMachineSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new StateMachineElementSpec(
        readOptionalString(obj, "entry"),
        readOptionalString(obj, "do_activity"),
        readOptionalString(obj, "exit"),
        readOptionalString(obj, "trigger"),
        readOptionalString(obj, "guard"),
        readOptionalString(obj, "effect"),
        readOptionalString(obj, "kind"));
  }

  public static ComponentElementSpec readOptionalComponentSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new ComponentElementSpec(
        readOptionalString(obj, "type_id"),
        readOptionalString(obj, "type"),
        readOptionalBoolean(obj, "is_service").orElse(null),
        readOptionalBoolean(obj, "is_behavior").orElse(null),
        readOptionalBoolean(obj, "is_conjugated").orElse(null),
        readOptionalString(obj, "multiplicity"),
        readOptionalString(obj, "visibility"),
        readOptionalBoolean(obj, "indirectly_instantiated").orElse(null));
  }

  public static DeploymentElementSpec readOptionalDeploymentSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new DeploymentElementSpec(
        readOptionalBoolean(obj, "is_active").orElse(null),
        readOptionalString(obj, "file_name"),
        readOptionalString(obj, "deployment_location"),
        readOptionalString(obj, "execution_location"));
  }

  public static RequirementElementSpec readOptionalRequirementSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    return new RequirementElementSpec(
        readOptionalString(obj, "requirement_id"),
        readOptionalString(obj, "text"),
        readOptionalString(obj, "source"),
        readOptionalString(obj, "kind"),
        readOptionalString(obj, "verify_method"),
        readOptionalString(obj, "risk"));
  }

  public static TestCaseElementSpec readOptionalTestCaseSpec(
      Map<String, Object> map, String field) {
    Map<String, Object> obj = readOptionalMap(map, field);
    if (obj == null) {
      return null;
    }
    List<TestCaseStepSpec> steps = null;
    if (obj.containsKey("steps") && obj.get("steps") != null) {
      steps = readTestCaseStepList(obj.get("steps"), "test_case.steps", 1);
    }
    return new TestCaseElementSpec(steps);
  }

  @SuppressWarnings("unchecked")
  private static List<TestCaseStepSpec> readTestCaseStepList(
      Object raw, String fieldPath, int depth) {
    if (depth > 10) {
      throw new VpValidationException("Field '" + fieldPath + "' exceeds maximum nesting depth");
    }
    if (!(raw instanceof List)) {
      throw new VpValidationException("Field '" + fieldPath + "' must be an array");
    }
    List<?> list = (List<?>) raw;
    List<TestCaseStepSpec> out = new ArrayList<>(list.size());
    for (Object item : list) {
      if (!(item instanceof Map)) {
        throw new VpValidationException("Field '" + fieldPath + "' must contain only JSON objects");
      }
      Map<String, Object> stepObj = (Map<String, Object>) item;
      List<TestCaseStepSpec> subSteps = List.of();
      if (stepObj.containsKey("steps") && stepObj.get("steps") != null) {
        subSteps = readTestCaseStepList(stepObj.get("steps"), fieldPath + "[].steps", depth + 1);
      }
      out.add(
          new TestCaseStepSpec(
              readOptionalString(stepObj, "name"),
              readOptionalString(stepObj, "procedure"),
              readOptionalString(stepObj, "expected_results"),
              subSteps));
    }
    return List.copyOf(out);
  }

  @SuppressWarnings("unchecked")
  public static List<CombinedFragmentOperandSpec> readOptionalOperands(
      Map<String, Object> map, String field) {
    if (map == null || !map.containsKey(field) || map.get(field) == null) {
      return List.of();
    }
    Object raw = map.get(field);
    if (!(raw instanceof List)) {
      throw new VpValidationException("Field '" + field + "' must be an array");
    }
    List<?> list = (List<?>) raw;
    List<CombinedFragmentOperandSpec> out = new ArrayList<>(list.size());
    for (Object item : list) {
      if (!(item instanceof Map)) {
        throw new VpValidationException("Field '" + field + "' must contain only JSON objects");
      }
      Map<String, Object> obj = (Map<String, Object>) item;
      out.add(
          new CombinedFragmentOperandSpec(
              readOptionalString(obj, "name"), readOptionalString(obj, "guard")));
    }
    return List.copyOf(out);
  }
}
