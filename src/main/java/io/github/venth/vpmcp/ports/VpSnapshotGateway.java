package io.github.venth.vpmcp.ports;

import io.github.venth.vpmcp.domain.snapshot.SnapshotWireDto;
import java.util.Optional;

public interface VpSnapshotGateway {

  SnapshotWireDto exportProjectSnapshot(boolean includeDocs, boolean includeTaggedValues);

  Optional<SnapshotWireDto> exportDiagramSnapshot(
      String diagramId, boolean includeDocs, boolean includeTaggedValues);
}
