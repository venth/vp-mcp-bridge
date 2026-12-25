package io.github.venth.vpmcp.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
import io.github.venth.vpmcp.domain.ActivityElementSpec;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.BatchErrorResponse;
import io.github.venth.vpmcp.domain.BatchMutateRequest;
import io.github.venth.vpmcp.domain.BatchMutateResultDto;
import io.github.venth.vpmcp.domain.BatchOperationRequest;
import io.github.venth.vpmcp.domain.BpmnElementSpec;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.ComponentElementSpec;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.DeploymentElementSpec;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.IdValidator;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.domain.ProjectSaveResultDto;
import io.github.venth.vpmcp.domain.RequirementElementSpec;
import io.github.venth.vpmcp.domain.StateMachineElementSpec;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TestCaseElementSpec;
import io.github.venth.vpmcp.domain.TestCaseStepSpec;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class WriteRequestHandler {

  private final VpWriteGateway writeGateway;

  WriteRequestHandler(VpWriteGateway writeGateway) {
    this.writeGateway = Objects.requireNonNull(writeGateway, "writeGateway must not be null");
  }

  WriteResponse handleSaveProject() {
    ProjectSaveResultDto result = writeGateway.saveProject();
    return new WriteResponse(200, "OK", result);
  }

  WriteResponse handleBatchMutate(String body) {
    JsonObject json;
    try {
      json = parseJsonObject(body);
    } catch (VpValidationException e) {
      throw batchBadRequest("invalid_batch", e.getMessage(), null, null, false);
    }

    boolean dryRun = false;
    try {
      dryRun = readOptionalBoolean(json, "dry_run").orElse(false);
    } catch (VpValidationException e) {
      throw batchBadRequest("invalid_batch", e.getMessage(), null, null, false);
    }

    if (!json.has("operations") || json.get("operations").isJsonNull()) {
      throw batchBadRequest(
          "invalid_batch",
          "Field 'operations' is required and must be a non-empty array",
          null,
          null,
          dryRun);
    }
    JsonElement opsElem = json.get("operations");
    if (!opsElem.isJsonArray()) {
      throw batchBadRequest(
          "invalid_batch", "Field 'operations' must be an array", null, null, dryRun);
    }
    JsonArray opsArray = opsElem.getAsJsonArray();
    List<BatchOperationRequest> operations = new ArrayList<>(opsArray.size());
    for (int i = 0; i < opsArray.size(); i++) {
      JsonElement item = opsArray.get(i);
      if (item == null || !item.isJsonObject()) {
        throw batchBadRequest(
            "invalid_batch", "operations[" + i + "] must be a JSON object", i, null, dryRun);
      }
      JsonObject opObj = item.getAsJsonObject();
      String op;
      try {
        op = readOptionalString(opObj, "op");
      } catch (VpValidationException e) {
        throw batchBadRequest("invalid_batch", e.getMessage(), i, null, dryRun);
      }
      String alias;
      try {
        alias = readOptionalString(opObj, "alias");
      } catch (VpValidationException e) {
        throw batchBadRequest("invalid_alias", e.getMessage(), i, op, dryRun);
      }
      Map<String, Object> params = null;
      if (opObj.has("params") && !opObj.get("params").isJsonNull()) {
        JsonElement paramsElem = opObj.get("params");
        if (!paramsElem.isJsonObject()) {
          throw batchBadRequest(
              "validation_error", "Field 'params' must be a JSON object", i, op, dryRun);
        }
        params = jsonObjectToMap(paramsElem.getAsJsonObject());
      }
      operations.add(new BatchOperationRequest(op, alias, params));
    }

    BatchMutateResultDto result =
        writeGateway.batchMutate(new BatchMutateRequest(dryRun, operations));
    return new WriteResponse(200, "OK", result);
  }

  private static VpBatchExecutionException batchBadRequest(
      String code, String message, Integer stepIndex, String op, boolean dryRun) {
    return new VpBatchExecutionException(
        400,
        "Bad Request",
        new BatchErrorResponse(
            400, "Bad Request", code, message, stepIndex, op, dryRun, false, null));
  }

  private static Map<String, Object> jsonObjectToMap(JsonObject obj) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
      map.put(entry.getKey(), jsonElementToJava(entry.getValue()));
    }
    return map;
  }

  private static Object jsonElementToJava(JsonElement element) {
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

  WriteResponse handleCreateTraceabilityLink(String body) {
    JsonObject json = parseJsonObject(body);
    String sourceId = readOptionalString(json, "source_id");
    String targetId = readOptionalString(json, "target_id");
    String kind = readOptionalString(json, "kind");
    String name = readOptionalString(json, "name");
    String documentation = readOptionalString(json, "documentation");

    CreateTraceabilityLinkResultDto result =
        writeGateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest(sourceId, targetId, kind, name, documentation));
    int status = result.isCreated() ? 201 : 200;
    String reason = result.isCreated() ? "Created" : "OK";
    return new WriteResponse(status, reason, result);
  }

  WriteResponse handleDeleteTraceabilityLink(
      String sourceId, String targetId, String kind, String relationshipId) {
    DeleteTraceabilityLinkResultDto result =
        writeGateway.deleteTraceabilityLink(
            new DeleteTraceabilityLinkRequest(sourceId, targetId, kind, relationshipId));
    return new WriteResponse(200, "OK", result);
  }

  WriteResponse handleCreateElement(String body) {
    JsonObject json = parseJsonObject(body);
    String modelType = readOptionalString(json, "modelType");
    String name = readOptionalString(json, "name");
    String parentId = readOptionalString(json, "parentId");
    String documentation = readOptionalString(json, "documentation");
    List<String> stereotypes = readOptionalStringList(json, "stereotypes");
    AttributeSpec attribute = readOptionalAttributeSpec(json, "attribute");
    OperationSpec operation = readOptionalOperationSpec(json, "operation");
    String baseClassifierId = readOptionalString(json, "baseClassifierId");
    BpmnElementSpec bpmn = readOptionalBpmnSpec(json, "bpmn");
    ActivityElementSpec activity = readOptionalActivitySpec(json, "activity");
    StateMachineElementSpec stateMachine = readOptionalStateMachineSpec(json, "stateMachine");
    ComponentElementSpec component = readOptionalComponentSpec(json, "component");
    DeploymentElementSpec deployment = readOptionalDeploymentSpec(json, "deployment");
    RequirementElementSpec requirement = readOptionalRequirementSpec(json, "requirement");
    TestCaseElementSpec testCase = readOptionalTestCaseSpec(json, "testCase");

    ElementDetailsDto created =
        writeGateway.createElement(
            new CreateElementRequest(
                modelType,
                name,
                parentId,
                documentation,
                stereotypes,
                attribute,
                operation,
                baseClassifierId,
                bpmn,
                activity,
                stateMachine,
                component,
                deployment,
                requirement,
                testCase));
    return new WriteResponse(201, "Created", created);
  }

  WriteResponse handleUpdateElement(String elementId, String body) {
    if (!IdValidator.isValid(elementId)) {
      throw new VpValidationException("Invalid element identifier");
    }
    JsonObject json = parseJsonObject(body);
    String name = readOptionalString(json, "name");
    String documentation = readOptionalString(json, "documentation");
    List<String> addStereotypes = readOptionalStringList(json, "addStereotypes");
    List<String> removeStereotypes = readOptionalStringList(json, "removeStereotypes");
    Map<String, String> setTaggedValues = readOptionalStringMap(json, "setTaggedValues");
    List<String> removeTaggedValues = readOptionalStringList(json, "removeTaggedValues");
    AttributeSpec attribute = readOptionalAttributeSpec(json, "attribute");
    OperationSpec operation = readOptionalOperationSpec(json, "operation");
    String baseClassifierId = readOptionalString(json, "baseClassifierId");
    BpmnElementSpec bpmn = readOptionalBpmnSpec(json, "bpmn");
    ActivityElementSpec activity = readOptionalActivitySpec(json, "activity");
    StateMachineElementSpec stateMachine = readOptionalStateMachineSpec(json, "stateMachine");
    ComponentElementSpec component = readOptionalComponentSpec(json, "component");
    DeploymentElementSpec deployment = readOptionalDeploymentSpec(json, "deployment");
    RequirementElementSpec requirement = readOptionalRequirementSpec(json, "requirement");
    TestCaseElementSpec testCase = readOptionalTestCaseSpec(json, "testCase");

    ElementDetailsDto updated =
        writeGateway.updateElement(
            elementId,
            new UpdateElementRequest(
                name,
                documentation,
                addStereotypes,
                removeStereotypes,
                setTaggedValues,
                removeTaggedValues,
                attribute,
                operation,
                baseClassifierId,
                bpmn,
                activity,
                stateMachine,
                component,
                deployment,
                requirement,
                testCase));
    return new WriteResponse(200, "OK", updated);
  }

  WriteResponse handleAddDiagramNode(String diagramId, String body) {
    if (!IdValidator.isValid(diagramId)) {
      throw new VpValidationException("Invalid diagram identifier");
    }
    JsonObject json = parseJsonObject(body);
    String modelElementId = readOptionalString(json, "modelElementId");
    Integer x = readOptionalInteger(json, "x");
    Integer y = readOptionalInteger(json, "y");
    Integer width = readOptionalInteger(json, "width");
    Integer height = readOptionalInteger(json, "height");
    String parentDiagramElementId = readOptionalString(json, "parentDiagramElementId");
    Boolean collapsed = readOptionalBoolean(json, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(json, "blackBox").orElse(null);

    NodeDto node =
        writeGateway.addDiagramNode(
            diagramId,
            new AddDiagramNodeRequest(
                modelElementId, x, y, width, height, parentDiagramElementId, collapsed, blackBox));
    return new WriteResponse(201, "Created", node);
  }

  WriteResponse handleCreateRelationship(String body) {
    JsonObject json = parseJsonObject(body);
    String relationshipType = readOptionalString(json, "relationshipType");
    String fromId = readOptionalString(json, "fromId");
    String toId = readOptionalString(json, "toId");
    String name = readOptionalString(json, "name");
    String documentation = readOptionalString(json, "documentation");
    List<String> stereotypes = readOptionalStringList(json, "stereotypes");
    String diagramId = readOptionalString(json, "diagramId");
    String fromShapeId = readOptionalString(json, "fromShapeId");
    String toShapeId = readOptionalString(json, "toShapeId");
    String messageKind = readOptionalString(json, "messageKind");
    String operationId = readOptionalString(json, "operationId");
    String guard = readOptionalString(json, "guard");
    BpmnElementSpec bpmn = readOptionalBpmnSpec(json, "bpmn");
    ActivityElementSpec activity = readOptionalActivitySpec(json, "activity");
    StateMachineElementSpec stateMachine = readOptionalStateMachineSpec(json, "stateMachine");

    CreatedRelationshipDto created =
        writeGateway.createRelationship(
            new CreateRelationshipRequest(
                relationshipType,
                fromId,
                toId,
                name,
                documentation,
                stereotypes,
                diagramId,
                fromShapeId,
                toShapeId,
                messageKind,
                operationId,
                guard,
                bpmn,
                activity,
                stateMachine));
    return new WriteResponse(201, "Created", created);
  }

  WriteResponse handleCreateCombinedFragment(String body) {
    JsonObject json = parseJsonObject(body);
    String diagramId = readOptionalString(json, "diagramId");
    String name = readOptionalString(json, "name");
    String operator = readOptionalString(json, "operator");
    List<CombinedFragmentOperandSpec> operands = readOptionalOperands(json, "operands");
    Integer x = readOptionalInteger(json, "x");
    Integer y = readOptionalInteger(json, "y");
    Integer width = readOptionalInteger(json, "width");
    Integer height = readOptionalInteger(json, "height");
    List<String> coveredLifelineIds = readOptionalStringList(json, "coveredLifelineIds");
    String documentation = readOptionalString(json, "documentation");

    CreatedCombinedFragmentDto created =
        writeGateway.createCombinedFragment(
            new CreateCombinedFragmentRequest(
                diagramId,
                name,
                operator,
                operands,
                x,
                y,
                width,
                height,
                coveredLifelineIds,
                documentation));
    return new WriteResponse(201, "Created", created);
  }

  WriteResponse handleRemoveDiagramElement(String diagramId, String shapeId) {
    if (!IdValidator.isValid(diagramId)) {
      throw new VpValidationException("Invalid diagram identifier");
    }
    if (!IdValidator.isValid(shapeId)) {
      throw new VpValidationException("Invalid diagram element identifier");
    }
    DiagramElementRemovalDto removal = writeGateway.removeDiagramElement(diagramId, shapeId);
    return new WriteResponse(200, "OK", removal);
  }

  WriteResponse handleDeleteElement(String elementId, boolean confirm) {
    if (!IdValidator.isValid(elementId)) {
      throw new VpValidationException("Invalid element identifier");
    }
    ElementDeletionDto deletion = writeGateway.deleteElement(elementId, confirm);
    return new WriteResponse(200, "OK", deletion);
  }

  WriteResponse handleCreateDiagram(String body) {
    JsonObject json = parseJsonObject(body);
    String diagramType = readOptionalString(json, "diagramType");
    String name = readOptionalString(json, "name");
    String documentation = readOptionalString(json, "documentation");

    DiagramSummary created =
        writeGateway.createDiagram(new CreateDiagramRequest(diagramType, name, documentation));
    return new WriteResponse(201, "Created", created);
  }

  WriteResponse handleLinkSubdiagram(String elementId, String body) {
    if (!IdValidator.isValid(elementId)) {
      throw new VpValidationException("Invalid element identifier");
    }
    JsonObject json = parseJsonObject(body);
    String diagramId = readOptionalString(json, "diagramId");

    SubdiagramLinkDto linked =
        writeGateway.linkSubdiagram(elementId, new LinkSubdiagramRequest(diagramId));
    return new WriteResponse(200, "OK", linked);
  }

  WriteResponse handleUpdateDiagramElement(String diagramId, String shapeId, String body) {
    if (!IdValidator.isValid(diagramId)) {
      throw new VpValidationException("Invalid diagram identifier");
    }
    if (!IdValidator.isValid(shapeId)) {
      throw new VpValidationException("Invalid diagram element identifier");
    }
    JsonObject json = parseJsonObject(body);
    Integer x = readOptionalInteger(json, "x");
    Integer y = readOptionalInteger(json, "y");
    Integer width = readOptionalInteger(json, "width");
    Integer height = readOptionalInteger(json, "height");

    boolean parentChangeRequested = json.has("parentDiagramElementId");
    String parentDiagramElementId = null;
    if (parentChangeRequested) {
      JsonElement parentElem = json.get("parentDiagramElementId");
      if (!parentElem.isJsonNull()) {
        if (!parentElem.isJsonPrimitive() || !parentElem.getAsJsonPrimitive().isString()) {
          throw new VpValidationException(
              "Field 'parentDiagramElementId' must be a string or null");
        }
        parentDiagramElementId = parentElem.getAsString();
      }
    }

    Boolean collapsed = readOptionalBoolean(json, "collapsed").orElse(null);
    Boolean blackBox = readOptionalBoolean(json, "blackBox").orElse(null);

    NodeDto updated =
        writeGateway.updateDiagramElement(
            diagramId,
            shapeId,
            new UpdateDiagramElementRequest(
                x,
                y,
                width,
                height,
                parentChangeRequested,
                parentDiagramElementId,
                collapsed,
                blackBox));
    return new WriteResponse(200, "OK", updated);
  }

  WriteResponse handleLayoutDiagram(String diagramId, String body) {
    if (!IdValidator.isValid(diagramId)) {
      throw new VpValidationException("Invalid diagram identifier");
    }
    LayoutDiagramRequest layoutRequest;
    if (body == null || body.isBlank()) {
      layoutRequest = new LayoutDiagramRequest(null, null);
    } else {
      JsonObject json = parseJsonObject(body);
      String layoutType = readOptionalString(json, "layoutType");
      String orientation = readOptionalString(json, "orientation");
      layoutRequest = new LayoutDiagramRequest(layoutType, orientation);
    }
    DiagramLayoutResultDto result = writeGateway.layoutDiagram(diagramId, layoutRequest);
    return new WriteResponse(200, "OK", result);
  }

  private static JsonObject parseJsonObject(String body) {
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

  private static String readOptionalString(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
      throw new VpValidationException("Field '" + field + "' must be a string");
    }
    return element.getAsString();
  }

  private static Integer readOptionalInteger(JsonObject obj, String field) {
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

  private static List<String> readOptionalStringList(JsonObject obj, String field) {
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

  private static Map<String, String> readOptionalStringMap(JsonObject obj, String field) {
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

  private static java.util.Optional<Boolean> readOptionalBoolean(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return java.util.Optional.empty();
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
      throw new VpValidationException("Field '" + field + "' must be a boolean");
    }
    return java.util.Optional.of(element.getAsBoolean());
  }

  private static BpmnElementSpec readOptionalBpmnSpec(JsonObject obj, String field) {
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

  private static ActivityElementSpec readOptionalActivitySpec(JsonObject obj, String field) {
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

  private static StateMachineElementSpec readOptionalStateMachineSpec(
      JsonObject obj, String field) {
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

  private static ComponentElementSpec readOptionalComponentSpec(JsonObject obj, String field) {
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

  private static DeploymentElementSpec readOptionalDeploymentSpec(JsonObject obj, String field) {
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

  private static RequirementElementSpec readOptionalRequirementSpec(JsonObject obj, String field) {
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

  private static TestCaseElementSpec readOptionalTestCaseSpec(JsonObject obj, String field) {
    if (!obj.has(field) || obj.get(field).isJsonNull()) {
      return null;
    }
    JsonElement element = obj.get(field);
    if (!element.isJsonObject()) {
      throw new VpValidationException("Field '" + field + "' must be a JSON object");
    }
    JsonObject tcObj = element.getAsJsonObject();
    String modelId = readOptionalString(tcObj, "modelId");
    List<TestCaseStepSpec> steps = null;
    if (tcObj.has("steps") && !tcObj.get("steps").isJsonNull()) {
      steps = readTestCaseStepList(tcObj.get("steps"), "testCase.steps", 1);
    }
    return new TestCaseElementSpec(modelId, steps);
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

  private static AttributeSpec readOptionalAttributeSpec(JsonObject obj, String field) {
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

  private static OperationSpec readOptionalOperationSpec(JsonObject obj, String field) {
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

  private static List<CombinedFragmentOperandSpec> readOptionalOperands(
      JsonObject obj, String field) {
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

  static final class WriteResponse {
    final int status;
    final String reasonPhrase;
    final Object payload;

    WriteResponse(int status, String reasonPhrase, Object payload) {
      this.status = status;
      this.reasonPhrase = reasonPhrase;
      this.payload = payload;
    }
  }
}
