package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.DiagramManager;
import com.vp.plugin.ProjectManager;
import com.vp.plugin.diagram.IConnectorUIModel;
import com.vp.plugin.diagram.IDiagramElement;
import com.vp.plugin.diagram.IDiagramTypeConstants;
import com.vp.plugin.diagram.IDiagramUIModel;
import com.vp.plugin.diagram.IShapeUIModel;
import com.vp.plugin.diagram.LayoutOption;
import com.vp.plugin.diagram.LayoutOption$ConnectorEndPointStyle;
import com.vp.plugin.diagram.LayoutOption$ConnectorStyle;
import com.vp.plugin.diagram.LayoutOption$DirectedTree;
import com.vp.plugin.diagram.LayoutOption$Hierarchical;
import com.vp.plugin.diagram.LayoutOption$Orientation;
import com.vp.plugin.diagram.LayoutOption$ShapePlacement;
import com.vp.plugin.model.IActionTypeCall;
import com.vp.plugin.model.IActionTypeCreate;
import com.vp.plugin.model.IActionTypeDestroy;
import com.vp.plugin.model.IActionTypeReturn;
import com.vp.plugin.model.IActionTypeSend;
import com.vp.plugin.model.IActor;
import com.vp.plugin.model.IAssociation;
import com.vp.plugin.model.IAttribute;
import com.vp.plugin.model.IClass;
import com.vp.plugin.model.ICombinedFragment;
import com.vp.plugin.model.IComponent;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IEndRelationship;
import com.vp.plugin.model.IFrame;
import com.vp.plugin.model.IGeneralization;
import com.vp.plugin.model.IInteractionConstraint;
import com.vp.plugin.model.IInteractionLifeLine;
import com.vp.plugin.model.IInteractionOperand;
import com.vp.plugin.model.IInterface;
import com.vp.plugin.model.IMessage;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.INOTE;
import com.vp.plugin.model.IOperation;
import com.vp.plugin.model.IPackage;
import com.vp.plugin.model.IParameter;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.IRealization;
import com.vp.plugin.model.IRelationshipEnd;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.ITaggedValue;
import com.vp.plugin.model.ITaggedValueContainer;
import com.vp.plugin.model.IUsage;
import com.vp.plugin.model.IUseCase;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.BoundsDto;
import io.github.venth.vpmcp.domain.CreateDiagramRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramLayoutResultDto;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.LayoutDiagramRequest;
import io.github.venth.vpmcp.domain.LinkSubdiagramRequest;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.SubdiagramLinkDto;
import io.github.venth.vpmcp.domain.TaggedValueDto;
import io.github.venth.vpmcp.domain.UpdateDiagramElementRequest;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayTest {

  @BeforeAll
  static void enableHeadlessAwt() {
    System.setProperty("java.awt.headless", "true");
  }

  @Test
  void shouldUpdateElementFieldsStereotypesAndTaggedValuesOnEdtInTransaction() {
    FakeModelElement element = new FakeModelElement("el-1", "OldName", "Class");
    element.stereotypes.add("legacy");
    element.stereotypes.add("entity");
    element.htmlDocumentation = "<p>stale html</p>";
    FakeTaggedValueContainer existingTags = new FakeTaggedValueContainer();
    existingTags.put("owner", "old-team");
    existingTags.put("obsolete", "yes");
    element.taggedValues = existingTags;

    FakeProject project = new FakeProject();
    project.elements.put("el-1", element);
    FakeFactory factory = new FakeFactory();

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), factory);

    Map<String, String> setTags = new LinkedHashMap<>();
    setTags.put("owner", "platform-team");
    setTags.put("tier", "gold");

    ElementDetailsDto updated =
        gateway.updateElement(
            "el-1",
            new UpdateElementRequest(
                "OrderService",
                "Handles order lifecycle",
                List.of("service", "entity"),
                List.of("legacy", "nonexistent"),
                setTags,
                List.of("obsolete", "missing")));

    assertThat(project.lastOperationOnEdt.get()).isTrue();
    assertThat(project.txStarted.get()).isEqualTo(1);
    assertThat(project.txEnded.get()).isEqualTo(1);
    assertThat(element.name).isEqualTo("OrderService");
    assertThat(element.documentation).isEqualTo("Handles order lifecycle");
    assertThat(element.htmlDocumentation).isEmpty();
    assertThat(element.stereotypes).containsExactly("entity", "service");

    assertThat(updated.getId()).isEqualTo("el-1");
    assertThat(updated.getName()).isEqualTo("OrderService");
    assertThat(updated.getDocumentation()).isEqualTo("Handles order lifecycle");
    assertThat(updated.getStereotypes()).containsExactly("entity", "service");
    assertThat(updated.getTaggedValues()).isPresent();
    assertThat(updated.getTaggedValues().get())
        .containsExactly(
            new TaggedValueDto("owner", "platform-team", "string"),
            new TaggedValueDto("tier", "gold", "string"));
  }

  @Test
  void shouldCreateTaggedValueContainerWhenAbsentDuringUpdate() {
    FakeModelElement element = new FakeModelElement("el-2", "Account", "Class");
    FakeProject project = new FakeProject();
    project.elements.put("el-2", element);
    FakeFactory factory = new FakeFactory();

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), factory);

    ElementDetailsDto updated =
        gateway.updateElement(
            "el-2",
            new UpdateElementRequest(null, null, null, null, Map.of("domain", "billing"), null));

    assertThat(element.taggedValues).isNotNull();
    assertThat(updated.getTaggedValues()).isPresent();
    assertThat(updated.getTaggedValues().get())
        .containsExactly(new TaggedValueDto("domain", "billing", "string"));
  }

  @Test
  void shouldRejectInvalidUpdateWithoutStartingTransaction() {
    FakeModelElement element = new FakeModelElement("el-1", "Order", "Class");
    FakeProject project = new FakeProject();
    project.elements.put("el-1", element);
    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    assertThatThrownBy(
            () ->
                gateway.updateElement(
                    "el-1", new UpdateElementRequest(null, null, null, null, null, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.updateElement(
                    "el-1", new UpdateElementRequest("   ", null, null, null, null, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.updateElement(
                    "el-1",
                    new UpdateElementRequest("a".repeat(256), null, null, null, null, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.updateElement(
                    "el-1",
                    new UpdateElementRequest(null, "d".repeat(65537), null, null, null, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.updateElement(
                    "missing", new UpdateElementRequest("New", null, null, null, null, null)))
        .isInstanceOf(VpNotFoundException.class);

    assertThat(project.txStarted.get()).isZero();
  }

  @Test
  void shouldCreateAllWhitelistedElementTypesAndNoteAlias() {
    FakeProject project = new FakeProject();
    FakeModelElement pkg = new FakeModelElement("pkg-1", "Core", "Package", IPackage.class);
    FakeModelElement cls = new FakeModelElement("cls-1", "Order", "Class", IClass.class);
    FakeModelElement comp = new FakeModelElement("cmp-1", "Billing", "Component", IComponent.class);
    FakeModelElement actor = new FakeModelElement("act-1", "Customer", "Actor", IActor.class);
    FakeModelElement frame = new FakeModelElement("frm-1", "Checkout", "Frame", IFrame.class);
    project.elements.put("pkg-1", pkg);
    project.elements.put("cls-1", cls);
    project.elements.put("cmp-1", comp);
    project.elements.put("act-1", actor);
    project.elements.put("frm-1", frame);

    FakeFactory factory = new FakeFactory();
    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), factory);

    ElementDetailsDto createdPkg =
        gateway.createElement(
            new CreateElementRequest("Package", "Domain", null, "Root pkg", List.of("module")));
    assertThat(createdPkg.getModelType()).isEqualTo("Package");
    assertThat(createdPkg.getName()).isEqualTo("Domain");
    assertThat(createdPkg.getStereotypes()).containsExactly("module");
    assertThat(createdPkg.getDocumentation()).isEqualTo("Root pkg");

    ElementDetailsDto createdClass =
        gateway.createElement(new CreateElementRequest("Class", "Invoice", "pkg-1", null, null));
    assertThat(createdClass.getModelType()).isEqualTo("Class");
    assertThat(pkg.children).extracting(c -> c.id).contains(createdClass.getId());

    ElementDetailsDto createdInterface =
        gateway.createElement(new CreateElementRequest("Interface", "Payable", null, null, null));
    assertThat(createdInterface.getModelType()).isEqualTo("Class");
    assertThat(createdInterface.getStereotypes()).contains("Interface");
    assertThat(
            gateway
                .createElement(new CreateElementRequest("Actor", "Admin", null, null, null))
                .getModelType())
        .isEqualTo("Actor");
    assertThat(
            gateway
                .createElement(new CreateElementRequest("UseCase", "Pay", null, null, null))
                .getModelType())
        .isEqualTo("UseCase");
    assertThat(
            gateway
                .createElement(new CreateElementRequest("Component", "Gateway", null, null, null))
                .getModelType())
        .isEqualTo("Component");
    assertThat(
            gateway
                .createElement(new CreateElementRequest("Note", "Clarification", null, null, null))
                .getModelType())
        .isEqualTo("NOTE");
    assertThat(
            gateway
                .createElement(new CreateElementRequest("NOTE", "Another", null, null, null))
                .getModelType())
        .isEqualTo("NOTE");

    ElementDetailsDto attrOnClass =
        gateway.createElement(new CreateElementRequest("Attribute", "total", "cls-1", null, null));
    assertThat(cls.attributes).extracting(a -> a.id).containsExactly(attrOnClass.getId());

    ElementDetailsDto opOnComp =
        gateway.createElement(new CreateElementRequest("Operation", "charge", "cmp-1", null, null));
    assertThat(comp.operations).extracting(o -> o.id).containsExactly(opOnComp.getId());

    ElementDetailsDto attrOnActor =
        gateway.createElement(new CreateElementRequest("Attribute", "email", "act-1", null, null));
    assertThat(actor.attributes).extracting(a -> a.id).containsExactly(attrOnActor.getId());

    ElementDetailsDto llOnFrame =
        gateway.createElement(
            new CreateElementRequest("InteractionLifeLine", "api", "frm-1", null, null));
    assertThat(frame.lifelines).extracting(l -> l.id).containsExactly(llOnFrame.getId());

    ElementDetailsDto llOnPkg =
        gateway.createElement(
            new CreateElementRequest("InteractionLifeLine", "db", "pkg-1", null, null));
    assertThat(pkg.children).extracting(c -> c.id).contains(llOnPkg.getId());
  }

  @Test
  void shouldValidateParentAndTypeBeforeCallingFactoryOnCreateElement() {
    FakeProject project = new FakeProject();
    FakeModelElement pkg = new FakeModelElement("pkg-1", "Core", "Package", IPackage.class);
    FakeModelElement iface = new FakeModelElement("if-1", "Payable", "Interface", IInterface.class);
    project.elements.put("pkg-1", pkg);
    project.elements.put("if-1", iface);

    FakeFactory factory = new FakeFactory();
    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), factory);

    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("UnknownType", "Foo", null, null, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("Attribute", "amount", null, null, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("Operation", "pay", "missing", null, null)))
        .isInstanceOf(VpNotFoundException.class);
    assertThatThrownBy(
            () ->
                gateway.createElement(
                    new CreateElementRequest("Attribute", "amount", "pkg-1", null, null)))
        .isInstanceOf(VpConflictException.class);
    assertThatThrownBy(
            () ->
                gateway.createElement(new CreateElementRequest("Class", "Sub", "if-1", null, null)))
        .isInstanceOf(VpConflictException.class);

    assertThat(factory.createCalls.get()).isZero();
    assertThat(project.txStarted.get()).isZero();
  }

  @Test
  void shouldAddDiagramNodeWithExplicitAndAutoPlacedBounds() {
    FakeProject project = new FakeProject();
    FakeModelElement cls = new FakeModelElement("cls-1", "Order", "Class", IClass.class);
    project.elements.put("cls-1", cls);

    FakeDiagram emptyDiagram = new FakeDiagram("diag-1", "Domain", "ClassDiagram");
    project.diagrams.put("diag-1", emptyDiagram);

    FakeDiagramManager dm = new FakeDiagramManager();
    VpWriteApiGateway gateway = newGateway(project, dm, new FakeFactory());

    NodeDto autoEmpty =
        gateway.addDiagramNode(
            "diag-1", new AddDiagramNodeRequest("cls-1", null, null, null, null));
    assertThat(autoEmpty.getModelElementId()).isEqualTo("cls-1");
    assertThat(autoEmpty.getBounds()).contains(new BoundsDto(40, 40, 140, 60));

    NodeDto autoNext =
        gateway.addDiagramNode("diag-1", new AddDiagramNodeRequest("cls-1", null, null, 200, 90));
    // Existing shape is at x=40, width=140 -> next x = 180 + 40 = 220
    assertThat(autoNext.getBounds()).contains(new BoundsDto(220, 40, 200, 90));

    NodeDto explicit =
        gateway.addDiagramNode("diag-1", new AddDiagramNodeRequest("cls-1", 500, 300, 160, 80));
    assertThat(explicit.getBounds()).contains(new BoundsDto(500, 300, 160, 80));

    assertThatThrownBy(
            () ->
                gateway.addDiagramNode("diag-1", new AddDiagramNodeRequest("cls-1", 10, 10, 0, 50)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.addDiagramNode(
                    "missing", new AddDiagramNodeRequest("cls-1", 10, 10, 100, 50)))
        .isInstanceOf(VpNotFoundException.class);
  }

  @Test
  void shouldCreateRelationshipWithAndWithoutDiagramConnectorAndValidateConflictsBeforeCreation() {
    FakeProject project = new FakeProject();
    FakeModelElement from = new FakeModelElement("el-1", "OrderService", "Class", IClass.class);
    FakeModelElement to = new FakeModelElement("el-2", "PaymentClient", "Class", IClass.class);
    FakeModelElement other = new FakeModelElement("el-3", "Other", "Class", IClass.class);
    project.elements.put("el-1", from);
    project.elements.put("el-2", to);
    project.elements.put("el-3", other);

    FakeDiagram diagram = new FakeDiagram("diag-1", "Services", "ClassDiagram");
    FakeShape s1 = new FakeShape("sh-1", "Class", from);
    FakeShape s2 = new FakeShape("sh-2", "Class", to);
    FakeShape s3 = new FakeShape("sh-3", "Class", other);
    diagram.shapes.add(s1);
    diagram.shapes.add(s2);
    diagram.shapes.add(s3);
    project.diagrams.put("diag-1", diagram);

    FakeFactory factory = new FakeFactory();
    FakeDiagramManager dm = new FakeDiagramManager();
    VpWriteApiGateway gateway = newGateway(project, dm, factory);

    // Model-only Association (IEndRelationship)
    CreatedRelationshipDto assoc =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Association",
                "el-1",
                "el-2",
                "uses",
                "Calls payment",
                List.of("sync"),
                null,
                null,
                null));
    assertThat(assoc.getModelType()).isEqualTo("Association");
    assertThat(assoc.getFromId()).isEqualTo("el-1");
    assertThat(assoc.getToId()).isEqualTo("el-2");
    assertThat(assoc.getName()).isEqualTo("uses");
    assertThat(assoc.getStereotypes()).containsExactly("sync");
    assertThat(assoc.getDiagramId()).isNull();
    assertThat(assoc.getConnectorId()).isNull();
    assertThat(factory.lastEndRelationship.fromEndModel).isSameAs(from.proxy);
    assertThat(factory.lastEndRelationship.toEndModel).isSameAs(to.proxy);

    // With diagramId (auto-resolved unique shapes)
    CreatedRelationshipDto dep =
        gateway.createRelationship(
            new CreateRelationshipRequest(
                "Dependency", "el-1", "el-2", "depends", null, null, "diag-1", null, null));
    assertThat(dep.getDiagramId()).isEqualTo("diag-1");
    assertThat(dep.getConnectorId()).isNotBlank();

    int callsBeforeErrors = factory.createCalls.get();
    // Shape belongs to wrong model element -> 409 before creating relationship
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Usage", "el-1", "el-2", null, null, null, "diag-1", "sh-3", "sh-2")))
        .isInstanceOf(VpConflictException.class);
    // Ambiguous shapes (add duplicate shape for el-1) -> 409 before creating relationship
    diagram.shapes.add(new FakeShape("sh-1-dup", "Class", from));
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Realization", "el-1", "el-2", null, null, null, "diag-1", null, null)))
        .isInstanceOf(VpConflictException.class);
    // fromShapeId without diagramId -> 400
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Generalization", "el-1", "el-2", null, null, null, null, "sh-1", null)))
        .isInstanceOf(VpValidationException.class);

    assertThat(factory.createCalls.get()).isEqualTo(callsBeforeErrors);
  }

  @Test
  void shouldRejectRelationshipEndpointsThatCannotParticipateInRelationshipsBeforeCreation() {
    FakeProject project = new FakeProject();
    FakeModelElement cls = new FakeModelElement("cls-1", "Order", "Class", IClass.class);
    FakeModelElement taggedVal =
        new FakeModelElement("tv-1", "owner", "TaggedValue", ITaggedValue.class);
    project.elements.put("cls-1", cls);
    project.elements.put("tv-1", taggedVal);

    FakeFactory factory = new FakeFactory();
    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), factory);

    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Dependency", "tv-1", "cls-1", null, null, null, null, null, null)))
        .isInstanceOf(VpConflictException.class);
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Dependency", "cls-1", "tv-1", null, null, null, null, null, null)))
        .isInstanceOf(VpConflictException.class);

    assertThat(factory.createCalls.get()).isZero();
    assertThat(project.txStarted.get()).isZero();
  }

  @Test
  void
      shouldDeleteOrphanRelationshipAndThrowConflictWhenEndpointAttachmentThrowsOrSilentlyRejects() {
    FakeProject project = new FakeProject();
    FakeModelElement from = new FakeModelElement("el-1", "Order", "Class", IClass.class);
    FakeModelElement to = new FakeModelElement("el-2", "Note1", "NOTE", INOTE.class);
    project.elements.put("el-1", from);
    project.elements.put("el-2", to);

    FakeFactory factory = new FakeFactory();
    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), factory);

    // Case 1: setFrom/setTo throws ClassCastException (e.g. VP internal cast failure)
    factory.nextSetEndpointException = new ClassCastException("not a relationship endpoint");
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Dependency", "el-1", "el-2", null, null, null, null, null, null)))
        .isInstanceOf(VpConflictException.class);
    assertThat(factory.lastCreated.deleted).isTrue();

    // Case 2: setFrom/setTo throws IllegalArgumentException
    factory.nextSetEndpointException = new IllegalArgumentException("invalid endpoint");
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Generalization", "el-1", "el-2", null, null, null, null, null, null)))
        .isInstanceOf(VpConflictException.class);
    assertThat(factory.lastCreated.deleted).isTrue();

    // Case 3: IEndRelationship silently rejects to-endpoint (getTo() remains null)
    factory.nextSilentlyRejectTo = true;
    assertThatThrownBy(
            () ->
                gateway.createRelationship(
                    new CreateRelationshipRequest(
                        "Association", "el-1", "el-2", null, null, null, null, null, null)))
        .isInstanceOf(VpConflictException.class);
    assertThat(factory.lastCreated.deleted).isTrue();
  }

  @Test
  void shouldRemoveDiagramElementViewOnlyAndPreserveModel() {
    FakeProject project = new FakeProject();
    FakeModelElement cls = new FakeModelElement("cls-1", "Order", "Class", IClass.class);
    project.elements.put("cls-1", cls);

    FakeDiagram diagram = new FakeDiagram("diag-1", "Domain", "ClassDiagram");
    FakeShape shape = new FakeShape("sh-1", "Class", cls, diagram);
    diagram.shapes.add(shape);
    project.diagrams.put("diag-1", diagram);

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    DiagramElementRemovalDto removal = gateway.removeDiagramElement("diag-1", "sh-1");

    assertThat(removal.getDiagramId()).isEqualTo("diag-1");
    assertThat(removal.getDiagramElementId()).isEqualTo("sh-1");
    assertThat(removal.getShapeType()).isEqualTo("Class");
    assertThat(removal.getModelElementId()).isEqualTo("cls-1");
    assertThat(removal.isRemoved()).isTrue();
    assertThat(removal.isModelPreserved()).isTrue();
    assertThat(diagram.viewDeletedOrder).containsExactly("sh-1");
    assertThat(diagram.removedElementIds).isEmpty();
    assertThat(diagram.modelDeletedIds).isEmpty();
    assertThat(diagram.shapes).isEmpty();
    assertThat(shape.viewDeleted).isTrue();
    assertThat(shape.modelDeleted).isFalse();
    assertThat(cls.deleted).isFalse();
    assertThat(project.txStarted.get()).isEqualTo(1);
    assertThat(project.txEnded.get()).isEqualTo(1);
  }

  @Test
  void shouldRemoveAttachedConnectorsBeforeRemovingShapeAndPreserveModels() {
    FakeProject project = new FakeProject();
    FakeModelElement src = new FakeModelElement("cls-src", "OrderService", "Class", IClass.class);
    FakeModelElement dst = new FakeModelElement("cls-dst", "PaymentClient", "Class", IClass.class);
    FakeModelElement dep = new FakeModelElement("rel-dep", "uses", "Dependency", IDependency.class);
    project.elements.put("cls-src", src);
    project.elements.put("cls-dst", dst);
    project.elements.put("rel-dep", dep);

    FakeDiagram diagram = new FakeDiagram("diag-1", "Services", "ClassDiagram");
    FakeShape srcShape = new FakeShape("sh-src", "Class", src, diagram);
    FakeShape dstShape = new FakeShape("sh-dst", "Class", dst, diagram);
    FakeConnector connector =
        new FakeConnector("conn-1", "Dependency", dep, srcShape, dstShape, diagram);
    srcShape.fromConnectors.add(connector);
    dstShape.toConnectors.add(connector);
    diagram.shapes.add(srcShape);
    diagram.shapes.add(dstShape);
    diagram.connectors.add(connector);
    project.diagrams.put("diag-1", diagram);

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    DiagramElementRemovalDto removal = gateway.removeDiagramElement("diag-1", "sh-dst");

    assertThat(removal.getDiagramId()).isEqualTo("diag-1");
    assertThat(removal.getDiagramElementId()).isEqualTo("sh-dst");
    assertThat(removal.getShapeType()).isEqualTo("Class");
    assertThat(removal.getModelElementId()).isEqualTo("cls-dst");
    assertThat(removal.isRemoved()).isTrue();
    assertThat(removal.isModelPreserved()).isTrue();

    // Connector view must be deleted via deleteViewOnly() before the endpoint shape view.
    assertThat(diagram.viewDeletedOrder).containsExactly("conn-1", "sh-dst");
    assertThat(diagram.removedElementIds).isEmpty();
    assertThat(diagram.modelDeletedIds).isEmpty();
    assertThat(diagram.connectors).isEmpty();
    assertThat(diagram.shapes).containsExactly(srcShape);
    assertThat(dstShape.viewDeleted).isTrue();
    assertThat(connector.viewDeleted).isTrue();
    assertThat(srcShape.viewDeleted).isFalse();

    // Underlying model elements and relationship remain untouched in the repository.
    assertThat(src.deleted).isFalse();
    assertThat(dst.deleted).isFalse();
    assertThat(dep.deleted).isFalse();
  }

  @Test
  void shouldDeleteViewsInStrictDependencyOrderForNestedShapesAndChainedConnectors() {
    FakeProject project = new FakeProject();
    FakeModelElement pkg = new FakeModelElement("pkg-1", "Orders", "Package", IPackage.class);
    FakeModelElement cls = new FakeModelElement("cls-1", "Order", "Class", IClass.class);
    FakeModelElement ext = new FakeModelElement("cls-2", "External", "Class", IClass.class);
    FakeModelElement note = new FakeModelElement("note-1", "Clarification", "NOTE", INOTE.class);
    FakeModelElement dep = new FakeModelElement("rel-1", "uses", "Dependency", IDependency.class);
    FakeModelElement anchor =
        new FakeModelElement("rel-2", "annotates", "Dependency", IDependency.class);
    FakeModelElement labelModel = new FakeModelElement("lbl-1", "Label", "Class", IClass.class);
    project.elements.put("pkg-1", pkg);
    project.elements.put("cls-1", cls);
    project.elements.put("cls-2", ext);
    project.elements.put("note-1", note);
    project.elements.put("rel-1", dep);
    project.elements.put("rel-2", anchor);
    project.elements.put("lbl-1", labelModel);

    FakeDiagram diagram = new FakeDiagram("diag-1", "Domain", "ClassDiagram");
    FakeShape pkgShape = new FakeShape("sh-pkg", "Package", pkg, diagram);
    FakeShape clsShape = new FakeShape("sh-cls", "Class", cls, diagram);
    FakeShape extShape = new FakeShape("sh-ext", "Class", ext, diagram);
    FakeShape noteShape = new FakeShape("sh-note", "NOTE", note, diagram);
    clsShape.parent = pkgShape;
    pkgShape.children.add(clsShape);

    FakeConnector conn1 =
        new FakeConnector("conn-1", "Dependency", dep, clsShape, extShape, diagram);
    clsShape.fromConnectors.add(conn1);
    extShape.toConnectors.add(conn1);

    FakeShape conn1Child = new FakeShape("sh-conn1-child", "Label", labelModel, diagram);
    conn1.children.add(conn1Child);

    FakeConnector conn2 = new FakeConnector("conn-2", "Anchor", anchor, noteShape, null, diagram);
    conn2.toConnector = conn1;
    noteShape.fromConnectors.add(conn2);

    diagram.shapes.addAll(List.of(pkgShape, clsShape, extShape, noteShape, conn1Child));
    diagram.connectors.addAll(List.of(conn1, conn2));
    project.diagrams.put("diag-1", diagram);

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    DiagramElementRemovalDto removal = gateway.removeDiagramElement("diag-1", "sh-pkg");

    assertThat(removal.isRemoved()).isTrue();
    assertThat(removal.isModelPreserved()).isTrue();
    // Strict order: connector children -> connectors in reverse BFS order -> child shapes -> target
    assertThat(diagram.viewDeletedOrder)
        .containsExactly("sh-conn1-child", "conn-2", "conn-1", "sh-cls", "sh-pkg");
    assertThat(diagram.removedElementIds).isEmpty();
    assertThat(diagram.modelDeletedIds).isEmpty();
    assertThat(diagram.connectors).isEmpty();
    assertThat(diagram.shapes).containsExactly(extShape, noteShape);
    assertThat(pkg.deleted).isFalse();
    assertThat(cls.deleted).isFalse();
    assertThat(dep.deleted).isFalse();
    assertThat(anchor.deleted).isFalse();
  }

  @Test
  void shouldRemoveStandaloneConnectorViewOnlyAndPreserveEndpointShapesAndModels() {
    FakeProject project = new FakeProject();
    FakeModelElement src = new FakeModelElement("cls-src", "OrderService", "Class", IClass.class);
    FakeModelElement dst = new FakeModelElement("cls-dst", "PaymentClient", "Class", IClass.class);
    FakeModelElement note = new FakeModelElement("note-1", "Hint", "NOTE", INOTE.class);
    FakeModelElement dep = new FakeModelElement("rel-dep", "uses", "Dependency", IDependency.class);
    FakeModelElement anchor =
        new FakeModelElement("rel-anchor", "note", "Dependency", IDependency.class);
    FakeModelElement badgeModel = new FakeModelElement("lbl-1", "Badge", "Class", IClass.class);
    project.elements.put("cls-src", src);
    project.elements.put("cls-dst", dst);
    project.elements.put("note-1", note);
    project.elements.put("rel-dep", dep);
    project.elements.put("rel-anchor", anchor);
    project.elements.put("lbl-1", badgeModel);

    FakeDiagram diagram = new FakeDiagram("diag-1", "Services", "ClassDiagram");
    FakeShape srcShape = new FakeShape("sh-src", "Class", src, diagram);
    FakeShape dstShape = new FakeShape("sh-dst", "Class", dst, diagram);
    FakeShape noteShape = new FakeShape("sh-note", "NOTE", note, diagram);

    FakeConnector conn1 =
        new FakeConnector("conn-1", "Dependency", dep, srcShape, dstShape, diagram);
    srcShape.fromConnectors.add(conn1);
    dstShape.toConnectors.add(conn1);

    FakeShape conn1Child = new FakeShape("sh-badge", "Label", badgeModel, diagram);
    conn1.children.add(conn1Child);

    FakeConnector conn2 = new FakeConnector("conn-2", "Anchor", anchor, noteShape, null, diagram);
    conn2.toConnector = conn1;

    diagram.shapes.addAll(List.of(srcShape, dstShape, noteShape, conn1Child));
    diagram.connectors.addAll(List.of(conn1, conn2));
    project.diagrams.put("diag-1", diagram);

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    DiagramElementRemovalDto removal = gateway.removeDiagramElement("diag-1", "conn-1");

    assertThat(removal.getDiagramId()).isEqualTo("diag-1");
    assertThat(removal.getDiagramElementId()).isEqualTo("conn-1");
    assertThat(removal.getShapeType()).isEqualTo("Dependency");
    assertThat(removal.getModelElementId()).isEqualTo("rel-dep");
    assertThat(removal.isRemoved()).isTrue();
    assertThat(removal.isModelPreserved()).isTrue();

    assertThat(diagram.viewDeletedOrder).containsExactly("sh-badge", "conn-2", "conn-1");
    assertThat(diagram.removedElementIds).isEmpty();
    assertThat(diagram.modelDeletedIds).isEmpty();
    assertThat(diagram.connectors).isEmpty();
    assertThat(diagram.shapes).containsExactly(srcShape, dstShape, noteShape);
    assertThat(srcShape.viewDeleted).isFalse();
    assertThat(dstShape.viewDeleted).isFalse();
    assertThat(noteShape.viewDeleted).isFalse();
    assertThat(dep.deleted).isFalse();
    assertThat(anchor.deleted).isFalse();
  }

  @Test
  void shouldRequireConfirmWithImpactSummaryBeforeDeletingElement() {
    FakeProject project = new FakeProject();
    FakeModelElement root = new FakeModelElement("pkg-1", "Orders", "Package", IPackage.class);
    FakeModelElement child1 = new FakeModelElement("cls-1", "Order", "Class", IClass.class);
    FakeModelElement grandChild =
        new FakeModelElement("attr-1", "id", "Attribute", IAttribute.class);
    root.children.add(child1);
    child1.children.add(grandChild);
    // Intentional cycle to verify cycle safety
    grandChild.children.add(root);

    FakeDiagram d1 = new FakeDiagram("diag-1", "D1", "ClassDiagram");
    FakeDiagram d2 = new FakeDiagram("diag-2", "D2", "ClassDiagram");
    FakeShape v1 = new FakeShape("sh-1", "Package", root, d1);
    FakeShape v2 = new FakeShape("sh-2", "Package", root, d1);
    FakeShape v3 = new FakeShape("sh-3", "Package", root, d2);
    root.diagramViews.addAll(List.of(v1, v2, v3));

    project.elements.put("pkg-1", root);
    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    assertThatThrownBy(() -> gateway.deleteElement("pkg-1", false))
        .isInstanceOf(VpValidationException.class)
        .hasMessage(
            "Deletion requires confirm=true. Impact: Orders (Package) has 2 child element(s) and"
                + " appears on 2 diagram(s) (3 view(s)).");
    assertThat(root.deleted).isFalse();
    assertThat(project.txStarted.get()).isZero();

    ElementDeletionDto deleted = gateway.deleteElement("pkg-1", true);
    assertThat(deleted.getId()).isEqualTo("pkg-1");
    assertThat(deleted.getName()).isEqualTo("Orders");
    assertThat(deleted.getModelType()).isEqualTo("Package");
    assertThat(deleted.isDeleted()).isTrue();
    assertThat(deleted.getRemovedChildCount()).isEqualTo(2);
    assertThat(deleted.getAffectedDiagramCount()).isEqualTo(2);
    assertThat(deleted.getRemovedDiagramViewCount()).isEqualTo(3);
    assertThat(root.deleted).isTrue();
    assertThat(project.txStarted.get()).isEqualTo(1);
    assertThat(project.txEnded.get()).isEqualTo(1);
  }

  @Test
  void shouldCreateDiagramWithAliasesDocumentationAndValidation() {
    FakeProject project = new FakeProject();
    FakeDiagramManager dm = new FakeDiagramManager();
    VpWriteApiGateway gateway = newGateway(project, dm, new FakeFactory());

    DiagramSummary created =
        gateway.createDiagram(
            new CreateDiagramRequest("SequenceDiagram", "  Checkout Flow  ", "Main sequence"));

    assertThat(project.lastOperationOnEdt.get()).isTrue();
    assertThat(project.txStarted.get()).isEqualTo(1);
    assertThat(project.txEnded.get()).isEqualTo(1);
    assertThat(created.getName()).isEqualTo("Checkout Flow");
    assertThat(created.getType()).isEqualTo(IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM);
    assertThat(dm.lastCreatedDiagram.documentation).isEqualTo("Main sequence");
    assertThat(dm.lastCreatedDiagram.htmlDocumentation).isEmpty();

    DiagramSummary bpmn =
        gateway.createDiagram(new CreateDiagramRequest("BPMNDiagram", "Order Process", null));
    assertThat(bpmn.getType())
        .isEqualTo(IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM);

    assertThatThrownBy(() -> gateway.createDiagram(null)).isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () -> gateway.createDiagram(new CreateDiagramRequest("UnknownDiagram", "D1", null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () -> gateway.createDiagram(new CreateDiagramRequest("ClassDiagram", "   ", null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.createDiagram(
                    new CreateDiagramRequest("ClassDiagram", "a".repeat(256), null)))
        .isInstanceOf(VpValidationException.class);

    dm.returnNullOnCreateDiagram = true;
    assertThatThrownBy(
            () -> gateway.createDiagram(new CreateDiagramRequest("ClassDiagram", "Fails", null)))
        .isInstanceOf(VpConflictException.class);
    dm.returnNullOnCreateDiagram = false;

    dm.unsupportedMessageOnCreateDiagram = "BusinessProcessDiagram is not supported.";
    assertThatThrownBy(
            () ->
                gateway.createDiagram(
                    new CreateDiagramRequest("BusinessProcessDiagram", "Gated", null)))
        .isInstanceOf(io.github.venth.vpmcp.domain.VpUnsupportedFeatureException.class)
        .hasMessage("BusinessProcessDiagram is not supported.");

    dm.unsupportedMessageOnCreateDiagram = "";
    assertThatThrownBy(
            () ->
                gateway.createDiagram(
                    new CreateDiagramRequest("RequirementDiagram", "GatedBlank", null)))
        .isInstanceOf(io.github.venth.vpmcp.domain.VpUnsupportedFeatureException.class)
        .hasMessageContaining("RequirementDiagram")
        .hasMessageContaining("is not supported");
    dm.unsupportedMessageOnCreateDiagram = null;
  }

  @Test
  void shouldLinkSubdiagramIdempotentlyIncludingSubtreeChildLookup() {
    FakeProject project = new FakeProject();
    FakeModelElement rootPkg = new FakeModelElement("pkg-1", "Orders", "Package", IPackage.class);
    FakeModelElement nestedClass =
        new FakeModelElement("cls-nested", "Order", "Class", IClass.class);
    rootPkg.children.add(nestedClass);
    project.elements.put("pkg-1", rootPkg);
    // cls-nested intentionally NOT in project.elements map to test allLevelModelElementIterator
    // subtree fallback!

    FakeDiagram subDiag = new FakeDiagram("diag-sub", "Order Details", "ClassDiagram");
    project.diagrams.put("diag-sub", subDiag);

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    SubdiagramLinkDto first =
        gateway.linkSubdiagram("cls-nested", new LinkSubdiagramRequest("diag-sub"));
    assertThat(first.getElementId()).isEqualTo("cls-nested");
    assertThat(first.getDiagramId()).isEqualTo("diag-sub");
    assertThat(first.getDiagramName()).isEqualTo("Order Details");
    assertThat(first.getDiagramType()).isEqualTo("ClassDiagram");
    assertThat(first.isAlreadyLinked()).isFalse();
    assertThat(project.txStarted.get()).isEqualTo(1);
    assertThat(nestedClass.subDiagrams).containsExactly(subDiag.proxy);

    // Second call must be idempotent and NOT start a transaction
    SubdiagramLinkDto second =
        gateway.linkSubdiagram("cls-nested", new LinkSubdiagramRequest("diag-sub"));
    assertThat(second.isAlreadyLinked()).isTrue();
    assertThat(project.txStarted.get()).isEqualTo(1);

    assertThatThrownBy(
            () -> gateway.linkSubdiagram("missing", new LinkSubdiagramRequest("diag-sub")))
        .isInstanceOf(VpNotFoundException.class);
    assertThatThrownBy(
            () -> gateway.linkSubdiagram("cls-nested", new LinkSubdiagramRequest("missing-diag")))
        .isInstanceOf(VpNotFoundException.class);
    assertThatThrownBy(
            () -> gateway.linkSubdiagram("../bad", new LinkSubdiagramRequest("diag-sub")))
        .isInstanceOf(VpValidationException.class);
  }

  @Test
  void shouldUpdateDiagramElementBoundsAndReparentWithCycleGuard() {
    FakeProject project = new FakeProject();
    FakeDiagram diag = new FakeDiagram("diag-1", "Main", "ClassDiagram");
    project.diagrams.put("diag-1", diag);

    FakeModelElement pkgA = new FakeModelElement("m-pkgA", "PkgA", "Package", IPackage.class);
    FakeModelElement pkgB = new FakeModelElement("m-pkgB", "PkgB", "Package", IPackage.class);
    FakeModelElement cls = new FakeModelElement("m-cls", "Order", "Class", IClass.class);
    FakeShape shapePkgA = new FakeShape("sh-pkgA", "Package", pkgA, diag);
    shapePkgA.x = 10;
    shapePkgA.y = 10;
    shapePkgA.width = 400;
    shapePkgA.height = 300;
    FakeShape shapePkgB = new FakeShape("sh-pkgB", "Package", pkgB, diag);
    shapePkgB.x = 450;
    shapePkgB.y = 10;
    shapePkgB.width = 400;
    shapePkgB.height = 300;
    FakeShape shapeCls = new FakeShape("sh-cls", "Class", cls, diag);
    shapeCls.x = 20;
    shapeCls.y = 30;
    shapeCls.width = 120;
    shapeCls.height = 60;
    FakeConnector conn =
        new FakeConnector("conn-1", "Association", null, shapePkgA, shapePkgB, diag);
    diag.shapes.addAll(List.of(shapePkgA, shapePkgB, shapeCls));
    diag.connectors.add(conn);

    VpWriteApiGateway gateway = newGateway(project, new FakeDiagramManager(), new FakeFactory());

    // 1. Partial bounds update (only x and width)
    NodeDto moved =
        gateway.updateDiagramElement(
            "diag-1", "sh-cls", UpdateDiagramElementRequest.boundsOnly(50, null, 180, null));
    assertThat(moved.getBounds()).contains(new BoundsDto(50, 30, 180, 60));
    assertThat(moved.getParentId()).isEmpty();
    assertThat(project.txStarted.get()).isEqualTo(1);

    // 2. Attach to pkgA with updated y
    NodeDto attached =
        gateway.updateDiagramElement(
            "diag-1",
            "sh-cls",
            UpdateDiagramElementRequest.attachToParent(null, 80, null, null, "sh-pkgA"));
    assertThat(attached.getParentId()).isEqualTo("sh-pkgA");
    assertThat(attached.getBounds()).contains(new BoundsDto(50, 80, 180, 60));
    assertThat(shapePkgA.children).contains(shapeCls);

    // 3. Cycle rejection: pkgA cannot become child of its own child sh-cls
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "diag-1",
                    "sh-pkgA",
                    UpdateDiagramElementRequest.attachToParent(null, null, null, null, "sh-cls")))
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("descendant");

    // 4. Self-parent rejection
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "diag-1",
                    "sh-cls",
                    UpdateDiagramElementRequest.attachToParent(null, null, null, null, "sh-cls")))
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("own parent");

    // 5. Reparent from pkgA to pkgB
    NodeDto movedParent =
        gateway.updateDiagramElement(
            "diag-1",
            "sh-cls",
            UpdateDiagramElementRequest.attachToParent(480, 50, null, null, "sh-pkgB"));
    assertThat(movedParent.getParentId()).isEqualTo("sh-pkgB");
    assertThat(shapePkgA.children).doesNotContain(shapeCls);
    assertThat(shapePkgB.children).contains(shapeCls);

    // 6. Detach to root
    NodeDto detached =
        gateway.updateDiagramElement(
            "diag-1", "sh-cls", UpdateDiagramElementRequest.detachToRoot(null, null, null, null));
    assertThat(detached.getParentId()).isEmpty();
    assertThat(shapePkgB.children).doesNotContain(shapeCls);

    // 7. Reject connector update & connector parent & validation errors
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "diag-1", "conn-1", UpdateDiagramElementRequest.boundsOnly(10, 10, null, null)))
        .isInstanceOf(VpConflictException.class);
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "diag-1",
                    "sh-cls",
                    UpdateDiagramElementRequest.attachToParent(null, null, null, null, "conn-1")))
        .isInstanceOf(VpConflictException.class);
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "diag-1",
                    "sh-cls",
                    UpdateDiagramElementRequest.boundsOnly(null, null, 0, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "diag-1",
                    "sh-cls",
                    UpdateDiagramElementRequest.boundsOnly(null, null, null, null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.updateDiagramElement(
                    "diag-1", "missing", UpdateDiagramElementRequest.boundsOnly(1, 2, null, null)))
        .isInstanceOf(VpNotFoundException.class);
  }

  @Test
  void shouldLayoutDiagramAutoTypedAndOrientedWithValidation() {
    FakeProject project = new FakeProject();
    FakeDiagram diag = new FakeDiagram("diag-lay", "Arch", "ClassDiagram");
    diag.shapes.add(new FakeShape("sh-1", "Class", null, diag));
    diag.shapes.add(new FakeShape("sh-2", "Class", null, diag));
    project.diagrams.put("diag-lay", diag);

    FakeDiagramManager dm = new FakeDiagramManager();
    VpWriteApiGateway gateway = newGateway(project, dm, new FakeFactory());

    DiagramLayoutResultDto autoRes = gateway.layoutDiagram("diag-lay", null);
    assertThat(autoRes).isEqualTo(new DiagramLayoutResultDto("diag-lay", "auto", null, 2));
    assertThat(dm.autoLayoutCalls).isEqualTo(1);

    DiagramLayoutResultDto orthoRes =
        gateway.layoutDiagram("diag-lay", new LayoutDiagramRequest("orthogonal", null));
    assertThat(orthoRes).isEqualTo(new DiagramLayoutResultDto("diag-lay", "orthogonal", null, 2));
    assertThat(dm.lastLayoutConstant).isEqualTo(DiagramManager.LAYOUT_ORTHOGONAL);

    DiagramLayoutResultDto hierRes =
        gateway.layoutDiagram(
            "diag-lay", new LayoutDiagramRequest("hierarchical", "left_to_right"));
    assertThat(hierRes)
        .isEqualTo(new DiagramLayoutResultDto("diag-lay", "hierarchical", "left_to_right", 2));
    assertThat(dm.lastLayoutOption).isInstanceOf(LayoutOption$Hierarchical.class);
    assertThat(((LayoutOption$Hierarchical) dm.lastLayoutOption).getOrientation())
        .isEqualTo(LayoutOption$Orientation.LeftToRight);

    DiagramLayoutResultDto treeRes =
        gateway.layoutDiagram(
            "diag-lay", new LayoutDiagramRequest("directed_tree", "bottom_to_top"));
    assertThat(treeRes)
        .isEqualTo(new DiagramLayoutResultDto("diag-lay", "directed_tree", "bottom_to_top", 2));
    assertThat(dm.lastLayoutOption).isInstanceOf(LayoutOption$DirectedTree.class);
    assertThat(((LayoutOption$DirectedTree) dm.lastLayoutOption).getOrientation())
        .isEqualTo(LayoutOption$Orientation.BottomToTop);

    assertThatThrownBy(
            () -> gateway.layoutDiagram("diag-lay", new LayoutDiagramRequest("bogus", null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.layoutDiagram(
                    "diag-lay", new LayoutDiagramRequest("hierarchical", "diagonal")))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.layoutDiagram(
                    "diag-lay", new LayoutDiagramRequest("orthogonal", "left_to_right")))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () -> gateway.layoutDiagram("missing-diag", new LayoutDiagramRequest("auto", null)))
        .isInstanceOf(VpNotFoundException.class);
  }

  private static VpWriteApiGateway newGateway(
      FakeProject project, FakeDiagramManager dm, FakeFactory factory) {
    ProjectManager pm =
        (ProjectManager)
            Proxy.newProxyInstance(
                ProjectManager.class.getClassLoader(),
                new Class<?>[] {ProjectManager.class},
                (p, m, args) -> {
                  if ("getProject".equals(m.getName())) {
                    return project.proxy;
                  }
                  return null;
                });
    return new VpWriteApiGateway(
        new EdtExecutor(), () -> pm, () -> dm.proxy, () -> factory, new TextSanitizer());
  }

  private static final class FakeProject {
    final Map<String, FakeModelElement> elements = new LinkedHashMap<>();
    final Map<String, FakeDiagram> diagrams = new LinkedHashMap<>();
    final AtomicInteger txStarted = new AtomicInteger();
    final AtomicInteger txEnded = new AtomicInteger();
    final AtomicBoolean lastOperationOnEdt = new AtomicBoolean(false);
    final IProject proxy;

    FakeProject() {
      IProjectTransaction tx =
          (IProjectTransaction)
              Proxy.newProxyInstance(
                  IProjectTransaction.class.getClassLoader(),
                  new Class<?>[] {IProjectTransaction.class},
                  (p, m, args) -> {
                    if ("endTransaction".equals(m.getName())) {
                      txEnded.incrementAndGet();
                    }
                    return null;
                  });
      this.proxy =
          (IProject)
              Proxy.newProxyInstance(
                  IProject.class.getClassLoader(),
                  new Class<?>[] {IProject.class},
                  (p, m, args) -> {
                    lastOperationOnEdt.set(SwingUtilities.isEventDispatchThread());
                    switch (m.getName()) {
                      case "getModelElementById":
                        FakeModelElement el = elements.get(args[0]);
                        return el != null ? el.proxy : null;
                      case "getDiagramById":
                        FakeDiagram diag = diagrams.get(args[0]);
                        return diag != null ? diag.proxy : null;
                      case "allLevelModelElementIterator":
                        return elements.values().stream().map(e -> e.proxy).iterator();
                      case "startProjectTransaction":
                        txStarted.incrementAndGet();
                        return tx;
                      default:
                        return null;
                    }
                  });
    }
  }

  private static final class FakeDiagram {
    final String id;
    String name;
    final String type;
    String documentation = "";
    String htmlDocumentation = "";
    final List<FakeShape> shapes = new ArrayList<>();
    final List<FakeConnector> connectors = new ArrayList<>();
    final List<String> removedElementIds = new ArrayList<>();
    final List<String> viewDeletedOrder = new ArrayList<>();
    final List<String> modelDeletedIds = new ArrayList<>();
    final IDiagramUIModel proxy;

    FakeDiagram(String id, String name, String type) {
      this.id = id;
      this.name = name;
      this.type = type;
      this.proxy =
          (IDiagramUIModel)
              Proxy.newProxyInstance(
                  IDiagramUIModel.class.getClassLoader(),
                  new Class<?>[] {IDiagramUIModel.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getName":
                        return this.name;
                      case "setName":
                        this.name = (String) args[0];
                        return null;
                      case "getType":
                        return this.type;
                      case "getDocumentation":
                        return this.documentation;
                      case "setDocumentation":
                        this.documentation = (String) args[0];
                        return null;
                      case "getHtmlDocumentation":
                        return this.htmlDocumentation;
                      case "setHtmlDocumentation":
                        this.htmlDocumentation = (String) args[0];
                        return null;
                      case "toDiagramElementArray":
                        List<IDiagramElement> all = new ArrayList<>();
                        shapes.forEach(s -> all.add(s.proxy));
                        connectors.forEach(c -> all.add(c.proxy));
                        return all.toArray(new IDiagramElement[0]);
                      case "toShapeUIModelArray":
                        return shapes.stream().map(s -> s.proxy).toArray(IShapeUIModel[]::new);
                      case "toConnectorUIModelArray":
                        return connectors.stream()
                            .map(c -> c.proxy)
                            .toArray(IConnectorUIModel[]::new);
                      case "getDiagramElementById":
                        for (FakeShape s : shapes) {
                          if (s.id.equals(args[0])) {
                            return s.proxy;
                          }
                        }
                        for (FakeConnector c : connectors) {
                          if (c.id.equals(args[0])) {
                            return c.proxy;
                          }
                        }
                        return null;
                      case "removeDiagramElement":
                        IDiagramElement toRemove = (IDiagramElement) args[0];
                        if (toRemove != null) {
                          removedElementIds.add(toRemove.getId());
                          shapes.removeIf(s -> s.proxy == toRemove);
                          connectors.removeIf(c -> c.proxy == toRemove);
                        }
                        return null;
                      case "equals":
                        return p == args[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        return null;
                    }
                  });
      FakeDiagramRegistry.MAP.put(this.proxy, this);
    }
  }

  private static final class FakeShape {
    private static final java.util.Map<IShapeUIModel, FakeShape> REGISTRY =
        new java.util.IdentityHashMap<>();

    final String id;
    final String shapeType;
    final FakeModelElement model;
    final FakeDiagram diagram;
    FakeShape parent;
    final List<FakeShape> children = new ArrayList<>();
    final List<FakeConnector> fromConnectors = new ArrayList<>();
    final List<FakeConnector> toConnectors = new ArrayList<>();
    int x;
    int y;
    int width;
    int height;
    boolean viewDeleted;
    boolean modelDeleted;
    final IShapeUIModel proxy;

    FakeShape(String id, String shapeType, FakeModelElement model) {
      this(id, shapeType, model, null);
    }

    FakeShape(String id, String shapeType, FakeModelElement model, FakeDiagram diagram) {
      this.id = id;
      this.shapeType = shapeType;
      this.model = model;
      this.diagram = diagram;
      this.proxy =
          (IShapeUIModel)
              Proxy.newProxyInstance(
                  IShapeUIModel.class.getClassLoader(),
                  new Class<?>[] {IShapeUIModel.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getShapeType":
                        return this.shapeType;
                      case "getModelElement":
                        return this.model != null ? this.model.proxy : null;
                      case "getDiagramUIModel":
                        return this.diagram != null ? this.diagram.proxy : null;
                      case "getParent":
                        return this.parent != null ? this.parent.proxy : null;
                      case "addChild":
                        IShapeUIModel childToAdd = (IShapeUIModel) args[0];
                        FakeShape fakeChild = FakeShape.fromProxy(childToAdd);
                        if (fakeChild != null) {
                          fakeChild.parent = this;
                          if (!this.children.contains(fakeChild)) {
                            this.children.add(fakeChild);
                          }
                        }
                        return true;
                      case "removeChild":
                        IShapeUIModel childToRemove = (IShapeUIModel) args[0];
                        FakeShape fakeRemoved = FakeShape.fromProxy(childToRemove);
                        if (fakeRemoved != null && fakeRemoved.parent == this) {
                          fakeRemoved.parent = null;
                        }
                        this.children.removeIf(c -> c.proxy == childToRemove);
                        return null;
                      case "getX":
                        return this.x;
                      case "getY":
                        return this.y;
                      case "getWidth":
                        return this.width;
                      case "getHeight":
                        return this.height;
                      case "setBounds":
                        this.x = (Integer) args[0];
                        this.y = (Integer) args[1];
                        this.width = (Integer) args[2];
                        this.height = (Integer) args[3];
                        return null;
                      case "toChildArray":
                        return children.stream().map(c -> c.proxy).toArray(IShapeUIModel[]::new);
                      case "toFromConnectorArray":
                        return fromConnectors.stream()
                            .map(c -> c.proxy)
                            .toArray(IConnectorUIModel[]::new);
                      case "toToConnectorArray":
                        return toConnectors.stream()
                            .map(c -> c.proxy)
                            .toArray(IConnectorUIModel[]::new);
                      case "deleteViewOnly":
                        this.viewDeleted = true;
                        if (this.parent != null) {
                          this.parent.children.remove(this);
                        }
                        if (this.diagram != null) {
                          this.diagram.shapes.remove(this);
                          this.diagram.viewDeletedOrder.add(this.id);
                        }
                        return null;
                      case "deleteModel":
                        this.modelDeleted = true;
                        if (this.diagram != null) {
                          this.diagram.modelDeletedIds.add(this.id);
                        }
                        return null;
                      default:
                        return null;
                    }
                  });
      REGISTRY.put(this.proxy, this);
    }

    static FakeShape fromProxy(IShapeUIModel proxy) {
      return REGISTRY.get(proxy);
    }
  }

  private static final class FakeConnector {
    final String id;
    final String shapeType;
    final FakeModelElement model;
    final FakeShape fromShape;
    final FakeShape toShape;
    FakeConnector fromConnector;
    FakeConnector toConnector;
    final List<FakeShape> children = new ArrayList<>();
    final List<FakeConnector> fromConnectors = new ArrayList<>();
    final List<FakeConnector> toConnectors = new ArrayList<>();
    final FakeDiagram diagram;
    boolean viewDeleted;
    boolean modelDeleted;
    final IConnectorUIModel proxy;

    FakeConnector(
        String id,
        String shapeType,
        FakeModelElement model,
        FakeShape fromShape,
        FakeShape toShape,
        FakeDiagram diagram) {
      this.id = id;
      this.shapeType = shapeType;
      this.model = model;
      this.fromShape = fromShape;
      this.toShape = toShape;
      this.diagram = diagram;
      this.proxy =
          (IConnectorUIModel)
              Proxy.newProxyInstance(
                  IConnectorUIModel.class.getClassLoader(),
                  new Class<?>[] {IConnectorUIModel.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getShapeType":
                        return this.shapeType;
                      case "getModelElement":
                        return this.model != null ? this.model.proxy : null;
                      case "getDiagramUIModel":
                        return this.diagram != null ? this.diagram.proxy : null;
                      case "getFromShape":
                        return this.fromShape != null ? this.fromShape.proxy : null;
                      case "getToShape":
                        return this.toShape != null ? this.toShape.proxy : null;
                      case "getFromConnector":
                        return this.fromConnector != null ? this.fromConnector.proxy : null;
                      case "getToConnector":
                        return this.toConnector != null ? this.toConnector.proxy : null;
                      case "toChildArray":
                        return children.stream().map(c -> c.proxy).toArray(IShapeUIModel[]::new);
                      case "toFromConnectorArray":
                        return fromConnectors.stream()
                            .map(c -> c.proxy)
                            .toArray(IConnectorUIModel[]::new);
                      case "toToConnectorArray":
                        return toConnectors.stream()
                            .map(c -> c.proxy)
                            .toArray(IConnectorUIModel[]::new);
                      case "deleteViewOnly":
                        this.viewDeleted = true;
                        if (this.diagram != null) {
                          this.diagram.connectors.remove(this);
                          this.diagram.viewDeletedOrder.add(this.id);
                        }
                        return null;
                      case "deleteModel":
                        this.modelDeleted = true;
                        if (this.diagram != null) {
                          this.diagram.modelDeletedIds.add(this.id);
                        }
                        return null;
                      default:
                        return null;
                    }
                  });
    }
  }

  private static final class FakeDiagramManager {
    final AtomicInteger seq = new AtomicInteger(1);
    FakeDiagram lastCreatedDiagram;
    boolean returnNullOnCreateDiagram;
    String unsupportedMessageOnCreateDiagram;
    int autoLayoutCalls;
    int lastLayoutConstant = -1;
    LayoutOption lastLayoutOption;
    final DiagramManager proxy;

    FakeDiagramManager() {
      this.proxy =
          (DiagramManager)
              Proxy.newProxyInstance(
                  DiagramManager.class.getClassLoader(),
                  new Class<?>[] {DiagramManager.class},
                  (p, m, args) -> {
                    if ("createDiagram".equals(m.getName()) && args.length == 1) {
                      if (unsupportedMessageOnCreateDiagram != null) {
                        throw new UnsupportedOperationException(unsupportedMessageOnCreateDiagram);
                      }
                      if (returnNullOnCreateDiagram) {
                        return null;
                      }
                      String type = (String) args[0];
                      FakeDiagram created =
                          new FakeDiagram("diag-new-" + seq.getAndIncrement(), "", type);
                      lastCreatedDiagram = created;
                      return created.proxy;
                    }
                    if ("autoLayout".equals(m.getName())) {
                      autoLayoutCalls++;
                      return null;
                    }
                    if ("layout".equals(m.getName()) && args.length == 2) {
                      lastLayoutConstant = (Integer) args[1];
                      return null;
                    }
                    if ("createHierarchicalLayoutOption".equals(m.getName())) {
                      return new LayoutOption$Hierarchical(
                          30,
                          30,
                          15,
                          LayoutOption$Orientation.TopToBottom,
                          LayoutOption$ShapePlacement.Pendulum,
                          LayoutOption$ConnectorStyle.Orthogonal);
                    }
                    if ("createDirectedTreeLayoutOption".equals(m.getName())) {
                      return new LayoutOption$DirectedTree(
                          30,
                          30,
                          LayoutOption$Orientation.TopToBottom,
                          LayoutOption$ConnectorEndPointStyle.ShapeCentered,
                          true);
                    }
                    if ("openAndLayoutDiagram".equals(m.getName()) && args.length == 2) {
                      lastLayoutOption = (LayoutOption) args[1];
                      return null;
                    }
                    if ("createDiagramElement".equals(m.getName())
                        && args[0] instanceof IDiagramUIModel
                        && args[1] instanceof IModelElement) {
                      IDiagramUIModel diag = (IDiagramUIModel) args[0];
                      IModelElement model = (IModelElement) args[1];
                      FakeModelElement wrapped = FakeModelElement.fromProxy(model);
                      FakeShape created =
                          new FakeShape(
                              "shape-" + seq.getAndIncrement(), model.getModelType(), wrapped);
                      FakeDiagram fakeDiag = findFakeDiagram(diag);
                      if (fakeDiag != null) {
                        fakeDiag.shapes.add(created);
                      }
                      return created.proxy;
                    }
                    if ("createConnector".equals(m.getName())) {
                      IModelElement rel = (IModelElement) args[1];
                      String connId = "conn-" + seq.getAndIncrement();
                      return Proxy.newProxyInstance(
                          IDiagramElement.class.getClassLoader(),
                          new Class<?>[] {IDiagramElement.class},
                          (cp, cm, cargs) -> {
                            switch (cm.getName()) {
                              case "getId":
                                return connId;
                              case "getModelElement":
                                return rel;
                              default:
                                return null;
                            }
                          });
                    }
                    return null;
                  });
    }

    private static FakeDiagram findFakeDiagram(IDiagramUIModel diag) {
      // Extract via proxy's diagram list is not needed if we track via a map; let's handle via
      // static lookup or simpler: let FakeDiagram register itself? Wait: we can track in a WeakMap
      // or just store directly on FakeDiagramManager!
      return FakeDiagramRegistry.get(diag);
    }
  }

  private static final class FakeDiagramRegistry {
    private static final java.util.Map<IDiagramUIModel, FakeDiagram> MAP =
        new java.util.IdentityHashMap<>();

    static FakeDiagram get(IDiagramUIModel proxy) {
      return MAP.get(proxy);
    }
  }

  private static final class FakeModelElement {
    private static final java.util.Map<IModelElement, FakeModelElement> REGISTRY =
        new java.util.IdentityHashMap<>();

    final String id;
    String name;
    final String modelType;
    String documentation = "";
    String htmlDocumentation = "";
    final Set<String> stereotypes = new LinkedHashSet<>();
    FakeTaggedValueContainer taggedValues;
    FakeModelElement parent;
    final List<FakeModelElement> children = new ArrayList<>();
    final List<FakeModelElement> attributes = new ArrayList<>();
    final List<FakeModelElement> operations = new ArrayList<>();
    final List<FakeModelElement> lifelines = new ArrayList<>();
    final List<FakeShape> diagramViews = new ArrayList<>();
    final List<IDiagramUIModel> subDiagrams = new ArrayList<>();
    IModelElement from;
    IModelElement to;
    IModelElement fromEndModel;
    IModelElement toEndModel;
    RuntimeException setEndpointException;
    boolean silentlyRejectTo;
    boolean deleted;
    final IModelElement proxy;

    FakeModelElement(String id, String name, String modelType) {
      this(id, name, modelType, IClass.class);
    }

    FakeModelElement(
        String id, String name, String modelType, Class<? extends IModelElement> iface) {
      this.id = id;
      this.name = name;
      this.modelType = modelType;
      IRelationshipEnd fromEnd =
          (IRelationshipEnd)
              Proxy.newProxyInstance(
                  IRelationshipEnd.class.getClassLoader(),
                  new Class<?>[] {IRelationshipEnd.class},
                  (p, m, args) -> {
                    if ("getModelElement".equals(m.getName())) {
                      return fromEndModel;
                    }
                    if ("setModelElement".equals(m.getName())) {
                      fromEndModel = (IModelElement) args[0];
                    }
                    return null;
                  });
      IRelationshipEnd toEnd =
          (IRelationshipEnd)
              Proxy.newProxyInstance(
                  IRelationshipEnd.class.getClassLoader(),
                  new Class<?>[] {IRelationshipEnd.class},
                  (p, m, args) -> {
                    if ("getModelElement".equals(m.getName())) {
                      return toEndModel;
                    }
                    if ("setModelElement".equals(m.getName())) {
                      toEndModel = (IModelElement) args[0];
                    }
                    return null;
                  });
      this.proxy =
          (IModelElement)
              Proxy.newProxyInstance(
                  iface.getClassLoader(),
                  new Class<?>[] {iface},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getName":
                        return this.name;
                      case "setName":
                        this.name = (String) args[0];
                        return null;
                      case "getModelType":
                        return this.modelType;
                      case "getDocumentation":
                        return this.documentation;
                      case "setDocumentation":
                        this.documentation = (String) args[0];
                        return null;
                      case "getHTMLDocumentation":
                        return this.htmlDocumentation;
                      case "setHTMLDocumentation":
                        this.htmlDocumentation = (String) args[0];
                        return null;
                      case "hasStereotype":
                        return this.stereotypes.contains(args[0]);
                      case "addStereotype":
                        this.stereotypes.add((String) args[0]);
                        return null;
                      case "removeStereotype":
                        this.stereotypes.remove(args[0]);
                        return null;
                      case "toStereotypeModelArray":
                        return this.stereotypes.stream()
                            .map(FakeModelElement::stereotypeProxy)
                            .toArray(IStereotype[]::new);
                      case "getTaggedValues":
                        return this.taggedValues != null ? this.taggedValues.proxy : null;
                      case "setTaggedValues":
                        this.taggedValues = FakeTaggedValueContainer.fromProxy(args[0]);
                        return null;
                      case "getParent":
                        return this.parent != null ? this.parent.proxy : null;
                      case "addChild":
                        FakeModelElement child = fromProxy((IModelElement) args[0]);
                        child.parent = this;
                        this.children.add(child);
                        return null;
                      case "addAttribute":
                        FakeModelElement attr = fromProxy((IModelElement) args[0]);
                        attr.parent = this;
                        this.attributes.add(attr);
                        this.children.add(attr);
                        return null;
                      case "addOperation":
                        FakeModelElement op = fromProxy((IModelElement) args[0]);
                        op.parent = this;
                        this.operations.add(op);
                        this.children.add(op);
                        return null;
                      case "addInteractionLifeLine":
                        FakeModelElement ll = fromProxy((IModelElement) args[0]);
                        ll.parent = this;
                        this.lifelines.add(ll);
                        this.children.add(ll);
                        return null;
                      case "toChildArray":
                        return this.children.stream()
                            .map(c -> c.proxy)
                            .toArray(IModelElement[]::new);
                      case "getDiagramElements":
                        return this.diagramViews.stream()
                            .map(v -> v.proxy)
                            .toArray(IDiagramElement[]::new);
                      case "addSubDiagram":
                        this.subDiagrams.add((IDiagramUIModel) args[0]);
                        return null;
                      case "indexOfSubDiagram":
                        return this.subDiagrams.indexOf(args[0]);
                      case "toSubDiagramArray":
                        return this.subDiagrams.toArray(new IDiagramUIModel[0]);
                      case "setFrom":
                        if (this.setEndpointException != null) {
                          throw this.setEndpointException;
                        }
                        this.from = (IModelElement) args[0];
                        return null;
                      case "getFrom":
                        return this.from;
                      case "setTo":
                        if (this.setEndpointException != null) {
                          throw this.setEndpointException;
                        }
                        if (!this.silentlyRejectTo) {
                          this.to = (IModelElement) args[0];
                        }
                        return null;
                      case "getTo":
                        return this.to;
                      case "getFromEnd":
                        return fromEnd;
                      case "getToEnd":
                        return toEnd;
                      case "delete":
                        this.deleted = true;
                        return null;
                      default:
                        if (m.getReturnType() == boolean.class) {
                          return false;
                        }
                        if (m.getReturnType() == int.class) {
                          return 0;
                        }
                        return null;
                    }
                  });
      REGISTRY.put(this.proxy, this);
    }

    static FakeModelElement fromProxy(IModelElement proxy) {
      return REGISTRY.get(proxy);
    }

    private static IStereotype stereotypeProxy(String name) {
      return (IStereotype)
          Proxy.newProxyInstance(
              IStereotype.class.getClassLoader(),
              new Class<?>[] {IStereotype.class},
              (p, m, args) -> "getName".equals(m.getName()) ? name : null);
    }
  }

  private static final class FakeTaggedValueContainer {
    private static final java.util.Map<Object, FakeTaggedValueContainer> REGISTRY =
        new java.util.IdentityHashMap<>();

    final List<FakeTaggedValue> values = new ArrayList<>();
    final ITaggedValueContainer proxy;

    FakeTaggedValueContainer() {
      this.proxy =
          (ITaggedValueContainer)
              Proxy.newProxyInstance(
                  ITaggedValueContainer.class.getClassLoader(),
                  new Class<?>[] {ITaggedValueContainer.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getTaggedValueByName":
                        for (FakeTaggedValue tv : values) {
                          if (tv.name != null && tv.name.equals(args[0])) {
                            return tv.proxy;
                          }
                        }
                        return null;
                      case "createTaggedValue":
                        FakeTaggedValue created = new FakeTaggedValue();
                        values.add(created);
                        return created.proxy;
                      case "removeTaggedValue":
                        values.removeIf(tv -> tv.proxy == args[0]);
                        return null;
                      case "toTaggedValueArray":
                        return values.stream().map(tv -> tv.proxy).toArray(ITaggedValue[]::new);
                      default:
                        return null;
                    }
                  });
      REGISTRY.put(this.proxy, this);
    }

    void put(String name, String value) {
      FakeTaggedValue tv = new FakeTaggedValue();
      tv.name = name;
      tv.type = ITaggedValue.TYPE_STRING;
      tv.value = value;
      values.add(tv);
    }

    static FakeTaggedValueContainer fromProxy(Object proxy) {
      return REGISTRY.get(proxy);
    }
  }

  private static final class FakeTaggedValue {
    String name;
    int type = ITaggedValue.TYPE_STRING;
    String value;
    final ITaggedValue proxy;

    FakeTaggedValue() {
      this.proxy =
          (ITaggedValue)
              Proxy.newProxyInstance(
                  ITaggedValue.class.getClassLoader(),
                  new Class<?>[] {ITaggedValue.class},
                  (p, m, args) -> {
                    switch (m.getName()) {
                      case "getName":
                        return this.name;
                      case "setName":
                        this.name = (String) args[0];
                        return null;
                      case "getType":
                        return this.type;
                      case "setType":
                        this.type = (Integer) args[0];
                        return null;
                      case "setValue":
                        this.value = String.valueOf(args[0]);
                        return null;
                      case "getValueAsString":
                      case "getValueAsText":
                      case "getValue":
                        return this.value;
                      default:
                        return null;
                    }
                  });
    }
  }

  private static final class FakeFactory implements VpWriteApiGateway.ModelElementFactory {
    final AtomicInteger seq = new AtomicInteger(1);
    final AtomicInteger createCalls = new AtomicInteger(0);
    FakeModelElement lastCreated;
    FakeModelElement lastEndRelationship;
    RuntimeException nextSetEndpointException;
    boolean nextSilentlyRejectTo;

    private <T extends IModelElement> T make(String modelType, Class<T> iface) {
      createCalls.incrementAndGet();
      FakeModelElement el =
          new FakeModelElement("new-" + seq.getAndIncrement(), "", modelType, iface);
      el.setEndpointException = nextSetEndpointException;
      nextSetEndpointException = null;
      el.silentlyRejectTo = nextSilentlyRejectTo;
      nextSilentlyRejectTo = false;
      lastCreated = el;
      if (IEndRelationship.class.isAssignableFrom(iface)) {
        lastEndRelationship = el;
      }
      return iface.cast(el.proxy);
    }

    @Override
    public IPackage createPackage() {
      return make("Package", IPackage.class);
    }

    @Override
    public IClass createClass() {
      return make("Class", IClass.class);
    }

    @Override
    public IInterface createInterface() {
      return make("Interface", IInterface.class);
    }

    @Override
    public IActor createActor() {
      return make("Actor", IActor.class);
    }

    @Override
    public IUseCase createUseCase() {
      return make("UseCase", IUseCase.class);
    }

    @Override
    public IComponent createComponent() {
      return make("Component", IComponent.class);
    }

    @Override
    public IAttribute createAttribute() {
      return make("Attribute", IAttribute.class);
    }

    @Override
    public IOperation createOperation() {
      return make("Operation", IOperation.class);
    }

    @Override
    public IInteractionLifeLine createInteractionLifeLine() {
      return make("InteractionLifeLine", IInteractionLifeLine.class);
    }

    @Override
    public INOTE createNOTE() {
      return make("NOTE", INOTE.class);
    }

    @Override
    public IAssociation createAssociation() {
      return make("Association", IAssociation.class);
    }

    @Override
    public IDependency createDependency() {
      return make("Dependency", IDependency.class);
    }

    @Override
    public IGeneralization createGeneralization() {
      return make("Generalization", IGeneralization.class);
    }

    @Override
    public IRealization createRealization() {
      return make("Realization", IRealization.class);
    }

    @Override
    public IUsage createUsage() {
      return make("Usage", IUsage.class);
    }

    @Override
    public IMessage createMessage() {
      return make("Message", IMessage.class);
    }

    @Override
    public ITaggedValueContainer createTaggedValueContainer() {
      return new FakeTaggedValueContainer().proxy;
    }

    @Override
    public IParameter createParameter() {
      return make("Parameter", IParameter.class);
    }

    @Override
    public ICombinedFragment createCombinedFragment() {
      return make("CombinedFragment", ICombinedFragment.class);
    }

    @Override
    public IInteractionOperand createInteractionOperand() {
      return make("InteractionOperand", IInteractionOperand.class);
    }

    @Override
    public IInteractionConstraint createInteractionConstraint() {
      return make("InteractionConstraint", IInteractionConstraint.class);
    }

    @Override
    public IActionTypeCall createActionTypeCall() {
      return make("ActionTypeCall", IActionTypeCall.class);
    }

    @Override
    public IActionTypeReturn createActionTypeReturn() {
      return make("ActionTypeReturn", IActionTypeReturn.class);
    }

    @Override
    public IActionTypeCreate createActionTypeCreate() {
      return make("ActionTypeCreate", IActionTypeCreate.class);
    }

    @Override
    public IActionTypeDestroy createActionTypeDestroy() {
      return make("ActionTypeDestroy", IActionTypeDestroy.class);
    }

    @Override
    public IActionTypeSend createActionTypeSend() {
      return make("ActionTypeSend", IActionTypeSend.class);
    }
  }
}
