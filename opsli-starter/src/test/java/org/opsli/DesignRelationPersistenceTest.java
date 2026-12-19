package org.opsli;

import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.utils.UserUtil;
import org.opsli.core.utils.DictUtil;
import org.opsli.modulars.generator.column.service.impl.GenTableColumnServiceImpl;
import org.opsli.modulars.generator.logs.service.IGenLogsService;
import org.opsli.modulars.generator.table.design.DesignRelations;
import org.opsli.modulars.generator.table.design.TableDraft;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.service.impl.GenTableServiceImpl;
import org.opsli.modulars.generator.table.web.DesignRelationController;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DesignRelationPersistenceTest {
    private static TableDraft.Field field(String name, String label, String type) {
        return new TableDraft.Field(name, label, type, true, true, true, true, "");
    }

    static TableDraft invoice() {
        return new TableDraft("biz_invoice", "发票", List.of(field("invoice_no", "发票号码", "varchar"), field("issued", "开票日期", "date")),
                new TableDraft.Detail("biz_line", "发票行", "invoice_id",
                        List.of(field("quantity", "数量", "int"), field("amount", "金额", "decimal"))));
    }

    private static void schema(JdbcTemplate db) {
        db.execute("""
                CREATE TABLE gen_table(id BIGINT PRIMARY KEY, table_name VARCHAR, old_table_name VARCHAR,
                  comments VARCHAR, table_type CHAR, jdbc_type VARCHAR, iz_sync CHAR, remark VARCHAR,
                  version INT, create_by BIGINT, create_time TIMESTAMP, update_by BIGINT, update_time TIMESTAMP)
                """);
        db.execute("""
                CREATE TABLE gen_table_column(id BIGINT PRIMARY KEY, table_id BIGINT, field_name VARCHAR,
                  field_type VARCHAR, field_length INT, field_precision INT, field_comments VARCHAR, iz_pk CHAR,
                  iz_not_null CHAR, iz_show_list CHAR, iz_show_form CHAR, query_type VARCHAR, java_type VARCHAR,
                  show_type VARCHAR, dict_type_code VARCHAR, sort INT, validate_type VARCHAR,
                  version INT, create_by BIGINT, create_time TIMESTAMP, update_by BIGINT, update_time TIMESTAMP,
                  CONSTRAINT simulated_failure CHECK (field_name <> 'amount'))
                """);
        db.execute("""
                CREATE TABLE gen_design_relation(table_id BIGINT, child_table_id BIGINT,
                    foreign_key_name VARCHAR, PRIMARY KEY(table_id))
                """);
    }

    @Test void pairAndColumnsCommitOrRollBackTogether() {
        PersistenceCompatibilityTest.persistenceContext()
                .withBean(GenTableServiceImpl.class).withBean(GenTableColumnServiceImpl.class)
                .withBean(DesignRelations.class).withBean(IGenLogsService.class, () -> mock(IGenLogsService.class))
                .run(context -> {
                    var db = context.getBean(JdbcTemplate.class);
                    schema(db);
                    var relations = context.getBean(DesignRelations.class);
                    var user = new UserModel();
                    user.setId("11");
                    user.setTenantId("42");
                    try (var users = mockStatic(UserUtil.class)) {
                        users.when(UserUtil::getUser).thenReturn(user);
                        users.when(UserUtil::getUserBySource).thenReturn(user);
                        assertThrows(ServiceException.class, () -> relations.save(new TableDraft("biz_single",
                                "单表", invoice().fields())));
                        try (var dictionaries = mockStatic(DictUtil.class)) {
                            var status = new TableDraft.Field("status", "状态", "varchar", false, false, true, true, "missing");
                            var missing = new TableDraft("biz_invoice", "发票", List.of(status), invoice().detail());
                            assertThrows(ServiceException.class, () -> relations.save(missing));
                            dictionaries.verify(() -> DictUtil.getDictList("missing"));
                        }
                        var failure = assertThrows(RuntimeException.class, () -> relations.save(invoice()));
                        assertTrue(org.springframework.core.NestedExceptionUtils.getMostSpecificCause(failure)
                                .getMessage().contains("SIMULATED_FAILURE"));
                        for (String table : List.of("gen_table", "gen_table_column", "gen_design_relation"))
                            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class));
                        db.execute("ALTER TABLE gen_table_column DROP CONSTRAINT simulated_failure");
                        var saved = relations.save(invoice());
                        assertNotEquals(saved.main().id(), saved.detail().id());
                        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM gen_table WHERE iz_sync='0'", Integer.class));
                        assertEquals(19, db.queryForObject("SELECT COUNT(*) FROM gen_table_column", Integer.class));
                        assertEquals(1, db.queryForObject("""
                                SELECT COUNT(*) FROM gen_table_column WHERE table_id=? AND field_name='invoice_id'
                                AND field_type='bigint' AND field_length=19 AND java_type='String' AND iz_pk='0'
                                AND iz_not_null='1' AND iz_show_list='0' AND iz_show_form='0'
                                """, Integer.class, saved.detail().id()));
                        assertEquals("IS_MONEY", db.queryForObject("""
                                SELECT validate_type FROM gen_table_column WHERE field_name='amount' AND field_precision=2
                                """, String.class));
                        assertEquals("RANGE", db.queryForObject("SELECT query_type FROM gen_table_column WHERE field_name='issued'", String.class));
                        assertEquals(new DesignRelations.Link(saved.detail().id(), "invoice_id"), relations.find(saved.main().id()));
                        user.setSwitchTenantId("43");
                        assertEquals(new DesignRelations.Link(saved.detail().id(), "invoice_id"), relations.find(saved.main().id()));
                        user.setSwitchTenantId(null);
                        assertThrows(ServiceException.class, () -> relations.save(invoice()));
                        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM gen_table", Integer.class));
                        context.getBean(IGenTableService.class).removeByIdAny(saved.detail().id());
                        assertNull(relations.find(saved.main().id()));
                        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM gen_table", Integer.class));
                    }
                });
    }

    @Test void tenantColumnsAreAddedToBothTables() {
        PersistenceCompatibilityTest.persistenceContext()
                .withBean(GenTableServiceImpl.class).withBean(GenTableColumnServiceImpl.class)
                .withBean(DesignRelations.class).withBean(IGenLogsService.class, () -> mock(IGenLogsService.class))
                .run(context -> {
                    var db = context.getBean(JdbcTemplate.class);
                    schema(db);
                    db.execute("ALTER TABLE gen_table_column DROP CONSTRAINT simulated_failure");
                    var user = new UserModel();
                    user.setId("11");
                    user.setTenantId("0");
                    try (var users = mockStatic(UserUtil.class)) {
                        users.when(UserUtil::getUser).thenReturn(user);
                        users.when(UserUtil::getUserBySource).thenReturn(user);
                        var pair = context.getBean(DesignRelations.class).save(invoice(), true);
                        var incomplete = new GenTableAndColumnModel();
                        incomplete.setId(pair.main().id());
                        incomplete.setTableName(invoice().tableName());
                        incomplete.setComments("误删租户字段");
                        incomplete.setTableType("0");
                        incomplete.setJdbcType("mysql");
                        incomplete.setColumnList(List.of());
                        var service = context.getBean(IGenTableService.class);
                        var failure = assertThrows(ServiceException.class, () -> service.updateAny(incomplete));
                        assertTrue(failure.getErrorMessage().contains("tenant_id"));
                        assertEquals(invoice().comments(), db.queryForObject(
                                "SELECT comments FROM gen_table WHERE id=?", String.class, pair.main().id()));
                        assertEquals(2, db.queryForObject("""
                                SELECT COUNT(DISTINCT table_id) FROM gen_table_column WHERE field_name='tenant_id'
                                AND field_type='bigint' AND field_length=19 AND java_type='String' AND iz_pk='0'
                                AND iz_not_null='1' AND iz_show_list='0' AND iz_show_form='0'
                                """, Integer.class));
                    }
                });
    }

    @Test void independentPermissionsAndDemoProtection() throws Exception {
        var type = DesignRelationController.class;
        var save = type.getMethod("save", Map.class).getAnnotation(PreAuthorize.class).value();
        assertEquals("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_insert')", save);
        var read = type.getMethod("getRelation", String.class).getAnnotation(PreAuthorize.class).value();
        assertEquals("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_create')", read);
        var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
        var service = mock(DesignRelations.class);
        var controller = new DesignRelationController(service) {{ globalProperties = props; }};
        var draft = invoice();
        var request = Map.<String,Object>of("tableName", draft.tableName(), "fields", draft.fields(),
                "comments", draft.comments(), "detail", draft.detail());
        assertThrows(ServiceException.class, () -> controller.save(request));
        when(props.getGenerator().getEnable()).thenReturn(true);
        when(props.isEnableDemo()).thenReturn(true);
        try (var users = mockStatic(UserUtil.class)) {
            var user = new UserModel();
            user.setUsername("designer");
            users.when(UserUtil::getUser).thenReturn(user);
            assertThrows(ServiceException.class, () -> controller.save(request));
            when(props.isEnableDemo()).thenReturn(false);
            var tampered = new java.util.HashMap<>(request);
            tampered.put("id", "10");
            assertThrows(ServiceException.class, () -> controller.save(tampered));
            var scoped = new java.util.HashMap<>(request);
            scoped.put("multiTenant", "true");
            assertThrows(ServiceException.class, () -> controller.save(scoped));
            verifyNoInteractions(service);
            scoped.put("multiTenant", true);
            controller.save(scoped);
            verify(service).save(draft, true);
            controller.save(request);
            verify(service).save(draft);
            when(service.save(draft)).thenThrow(new org.springframework.dao.CannotAcquireLockException("busy"));
            var conflict = assertThrows(ServiceException.class, () -> controller.save(request));
            assertTrue(conflict.getErrorMessage().contains("冲突"));
        }
    }
}
