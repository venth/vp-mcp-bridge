package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IInteractionDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeCreate;
import com.vp.plugin.model.IActionTypeDestroy;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.property.IModelProperty;
import io.github.venth.vpmcp.domain.AttributeSpec;
import io.github.venth.vpmcp.domain.CombinedFragmentOperandSpec;
import io.github.venth.vpmcp.domain.CreateCombinedFragmentRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedCombinedFragmentDto;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.OperationSpec;
import io.github.venth.vpmcp.domain.ParameterSpec;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayRichUmlTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void createAttributeWithClassifierTypeAndModifiers() {
    Map<String, IModelElement> byId = new LinkedHashMap<>();
    List<IAttribute> addedAttrs = new ArrayList<>();
    IClass owner =
        proxy(
            IClass.class,
            (name, args) -> {
              if ("getId".equals(name)) return "cls_owner";
              if ("getModelType".equals(name)) return "Class";
              if ("addAttribute".equals(name)) {
                addedAttrs.add((IAttribute) args[0]);
                return null;
              }
              return defaultReturn(name);
            });
    IClass money = simpleElement(IClass.class, "cls_money", "Money", "Class");
    byId.put("cls_owner", owner);
    byId.put("cls_money", money);

    AttrState attrState = new AttrState("attr_1", owner);
    IAttribute attr = attrState.asProxy();

    VpWriteApiGateway gateway =
        buildGateway(
            byId, List.of(), Map.of(), null, proxyFactory(Map.of("createAttribute", () -> attr)));

    ElementDetailsDto created =
        gateway.createElement(
            new CreateElementRequest(
                "Attribute",
                "balance",
                "cls_owner",
                null,
                List.of(),
                new AttributeSpec("private", null, "cls_money", "1", "0", true),
                null,
                null));

    assertThat(addedAttrs).containsExactly(attr);
    assertThat(attrState.visibility).isEqualTo(IAttribute.VISIBILITY_PRIVATE);
    assertThat(attrState.typeElement).isSameAs(money);
    assertThat(attrState.multiplicity).isEqualTo("1");
    assertThat(attrState.initialValue).isEqualTo("0");
    assertThat(attrState.scope).isEqualTo(IAttribute.SCOPE_CLASSIFIER);
    assertThat(created.getAttribute()).isPresent();
    assertThat(created.getAttribute().get().getTypeElementId()).contains("cls_money");
    assertThat(created.getAttribute().get().isStatic()).isTrue();
  }

  @Test
  void createElementRejectsMismatchedRichUmlPayloads() {
    VpWriteApiGateway gateway =
        buildGateway(Map.of(), List.of(), Map.of(), null, proxyFactory(Map.of()));

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Class",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        new AttributeSpec("private", "String", null, null, null, null),
                        null,
                        null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("attribute");

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Class",
                        "Bad",
                        null,
                        null,
                        List.of(),
                        null,
                        new OperationSpec("public", "void", null, null, null, null),
                        null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("operation");

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest(
                        "Class", "Bad", null, null, List.of(), null, null, "cls_1")))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("baseClassifierId");
  }

  @Test
  void updateOperationReplacesParametersAndDeletesRemovedParametersUsingFallbackLookup() {
    AtomicBoolean oldDeleted = new AtomicBoolean(false);
    IParameter oldParam =
        proxy(
            IParameter.class,
            (name, args) -> {
              if ("delete".equals(name)) {
                oldDeleted.set(true);
                return null;
              }
              return defaultReturn(name);
            });

    OpState opState = new OpState("op_nested", "charge");
    opState.params.add(oldParam);
    IOperation op = opState.asProxy();

    IClass owner =
        proxy(
            IClass.class,
            (name, args) -> {
              if ("getId".equals(name)) return "cls_1";
              if ("toChildArray".equals(name)) return new IModelElement[] {op};
              return defaultReturn(name);
            });

    List<ParamState> createdParams = new ArrayList<>();
    VpWriteApiGateway gateway =
        buildGateway(
            Map.of(),
            List.of(owner),
            Map.of(),
            null,
            proxyFactory(
                Map.of(
                    "createParameter",
                    () -> {
                      ParamState ps = new ParamState();
                      createdParams.add(ps);
                      return ps.asProxy();
                    })));

    gateway.updateElement(
        "op_nested",
        new UpdateElementRequest(
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            new OperationSpec(
                "protected",
                "boolean",
                null,
                true,
                true,
                List.of(new ParameterSpec("amount", "int", null, "in", "1", "0"))),
            null));

    assertThat(opState.visibility).isEqualTo(IOperation.VISIBILITY_PROTECTED);
    assertThat(opState.returnTypeStr).isEqualTo("boolean");
    assertThat(opState.isStatic).isTrue();
    assertThat(opState.scope).isEqualTo(IOperation.SCOPE_CLASSIFIER);
    assertThat(opState.isAbstract).isTrue();
    assertThat(oldDeleted.get()).isTrue();
    assertThat(opState.params).hasSize(1);
    assertThat(createdParams).hasSize(1);
    assertThat(createdParams.get(0).name).isEqualTo("amount");
    assertThat(createdParams.get(0).typeStr).isEqualTo("int");
    assertThat(createdParams.get(0).direction).isEqualTo(IParameter.DIRECTION_IN);
    assertThat(createdParams.get(0).multiplicity).isEqualTo("1");
    assertThat(createdParams.get(0).defaultValue).isEqualTo("0");
  }

  @Test
  void updateLifelineBindsDetachesAndRejectsInvalidBaseClassifier() {
    IClass service = simpleElement(IClass.class, "cls_svc", "PaymentService", "Class");
    IPackage pkg = simpleElement(IPackage.class, "pkg_1", "core", "Package");
    AtomicReference<Object> classifierRef = new AtomicReference<>();

    IModelProperty prop =
        new IModelProperty("baseClassifier", IModelProperty.TYPE_STRING, null) {
          @Override
          public void setValue(Object v) {
            classifierRef.set(v);
          }

          @Override
          public Object getValue() {
            return classifierRef.get();
          }

          @Override
          public boolean isAllowModify() {
            return true;
          }
        };

    IInteractionLifeLine lifeline =
        proxy(
            IInteractionLifeLine.class,
            (name, args) -> {
              if ("getId".equals(name)) return "ll_1";
              if ("getName".equals(name)) return "svc";
              if ("getModelType".equals(name)) return "InteractionLifeLine";
              if ("setBaseClassifier".equals(name)) {
                classifierRef.set(args[0]);
                return null;
              }
              if ("getModelPropertyByName".equals(name) && "baseClassifier".equals(args[0])) {
                return prop;
              }
              return defaultReturn(name);
            });

    VpWriteApiGateway gateway =
        buildGateway(
            Map.of("ll_1", lifeline, "cls_svc", service, "pkg_1", pkg),
            List.of(),
            Map.of(),
            null,
            proxyFactory(Map.of()));

    ElementDetailsDto bound =
        gateway.updateElement(
            "ll_1",
            new UpdateElementRequest(null, null, null, null, null, null, null, null, "cls_svc"));
    assertThat(bound.getClassifierId()).contains("cls_svc");
    assertThat(bound.getName()).isEqualTo("svc : PaymentService");

    ElementDetailsDto detached =
        gateway.updateElement(
            "ll_1", new UpdateElementRequest(null, null, null, null, null, null, null, null, ""));
    assertThat(detached.getClassifierId()).isEmpty();
    assertThat(detached.getName()).isEqualTo("svc");

    assertThatThrownBy(
            () ->
                gateway.updateElement(
                    "ll_1",
                    new UpdateElementRequest(
                        null, null, null, null, null, null, null, null, "pkg_1")))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("baseClassifierId");
  }

  @Test
  void createCombinedFragmentClearsDefaultOperandAndPlacesShapes() {
    AtomicBoolean defaultDeleted = new AtomicBoolean(false);
    IInteractionOperand defaultOp =
        proxy(
            IInteractionOperand.class,
            (name, args) -> {
              if ("delete".equals(name)) {
                defaultDeleted.set(true);
                return null;
              }
              return defaultReturn(name);
            });

    List<IInteractionOperand> operands = new ArrayList<>();
    operands.add(defaultOp);
    List<IModelElement> covered = new ArrayList<>();
    AtomicReference<String> operatorRef = new AtomicReference<>("");
    AtomicReference<String> cfNameRef = new AtomicReference<>("");
    ICombinedFragment fragment =
        proxy(
            ICombinedFragment.class,
            (name, args) -> {
              if ("getId".equals(name)) return "cf_1";
              if ("getName".equals(name)) return cfNameRef.get();
              if ("setName".equals(name)) {
                cfNameRef.set((String) args[0]);
                return null;
              }
              if ("setInteractionOperator".equals(name)) {
                operatorRef.set((String) args[0]);
                return null;
              }
              if ("getInteractionOperator".equals(name)) return operatorRef.get();
              if ("toOperandArray".equals(name)) {
                return operands.toArray(new IInteractionOperand[0]);
              }
              if ("removeOperand".equals(name)) {
                operands.remove(args[0]);
                return null;
              }
              if ("addOperand".equals(name)) {
                operands.add((IInteractionOperand) args[0]);
                return null;
              }
              if ("addCoveredLifeLine".equals(name)) {
                covered.add((IModelElement) args[0]);
                return null;
              }
              return defaultReturn(name);
            });

    AtomicInteger opCounter = new AtomicInteger(1);
    List<ICombinedFragment> frameFragments = new ArrayList<>();
    IFrame rootFrame =
        proxy(
            IFrame.class,
            (name, args) -> {
              if ("addCombinedFragment".equals(name)) {
                frameFragments.add((ICombinedFragment) args[0]);
                return null;
              }
              return defaultReturn(name);
            });

    IInteractionDiagramUIModel seqDiag =
        proxy(
            IInteractionDiagramUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "diag_seq";
              if ("getType".equals(name)) {
                return IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM;
              }
              if ("getRootFrame".equals(name)) return rootFrame;
              return defaultReturn(name);
            });

    IDiagramUIModel classDiag =
        proxy(
            IDiagramUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "diag_cls";
              if ("getType".equals(name)) return IDiagramTypeConstants.DIAGRAM_TYPE_CLASS_DIAGRAM;
              return defaultReturn(name);
            });

    IInteractionLifeLine ll =
        simpleElement(IInteractionLifeLine.class, "ll_1", "svc", "InteractionLifeLine");

    List<IShapeUIModel> cfChildren = new ArrayList<>();
    IShapeUIModel cfShape =
        proxy(
            IShapeUIModel.class,
            (name, args) -> {
              if ("getId".equals(name)) return "shape_cf_1";
              if ("addChild".equals(name)) {
                cfChildren.add((IShapeUIModel) args[0]);
                return Boolean.TRUE;
              }
              return defaultReturn(name);
            });

    DiagramManager dm =
        proxy(
            DiagramManager.class,
            (name, args) -> {
              if ("createDiagramElement".equals(name)) {
                if (args[1] == fragment) {
                  return cfShape;
                }
                return proxy(
                    IShapeUIModel.class,
                    (sn, sa) ->
                        "getId".equals(sn) ? "shape_op_" + opCounter.get() : defaultReturn(sn));
              }
              return defaultReturn(name);
            });

    VpWriteApiGateway gateway =
        buildGateway(
            Map.of("ll_1", ll),
            List.of(),
            Map.of("diag_seq", seqDiag, "diag_cls", classDiag),
            dm,
            proxyFactory(
                Map.of(
                    "createCombinedFragment",
                    () -> fragment,
                    "createInteractionOperand",
                    () -> {
                      String id = "op_" + opCounter.getAndIncrement();
                      AtomicReference<String> opName = new AtomicReference<>("");
                      AtomicReference<IInteractionConstraint> guard = new AtomicReference<>();
                      return proxy(
                          IInteractionOperand.class,
                          (n, a) -> {
                            if ("getId".equals(n)) return id;
                            if ("getName".equals(n)) return opName.get();
                            if ("setName".equals(n)) {
                              opName.set((String) a[0]);
                              return null;
                            }
                            if ("setGuard".equals(n)) {
                              guard.set((IInteractionConstraint) a[0]);
                              return null;
                            }
                            if ("getGuard".equals(n)) return guard.get();
                            if ("getDiagramElements".equals(n)) return new IDiagramElement[0];
                            return defaultReturn(n);
                          });
                    },
                    "createInteractionConstraint",
                    () -> {
                      AtomicReference<String> c = new AtomicReference<>("");
                      return proxy(
                          IInteractionConstraint.class,
                          (n, a) -> {
                            if ("setConstraint".equals(n)) {
                              c.set((String) a[0]);
                              return null;
                            }
                            if ("getConstraint".equals(n)) return c.get();
                            return defaultReturn(n);
                          });
                    })));

    CreatedCombinedFragmentDto created =
        gateway.createCombinedFragment(
            new CreateCombinedFragmentRequest(
                "diag_seq",
                "Payment Check",
                "alt",
                List.of(
                    new CombinedFragmentOperandSpec("Approved", "amount > 0"),
                    new CombinedFragmentOperandSpec("Declined", "else")),
                100,
                160,
                320,
                180,
                List.of("ll_1"),
                "Checks payment"));

    assertThat(defaultDeleted.get()).isTrue();
    assertThat(operands).hasSize(2);
    assertThat(covered).containsExactly(ll);
    assertThat(frameFragments).containsExactly(fragment);
    assertThat(cfChildren).hasSize(2);
    assertThat(created.getElementId()).isEqualTo("cf_1");
    assertThat(created.getShapeId()).isEqualTo("shape_cf_1");
    assertThat(created.getOperator()).isEqualTo("alt");
    assertThat(created.getOperands()).hasSize(2);
    assertThat(created.getOperands().get(0).getGuard()).contains("amount > 0");
    assertThat(created.getCoveredLifelineIds()).containsExactly("ll_1");

    assertThatThrownBy(
            () ->
                gateway.createCombinedFragment(
                    new CreateCombinedFragmentRequest(
                        "diag_cls",
                        "Bad",
                        "alt",
                        List.of(new CombinedFragmentOperandSpec("a", "x")),
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("InteractionDiagram");
  }

  @Test
  void createRelationshipBindsOperationAndGuardOnSynchMessageAndValidatesErrors() {
    IInteractionLifeLine from =
        simpleElement(IInteractionLifeLine.class, "ll_1", "client", "InteractionLifeLine");
    IInteractionLifeLine to =
        simpleElement(IInteractionLifeLine.class, "ll_2", "service", "InteractionLifeLine");
    IOperation op = simpleElement(IOperation.class, "op_charge", "charge", "Operation");
    IClass cls =
        proxy(
            IClass.class,
            (name, args) -> {
              if ("getId".equals(name)) return "cls_1";
              if ("toChildArray".equals(name)) return new IModelElement[] {op};
              return defaultReturn(name);
            });

    AtomicReference<IModelElement> actionOp = new AtomicReference<>();
    AtomicReference<String> actionGuard = new AtomicReference<>();
    IActionTypeCall callAction =
        proxy(
            IActionTypeCall.class,
            (name, args) -> {
              if ("setOperation".equals(name)) {
                actionOp.set((IModelElement) args[0]);
                return null;
              }
              if ("getOperation".equals(name)) return actionOp.get();
              if ("setRecurrenceCondition".equals(name)) {
                actionGuard.set((String) args[0]);
                return null;
              }
              if ("getRecurrenceCondition".equals(name)) return actionGuard.get();
              return defaultReturn(name);
            });

    AtomicReference<IModelElement> msgAction = new AtomicReference<>();
    AtomicReference<IModelElement> msgFrom = new AtomicReference<>();
    AtomicReference<IModelElement> msgTo = new AtomicReference<>();
    AtomicInteger msgType = new AtomicInteger(IMessage.TYPE_MESSAGE);
    IMessage msg =
        proxy(
            IMessage.class,
            (name, args) -> {
              if ("getId".equals(name)) return "msg_1";
              if ("getModelType".equals(name)) return "Message";
              if ("getName".equals(name)) return "charge";
              if ("setFrom".equals(name)) {
                msgFrom.set((IModelElement) args[0]);
                return null;
              }
              if ("getFrom".equals(name)) return msgFrom.get();
              if ("setTo".equals(name)) {
                msgTo.set((IModelElement) args[0]);
                return null;
              }
              if ("getTo".equals(name)) return msgTo.get();
              if ("setActionType".equals(name)) {
                msgAction.set((IModelElement) args[0]);
                return null;
              }
              if ("getActionType".equals(name)) return msgAction.get();
              if ("setType".equals(name)) {
                msgType.set((Integer) args[0]);
                return null;
              }
              if ("getType".equals(name)) return msgType.get();
              return defaultReturn(name);
            });

    VpWriteApiGateway gateway =
        buildGateway(
            Map.of("ll_1", from, "ll_2", to),
            List.of(cls),
            Map.of(),
            null,
            proxyFactory(
                Map.of(
                    "createMessage",
                    () -> msg,
                    "createActionTypeCall",
                    () -> callAction,
                    "createActionTypeReturn",
                    () -> proxy(IActionTypeReturn.class, (n, a) -> defaultReturn(n)),
                    "createActionTypeCreate",
                    () -> proxy(IActionTypeCreate.class, (n, a) -> defaultReturn(n)),
                    "createActionTypeDestroy",
                    () -> proxy(IActionTypeDestroy.class, (n, a) -> defaultReturn(n)),
                    "createActionTypeSend",
                    () -> proxy(IActionTypeSend.class, (n, a) -> defaultReturn(n)))));

    CreatedRelationshipDto created =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Message",
                "ll_1",
                "ll_2",
                "charge",
                null,
                List.of(),
                null,
                null,
                null,
                "synch",
                "op_charge",
                "amount > 0"));

    assertThat(actionOp.get()).isSameAs(op);
    assertThat(actionGuard.get()).isEqualTo("amount > 0");
    assertThat(created.getMessage()).isPresent();
    assertThat(created.getMessage().get().getMessageKind()).contains("synch");
    assertThat(created.getMessage().get().getOperationId()).contains("op_charge");
    assertThat(created.getMessage().get().getGuard()).contains("amount > 0");

    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Message",
                        "ll_1",
                        "ll_2",
                        "bad",
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        "reply",
                        "op_charge",
                        null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("operationId");

    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Association",
                        "ll_1",
                        "ll_2",
                        "bad",
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        "synch",
                        null,
                        null)))
        .isInstanceOf(VpValidationException.class)
        .hasMessageContaining("Message");

    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Message",
                        "ll_1",
                        "ll_2",
                        "missing",
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        "synch",
                        "op_missing",
                        null)))
        .isInstanceOf(VpNotFoundException.class);
  }

  private static VpWriteApiGateway buildGateway(
      Map<String, IModelElement> byId,
      List<IModelElement> allLevelElements,
      Map<String, IDiagramUIModel> diagrams,
      DiagramManager diagramManager,
      VpWriteApiGateway.ModelElementFactory factory) {
    IProjectTransaction tx = proxy(IProjectTransaction.class, (n, a) -> null);
    IProject project =
        proxy(
            IProject.class,
            (name, args) -> {
              if ("getModelElementById".equals(name)) return byId.get(args[0]);
              if ("allLevelModelElementIterator".equals(name)) return allLevelElements.iterator();
              if ("getDiagramById".equals(name)) return diagrams.get(args[0]);
              if ("startProjectTransaction".equals(name)) return tx;
              return defaultReturn(name);
            });
    ProjectManager pm =
        proxy(ProjectManager.class, (n, a) -> "getProject".equals(n) ? project : null);
    return new VpWriteApiGateway(
        new EdtExecutor(), () -> pm, () -> diagramManager, () -> factory, new TextSanitizer());
  }

  private static VpWriteApiGateway.ModelElementFactory proxyFactory(
      Map<String, java.util.function.Supplier<Object>> suppliers) {
    return proxy(
        VpWriteApiGateway.ModelElementFactory.class,
        (name, args) -> {
          java.util.function.Supplier<Object> sup = suppliers.get(name);
          if (sup != null) {
            return sup.get();
          }
          throw new UnsupportedOperationException("Unexpected factory call: " + name);
        });
  }

  private static <T extends IModelElement> T simpleElement(
      Class<T> iface, String id, String elemName, String modelType) {
    return proxy(
        iface,
        (name, args) -> {
          if ("getId".equals(name)) return id;
          if ("getName".equals(name)) return elemName;
          if ("getModelType".equals(name)) return modelType;
          return defaultReturn(name);
        });
  }

  private static Object defaultReturn(String methodName) {
    if ("toChildArray".equals(methodName)) return new IModelElement[0];
    if ("toStereotypeModelArray".equals(methodName)) return new IStereotype[0];
    if ("hasStereotype".equals(methodName)
        || "isStatic".equals(methodName)
        || "isAbstract".equals(methodName)
        || "isLeaf".equals(methodName)
        || "isQuery".equals(methodName)
        || "isReadOnly".equals(methodName)
        || "isDerived".equals(methodName)
        || "isAsynchronous".equals(methodName)) {
      return Boolean.FALSE;
    }
    if ("getType".equals(methodName)) return 0;
    return null;
  }

  private static final class AttrState {
    final String id;
    final IModelElement parent;
    String name = "";
    String visibility;
    IModelElement typeElement;
    String typeStr;
    String multiplicity;
    String initialValue;
    String scope;

    AttrState(String id, IModelElement parent) {
      this.id = id;
      this.parent = parent;
    }

    IAttribute asProxy() {
      return proxy(
          IAttribute.class,
          (m, a) -> {
            switch (m) {
              case "getId":
                return id;
              case "getModelType":
                return "Attribute";
              case "getParent":
                return parent;
              case "getName":
                return name;
              case "setName":
                name = (String) a[0];
                return null;
              case "setVisibility":
                visibility = (String) a[0];
                return null;
              case "getVisibility":
                return visibility;
              case "setType":
                if (a[0] instanceof IModelElement) {
                  typeElement = (IModelElement) a[0];
                } else {
                  typeStr = (String) a[0];
                }
                return null;
              case "getTypeAsElement":
                return typeElement;
              case "getTypeAsString":
                return typeStr;
              case "setMultiplicity":
                multiplicity = (String) a[0];
                return null;
              case "getMultiplicity":
                return multiplicity;
              case "setInitialValue":
                initialValue = (String) a[0];
                return null;
              case "getInitialValue":
                return initialValue;
              case "setScope":
                scope = (String) a[0];
                return null;
              case "getScope":
                return scope;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class OpState {
    final String id;
    String name;
    String visibility;
    String returnTypeStr;
    boolean isStatic;
    boolean isAbstract;
    String scope;
    final List<IParameter> params = new ArrayList<>();

    OpState(String id, String name) {
      this.id = id;
      this.name = name;
    }

    IOperation asProxy() {
      return proxy(
          IOperation.class,
          (m, a) -> {
            switch (m) {
              case "getId":
                return id;
              case "getName":
                return name;
              case "getModelType":
                return "Operation";
              case "setVisibility":
                visibility = (String) a[0];
                return null;
              case "getVisibility":
                return visibility;
              case "setReturnType":
                if (a[0] instanceof String) returnTypeStr = (String) a[0];
                return null;
              case "getReturnTypeAsString":
                return returnTypeStr;
              case "setStatic":
                isStatic = (Boolean) a[0];
                return null;
              case "isStatic":
                return isStatic;
              case "setScope":
                scope = (String) a[0];
                return null;
              case "getScope":
                return scope;
              case "setAbstract":
                isAbstract = (Boolean) a[0];
                return null;
              case "isAbstract":
                return isAbstract;
              case "toParameterArray":
                return params.toArray(new IParameter[0]);
              case "removeParameter":
                params.remove(a[0]);
                return null;
              case "addParameter":
                params.add((IParameter) a[0]);
                return null;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  private static final class ParamState {
    String name;
    String typeStr;
    String direction;
    String multiplicity;
    String defaultValue;

    IParameter asProxy() {
      return proxy(
          IParameter.class,
          (m, a) -> {
            switch (m) {
              case "setName":
                name = (String) a[0];
                return null;
              case "getName":
                return name;
              case "setType":
                if (a[0] instanceof String) typeStr = (String) a[0];
                return null;
              case "getTypeAsString":
                return typeStr;
              case "setDirection":
                direction = (String) a[0];
                return null;
              case "getDirection":
                return direction;
              case "setMultiplicity":
                multiplicity = (String) a[0];
                return null;
              case "getMultiplicity":
                return multiplicity;
              case "setDefaultValue":
                defaultValue = (String) a[0];
                return null;
              case "getDefaultValueAsString":
                return defaultValue;
              default:
                return defaultReturn(m);
            }
          });
    }
  }

  @FunctionalInterface
  private interface MethodHandler {
    Object handle(String methodName, Object[] args);
  }

  @SuppressWarnings("unchecked")
  private static <T> T proxy(Class<T> iface, MethodHandler handler) {
    return (T)
        Proxy.newProxyInstance(
            iface.getClassLoader(),
            new Class<?>[] {iface},
            (p, method, args) -> {
              String name = method.getName();
              if ("equals".equals(name)) {
                return p == args[0];
              }
              if ("hashCode".equals(name)) {
                return System.identityHashCode(p);
              }
              if ("toString".equals(name)) {
                return iface.getSimpleName() + "Proxy";
              }
              return handler.handle(name, args);
            });
  }
}
