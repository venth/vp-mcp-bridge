package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.ProjectManager;
import com.vp.plugin.model.IDependency;
import com.vp.plugin.model.IHasChildrenBaseModelElement;
import com.vp.plugin.model.IModelElement;
import com.vp.plugin.model.IProject;
import com.vp.plugin.model.IProjectTransaction;
import com.vp.plugin.model.ISimpleRelationship;
import com.vp.plugin.model.IStereotype;
import com.vp.plugin.model.property.IModelProperty;
import com.vp.plugin.model.property.ITransitFromProperty;
import com.vp.plugin.model.property.ITransitToProperty;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkRequest;
import io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpNotFoundException;
import io.github.venth.vpmcp.ports.VpValidationException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayTraceabilityTest {

  @Test
  void createsIdempotentlyAndDeletesTransitLinkWhilePreservingEndpoints() {
    FakeNode uc = new FakeNode("uc-1", "Checkout", "UseCase");
    FakeNode task = new FakeNode("task-1", "Process Payment", "BPTask");
    VpWriteApiGateway gateway = buildGateway(List.of(uc, task), new AtomicInteger(1));

    CreateTraceabilityLinkResultDto first =
        gateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest("uc-1", "task-1", "transit", null, null));
    assertThat(first.isCreated()).isTrue();
    assertThat(first.isAlreadyExists()).isFalse();
    assertThat(first.getKind()).isEqualTo("transit");
    assertThat(first.getSourceId()).isEqualTo("uc-1");
    assertThat(first.getTargetId()).isEqualTo("task-1");
    assertThat(first.getRelationshipId()).isNull();
    assertThat(uc.transitTo).containsExactly(task.proxy);
    assertThat(task.transitFrom).containsExactly(uc.proxy);

    // Second identical call is idempotent
    CreateTraceabilityLinkResultDto second =
        gateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest("uc-1", "task-1", "transit", null, null));
    assertThat(second.isCreated()).isFalse();
    assertThat(second.isAlreadyExists()).isTrue();
    assertThat(uc.transitTo).hasSize(1);
    assertThat(task.transitFrom).hasSize(1);

    // Delete removes only the link, never the endpoints
    DeleteTraceabilityLinkResultDto deleted =
        gateway.deleteTraceabilityLink(
            new DeleteTraceabilityLinkRequest("uc-1", "task-1", "transit", null));
    assertThat(deleted.isDeleted()).isTrue();
    assertThat(deleted.getKind()).isEqualTo("transit");
    assertThat(deleted.getRelationshipId()).isNull();
    assertThat(uc.transitTo).isEmpty();
    assertThat(task.transitFrom).isEmpty();
    assertThat(uc.deleted.get()).isFalse();
    assertThat(task.deleted.get()).isFalse();

    // Deleting again returns 404
    assertThatThrownBy(
            () ->
                gateway.deleteTraceabilityLink(
                    new DeleteTraceabilityLinkRequest("uc-1", "task-1", "transit", null)))
        .isInstanceOf(VpNotFoundException.class);
  }

  @Test
  void createsIdempotentlyAndDeletesTraceLinkAndDisambiguatesMultipleLinks() {
    FakeNode task = new FakeNode("task-1", "Process Payment", "BPTask");
    FakeNode cls = new FakeNode("cls-1", "PaymentService", "Class");
    VpWriteApiGateway gateway = buildGateway(List.of(task, cls), new AtomicInteger(1));

    CreateTraceabilityLinkResultDto first =
        gateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest(
                "task-1", "cls-1", "trace", "realizes", "Maps task to service"));
    assertThat(first.isCreated()).isTrue();
    assertThat(first.isAlreadyExists()).isFalse();
    assertThat(first.getRelationshipId()).isEqualTo("dep-1");
    assertThat(task.fromRels).hasSize(1);
    assertThat(task.fromRels.get(0).hasStereotype("trace")).isTrue();
    assertThat(task.fromRels.get(0).getName()).isEqualTo("realizes");

    // Identical name -> idempotent
    CreateTraceabilityLinkResultDto dup =
        gateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest("task-1", "cls-1", "trace", "realizes", null));
    assertThat(dup.isCreated()).isFalse();
    assertThat(dup.isAlreadyExists()).isTrue();
    assertThat(dup.getRelationshipId()).isEqualTo("dep-1");
    assertThat(task.fromRels).hasSize(1);

    // Different name -> creates second trace link
    CreateTraceabilityLinkResultDto second =
        gateway.createTraceabilityLink(
            new CreateTraceabilityLinkRequest("task-1", "cls-1", "trace", "verifies", null));
    assertThat(second.isCreated()).isTrue();
    assertThat(second.getRelationshipId()).isEqualTo("dep-2");
    assertThat(task.fromRels).hasSize(2);

    // Ambiguous delete without relationship_id -> 409 Conflict
    assertThatThrownBy(
            () ->
                gateway.deleteTraceabilityLink(
                    new DeleteTraceabilityLinkRequest("task-1", "cls-1", "trace", null)))
        .isInstanceOf(VpConflictException.class);

    // Disambiguated delete with relationship_id -> deletes exact link
    DeleteTraceabilityLinkResultDto del1 =
        gateway.deleteTraceabilityLink(
            new DeleteTraceabilityLinkRequest("task-1", "cls-1", "trace", "dep-1"));
    assertThat(del1.isDeleted()).isTrue();
    assertThat(del1.getRelationshipId()).isEqualTo("dep-1");
    assertThat(task.fromRels).hasSize(1);
    assertThat(task.deleted.get()).isFalse();
    assertThat(cls.deleted.get()).isFalse();

    // Now only 1 remains -> delete without relationship_id succeeds
    DeleteTraceabilityLinkResultDto del2 =
        gateway.deleteTraceabilityLink(
            new DeleteTraceabilityLinkRequest("task-1", "cls-1", "trace", null));
    assertThat(del2.isDeleted()).isTrue();
    assertThat(del2.getRelationshipId()).isEqualTo("dep-2");
    assertThat(task.fromRels).isEmpty();
  }

  @Test
  void rejectsInvalidInputsSelfLinksAndMissingEndpoints() {
    FakeNode a = new FakeNode("a", "A", "Class");
    FakeNode b = new FakeNode("b", "B", "Class");
    VpWriteApiGateway gateway = buildGateway(List.of(a, b), new AtomicInteger(1));

    // Self-link
    assertThatThrownBy(
            () ->
                gateway.createTraceabilityLink(
                    new CreateTraceabilityLinkRequest("a", "a", "transit", null, null)))
        .isInstanceOf(VpValidationException.class);

    // Name / documentation not allowed on transit
    assertThatThrownBy(
            () ->
                gateway.createTraceabilityLink(
                    new CreateTraceabilityLinkRequest("a", "b", "transit", "label", null)))
        .isInstanceOf(VpValidationException.class);
    assertThatThrownBy(
            () ->
                gateway.createTraceabilityLink(
                    new CreateTraceabilityLinkRequest("a", "b", "transit", null, "doc")))
        .isInstanceOf(VpValidationException.class);

    // relationship_id not allowed on transit delete
    assertThatThrownBy(
            () ->
                gateway.deleteTraceabilityLink(
                    new DeleteTraceabilityLinkRequest("a", "b", "transit", "dep-1")))
        .isInstanceOf(VpValidationException.class);

    // Missing endpoint -> 404
    assertThatThrownBy(
            () ->
                gateway.createTraceabilityLink(
                    new CreateTraceabilityLinkRequest("a", "missing", "trace", null, null)))
        .isInstanceOf(VpNotFoundException.class);
  }

  private static VpWriteApiGateway buildGateway(List<FakeNode> nodes, AtomicInteger depSeq) {
    Map<String, FakeNode> byId = new LinkedHashMap<>();
    for (FakeNode node : nodes) {
      byId.put(node.id, node);
    }

    IProjectTransaction tx =
        (IProjectTransaction)
            Proxy.newProxyInstance(
                VpWriteApiGatewayTraceabilityTest.class.getClassLoader(),
                new Class<?>[] {IProjectTransaction.class},
                (p, m, a) -> null);

    IProject project =
        (IProject)
            Proxy.newProxyInstance(
                VpWriteApiGatewayTraceabilityTest.class.getClassLoader(),
                new Class<?>[] {IProject.class},
                (p, m, a) -> {
                  switch (m.getName()) {
                    case "getModelElementById":
                      FakeNode found = byId.get(a[0]);
                      return found != null ? found.proxy : null;
                    case "startProjectTransaction":
                      return tx;
                    case "allLevelModelElementIterator":
                      List<IModelElement> list = new ArrayList<>();
                      for (FakeNode n : byId.values()) {
                        list.add(n.proxy);
                      }
                      return list.iterator();
                    default:
                      return defaultVal(m.getReturnType());
                  }
                });

    ProjectManager pm =
        (ProjectManager)
            Proxy.newProxyInstance(
                VpWriteApiGatewayTraceabilityTest.class.getClassLoader(),
                new Class<?>[] {ProjectManager.class},
                (p, m, a) ->
                    "getProject".equals(m.getName()) ? project : defaultVal(m.getReturnType()));

    VpWriteApiGateway.ModelElementFactory factory =
        (VpWriteApiGateway.ModelElementFactory)
            Proxy.newProxyInstance(
                VpWriteApiGatewayTraceabilityTest.class.getClassLoader(),
                new Class<?>[] {VpWriteApiGateway.ModelElementFactory.class},
                (p, m, a) -> {
                  if ("createDependency".equals(m.getName())) {
                    return new FakeDependency("dep-" + depSeq.getAndIncrement(), byId).proxy;
                  }
                  throw new UnsupportedOperationException(m.getName());
                });

    return new VpWriteApiGateway(
        new EdtExecutor(), () -> pm, () -> null, () -> factory, new TextSanitizer());
  }

  private static final class FakeDependency {
    final String id;
    final Map<String, FakeNode> byId;
    IModelElement from;
    IModelElement to;
    String name = "";
    String documentation = "";
    final List<String> stereotypes = new ArrayList<>();
    final IDependency proxy;

    FakeDependency(String id, Map<String, FakeNode> byId) {
      this.id = id;
      this.byId = byId;
      this.proxy =
          (IDependency)
              Proxy.newProxyInstance(
                  VpWriteApiGatewayTraceabilityTest.class.getClassLoader(),
                  new Class<?>[] {IDependency.class},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getModelType":
                        return "Dependency";
                      case "setFrom":
                        this.from = (IModelElement) a[0];
                        FakeNode fromNode = byId.get(this.from.getId());
                        if (fromNode != null && !fromNode.fromRels.contains(p)) {
                          fromNode.fromRels.add((IDependency) p);
                        }
                        return null;
                      case "setTo":
                        this.to = (IModelElement) a[0];
                        FakeNode toNode = byId.get(this.to.getId());
                        if (toNode != null && !toNode.toRels.contains(p)) {
                          toNode.toRels.add((IDependency) p);
                        }
                        return null;
                      case "getFrom":
                        return this.from;
                      case "getTo":
                        return this.to;
                      case "setName":
                        this.name = (String) a[0];
                        return null;
                      case "getName":
                        return this.name;
                      case "setDocumentation":
                        this.documentation = (String) a[0];
                        return null;
                      case "getDocumentation":
                        return this.documentation;
                      case "setHTMLDocumentation":
                        return null;
                      case "addStereotype":
                        if (a[0] instanceof String && !stereotypes.contains(a[0])) {
                          stereotypes.add((String) a[0]);
                        }
                        return null;
                      case "hasStereotype":
                        return stereotypes.contains(a[0]);
                      case "toStereotypeModelArray":
                        IStereotype[] arr = new IStereotype[stereotypes.size()];
                        for (int i = 0; i < stereotypes.size(); i++) {
                          String st = stereotypes.get(i);
                          arr[i] =
                              (IStereotype)
                                  Proxy.newProxyInstance(
                                      VpWriteApiGatewayTraceabilityTest.class.getClassLoader(),
                                      new Class<?>[] {IStereotype.class},
                                      (sp, sm, sa) ->
                                          "getName".equals(sm.getName())
                                              ? st
                                              : defaultVal(sm.getReturnType()));
                        }
                        return arr;
                      case "delete":
                        if (this.from != null) {
                          FakeNode fn = byId.get(this.from.getId());
                          if (fn != null) {
                            fn.fromRels.remove(p);
                          }
                        }
                        if (this.to != null) {
                          FakeNode tn = byId.get(this.to.getId());
                          if (tn != null) {
                            tn.toRels.remove(p);
                          }
                        }
                        return null;
                      case "equals":
                        return p == a[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        return defaultVal(m.getReturnType());
                    }
                  });
    }
  }

  private static final class FakeNode {
    final String id;
    final String name;
    final String modelType;
    final List<IModelElement> transitFrom = new ArrayList<>();
    final List<IModelElement> transitTo = new ArrayList<>();
    final List<ISimpleRelationship> fromRels = new ArrayList<>();
    final List<ISimpleRelationship> toRels = new ArrayList<>();
    final AtomicBoolean deleted = new AtomicBoolean(false);
    final Map<String, IModelProperty> props = new HashMap<>();
    final IHasChildrenBaseModelElement proxy;

    FakeNode(String id, String name, String modelType) {
      this.id = id;
      this.name = name;
      this.modelType = modelType;
      this.proxy =
          (IHasChildrenBaseModelElement)
              Proxy.newProxyInstance(
                  VpWriteApiGatewayTraceabilityTest.class.getClassLoader(),
                  new Class<?>[] {IHasChildrenBaseModelElement.class},
                  (p, m, a) -> {
                    switch (m.getName()) {
                      case "getId":
                        return this.id;
                      case "getName":
                        return this.name;
                      case "getModelType":
                        return this.modelType;
                      case "getModelPropertyByName":
                        return props.get(a[0]);
                      case "toFromRelationshipArray":
                        return fromRels.toArray(new ISimpleRelationship[0]);
                      case "toToRelationshipArray":
                        return toRels.toArray(new ISimpleRelationship[0]);
                      case "delete":
                        deleted.set(true);
                        return null;
                      case "equals":
                        return p == a[0];
                      case "hashCode":
                        return System.identityHashCode(p);
                      default:
                        return defaultVal(m.getReturnType());
                    }
                  });
      this.props.put("transitFrom", new TestTransitFromProperty(this.proxy, transitFrom));
      this.props.put("transitTo", new TestTransitToProperty(this.proxy, transitTo));
    }
  }

  private static final class TestTransitFromProperty extends ITransitFromProperty {
    private final List<IModelElement> items;

    TestTransitFromProperty(IModelElement owner, List<IModelElement> items) {
      super("transitFrom", owner);
      this.items = items;
    }

    @Override
    public void addValue(IModelElement value) {
      if (!items.contains(value)) {
        items.add(value);
      }
    }

    @Override
    public void addValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public void addValue(com.vp.plugin.diagram.IDiagramUIModel value) {}

    @Override
    public void removeValue(IModelElement value) {
      items.remove(value);
    }

    @Override
    public void removeValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public void removeValue(com.vp.plugin.diagram.IDiagramUIModel value) {}

    @Override
    public void clearValues() {
      items.clear();
    }

    @Override
    public IModelElement[] getValueAsModelArray() {
      return items.toArray(new IModelElement[0]);
    }

    @Override
    public Iterator<?> getValueAsIterator() {
      return items.iterator();
    }

    @Override
    public com.vp.plugin.model.property.IModelElementAndShape[]
        getValueAsModelElementAndShapeArray() {
      return new com.vp.plugin.model.property.IModelElementAndShape[0];
    }

    @Override
    public Iterator<?> getValueAsModelElementAndShapeIterator() {
      return List.of().iterator();
    }

    @Override
    public Object getValue() {
      return getValueAsModelArray();
    }

    @Override
    public boolean isAllowModify() {
      return true;
    }
  }

  private static final class TestTransitToProperty extends ITransitToProperty {
    private final List<IModelElement> items;

    TestTransitToProperty(IModelElement owner, List<IModelElement> items) {
      super("transitTo", owner);
      this.items = items;
    }

    @Override
    public void addValue(IModelElement value) {
      if (!items.contains(value)) {
        items.add(value);
      }
    }

    @Override
    public void addValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public void removeValue(IModelElement value) {
      items.remove(value);
    }

    @Override
    public void removeValue(com.vp.plugin.diagram.IDiagramElement value) {}

    @Override
    public IModelElement[] getValueAsModelArray() {
      return items.toArray(new IModelElement[0]);
    }

    @Override
    public Iterator<?> getValueAsIterator() {
      return items.iterator();
    }

    @Override
    public com.vp.plugin.model.property.IModelElementAndShape[]
        getValueAsModelElementAndShapeArray() {
      return new com.vp.plugin.model.property.IModelElementAndShape[0];
    }

    @Override
    public Iterator<?> getValueAsModelElementAndShapeIterator() {
      return List.of().iterator();
    }

    @Override
    public Object getValue() {
      return getValueAsModelArray();
    }

    @Override
    public boolean isAllowModify() {
      return true;
    }
  }

  private static Object defaultVal(Class<?> type) {
    if (type == boolean.class) {
      return false;
    }
    if (type == int.class) {
      return 0;
    }
    return null;
  }
}
