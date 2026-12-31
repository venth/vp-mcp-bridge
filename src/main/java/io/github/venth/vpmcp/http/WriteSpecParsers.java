package io.github.venth.vpmcp.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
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

/** Pure static JSON parsing helpers for HTTP write request payloads and notation specs. */
final class WriteSpecParsers {

  private WriteSpecParsers() {}

  static JsonObject parseJsonObject(String body) {
    if (body == null || body.isBlank()) {
      throw new VpValidationException("Request body must be a JSON object");
    }
    try {
      JsonElement parsed = JsonParser.parseString(body);
      if (!parsed.isJsonObject()) {
        throw new VpValidationException("Request body must be a JSON object");
      }
      return parsed.getAsJsonObject();
    } catch (JsonSyntaxException e) {
      throw new VpValidationException("Malformed JSON request body", e);
    }
  }

  static Map<String, Object> jsonObjectToMap(JsonObject obj) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
      map.put(entry.getKey(), jsonElementToJava(entry.getValue()));
    }
    return map;
  }

  static Object jsonElementToJava(JsonElement element) {
    if (element == null || element.isJsonNull()) {
      return null;
    }
    if (element.isJsonObject()) {
      return jsonObjectToMap(element.getAsJsonObject());
    }
    if (element.isJsonArray()) {
      JsonArray array = element.getAsJsonArray();
      List<Object> list = new ArrayList<>(array.size());
      for (JsonElement item : array) {
        list.add(jsonElementToJava(item));
      }
      return list;
    }
    JsonPrimitive primitive = element.getAsJsonPrimitive();
    if (primitive.isBoolean()) {
      return primitive.getAsBoolean();
    }
    if (primitive.isString()) {
      return primitive.getAsString();
    }
    if (primitive.isNumber()) {
      BigDecimal bd = new BigDecimal(primitive.getAsString());
      try {
        return bd.intValueExact();
      } catch (ArithmeticException ignored) {
        try {
          return bd.longValueExact();
        } catch (ArithmeticException ignoredLong) {
          return bd.doubleValue();
        }
      }
    }
    return null;
  }

  static String readOptionalString(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
      throw new VpValidationException("Field '" + field + "' must be a string");
    }
    return element.getAsString();
  }

  static Integer readOptionalInteger(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
      throw new VpValidationException("Field '" + field + "' must be an integer");
    }
    JsonPrimitive primitive = element.getAsJsonPrimitive();
    try {
      return new BigDecimal(primitive.getAsString()).intValueExact();
    } catch (ArithmeticException | NumberFormatException e) {
      throw new VpValidationException("Field '" + field + "' must be an integer", e);
    }
  }

  static List<String> readOptionalStringList(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return List.of();
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonArray()) {
      throw new VpValidationException("Field '" + field + "' must be an array of strings");
    }
    JsonArray array = element.getAsJsonArray();
    List<String> result = new ArrayList<>(array.size());
    for (JsonElement item : array) {
      if (item == null || !item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
        throw new VpValidationException("Field '" + field + "' must contain only strings");
      }
      result.add(item.getAsString());
    }
    return List.copyOf(result);
  }

  static Map<String, String> readOptionalStringMap(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return Map.of();
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject mapObj = element.getAsJsonObject();
    Map<String, String> result = new LinkedHashMap<>();
    for (Map.Entry<String, JsonElement> entry : mapObj.entrySet()) {
      JsonElement val = entry.getValue();
      if (val == null || !val.isJsonPrimitive() || !val.getAsJsonPrimitive().isString()) {
        throw new VpValidationException(
            "Field '" + field + "." + entry.getKey() + "' must be a string");
      }
      result.put(entry.getKey(), val.getAsString());
    }
    return result;
  }

  static Optional<Boolean> readOptionalBoolean(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return Optional.empty();
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
      throw new VpValidationException("Field '" + field + "' must be a boolean");
    }
    return Optional.of(element.getAsBoolean());
  }

  static BpmnElementSpec readOptionalBpmnSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject bpmnObj = element.getAsJsonObject();
    return new BpmnElementSpec(
        readOptionalString(bpmnObj, "taskType"),
        readOptionalString(bpmnObj, "subProcessType"),
        readOptionalString(bpmnObj, "loopType"),
        readOptionalBoolean(bpmnObj, "adHoc").orElse(null),
        readOptionalBoolean(bpmnObj, "triggeredByEvent").orElse(null),
        readOptionalBoolean(bpmnObj, "isTransaction").orElse(null),
        readOptionalBoolean(bpmnObj, "isForCompensation").orElse(null),
        readOptionalString(bpmnObj, "eventTrigger"),
        readOptionalBoolean(bpmnObj, "interrupting").orElse(null),
        readOptionalBoolean(bpmnObj, "throwing").orElse(null),
        readOptionalString(bpmnObj, "attachedToId"),
        readOptionalString(bpmnObj, "gatewayType"),
        readOptionalString(bpmnObj, "gatewayDirection"),
        readOptionalString(bpmnObj, "conditionType"),
        readOptionalString(bpmnObj, "conditionExpression"),
        readOptionalBoolean(bpmnObj, "isDefault").orElse(null),
        readOptionalString(bpmnObj, "messageName"));
  }

  static ActivityElementSpec readOptionalActivitySpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject actObj = element.getAsJsonObject();
    return new ActivityElementSpec(
        readOptionalString(actObj, "guard"), readOptionalString(actObj, "representsId"));
  }

  static StateMachineElementSpec readOptionalStateMachineSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject smObj = element.getAsJsonObject();
    return new StateMachineElementSpec(
        readOptionalString(smObj, "entry"),
        readOptionalString(smObj, "doActivity"),
        readOptionalString(smObj, "exit"),
        readOptionalString(smObj, "trigger"),
        readOptionalString(smObj, "guard"),
        readOptionalString(smObj, "effect"),
        readOptionalString(smObj, "kind"));
  }

  static ComponentElementSpec readOptionalComponentSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject compObj = element.getAsJsonObject();
    return new ComponentElementSpec(
        readOptionalString(compObj, "typeId"),
        readOptionalString(compObj, "type"),
        readOptionalBoolean(compObj, "isService").orElse(null),
        readOptionalBoolean(compObj, "isBehavior").orElse(null),
        readOptionalBoolean(compObj, "isConjugated").orElse(null),
        readOptionalString(compObj, "multiplicity"),
        readOptionalString(compObj, "visibility"),
        readOptionalBoolean(compObj, "indirectlyInstantiated").orElse(null));
  }

  static DeploymentElementSpec readOptionalDeploymentSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject depObj = element.getAsJsonObject();
    return new DeploymentElementSpec(
        readOptionalBoolean(depObj, "isActive").orElse(null),
        readOptionalString(depObj, "fileName"),
        readOptionalString(depObj, "deploymentLocation"),
        readOptionalString(depObj, "executionLocation"));
  }

  static RequirementElementSpec readOptionalRequirementSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject reqObj = element.getAsJsonObject();
    return new RequirementElementSpec(
        readOptionalString(reqObj, "requirementId"),
        readOptionalString(reqObj, "text"),
        readOptionalString(reqObj, "source"),
        readOptionalString(reqObj, "kind"),
        readOptionalString(reqObj, "verifyMethod"),
        readOptionalString(reqObj, "risk"));
  }

  static TestCaseElementSpec readOptionalTestCaseSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject tcObj = element.getAsJsonObject();
    List<TestCaseStepSpec> steps = null;
    if (tcObj.has("steps") && !tcObj.get("steps").isJsonNull()) {
      steps = readTestCaseStepList(tcObj.get("steps"), "testCase.steps", 1);
    }
    return new TestCaseElementSpec(steps);
  }

  private static List<TestCaseStepSpec> readTestCaseStepList(
      JsonElement element, String fieldPath, int depth) {
    if (depth > 10) {
      throw new VpValidationException("Field '" + fieldPath + "' exceeds maximum nesting depth");
    }
    if (!element.isJsonArray()) {
      throw new VpValidationException("Field '" + fieldPath + "' must be an array");
    }
    JsonArray array = element.getAsJsonArray();
    List<TestCaseStepSpec> result = new ArrayList<>(array.size());
    for (JsonElement item : array) {
      if (item == null || !item.isJsonObject()) {
        throw new VpValidationException("Field '" + fieldPath + "' must contain only JSON objects");
      }
      JsonObject stepObj = item.getAsJsonObject();
      List<TestCaseStepSpec> subSteps = List.of();
      if (stepObj.has("steps") && !stepObj.get("steps").isJsonNull()) {
        subSteps = readTestCaseStepList(stepObj.get("steps"), fieldPath + "[].steps", depth + 1);
      }
      result.add(
          new TestCaseStepSpec(
              readOptionalString(stepObj, "name"),
              readOptionalString(stepObj, "procedure"),
              readOptionalString(stepObj, "expectedResults"),
              subSteps));
    }
    return List.copyOf(result);
  }

  static AttributeSpec readOptionalAttributeSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject attrObj = element.getAsJsonObject();
    return new AttributeSpec(
        readOptionalString(attrObj, "visibility"),
        readOptionalString(attrObj, "type"),
        readOptionalString(attrObj, "typeId"),
        readOptionalString(attrObj, "multiplicity"),
        readOptionalString(attrObj, "initialValue"),
        readOptionalBoolean(attrObj, "isStatic").orElse(null));
  }

  static OperationSpec readOptionalOperationSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject opObj = element.getAsJsonObject();
    List<ParameterSpec> parameters = null;
    if (opObj.has("parameters") && !opObj.get("parameters").isJsonNull()) {
      JsonElement paramsElem = opObj.get("parameters");
      if (!paramsElem.isJsonArray()) {
        throw new VpValidationException("Field 'operation.parameters' must be an array");
      }
      JsonArray array = paramsElem.getAsJsonArray();
      List<ParameterSpec> parsed = new ArrayList<>(array.size());
      for (JsonElement item : array) {
        if (item == null || !item.isJsonObject()) {
          throw new VpValidationException(
              "Field 'operation.parameters' must contain only JSON objects");
        }
        JsonObject paramObj = item.getAsJsonObject();
        parsed.add(
            new ParameterSpec(
                readOptionalString(paramObj, "name"),
                readOptionalString(paramObj, "type"),
                readOptionalString(paramObj, "typeId"),
                readOptionalString(paramObj, "direction"),
                readOptionalString(paramObj, "multiplicity"),
                readOptionalString(paramObj, "defaultValue")));
      }
      parameters = List.copyOf(parsed);
    }
    return new OperationSpec(
        readOptionalString(opObj, "visibility"),
        readOptionalString(opObj, "returnType"),
        readOptionalString(opObj, "returnTypeId"),
        readOptionalBoolean(opObj, "isStatic").orElse(null),
        readOptionalBoolean(opObj, "isAbstract").orElse(null),
        parameters);
  }

  static List<CombinedFragmentOperandSpec> readOptionalOperands(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return List.of();
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonArray()) {
      throw new VpValidationException("Field '" + field + "' must be an array");
    }
    JsonArray array = element.getAsJsonArray();
    List<CombinedFragmentOperandSpec> result = new ArrayList<>(array.size());
    for (JsonElement item : array) {
      if (item == null || !item.isJsonObject()) {
        throw new VpValidationException("Field '" + field + "' must contain only JSON objects");
      }
      JsonObject opObj = item.getAsJsonObject();
      result.add(
          new CombinedFragmentOperandSpec(
              readOptionalString(opObj, "name"), readOptionalString(opObj, "guard")));
    }
    return List.copyOf(result);
  }
}
