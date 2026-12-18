package org.opsli.plugins.generator.strategy.create;

import org.junit.jupiter.api.Test;
import org.opsli.plugins.generator.exception.GeneratorException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CodePreviewTest {
    private final CodePreview.Source page = new CodePreview.Source("前端/src/index.tsx", "export default '页面'");
    private final CodePreview.Source model = new CodePreview.Source("后端/src/Car.java", "class Car {}");
    private final String stamp = LocalDateTime.now().format(CodePreview.FORMAT);
    private final CodePreview preview = CodePreview.from(stamp, List.of(model, page));

    @Test
    void stableOrderAndOnlySelectedFilesAreWritten() throws Exception {
        assertThat(CodePreview.from(stamp, List.of(page, model))).isEqualTo(preview);
        var response = new MockHttpServletResponse();
        var files = preview.select(preview.fingerprint(), "0");
        CodeBuilder.INSTANCE.download(stamp, files, response);
        try (var zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(zip.getNextEntry().getName()).isEqualTo("代码生成-" + stamp + "/" + page.path());
            assertThat(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo(page.content());
            assertThat(zip.getNextEntry()).isNull();
        }
    }

    @Test
    void downloadIsVisibleOnlyAfterCommit() throws Exception {
        var connection = mock(Connection.class);
        var response = new MockHttpServletResponse();
        transaction(connection).executeWithoutResult(status -> {
            CodeBuilder.INSTANCE.download(stamp, preview.files(), response);
            assertNoDownload(response);
        });
        verify(connection).commit();
        assertThat(response.getHeader("Content-Disposition")).contains("attachment");
        try (var zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(zip.getNextEntry().getName()).endsWith(page.path());
            assertThat(zip.getNextEntry().getName()).endsWith(model.path());
            assertThat(zip.getNextEntry()).isNull();
        }
    }

    @Test
    void rollbackDiscardsDownload() throws Exception {
        var connection = mock(Connection.class);
        var response = new MockHttpServletResponse();
        transaction(connection).executeWithoutResult(status -> {
            CodeBuilder.INSTANCE.download(stamp, preview.files(), response);
            status.setRollbackOnly();
        });
        verify(connection).rollback();
        assertNoDownload(response);
    }

    @Test
    void failedCommitDoesNotSendDownload() throws Exception {
        var connection = mock(Connection.class);
        doThrow(new SQLException("commit failed")).when(connection).commit();
        var tx = transaction(connection);
        var response = new MockHttpServletResponse();
        assertThrows(TransactionException.class, () -> tx.executeWithoutResult(status ->
                CodeBuilder.INSTANCE.download(stamp, preview.files(), response)));
        assertNoDownload(response);
    }

    private static TransactionTemplate transaction(Connection connection) throws SQLException {
        var source = mock(DataSource.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        return new TransactionTemplate(new DataSourceTransactionManager(source));
    }

    private static void assertNoDownload(MockHttpServletResponse response) {
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.isCommitted()).isFalse();
    }

    @Test
    void rejectsChangedFilesEvenWhenTheyAreNotSelected() {
        var changed = CodePreview.from(stamp, List.of(page, new CodePreview.Source(model.path(), "edited")));
        assertThat(assertThrows(GeneratorException.class, () -> changed.select(preview.fingerprint(), "0"))
                .getCode()).isEqualTo(50145);
        for (var selection : List.of("", "-1", "0,0", "0,", "2", "x", "1111111111111111")) {
            assertThrows(GeneratorException.class, () -> preview.select(preview.fingerprint(), selection));
        }
    }

    @Test
    void rejectsUnsafeOrDuplicatePathsAndExpiredTimes() {
        for (var path : List.of("/root", "dir/../data", "a//b", "a\\b", "C:/file", "a/./b")) {
            assertThrows(GeneratorException.class, () -> new CodePreview.Source(path, "text"));
        }
        assertThrows(GeneratorException.class, () -> CodePreview.from(stamp, List.of(page, page)));
        for (var time : List.of("not-a-date", "20250229120000",
                LocalDateTime.now().minusHours(1).format(CodePreview.FORMAT))) {
            assertThrows(GeneratorException.class, () -> CodePreview.renderTime(time));
        }
        assertThat(CodePreview.renderTime(stamp).format(CodePreview.FORMAT)).isEqualTo(stamp);
    }
}
