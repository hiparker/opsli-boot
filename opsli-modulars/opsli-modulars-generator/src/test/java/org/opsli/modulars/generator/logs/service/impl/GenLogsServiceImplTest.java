package org.opsli.modulars.generator.logs.service.impl;

import org.junit.jupiter.api.Test;
import org.opsli.modulars.generator.table.entity.GenTable;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.msg.CoreMsg;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.exception.GeneratorException;
import org.opsli.plugins.generator.msg.GeneratorMsg;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GenLogsServiceImplTest {
    // 在持久化边界记录入参，不启动数据库或实际生成文件
    static class RecordingService extends GenLogsServiceImpl {
        GenLogsModel saved;

        @Override
        public GenLogsModel save(GenLogsModel model) {
            saved = model;
            return null;
        }

        @Override
        public GenLogsModel getByTableId(String tableId) {
            if (!"existing".equals(tableId)) return null;
            var latest = new GenLogsModel();
            latest.setId("42");
            return latest;
        }
    }

    private final RecordingService service = new RecordingService();

    @Test
    void skipsOnlyHiddenDatabaseMaintainedTimestamps() {
        var field = new GenTableColumnModel();
        field.setFieldName("ts");
        field.setFieldType("timestamp");
        field.setIzNotNull("1");
        assertThat(GenLogsServiceImpl.managedTimestamp(field, List.of())).isFalse();
        assertThat(GenLogsServiceImpl.managedTimestamp(field, List.of("ts"))).isTrue();
        field.setIzShowForm("1");
        assertThat(GenLogsServiceImpl.managedTimestamp(field, List.of("ts"))).isFalse();
        field.setIzShowForm("0");
        field.setValidateType("IS_NOT_NULL");
        assertThat(GenLogsServiceImpl.managedTimestamp(field, List.of("ts"))).isFalse();
    }
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void insertResetsClientVersionAndNormalizesModuleNames() {
        var model = new GenLogsModel();
        var tables = mock(IGenTableService.class);
        when(tables.findList(any())).thenReturn(List.of(new GenTable()));
        ReflectionTestUtils.setField(service, "iGenTableService", tables);
        model.setTableId("fresh");
        model.setVersion(5);
        model.setModuleName("Order");
        model.setSubModuleName("Detail");
        service.create(model, response);
        assertThat(service.saved.getVersion()).isNull();
        assertThat(service.saved.getModuleName()).isEqualTo("order");
        assertThat(service.saved.getSubModuleName()).isEqualTo("detail");
    }

    @Test
    void updatePreservesEvenTheInitialVersion() {
        var model = new GenLogsModel();
        model.setId("42");
        model.setTableId("existing");
        model.setVersion(0);
        service.create(model, response);
        assertThat(service.saved.getVersion()).isZero();
    }

    @Test
    void oldClientsCanOmitVersionOnUpdate() {
        var model = new GenLogsModel();
        model.setId("42");
        model.setTableId("existing");
        service.create(model, response);
        assertThat(service.saved.getVersion()).isNull();
        assertThat(service.saved.getId()).isEqualTo("42");
    }

    @Test
    void conflictStopsGenerationBeforeAnyDownloadHeadersOrBytes() {
        var conflicting = new RecordingService() {
            @Override
            public GenLogsModel save(GenLogsModel model) {
                assertThat(model.getVersion()).isEqualTo(3);
                throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
            }
        };
        var model = new GenLogsModel();
        model.setId("42");
        model.setTableId("existing");
        model.setVersion(3);
        var error = assertThrows(ServiceException.class, () -> conflicting.create(model, response));
        assertThat(error.getCode()).isEqualTo(10107);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void rejectsCrossTableIdAndConcurrentInitialInsertBeforeSaving() {
        var tables = mock(IGenTableService.class);
        when(tables.findList(any())).thenReturn(List.of(new GenTable()));
        ReflectionTestUtils.setField(service, "iGenTableService", tables);
        var model = new GenLogsModel();
        model.setTableId("existing");
        assertThrows(ServiceException.class, () -> service.createReviewed(model, "time", "hash", "0", response));
        model.setId("99");
        assertThrows(ServiceException.class, () -> service.create(model, response));
        assertThat(service.saved).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void rejectsMissingGenerationDetailsBeforeSaving() {
        var error = assertThrows(GeneratorException.class, () -> service.create(null, response));
        assertThat(error.getCode()).isEqualTo(GeneratorMsg.EXCEPTION_CREATE_NULL.getCode());
        assertThat(service.saved).isNull();
    }

    @Test
    void creatingAMenuRequiresAParent() {
        var error = assertThrows(GeneratorException.class, () -> service.createMenu("", "table"));
        assertThat(error.getCode()).isEqualTo(GeneratorMsg.EXCEPTION_CREATE_MENU_PARENT_NULL.getCode());
    }

    @Test
    void creatingAMenuRequiresGeneratedCode() {
        var error = assertThrows(GeneratorException.class, () -> service.createMenu("parent", "table"));
        assertThat(error.getCode()).isEqualTo(GeneratorMsg.EXCEPTION_CREATE_MENU_CODE_NULL.getCode());
    }
}
