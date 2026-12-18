package org.opsli.modulars.generator.logs.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class GenLogsRestControllerTest {
    @Test
    void bindsInheritedIdAndInitialVersionButNotManualAuditFields() {
        var request = new MockHttpServletRequest();
        request.addParameter("id", "1234567890123456789");
        request.addParameter("tableId", "17");
        request.addParameter("createBy", "999");
        assertThat(GenLogsRestController.parameters(request).getVersion()).isNull();
        request.addParameter("version", "0");
        var model = GenLogsRestController.parameters(request);
        assertThat(model.getId()).isEqualTo("1234567890123456789");
        assertThat(model.getTableId()).isEqualTo("17");
        assertThat(model.getVersion()).isZero();
        assertThat(model.getCreateBy()).isNull();
    }
}
