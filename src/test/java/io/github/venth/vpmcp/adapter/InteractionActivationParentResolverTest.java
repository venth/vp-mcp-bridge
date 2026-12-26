package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActivation;
import com.vp.plugin.model.IConcurrent;
import com.vp.plugin.model.IInteractionActor;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IRelationshipEnd;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class InteractionActivationParentResolverTest {

  private static final UnaryOperator<String> SANITIZE = s -> s == null ? "" : s.trim();

  @Test
  void resolvesActivationOwnedByLifelineWhenUiAndModelParentAreMissingOrUnexported() {
    IActivation act1 = activationStub("m-act-1", null);
    IActivation act2 = activationStub("m-act-2", null);
    IInteractionLifeLine lifeline = lifelineStub("m-ll-1", act1, act2);

    IShapeUIModel llShape = shapeStub("s-ll-1", "InteractionLifeLine", lifeline);
    IShapeUIModel act1Shape = shapeStub("s-act-1", "Activation", act1);
    IShapeUIModel act2Shape = shapeStub("s-act-2", "Activation", act2);

    List<IShapeUIModel> ordered = List.of(llShape, act1Shape, act2Shape);
    Set<String> exported = Set.of("s-ll-1", "s-act-1", "s-act-2");
    Map<String, String> modelToShape =
        Map.of("m-ll-1", "s-ll-1", "m-act-1", "s-act-1", "m-act-2", "s-act-2");
    IDiagramUIModel diagram =
        diagramStub(IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM, null);

    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram, ordered, exported, modelToShape, SANITIZE);

    // Missing parent ("")
    assertThat(resolver.resolveParentId("", "s-act-1", "Activation", act1, "m-act-1"))
        .isEqualTo("s-ll-1");
    // Unexported frame shape ID not in exportedShapeIds
    assertThat(
            resolver.resolveParentId(
                "s-root-frame-hidden", "s-act-2", "Activation", act2, "m-act-2"))
        .isEqualTo("s-ll-1");
  }

  @Test
  void prefersNestedActivationOwnershipOverLifelineAndMessageOwnership() {
    IActivation inner = activationStub("m-act-inner", null);
    IActivation outer = activationStub("m-act-outer", null, inner);
    // Both outer and inner listed on lifeline, and inner referenced in a message from another model
    IInteractionLifeLine lifeline = lifelineStub("m-ll-1", outer, inner);
    IModelElement other = modelStub("m-other");
    IMessage msg = messageStub(other, null, inner, lifeline, null, null);

    IShapeUIModel llShape = shapeStub("s-ll-1", "InteractionLifeLine", lifeline);
    IShapeUIModel otherShape = shapeStub("s-other", "InteractionLifeLine", other);
    IShapeUIModel outerShape = shapeStub("s-act-outer", "Activation", outer);
    IShapeUIModel innerShape = shapeStub("s-act-inner", "Activation", inner);

    List<IShapeUIModel> ordered = List.of(llShape, otherShape, outerShape, innerShape);
    Set<String> exported = Set.of("s-ll-1", "s-other", "s-act-outer", "s-act-inner");
    Map<String, String> modelToShape =
        Map.of(
            "m-ll-1",
            "s-ll-1",
            "m-other",
            "s-other",
            "m-act-outer",
            "s-act-outer",
            "m-act-inner",
            "s-act-inner");
    IConnectorUIModel connector = connectorStub(msg);
    IDiagramUIModel diagram =
        diagramStub(
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            new IConnectorUIModel[] {connector});

    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram, ordered, exported, modelToShape, SANITIZE);

    assertThat(resolver.resolveParentId("", "s-act-inner", "Activation", inner, "m-act-inner"))
        .isEqualTo("s-act-outer");
    assertThat(resolver.resolveParentId("", "s-act-outer", "Activation", outer, "m-act-outer"))
        .isEqualTo("s-ll-1");
  }

  @Test
  void resolvesActorActivationViaMessageFromAndToWithEndModelElementFallback() {
    IActivation actorFromAct = activationStub("m-act-from", null);
    IActivation actorToAct = activationStub("m-act-to", null);
    IInteractionActor actor = actorStub("m-actor");
    IInteractionLifeLine service = lifelineStub("m-svc");

    // Case 1: direct getFrom() / getTo()
    IMessage msgDirect = messageStub(actor, actorFromAct, null, service, null, null);
    // Case 2: getTo() is null, falls back to getToEnd().getModelElement()
    IMessage msgViaEnd = messageStub(service, null, actorToAct, null, null, endStub(actor));

    IShapeUIModel actorShape = shapeStub("s-actor", "InteractionActor", actor);
    IShapeUIModel serviceShape = shapeStub("s-svc", "InteractionLifeLine", service);
    IShapeUIModel fromActShape = shapeStub("s-act-from", "Activation", actorFromAct);
    IShapeUIModel toActShape = shapeStub("s-act-to", "Activation", actorToAct);

    List<IShapeUIModel> ordered = List.of(actorShape, serviceShape, fromActShape, toActShape);
    Set<String> exported = Set.of("s-actor", "s-svc", "s-act-from", "s-act-to");
    Map<String, String> modelToShape =
        Map.of(
            "m-actor",
            "s-actor",
            "m-svc",
            "s-svc",
            "m-act-from",
            "s-act-from",
            "m-act-to",
            "s-act-to");
    IDiagramUIModel diagram =
        diagramStub(
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            new IConnectorUIModel[] {connectorStub(msgDirect), connectorStub(msgViaEnd)});

    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram, ordered, exported, modelToShape, SANITIZE);

    assertThat(resolver.resolveParentId("", "s-act-from", "Activation", actorFromAct, "m-act-from"))
        .isEqualTo("s-actor");
    assertThat(resolver.resolveParentId("", "s-act-to", "Activation", actorToAct, "m-act-to"))
        .isEqualTo("s-actor");
  }

  @Test
  void resolvesActivationOwnedByConcurrentElement() {
    IActivation act = activationStub("m-act-1", null);
    IConcurrent concurrent = concurrentStub("m-conc-1", act);

    IShapeUIModel concShape = shapeStub("s-conc-1", "Concurrent", concurrent);
    IShapeUIModel actShape = shapeStub("s-act-1", "Activation", act);

    IDiagramUIModel diagram =
        diagramStub(IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM, null);
    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram,
            List.of(concShape, actShape),
            Set.of("s-conc-1", "s-act-1"),
            Map.of("m-conc-1", "s-conc-1", "m-act-1", "s-act-1"),
            SANITIZE);

    assertThat(resolver.resolveParentId("", "s-act-1", "Activation", act, "m-act-1"))
        .isEqualTo("s-conc-1");
  }

  @Test
  void preservesValidExportedUiOrModelParentAndIgnoresNonActivationOrNonInteractionDiagrams() {
    IActivation act = activationStub("m-act-1", null);
    IInteractionLifeLine lifeline = lifelineStub("m-ll-1", act);
    IShapeUIModel llShape = shapeStub("s-ll-1", "InteractionLifeLine", lifeline);
    IShapeUIModel explicitParentShape = shapeStub("s-explicit", "Activation", null);
    IShapeUIModel actShape = shapeStub("s-act-1", "Activation", act);

    IDiagramUIModel seqDiagram =
        diagramStub(IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM, null);
    InteractionActivationParentResolver seqResolver =
        InteractionActivationParentResolver.forDiagram(
            seqDiagram,
            List.of(llShape, explicitParentShape, actShape),
            Set.of("s-ll-1", "s-explicit", "s-act-1"),
            Map.of("m-ll-1", "s-ll-1", "m-act-1", "s-act-1"),
            SANITIZE);

    assertThat(seqResolver.resolveParentId("s-explicit", "s-act-1", "Activation", act, "m-act-1"))
        .isEqualTo("s-explicit");
    assertThat(seqResolver.resolveParentId("", "s-ll-1", "InteractionLifeLine", lifeline, "m-ll-1"))
        .isEqualTo("");

    IDiagramUIModel classDiagram =
        diagramStub(IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM, null);
    InteractionActivationParentResolver classResolver =
        InteractionActivationParentResolver.forDiagram(
            classDiagram,
            List.of(llShape, actShape),
            Set.of("s-ll-1", "s-act-1"),
            Map.of("m-ll-1", "s-ll-1", "m-act-1", "s-act-1"),
            SANITIZE);

    assertThat(classResolver.resolveParentId("", "s-act-1", "Activation", act, "m-act-1"))
        .isEqualTo("");
  }

  @Test
  void ignoresSelfParentingCyclesAndNullArraysOrElements() {
    // 2-node cycle A <-> B and self-parent C -> C
    Map<String, IActivation[]> nestedMap = new HashMap<>();
    IActivation actA = activationStub("m-a", nestedMap);
    IActivation actB = activationStub("m-b", nestedMap);
    IActivation actC = activationStub("m-c", nestedMap);
    nestedMap.put("m-a", new IActivation[] {actB, null});
    nestedMap.put("m-b", new IActivation[] {actA});
    nestedMap.put("m-c", new IActivation[] {actC});

    // 3-node cycle D -> E -> F -> D
    IActivation actD = activationStub("m-d", nestedMap);
    IActivation actE = activationStub("m-e", nestedMap);
    IActivation actF = activationStub("m-f", nestedMap);
    nestedMap.put("m-d", new IActivation[] {actE});
    nestedMap.put("m-e", new IActivation[] {actF});
    nestedMap.put("m-f", new IActivation[] {actD});

    IInteractionLifeLine nullActLifeline = lifelineStub("m-ll-null", (IActivation[]) null);
    IInteractionLifeLine fallbackLifeline = lifelineStub("m-ll-fb", actA, actF);

    List<IShapeUIModel> ordered =
        List.of(
            shapeStub("s-a", "Activation", actA),
            shapeStub("s-b", "Activation", actB),
            shapeStub("s-c", "Activation", actC),
            shapeStub("s-d", "Activation", actD),
            shapeStub("s-e", "Activation", actE),
            shapeStub("s-f", "Activation", actF),
            shapeStub("s-ll-null", "InteractionLifeLine", nullActLifeline),
            shapeStub("s-ll-fb", "InteractionLifeLine", fallbackLifeline),
            shapeStub("s-no-model", "Activation", null));
    Set<String> exported =
        Set.of("s-a", "s-b", "s-c", "s-d", "s-e", "s-f", "s-ll-null", "s-ll-fb", "s-no-model");
    Map<String, String> modelToShape =
        Map.of(
            "m-a", "s-a",
            "m-b", "s-b",
            "m-c", "s-c",
            "m-d", "s-d",
            "m-e", "s-e",
            "m-f", "s-f",
            "m-ll-null", "s-ll-null",
            "m-ll-fb", "s-ll-fb");
    IDiagramUIModel diagram =
        diagramStub(
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            new IConnectorUIModel[] {null, connectorStub(null), connectorStub(modelStub("m-x"))});

    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram, ordered, exported, modelToShape, SANITIZE);

    // Self-parent rejected
    assertThat(resolver.resolveParentId("", "s-c", "Activation", actC, "m-c")).isEqualTo("");
    // 2-node cycle: B -> A accepted first, A -> B rejected, so A falls back to lifeline
    assertThat(resolver.resolveParentId("", "s-b", "Activation", actB, "m-b")).isEqualTo("s-a");
    assertThat(resolver.resolveParentId("", "s-a", "Activation", actA, "m-a")).isEqualTo("s-ll-fb");
    // 3-node cycle: E -> D and F -> E accepted, D -> F rejected, so D has no parent
    assertThat(resolver.resolveParentId("", "s-e", "Activation", actE, "m-e")).isEqualTo("s-d");
    assertThat(resolver.resolveParentId("", "s-f", "Activation", actF, "m-f")).isEqualTo("s-e");
    assertThat(resolver.resolveParentId("", "s-d", "Activation", actD, "m-d")).isEqualTo("");
    // Shape with null model is safe
    assertThat(resolver.resolveParentId("", "s-no-model", "Activation", null, "")).isEqualTo("");
  }

  @Test
  void resolvesModelLessActivationShapeViaMessageConnectorEndpointAndPreservesPrecedence() {
    IInteractionActor actor = actorStub("m-actor");
    IActivation innerAct = activationStub("m-act-inner", null);
    IActivation outerAct = activationStub("m-act-outer", null, innerAct);
    IInteractionLifeLine lifeline = lifelineStub("m-ll-1", outerAct);

    IShapeUIModel actorShape = shapeStub("s-actor", "InteractionActor", actor);
    IShapeUIModel llShape = shapeStub("s-ll-1", "InteractionLifeLine", lifeline);
    IShapeUIModel modelLessFromAct = shapeStub("s-act-actor-from", "Activation", null);
    IShapeUIModel modelLessToAct = shapeStub("s-act-actor-to", "Activation", null);
    IShapeUIModel outerActShape = shapeStub("s-act-outer", "Activation", outerAct);
    IShapeUIModel innerActShape = shapeStub("s-act-inner", "Activation", innerAct);

    // 1. Actor model-less activation via getFrom()
    IMessage callMsg = messageStub(actor, null, null, lifeline, null, null);
    IConnectorUIModel callConn = connectorStub(callMsg, modelLessFromAct, innerActShape);
    // 2. Actor model-less activation via getToEnd().getModelElement()
    IMessage replyMsg = messageStub(lifeline, null, null, null, null, endStub(actor));
    IConnectorUIModel replyConn = connectorStub(replyMsg, innerActShape, modelLessToAct);
    // 3. Self-parent attempt via connector endpoint shape (msg.getFrom() maps to same shape id)
    IInteractionActor selfActor = actorStub("m-self");
    IShapeUIModel selfShape = shapeStub("s-self", "Activation", selfActor);
    IMessage selfMsg = messageStub(selfActor, null, null, lifeline, null, null);
    IConnectorUIModel selfConn = connectorStub(selfMsg, selfShape, llShape);

    List<IShapeUIModel> ordered =
        List.of(
            actorShape,
            llShape,
            modelLessFromAct,
            modelLessToAct,
            outerActShape,
            innerActShape,
            selfShape);
    Set<String> exported =
        Set.of(
            "s-actor",
            "s-ll-1",
            "s-act-actor-from",
            "s-act-actor-to",
            "s-act-outer",
            "s-act-inner",
            "s-self");
    Map<String, String> modelToShape =
        Map.of(
            "m-actor",
            "s-actor",
            "m-ll-1",
            "s-ll-1",
            "m-act-outer",
            "s-act-outer",
            "m-act-inner",
            "s-act-inner",
            "m-self",
            "s-self");
    IDiagramUIModel diagram =
        diagramStub(
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            new IConnectorUIModel[] {callConn, replyConn, selfConn});

    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram, ordered, exported, modelToShape, SANITIZE);

    // Model-less Activation shapes resolve via connector endpoint fallback
    assertThat(resolver.resolveParentId("", "s-act-actor-from", "Activation", null, ""))
        .isEqualTo("s-actor");
    assertThat(resolver.resolveParentId("", "s-act-actor-to", "Activation", null, ""))
        .isEqualTo("s-actor");
    // Nested Activation ownership still takes precedence over connector endpoint fallback
    assertThat(resolver.resolveParentId("", "s-act-inner", "Activation", innerAct, "m-act-inner"))
        .isEqualTo("s-act-outer");
    assertThat(resolver.resolveParentId("", "s-act-outer", "Activation", outerAct, "m-act-outer"))
        .isEqualTo("s-ll-1");
    // Self-parenting via connector endpoint shape is rejected
    assertThat(
            resolver.resolveParentId(
                "", "s-self", "Activation", selfShape.getModelElement(), "m-self"))
        .isEqualTo("");
  }

  @Test
  void ignoresMessageEndpointsThatResolveToActivationInsteadOfParticipant() {
    IActivation otherAct = activationStub("m-act-other", null);
    IActivation fromAct = activationStub("m-act-from", null);
    IActivation toAct = activationStub("m-act-to", null);

    IShapeUIModel otherActShape = shapeStub("s-act-other", "Activation", otherAct);
    IShapeUIModel fromActShape = shapeStub("s-act-from", "Activation", fromAct);
    IShapeUIModel toActShape = shapeStub("s-act-to", "Activation", toAct);
    IShapeUIModel modelLessFromShape = shapeStub("s-act-ml-from", "Activation", null);
    IShapeUIModel modelLessToShape = shapeStub("s-act-ml-to", "Activation", null);

    // Step 3: getFrom() and getToEnd().getModelElement() resolve to IActivation
    IMessage msgModeled = messageStub(otherAct, fromAct, toAct, null, null, endStub(otherAct));
    IConnectorUIModel connModeled = connectorStub(msgModeled);

    // Step 4: getFrom() and getToEnd().getModelElement() resolve to IActivation for model-less
    // Activation shapes
    IMessage msgModelLess = messageStub(otherAct, null, null, null, null, endStub(otherAct));
    IConnectorUIModel connModelLess =
        connectorStub(msgModelLess, modelLessFromShape, modelLessToShape);

    List<IShapeUIModel> ordered =
        List.of(otherActShape, fromActShape, toActShape, modelLessFromShape, modelLessToShape);
    Set<String> exported =
        Set.of("s-act-other", "s-act-from", "s-act-to", "s-act-ml-from", "s-act-ml-to");
    Map<String, String> modelToShape =
        Map.of(
            "m-act-other", "s-act-other",
            "m-act-from", "s-act-from",
            "m-act-to", "s-act-to");
    IDiagramUIModel diagram =
        diagramStub(
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            new IConnectorUIModel[] {connModeled, connModelLess});

    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram, ordered, exported, modelToShape, SANITIZE);

    // Step 3 must not attribute modeled Activations to another IActivation
    assertThat(resolver.resolveParentId("", "s-act-from", "Activation", fromAct, "m-act-from"))
        .isEqualTo("");
    assertThat(resolver.resolveParentId("", "s-act-to", "Activation", toAct, "m-act-to"))
        .isEqualTo("");
    // Step 4 must not attribute model-less Activation shapes to another IActivation
    assertThat(resolver.resolveParentId("", "s-act-ml-from", "Activation", null, "")).isEqualTo("");
    assertThat(resolver.resolveParentId("", "s-act-ml-to", "Activation", null, "")).isEqualTo("");
  }

  @Test
  void preservesStep3PrecedenceOverStep4RegardlessOfConnectorOrder() {
    IInteractionActor ownerA = actorStub("m-owner-a");
    IInteractionActor ownerB = actorStub("m-owner-b");
    IActivation act1 = activationStub("m-act-1", null);

    // Malformed shape whose shapeType is "Activation" triggers step 4 on the earlier connector
    IShapeUIModel ownerAShape = shapeStub("s-owner-a", "Activation", ownerA);
    IShapeUIModel act1Shape = shapeStub("s-act-1", "Activation", act1);

    // Earlier connector triggers step 4: would map s-owner-a -> s-act-1 if step 4 ran before step 3
    IMessage earlierStep4Msg = messageStub(ownerB, null, null, null, null, null);
    IConnectorUIModel earlierConn = connectorStub(earlierStep4Msg, ownerAShape, null);

    // Later connector triggers step 3: maps act1 (s-act-1) -> s-owner-a
    IMessage laterStep3Msg = messageStub(ownerA, act1, null, null, null, null);
    IConnectorUIModel laterConn = connectorStub(laterStep3Msg);

    List<IShapeUIModel> ordered = List.of(ownerAShape, act1Shape);
    Set<String> exported = Set.of("s-owner-a", "s-act-1");
    Map<String, String> modelToShape =
        Map.of(
            "m-owner-a", "s-owner-a",
            "m-owner-b", "s-act-1",
            "m-act-1", "s-act-1");
    IDiagramUIModel diagram =
        diagramStub(
            IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM,
            new IConnectorUIModel[] {earlierConn, laterConn});

    InteractionActivationParentResolver resolver =
        InteractionActivationParentResolver.forDiagram(
            diagram, ordered, exported, modelToShape, SANITIZE);

    // Step 3 must run across all connectors before step 4 so connector order cannot block it
    assertThat(resolver.resolveParentId("", "s-act-1", "Activation", act1, "m-act-1"))
        .isEqualTo("s-owner-a");
  }

  private static IActivation activationStub(
      String id, Map<String, IActivation[]> nestedMap, IActivation... children) {
    return (IActivation)
        Proxy.newProxyInstance(
            IActivation.class.getClassLoader(),
            new Class<?>[] {IActivation.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "toActivationArray":
                  return nestedMap != null ? nestedMap.get(id) : children;
                default:
                  return defaultValue(p, m.getName(), a, m.getReturnType());
              }
            });
  }

  private static IInteractionLifeLine lifelineStub(String id, IActivation... activations) {
    return (IInteractionLifeLine)
        Proxy.newProxyInstance(
            IInteractionLifeLine.class.getClassLoader(),
            new Class<?>[] {IInteractionLifeLine.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "toActivationArray":
                  return activations;
                default:
                  return defaultValue(p, m.getName(), a, m.getReturnType());
              }
            });
  }

  private static IConcurrent concurrentStub(String id, IActivation... activations) {
    return (IConcurrent)
        Proxy.newProxyInstance(
            IConcurrent.class.getClassLoader(),
            new Class<?>[] {IConcurrent.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "toActivationArray":
                  return activations;
                default:
                  return defaultValue(p, m.getName(), a, m.getReturnType());
              }
            });
  }

  private static IInteractionActor actorStub(String id) {
    return (IInteractionActor)
        Proxy.newProxyInstance(
            IInteractionActor.class.getClassLoader(),
            new Class<?>[] {IInteractionActor.class},
            (p, m, a) ->
                "getId".equals(m.getName())
                    ? id
                    : defaultValue(p, m.getName(), a, m.getReturnType()));
  }

  private static IModelElement modelStub(String id) {
    return (IModelElement)
        Proxy.newProxyInstance(
            IModelElement.class.getClassLoader(),
            new Class<?>[] {IModelElement.class},
            (p, m, a) ->
                "getId".equals(m.getName())
                    ? id
                    : defaultValue(p, m.getName(), a, m.getReturnType()));
  }

  private static IRelationshipEnd endStub(IModelElement elem) {
    return (IRelationshipEnd)
        Proxy.newProxyInstance(
            IRelationshipEnd.class.getClassLoader(),
            new Class<?>[] {IRelationshipEnd.class},
            (p, m, a) ->
                "getModelElement".equals(m.getName())
                    ? elem
                    : defaultValue(p, m.getName(), a, m.getReturnType()));
  }

  private static IMessage messageStub(
      IModelElement from,
      IActivation fromAct,
      IActivation toAct,
      IModelElement to,
      IRelationshipEnd fromEnd,
      IRelationshipEnd toEnd) {
    return (IMessage)
        Proxy.newProxyInstance(
            IMessage.class.getClassLoader(),
            new Class<?>[] {IMessage.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getFrom":
                  return from;
                case "getTo":
                  return to;
                case "getFromActivation":
                  return fromAct;
                case "getToActivation":
                  return toAct;
                case "getFromEnd":
                  return fromEnd;
                case "getToEnd":
                  return toEnd;
                default:
                  return defaultValue(p, m.getName(), a, m.getReturnType());
              }
            });
  }

  private static IShapeUIModel shapeStub(String id, String shapeType, IModelElement model) {
    return (IShapeUIModel)
        Proxy.newProxyInstance(
            IShapeUIModel.class.getClassLoader(),
            new Class<?>[] {IShapeUIModel.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getId":
                  return id;
                case "getShapeType":
                  return shapeType;
                case "getModelElement":
                  return model;
                default:
                  return defaultValue(p, m.getName(), a, m.getReturnType());
              }
            });
  }

  private static IConnectorUIModel connectorStub(IModelElement model) {
    return connectorStub(model, null, null);
  }

  private static IConnectorUIModel connectorStub(
      IModelElement model, IShapeUIModel fromShape, IShapeUIModel toShape) {
    return (IConnectorUIModel)
        Proxy.newProxyInstance(
            IConnectorUIModel.class.getClassLoader(),
            new Class<?>[] {IConnectorUIModel.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getModelElement":
                  return model;
                case "getFromShape":
                  return fromShape;
                case "getToShape":
                  return toShape;
                default:
                  return defaultValue(p, m.getName(), a, m.getReturnType());
              }
            });
  }

  private static IDiagramUIModel diagramStub(String type, IConnectorUIModel[] connectors) {
    return (IDiagramUIModel)
        Proxy.newProxyInstance(
            IDiagramUIModel.class.getClassLoader(),
            new Class<?>[] {IDiagramUIModel.class},
            (p, m, a) -> {
              switch (m.getName()) {
                case "getType":
                  return type;
                case "toConnectorUIModelArray":
                  return connectors;
                default:
                  return defaultValue(p, m.getName(), a, m.getReturnType());
              }
            });
  }

  private static Object defaultValue(Object proxy, String name, Object[] args, Class<?> retType) {
    if ("equals".equals(name)) {
      return proxy == args[0];
    }
    if ("hashCode".equals(name)) {
      return System.identityHashCode(proxy);
    }
    if ("toString".equals(name)) {
      return "Stub";
    }
    if (retType == boolean.class) {
      return false;
    }
    if (retType == int.class) {
      return 0;
    }
    return null;
  }
}
