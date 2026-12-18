package org.opsli.modulars.generator.logs.service;

import org.junit.jupiter.api.Test;
import org.opsli.plugins.generator.strategy.create.CodePreview;

import java.io.UncheckedIOException;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class GenerationHistoryTest {
    @Test
    void exactFilesAndRelationSurviveArchiveRoundTrip() {
        var options = new GenerationHistory.Options("0", "2050101000000000100", "org.example", "sales",
                "orders", "订单", "订单", "Test", "998877665544332211", "order_id");
        var file = new CodePreview.Source("前端/src/index.tsx", "const text = '含中文与特殊字符 <>&'\r\n");
        var snapshot = new GenerationHistory.Snapshot(options, "20261217121212", List.of(file));
        assertThat(GenerationHistory.decode(GenerationHistory.encode(snapshot))).isEqualTo(snapshot);
        assertThatThrownBy(() -> GenerationHistory.decode(new byte[0])).isInstanceOf(UncheckedIOException.class);
    }
}
