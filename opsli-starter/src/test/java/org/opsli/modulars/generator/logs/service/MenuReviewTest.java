package org.opsli.modulars.generator.logs.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opsli.api.base.result.ResultWrapper;
import org.opsli.api.web.system.menu.MenuApi;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MenuReviewTest {
    private final JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""));
    private final MenuApi api = mock(MenuApi.class);
    private final IGenLogsService logs = mock(IGenLogsService.class);
    private final MenuReview menus = new MenuReview(logs, api, db);
    private final GenLogsModel last = new GenLogsModel();

    @BeforeEach void setUp() {
        db.execute("""
                CREATE TABLE sys_menu(id BIGINT PRIMARY KEY,menu_name VARCHAR,version INT,deleted CHAR,type CHAR,
                parent_id BIGINT,url VARCHAR,component VARCHAR,permissions VARCHAR)
                """);
        db.update("INSERT INTO sys_menu VALUES(12,'测试模块',1,'0','1',0,'/demo','Layout',null)");
        last.setId("31");
        last.setCodeTitle("客户管理");
        last.setModuleName("crm");
        last.setSubModuleName("customer");
        when(logs.getByTableId("37")).thenReturn(last);
    }

    @Test void previewDoesNotWriteAndConfirmationUsesReviewedData() {
        var preview = menus.preview("12","37");
        assertEquals("/demo/customer", preview.path());
        assertEquals("views/modules/crm/customer/index",preview.menu().component());
        assertEquals(List.of("crm_customer_select","crm_customer_insert","crm_customer_update",
                        "crm_customer_delete","crm_customer_import","crm_customer_export"),
                preview.menu().buttons().stream().map(b -> b.permission()).toList());
        verifyNoInteractions(api);
        doReturn(ResultWrapper.getSuccessResultWrapper()).when(api).saveMenuByFull(any());
        menus.confirm("12","37",preview.fingerprint());
        verify(api).saveMenuByFull(argThat(m -> "12".equals(m.getParentId()) && "客户管理".equals(m.getTitle())));
    }

    @Test void nestedPathAndInvalidParent() {
        db.update("INSERT INTO sys_menu VALUES(13,'业务',1,'0','1',12,'crm','EmptyLayout',null)");
        var plan = menus.preview("13","37");
        assertEquals("/demo/crm/customer", plan.path());
        db.update("UPDATE sys_menu SET url='/other' WHERE id=12");
        assertThrows(ServiceException.class, () -> menus.confirm("13","37",plan.fingerprint()));
        db.update("UPDATE sys_menu SET deleted='1' WHERE id=12");
        assertThrows(ServiceException.class, () -> menus.preview("13","37"));
        verifyNoInteractions(api);
    }

    @Test void changesAndCollisionsRequireReview() {
        assertThrows(ServiceException.class, () -> menus.preview("12","missing"));
        assertThrows(ServiceException.class, () -> menus.preview("0","37"));
        String stamp = menus.preview("12","37").fingerprint();
        last.setCodeTitle("替换");
        assertThrows(ServiceException.class, () -> menus.confirm("12","37",stamp));
        last.setCodeTitle("客户管理");
        db.update("UPDATE sys_menu SET version=2");
        assertThrows(ServiceException.class, () -> menus.confirm("12","37",stamp));
        db.update("INSERT INTO sys_menu VALUES(13,'查看',1,'0','2',12,null,null,'crm_customer_select')");
        assertThrows(ServiceException.class, () -> menus.preview("12","37"));
        db.update("UPDATE sys_menu SET permissions=null,url='customer' WHERE id=13");
        assertThrows(ServiceException.class, () -> menus.preview("12","37"));
        verifyNoInteractions(api);
    }
}
