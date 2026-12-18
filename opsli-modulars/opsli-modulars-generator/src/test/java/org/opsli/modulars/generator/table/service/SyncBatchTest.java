package org.opsli.modulars.generator.table.service;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.table.service.SyncBatch.Target;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.plugins.generator.SyncPreview;
import org.opsli.plugins.generator.database.mysql.MySqlSyncBuilder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SyncBatchTest {
    private final MySqlSyncBuilder mysql = mock(MySqlSyncBuilder.class);
    private final String fp = "1".repeat(64);
    private final Target first = new Target("1", "cars", fp);
    private final Target second = new Target("2", "parts", fp);
    private final Target third = new Target("3", "repairs", fp);
    private final GenTableAndColumnModel cars = model(first), parts = model(second), repairs = model(third);
    private final SyncBatch batch = new SyncBatch(mysql, Map.of("1", cars, "2", parts, "3", repairs)::get);

    private GenTableAndColumnModel model(Target target) {
        var table = new GenTableAndColumnModel();
        table.setId(target.id());
        table.setTableName(target.tableName());
        return table;
    }

    @Test void rejectsAmbiguousAndUnconfirmedTargets() {
        assertThrows(ServiceException.class, () -> batch.preview(null));
        assertThrows(ServiceException.class, () -> batch.execute(List.of(first)));
        assertThrows(ServiceException.class, () -> batch.preview(List.of(first, first)));
        assertThrows(ServiceException.class, () -> batch.preview(List.of(first, new Target("2", "CARS", fp))));
        assertThrows(ServiceException.class, () -> batch.export(List.of(new Target("1", "cars", null))));
        assertThrows(ServiceException.class, () -> batch.execute(List.of(first, new Target("2", "parts", "bad"))));
        assertThrows(ServiceException.class, () -> batch.preview(java.util.Collections.nCopies(11, first)));
        verifyNoInteractions(mysql);
    }

    @Test void previewExplainsBlockedTablesAndDoesNotExecute() {
        when(mysql.preview(cars)).thenReturn(new SyncPreview("cars", "unchanged", List.of(), fp));
        when(mysql.preview(parts)).thenThrow(new ServiceException(50104, "检测到删除"));
        repairs.setTableName("new_repairs");
        var rows = batch.preview(List.of(first, second, third));
        assertEquals("unchanged", rows.getFirst().plan().operation());
        assertEquals("检测到删除", rows.get(1).error());
        assertTrue(rows.getLast().error().contains("表名"));
        verify(mysql, never()).execute(any(), any());
    }

    @Test void staleLastTargetPreventsAllWritesAndScriptDownload() {
        when(mysql.script(cars, fp)).thenReturn("CREATE TABLE `cars` (`id` int)");
        when(mysql.script(parts, fp)).thenThrow(new ServiceException(50103, "过期"));
        assertThrows(ServiceException.class, () -> batch.execute(List.of(first, second)));
        assertThrows(ServiceException.class, () -> batch.export(List.of(first, second)));
        verify(mysql, never()).execute(any(), any());
    }

    @Test void exportUsesVerifiedSqlOnlyAndDoesNotUpdateFlags() {
        when(mysql.script(cars, fp)).thenReturn("ALTER TABLE `cars` ADD COLUMN `note` int NULL");
        when(mysql.script(parts, fp)).thenReturn("");
        assertTrue(batch.export(List.of(first, second)).endsWith("int NULL;\n-- parts 结构一致，无 DDL\n"));
        assertTrue(batch.export(List.of(first)).endsWith("int NULL;\n"));
        verify(mysql, never()).execute(any(), any());
    }

    @Test void stopsOnFirstFailureAndNeverReportsRollback() {
        doThrow(new ServiceException(50103, "过期")).when(mysql).execute(parts, fp);
        var results = batch.execute(List.of(first, second, third));
        assertEquals(List.of("success", "failed", "skipped"), results.stream().map(SyncBatch.Result::status).toList());
        verify(mysql).execute(cars, fp);
        verify(mysql, never()).execute(repairs, fp);
    }
}
