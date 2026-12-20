package org.opsli.plugins.generator.database.mysql;

import org.junit.jupiter.api.Test;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.plugins.generator.database.mysql.MySqlSyncBuilder.Column;
import org.opsli.plugins.generator.exception.GeneratorException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MySqlSyncBuilderTest {
    private final Column id = new Column("id", "bigint", null, 19, 0, true, true);
    private final Column note = new Column("note", "varchar", 30L, null, null, false, false);

    private GenTableAndColumnModel sample() {
        var table = new GenTableAndColumnModel();
        table.setTableName("orders");
        var pk = new GenTableColumnModel();
        pk.setFieldName("id");
        pk.setFieldType("bigint");
        pk.setIzPk("1");
        var text = new GenTableColumnModel();
        text.setFieldName("note");
        text.setFieldType("varchar");
        text.setFieldLength(30);
        text.setFieldComments("Bob's note");
        table.setColumnList(List.of(pk, text));
        return table;
    }

    @Test void createsOnlyWhenAbsentAndEscapesComments() {
        var plan = MySqlSyncBuilder.build(sample(), List.of());
        assertEquals("create", plan.preview().operation());
        assertTrue(plan.sql().startsWith("CREATE TABLE `orders` (`id` bigint PRIMARY KEY"));
        assertTrue(plan.sql().contains("COMMENT 'Bob''s note'"));
    }

    @Test void onlyAddsMissingNullableColumnsAndRepeatingIsANoop() {
        var plan = MySqlSyncBuilder.build(sample(), List.of(id));
        assertEquals("ALTER TABLE `orders` ADD COLUMN `note` varchar(30) NULL COMMENT 'Bob''s note'", plan.sql());
        var again = MySqlSyncBuilder.build(sample(), List.of(id, note));
        assertEquals("", again.sql());
        assertEquals("unchanged", again.preview().operation());
        assertNotEquals(plan.preview().fingerprint(), again.preview().fingerprint());
    }

    @Test void refusesRemovalRenameAndChangesToExistingColumns() {
        var table = sample();
        var columns = List.of(id, note);
        var value = table.getColumnList().getLast();
        value.setFieldLength(15);
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, columns));
        value.setFieldType("int");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, columns));
        value.setFieldName("new_name");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, columns));
        table.setColumnList(List.of(table.getColumnList().getFirst()));
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, columns));
    }

    @Test void blocksNewKeysRequiredFieldsAndInvalidDefinitions() {
        var table = sample();
        var value = table.getColumnList().getLast();
        value.setIzNotNull("1");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, List.of(id)));
        value.setIzNotNull("0");
        value.setIzPk("1");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, List.of(id)));
        value.setIzPk("0");
        value.setFieldType("invalid");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, List.of(id)));
        value.setFieldType("int");
        value.setFieldName("ID");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, List.of(id)));
        value.setFieldName("bad`name");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(table, List.of(id)));
    }

    @Test void checksBothTableNamesAndRejectsRenames() {
        var table = sample();
        table.setOldTableName("SYS_USER");
        assertEquals(50101, assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.checkTable(table)).getCode());
        table.setOldTableName("original");
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.checkTable(table));
        table.setTableName("sys_login_logs");
        assertEquals(50101, assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.checkTable(table)).getCode());
        table.setTableName("Gen_Table");
        assertEquals(50101, assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.checkTable(table)).getCode());
    }

    @Test void decimalUsesIntegerDigitsPlusScaleAndRejectsScaleChanges() {
        var model = sample();
        var value = model.getColumnList().getLast();
        value.setFieldType("decimal");
        value.setFieldLength(8);
        value.setFieldPrecision(2);
        var amount = new Column("note", "decimal", null, 10, 2, false, false);
        assertEquals("", MySqlSyncBuilder.build(model, List.of(id, amount)).sql());
        value.setFieldPrecision(1);
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(model, List.of(id, amount)));
    }

    @Test void refusesStaleConfirmationBeforeWriting() {
        var jdbc = new JdbcTemplate() {
            @Override public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
                return List.of();
            }
            @Override public void execute(String sql) {
                fail("Unexpected DDL");
            }
        };
        var builder = new MySqlSyncBuilder(jdbc, null);
        var table = sample();
        String fingerprint = builder.preview(table).fingerprint();
        table.getColumnList().getLast().setFieldLength(40);
        assertEquals(50103, assertThrows(GeneratorException.class, () -> builder.execute(table, fingerprint)).getCode());
    }

    @Test void inspectionIncludesBothDirectionsAndAllConstraintsWithoutGeneratingSql() {
        var actual = List.of(new Column("id", "int", null, 10, 0, false, false),
                new Column("other", "varchar", 100L, null, null, false, false));
        var inspection = MySqlSyncBuilder.inspect(sample(), actual);
        assertEquals(3, inspection.differences().size());
        assertEquals("类型或长度、主键、非空约束", inspection.differences().get(0).reason());
        assertEquals("仅配置", inspection.differences().get(1).reason());
        assertEquals("仅数据库", inspection.differences().get(2).reason());
        assertEquals("varchar(100) NULL", inspection.differences().get(2).actual());
        assertFalse(MySqlSyncBuilder.inspect(sample(), List.of()).exists());
        assertTrue(MySqlSyncBuilder.inspect(sample(), List.of(id, note)).differences().isEmpty());
        assertThrows(GeneratorException.class, () -> MySqlSyncBuilder.build(sample(), actual));
    }

    @Test void historyRetainsMatchingFieldsAndRoundTrips() {
        var snapshot = MySqlSyncBuilder.snapshot(sample(), List.of(id, note));
        assertTrue(snapshot.report().differences().isEmpty());
        assertEquals(2, snapshot.fields().size());
        assertEquals("varchar(30) NULL", snapshot.fields().getLast().actual());
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        assertEquals(snapshot, mapper.readValue(mapper.writeValueAsBytes(snapshot), MySqlSyncBuilder.Snapshot.class));
        for (String name : List.of("gen_inspection_history", "gen_ai_setting", "gen_ai_provider", "gen_ai_call", "gen_ai_global")) {
            assertThrows(GeneratorException.class, () -> {
                var table = sample();
                table.setTableName(name);
                MySqlSyncBuilder.checkTable(table);
            });
        }
    }
}
