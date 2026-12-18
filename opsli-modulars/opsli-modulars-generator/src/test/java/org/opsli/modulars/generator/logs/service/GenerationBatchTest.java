package org.opsli.modulars.generator.logs.service;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.plugins.generator.strategy.create.CodePreview;
import java.util.List;
import java.util.Collections;
import static org.assertj.core.api.Assertions.*;

class GenerationBatchTest {
    private GenerationBatch.Config config(String table, String sub) {
        return new GenerationBatch.Config(table, "123", 0, "0", "42", "org.example", "Fleet",
                sub, "Tester", "车辆", "车辆");
    }
    private final GenerationBatch.Config a = config("100", "Car");
    private final GenerationBatch.Config b = config("101", "OrderItem");

    @Test void rejectsInvalidRangesAndCollisions() {
        for (var list : List.of(List.of(a), Collections.nCopies(11, a), List.of(a,a),
                List.of(a,config("101","car")), List.of(a,config("100","other")),
                List.of(a,config("101","../file")), List.of(a,config("101","class")))) {
            assertThatThrownBy(() -> new GenerationBatch(list, null).models(false)).isInstanceOf(ServiceException.class);
        }
        assertThatThrownBy(() -> new GenerationBatch(List.of(a,b), List.of()).models(true))
                .isInstanceOf(ServiceException.class);
    }

    @Test void bindsOrderAndOptionsAndKeepsVersionZero() {
        var request = new GenerationBatch(List.of(a,b), null);
        var model = request.models(false).getFirst();
        assertThat(model.getVersion()).isZero();
        assertThat(model.getModuleName()).isEqualTo("fleet");
        assertThat(model.getSubModuleName()).isEqualTo("car");
        var rendered = new CodePreview("20261218121212", "source", List.of(new CodePreview.Source("a","b")));
        var preview = request.bind(0, rendered);
        assertThat(preview.select(preview.fingerprint(),"0")).isEqualTo(rendered.files());
        for (var changed : List.of(request.bind(1,rendered),
                new GenerationBatch(List.of(b,a), null).bind(0,rendered),
                new GenerationBatch(List.of(a,config("101","other")), null).bind(0,rendered))) {
            assertThatThrownBy(() -> changed.select(preview.fingerprint(),"0")).isInstanceOf(ServiceException.class);
        }
    }

    @Test void validatesSharedOptions() {
        for (String pkg : List.of("../","class","org.a/other","a".repeat(256)))
            assertThatThrownBy(() -> GenerationPresets.checkCommon(pkg, "sales","作者","1","0"))
                    .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> GenerationPresets.checkCommon("org.test", "sales","a*/","1","0"))
                .isInstanceOf(ServiceException.class);
    }
}
