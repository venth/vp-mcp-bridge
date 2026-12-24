package io.github.venth.vpmcp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vp.plugin.ProjectManager;
import com.vp.plugin.model.IProject;
import io.github.venth.vpmcp.domain.ProjectSaveResultDto;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.sanitizer.TextSanitizer;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class VpWriteApiGatewayProjectSaveTest {

  private final EdtExecutor directEdt = new EdtExecutor();

  @Test
  void saveProjectSavesInPlaceAndReportsDirtyTransition() {
    AtomicBoolean dirty = new AtomicBoolean(true);
    AtomicBoolean saveCalled = new AtomicBoolean(false);
    IProject project = stubProject("ShopModel", new File("shop.vpp"), dirty);
    ProjectManager pm =
        stubProjectManager(
            project,
            () -> {
              saveCalled.set(true);
              dirty.set(false);
              return true;
            });

    VpWriteApiGateway gateway =
        new VpWriteApiGateway(directEdt, () -> pm, () -> null, () -> null, new TextSanitizer());

    ProjectSaveResultDto res = gateway.saveProject();

    assertThat(saveCalled.get()).isTrue();
    assertThat(res.isSaved()).isTrue();
    assertThat(res.isWasDirty()).isTrue();
    assertThat(res.isDirty()).isFalse();
    assertThat(res.getProjectName()).isEqualTo("ShopModel");
  }

  @Test
  void saveProjectRejectsProjectWithoutBackingFileWithoutCallingSaveProject() {
    AtomicBoolean dirty = new AtomicBoolean(true);
    AtomicBoolean saveCalled = new AtomicBoolean(false);
    IProject project = stubProject("Unsaved", null, dirty);
    ProjectManager pm =
        stubProjectManager(
            project,
            () -> {
              saveCalled.set(true);
              return true;
            });

    VpWriteApiGateway gateway =
        new VpWriteApiGateway(directEdt, () -> pm, () -> null, () -> null, new TextSanitizer());

    assertThatThrownBy(gateway::saveProject)
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("backing .vpp file");
    assertThat(saveCalled.get()).isFalse();
  }

  @Test
  void saveProjectRejectsWhenNoActiveProjectIsOpen() {
    ProjectManager pm = stubProjectManager(null, () -> true);
    VpWriteApiGateway gateway =
        new VpWriteApiGateway(directEdt, () -> pm, () -> null, () -> null, new TextSanitizer());

    assertThatThrownBy(gateway::saveProject)
        .isInstanceOf(VpConflictException.class)
        .hasMessageContaining("No active Visual Paradigm project");
  }

  private static IProject stubProject(String name, File projectFile, AtomicBoolean dirty) {
    return (IProject)
        Proxy.newProxyInstance(
            IProject.class.getClassLoader(),
            new Class<?>[] {IProject.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getName":
                  return name;
                case "getProjectFile":
                  return projectFile;
                case "isModified":
                  return dirty.get();
                default:
                  return null;
              }
            });
  }

  private static ProjectManager stubProjectManager(
      IProject project, java.util.function.BooleanSupplier saveAction) {
    return (ProjectManager)
        Proxy.newProxyInstance(
            ProjectManager.class.getClassLoader(),
            new Class<?>[] {ProjectManager.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getProject":
                  return project;
                case "saveProject":
                  return saveAction.getAsBoolean();
                default:
                  return null;
              }
            });
  }
}
