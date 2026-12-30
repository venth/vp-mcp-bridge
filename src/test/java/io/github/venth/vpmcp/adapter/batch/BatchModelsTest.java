package io.github.venth.vpmcp.adapter.batch;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.venth.vpmcp.domain.VpUnsupportedFeatureException;
import io.github.venth.vpmcp.ports.VpBatchExecutionException;
import java.util.List;
import org.junit.jupiter.api.Test;

class BatchModelsTest {

  @Test
  void phase2ErrorShouldMapVpUnsupportedFeatureExceptionTo422PreservingMessage() {
    VpUnsupportedFeatureException cause =
        new VpUnsupportedFeatureException("BusinessProcessDiagram is not supported.");

    VpBatchExecutionException batchEx =
        BatchModels.phase2Error(1, "create_diagram", cause, true, List.of());

    assertThat(batchEx.getHttpStatus()).isEqualTo(422);
    assertThat(batchEx.getReasonPhrase()).isEqualTo("Unprocessable Entity");
    assertThat(batchEx.getErrorResponse().getStatus()).isEqualTo(422);
    assertThat(batchEx.getErrorResponse().getCode()).isEqualTo("unprocessable_entity");
    assertThat(batchEx.getErrorResponse().getMessage())
        .isEqualTo("BusinessProcessDiagram is not supported.");
    assertThat(batchEx.getErrorResponse().getFailedStepIndex()).isEqualTo(1);
    assertThat(batchEx.getErrorResponse().getOp()).isEqualTo("create_diagram");
    assertThat(batchEx.getErrorResponse().isRolledBack()).isTrue();
  }
}
