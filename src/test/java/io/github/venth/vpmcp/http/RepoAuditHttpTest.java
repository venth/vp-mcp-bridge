package io.github.venth.vpmcp.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.venth.vpmcp.domain.AddDiagramNodeRequest;
import io.github.venth.vpmcp.domain.CreateElementRequest;
import io.github.venth.vpmcp.domain.CreateRelationshipRequest;
import io.github.venth.vpmcp.domain.CreatedRelationshipDto;
import io.github.venth.vpmcp.domain.DiagramElementRemovalDto;
import io.github.venth.vpmcp.domain.DiagramGraph;
import io.github.venth.vpmcp.domain.DiagramSummary;
import io.github.venth.vpmcp.domain.DuplicateElementRefDto;
import io.github.venth.vpmcp.domain.DuplicateGroupDto;
import io.github.venth.vpmcp.domain.ElementDeletionDto;
import io.github.venth.vpmcp.domain.ElementDetailsDto;
import io.github.venth.vpmcp.domain.ElementSearchResultDto;
import io.github.venth.vpmcp.domain.HealthStatus;
import io.github.venth.vpmcp.domain.ModelTreeDto;
import io.github.venth.vpmcp.domain.ModelTreeNodeDto;
import io.github.venth.vpmcp.domain.NodeDto;
import io.github.venth.vpmcp.domain.OrphanAuditResultDto;
import io.github.venth.vpmcp.domain.OrphanElementDto;
import io.github.venth.vpmcp.domain.PackageListDto;
import io.github.venth.vpmcp.domain.PackageNodeDto;
import io.github.venth.vpmcp.domain.ProjectInfoDto;
import io.github.venth.vpmcp.domain.ProjectSaveResultDto;
import io.github.venth.vpmcp.domain.UpdateElementRequest;
import io.github.venth.vpmcp.ports.VpConflictException;
import io.github.venth.vpmcp.ports.VpGateway;
import io.github.venth.vpmcp.ports.VpWriteGateway;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RepoAuditHttpTest {

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void projectInfoPackagesModelTreeOrphansAndSaveEndpointsReturnSnakeCaseJson() throws Exception {
    AtomicReference<String> capturedOrphanScope = new AtomicReference<>();
    AtomicReference<Boolean> capturedOffDiagramOnly = new AtomicReference<>();

    VpGateway readGateway =
        new StubReadGateway() {
          @Override
          public ProjectInfoDto getProjectInfo() {
            return new ProjectInfoDto(
                "Sample",
                true,
                "sample.vpp",
                true,
                3,
                Map.of("ClassDiagram", 2, "BusinessProcessDiagram", 1),
                42,
                "Visual Paradigm");
          }

          @Override
          public PackageListDto listPackages(String rootElementId, int maxDepth) {
            return new PackageListDto(
                rootElementId,
                maxDepth,
                false,
                List.of(
                    new PackageNodeDto("pkg-1", "Core", "Package", null, 5, 0, false, List.of())));
          }

          @Override
          public ModelTreeDto getModelTree(
              String rootElementId,
              int maxDepth,
              List<String> types,
              boolean offDiagramOnly,
              int maxNodes) {
            capturedOffDiagramOnly.set(offDiagramOnly);
            return new ModelTreeDto(
                rootElementId,
                maxDepth,
                maxNodes,
                1,
                false,
                List.of(
                    new ModelTreeNodeDto(
                        "cls-1", "OrphanClass", "Class", "pkg-1", 0, 0, false, true, List.of())));
          }

          @Override
          public OrphanAuditResultDto findOrphanElements(
              String rootElementId,
              List<String> types,
              boolean includeDuplicates,
              String duplicateScope) {
            capturedOrphanScope.set(duplicateScope);
            return new OrphanAuditResultDto(
                10,
                1,
                List.of(
                    new OrphanElementDto("cls-1", "OrphanClass", "Class", "pkg-1", "Core", "Core")),
                includeDuplicates
                    ? List.of(
                        new DuplicateGroupDto(
                            "Order",
                            "Class",
                            "Core",
                            List.of(
                                new DuplicateElementRefDto(
                                    "c-1", "Order", "Class", "pkg-1", "Core", 1),
                                new DuplicateElementRefDto(
                                    "c-2", "Order", "Class", "pkg-1", "Core", 0))))
                    : null);
          }
        };

    VpWriteGateway writeGateway =
        new StubWriteGateway() {
          @Override
          public ProjectSaveResultDto saveProject() {
            return new ProjectSaveResultDto(true, true, false, "Sample");
          }
        };

    try (LoopbackHttpServer server = new LoopbackHttpServer(readGateway, writeGateway, 0)) {
      server.start();
      String base = "http://127.0.0.1:" + server.getPort();

      HttpResponse<String> projectRes = get(base + "/project");
      assertThat(projectRes.statusCode()).isEqualTo(200);
      JsonObject proj = JsonParser.parseString(projectRes.body()).getAsJsonObject();
      assertThat(proj.get("project_name").getAsString()).isEqualTo("Sample");
      assertThat(proj.get("has_project_file").getAsBoolean()).isTrue();
      assertThat(proj.get("project_file_name").getAsString()).isEqualTo("sample.vpp");
      assertThat(proj.get("dirty").getAsBoolean()).isTrue();
      assertThat(proj.get("diagram_count").getAsInt()).isEqualTo(3);
      assertThat(proj.get("model_element_count").getAsInt()).isEqualTo(42);
      assertThat(proj.get("vp_edition").getAsString()).isEqualTo("Visual Paradigm");

      HttpResponse<String> pkgsRes = get(base + "/packages?maxDepth=4");
      assertThat(pkgsRes.statusCode()).isEqualTo(200);
      JsonObject pkgs = JsonParser.parseString(pkgsRes.body()).getAsJsonObject();
      assertThat(pkgs.get("max_depth").getAsInt()).isEqualTo(4);
      assertThat(pkgs.getAsJsonArray("packages")).hasSize(1);

      HttpResponse<String> treeRes =
          get(
              base
                  + "/model-tree?maxDepth=5&types=Class,Interface&offDiagramOnly=true&maxNodes=100");
      assertThat(treeRes.statusCode()).isEqualTo(200);
      assertThat(capturedOffDiagramOnly.get()).isTrue();
      JsonObject tree = JsonParser.parseString(treeRes.body()).getAsJsonObject();
      assertThat(tree.get("returned_nodes").getAsInt()).isEqualTo(1);
      assertThat(tree.get("max_nodes").getAsInt()).isEqualTo(100);

      HttpResponse<String> orphansRes =
          get(base + "/orphans?includeDuplicates=true&duplicateScope=global");
      assertThat(orphansRes.statusCode()).isEqualTo(200);
      assertThat(capturedOrphanScope.get()).isEqualTo("global");
      JsonObject orphans = JsonParser.parseString(orphansRes.body()).getAsJsonObject();
      assertThat(orphans.get("scanned_count").getAsInt()).isEqualTo(10);
      assertThat(orphans.get("orphan_count").getAsInt()).isEqualTo(1);
      assertThat(orphans.getAsJsonArray("duplicate_groups")).hasSize(1);

      HttpResponse<String> saveRes = post(base + "/project/save");
      assertThat(saveRes.statusCode()).isEqualTo(200);
      JsonObject save = JsonParser.parseString(saveRes.body()).getAsJsonObject();
      assertThat(save.get("saved").getAsBoolean()).isTrue();
      assertThat(save.get("was_dirty").getAsBoolean()).isTrue();
      assertThat(save.get("dirty").getAsBoolean()).isFalse();
      assertThat(save.get("project_name").getAsString()).isEqualTo("Sample");

      // Invalid bounds return 400
      assertThat(get(base + "/packages?maxDepth=25").statusCode()).isEqualTo(400);
      assertThat(get(base + "/model-tree?maxDepth=15").statusCode()).isEqualTo(400);
      assertThat(get(base + "/model-tree?maxNodes=5000").statusCode()).isEqualTo(400);
    }
  }

  @Test
  void saveProjectReturns404WhenWriteGatewayDisabledAnd409OnConflict() throws Exception {
    try (LoopbackHttpServer readOnlyServer = new LoopbackHttpServer(new StubReadGateway(), 0)) {
      readOnlyServer.start();
      HttpResponse<String> res =
          post("http://127.0.0.1:" + readOnlyServer.getPort() + "/project/save");
      assertThat(res.statusCode()).isEqualTo(404);
    }

    VpWriteGateway conflictWrite =
        new StubWriteGateway() {
          @Override
          public ProjectSaveResultDto saveProject() {
            throw new VpConflictException("No backing .vpp file");
          }
        };
    try (LoopbackHttpServer server =
        new LoopbackHttpServer(new StubReadGateway(), conflictWrite, 0)) {
      server.start();
      HttpResponse<String> res = post("http://127.0.0.1:" + server.getPort() + "/project/save");
      assertThat(res.statusCode()).isEqualTo(409);
    }
  }

  private HttpResponse<String> get(String url) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(url)).GET().build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String url) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(url)).POST(HttpRequest.BodyPublishers.noBody()).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static class StubReadGateway implements VpGateway {
    @Override
    public HealthStatus getHealth() {
      return new HealthStatus("ok", true, "Test");
    }

    @Override
    public List<DiagramSummary> listDiagrams() {
      return List.of();
    }

    @Override
    public Optional<DiagramGraph> getDiagram(
        String diagramId, boolean includeBounds, boolean includeDocs) {
      return Optional.empty();
    }

    @Override
    public Optional<DiagramGraph> getActiveDiagram(boolean includeBounds, boolean includeDocs) {
      return Optional.empty();
    }

    @Override
    public Optional<ElementDetailsDto> getElement(
        String elementId,
        boolean includeChildren,
        boolean includeRelationships,
        boolean includeDiagrams,
        boolean includeTaggedValues,
        boolean includeScenarios) {
      return Optional.empty();
    }

    @Override
    public ElementSearchResultDto searchElements(
        String query, String modelType, String stereotype, int limit, int offset) {
      return new ElementSearchResultDto(List.of(), 0, offset, limit, false);
    }
  }

  private static class StubWriteGateway implements VpWriteGateway {
    @Override
    public ElementDetailsDto updateElement(String elementId, UpdateElementRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public ElementDetailsDto createElement(CreateElementRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public NodeDto addDiagramNode(String diagramId, AddDiagramNodeRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public CreatedRelationshipDto createRelationship(CreateRelationshipRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public DiagramElementRemovalDto removeDiagramElement(
        String diagramId, String diagramElementId) {
      throw new UnsupportedOperationException();
    }

    @Override
    public ElementDeletionDto deleteElement(String elementId, boolean confirm) {
      throw new UnsupportedOperationException();
    }
  }
}
