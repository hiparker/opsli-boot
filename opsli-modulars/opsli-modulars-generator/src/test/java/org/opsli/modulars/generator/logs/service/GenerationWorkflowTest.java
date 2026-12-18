package org.opsli.modulars.generator.logs.service;

import cn.hutool.crypto.digest.DigestUtil;
import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.table.web.GenTableRestController.InspectionRequest;
import org.opsli.plugins.generator.strategy.create.CodePreview;
import org.opsli.plugins.generator.strategy.create.CodePreview.Source;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenerationWorkflowTest {
    private static final String NOW = "20261218121212";
    private static final String OLD = "20261215121212";

    @Test void comparesExactPathsInPreviewOrderIgnoringOnlyLineEndingsAndGeneratedDate() {
        var file = new Source("a/Test.java", " * @date 2026-12-15 12:12:12\r\nclass A {}");
        var current = new Source(file.path(), " * @date 2026-12-18 12:12:12\nclass A {}");
        var preview = new CodePreview(NOW, "fp", List.of(current, new Source("b/Test.java", "x"),
                new Source("a/model.ts", "v2")));
        var compared = GenerationIndex.compare(preview, Map.of(
                DigestUtil.sha256Hex(file.path()), GenerationIndex.digest(file, OLD),
                DigestUtil.sha256Hex("a/model.ts"), DigestUtil.sha256Hex("v1")));
        assertThat(compared.changes()).containsExactly("SAME", "NEW", "CHANGED");
        assertThat(compared.fingerprint()).isEqualTo("fp");
        assertThat(compared.files()).isEqualTo(preview.files());
        assertThat(GenerationIndex.digest(current, OLD)).isNotEqualTo(GenerationIndex.digest(file, OLD));
        assertThat(GenerationIndex.digest(new Source("x.java", "2026-12-15 12:12:12"), OLD))
                .isNotEqualTo(GenerationIndex.digest(new Source("x.java", "2026-12-18 12:12:12"), NOW));
    }

    @Test void onlyExplicitSkipAllowsAnEmptySelectionAndStillChecksFingerprint() {
        var p = new CodePreview(NOW, "fp", List.of(new Source("x", "data")));
        assertThat(new GenerationBatch.Selection(NOW, "fp", "", true).resolve(p)).isEmpty();
        for (var invalid : List.of(new GenerationBatch.Selection(NOW, "fp", ""),
                new GenerationBatch.Selection(NOW, "stale", "", true),
                new GenerationBatch.Selection(NOW, "fp", "0", true)))
            assertThatThrownBy(() -> invalid.resolve(p)).isInstanceOf(ServiceException.class);
    }

    @Test void onlyExplicitArchiveRequestsMayWriteHistory() {
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        for (var payload : List.of("""
                {"ids":["1","2"]}
                """, """
                {"ids":["1","2"],"archive":null}
                """, """
                {"ids":["1","2"],"archive":false}
                """)) {
            var legacy = json.readValue(payload, InspectionRequest.class);
            legacy.validate();
            assertThat(legacy.archive()).isFalse();
        }
        var single = json.readValue("""
                {"ids":["1"],"archive":true}
                """, InspectionRequest.class);
        single.validate();
        assertThat(single.archive()).isTrue();
    }

    @Test void validatesInspectionBeforeReadingMetadata() {
        new InspectionRequest(List.of("1","2")).validate();
        for (var ids : List.of(List.of("1"), List.of("1","1"), List.of("1","2x"),
                Arrays.asList("1",null), Collections.nCopies(11,"1")))
            assertThatThrownBy(() -> new InspectionRequest(ids).validate()).isInstanceOf(ServiceException.class);
    }

    @Test void plansKeepTableOrderAndRejectDuplicateIdsAndModuleNames() {
        var a = new GenerationPlans.Item("19", "orders", "Orders", "订单", "订单");
        var b = new GenerationPlans.Item("12", "cars", "Cars", "车辆", "车辆");
        assertThat(config(a, b).validate().ids()).containsExactly("19","12");
        for (var invalid : List.of(a, new GenerationPlans.Item("22", "other", "orders", "订单", "订单")))
            assertThatThrownBy(() -> config(a, invalid).validate()).isInstanceOf(ServiceException.class);
    }

    private GenerationPlans.Config config(GenerationPlans.Item a, GenerationPlans.Item b) {
        return new GenerationPlans.Config("0","101","org.example","crm","作者",List.of(a,b));
    }
}
