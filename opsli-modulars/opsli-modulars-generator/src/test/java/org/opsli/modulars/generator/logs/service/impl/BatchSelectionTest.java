package org.opsli.modulars.generator.logs.service.impl;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.logs.entity.GenLogs;
import org.opsli.modulars.generator.logs.service.BatchSelection;
import org.opsli.modulars.generator.logs.service.BatchSelection.Table;
import org.opsli.modulars.generator.table.entity.GenTable;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BatchSelectionTest {
    private final Table a = new Table("1234567890123456789", "sales", "0");
    private final Table b = new Table("23", "product", "0");
    private final BatchSelection selection = new BatchSelection(List.of(a, b));
    private final IGenTableService tables = mock(IGenTableService.class);
    private final GenLogsServiceImpl service = spy(new GenLogsServiceImpl());

    BatchSelectionTest() {
        ReflectionTestUtils.setField(service, "iGenTableService", tables);
    }

    private GenTable row(Table item) {
        var table = new GenTable();
        table.setId(item.id());
        table.setTableName(item.tableName());
        table.setTableType(item.tableType());
        table.setComments("当前描述");
        return table;
    }

    @Test void preservesOrderAndInitialVersionWithTwoQueries() {
        when(tables.findList(any())).thenReturn(List.of(row(b), row(a)));
        var latest = new GenLogs();
        latest.setTableId(b.id());
        latest.setId("51");
        latest.setVersion(0);
        var older = new GenLogs();
        older.setTableId(b.id());
        older.setId("50");
        doReturn(List.of(latest, older)).when(service).findList(any());
        var result = service.batchDefaults(selection);
        assertThat(result).extracting(BatchSelection.Defaults::tableId).containsExactly(a.id(), b.id());
        assertThat(result.getFirst().last()).isNull();
        assertThat(result.getFirst().comments()).isEqualTo("当前描述");
        assertThat(result.getLast().last().getId()).isEqualTo("51");
        assertThat(result.getLast().last().getVersion()).isZero();
        verify(tables).findList(any());
        verify(service).findList(any());
    }

    @Test void rejectsStaleOrMissingTablesBeforeReadingLogs() {
        for (var rows : List.of(List.of(row(a)), List.of(row(a), row(new Table(b.id(), "renamed", "0"))),
                List.of(row(a), row(new Table(b.id(), b.tableName(), "1"))))) {
            when(tables.findList(any())).thenReturn(rows);
            assertThatThrownBy(() -> service.batchDefaults(selection))
                    .isInstanceOf(ServiceException.class).hasMessageContaining("第 2 张表");
        }
        verify(service, never()).findList(any());
    }

    @Test void rejectsInvalidSelectionsBeforeReadingTables() {
        for (var request : List.of(new BatchSelection(null), new BatchSelection(List.of(a)),
                new BatchSelection(List.of(a, a)), new BatchSelection(Collections.nCopies(11, a)),
                new BatchSelection(List.of(a, new Table("23", "product", "1"))),
                new BatchSelection(List.of(a, new Table("23x", "product", "0"))))) {
            assertThatThrownBy(() -> service.batchDefaults(request)).isInstanceOf(ServiceException.class);
        }
        verifyNoInteractions(tables);
    }
}
