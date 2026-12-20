package org.opsli.modulars.generator.table.design;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.dict.DictWrapper;
import org.opsli.common.annotation.AiFilter;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.annotation.SmartTable;
import org.opsli.core.persistence.querybuilder.ListFilterFields;
import org.opsli.modulars.gentest.carinfo.web.TestCarRestController;
import org.opsli.modulars.gentest.user.web.TestUserRestController;
import org.opsli.modulars.system.dict.web.DictRestController;
import org.opsli.modulars.system.options.web.SysOptionsRestController;
import org.opsli.modulars.system.role.web.RoleRestController;
import org.opsli.modulars.test.web.TestRestController;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.DictUtil;
import org.opsli.modulars.search.AiFilterController;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiFilterTest {
    private final FilterSchema schema = new FilterSchema(new String[]{
            "buyer:LIKE:text:购方", "issued:RANGE:date:开票日期", "price:RANGE:number:金额",
            "time:EQ:datetime:发布时间", "state:EQ:select:状态:tdict_demo"});

    @AfterEach void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test void requireAllConditionsAndClosedTypes() {
        var values = Map.of("buyer_LIKE","星河办公","issued_BEGIN","2024-02-29","price_BEGIN","2","price_END","10");
        assertEquals(values, schema.parse(TableDraft.JSON.valueToTree(values)));
        assertFalse(schema.guide().contains("tdict_demo"));
        for (var invalid : List.of("{}", "[]", "{\"buyer_LIKE\":\"甲\",\"tenantId_EQ\":\"42\"}",
                "{\"sql\":\"select 1\"}", "{\"buyer_EQ\":\"abc\"}", "{\"buyer_LIKE\":\"%\"}",
                "{\"buyer_LIKE\":true}", "{\"issued_BEGIN\":\"2025-02-29\"}",
                "{\"time_EQ\":\"2025-01-02 27:00:00\"}", "{\"price_BEGIN\":\"1e6\"}",
                "{\"price_BEGIN\":\"10\",\"price_END\":\"2\"}",
                "{\"issued_BEGIN\":\"2026-01-28\",\"issued_END\":\"2026-01-01\"}")) {
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.readTree(invalid)), invalid);
        }
        for (String key : List.of("tenantId","tenant_id","token","password","version","id","deleted","__proto__"))
            assertFalse(FilterSchema.supported(key,"LIKE","text",""));
    }

    @Test void mergeOnlyExplicitChangesAndCheckFinalRange() {
        var base = Map.of("buyer_LIKE","星河","issued_BEGIN","2026-12-01","issued_END","2026-12-31");
        var follow = schema.withCurrent(base);
        assertFalse(follow.guide().contains("星河"));
        assertEquals("星河", TableDraft.JSON.readTree(follow.input("换到十一月")).at("/current/buyer_LIKE").asString());
        assertEquals("查询", schema.input("查询"));
        assertEquals(Map.of("buyer_LIKE","星河","issued_BEGIN","2026-11-01","issued_END","2026-11-30"),
                follow.parse(TableDraft.JSON.readTree("""
                        {"issued_BEGIN":"2026-11-01","issued_END":"2026-11-30"}
                        """)));
        assertEquals(Map.of("buyer_LIKE","星河","price_BEGIN","0"), follow.parse(TableDraft.JSON.readTree("""
                {"issued_END":null,"issued_BEGIN":null,"price_BEGIN":"0"}
                """)));
        assertEquals(Map.of(),schema.withCurrent(Map.of("buyer_LIKE","星河"))
                .parse(TableDraft.JSON.readTree("{\"buyer_LIKE\":null}")));
        for (String bad : List.of("{}", "{\"price_END\":null}", "{\"issued_END\":\"2026-11-30\"}",
                "{\"buyer_LIKE\":null,\"tenantId_EQ\":null}", "{\"price_BEGIN\":true}"))
            assertThrows(ServiceException.class, () -> follow.parse(TableDraft.JSON.readTree(bad)));
        assertEquals(base, follow.parse(TableDraft.JSON.valueToTree(Map.of("buyer_LIKE","星河"))));
        assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.readTree("{\"buyer_LIKE\":null}")));
    }

    @Test void rejectUntrustedContextBeforeConversion() {
        for (Map<?,?> bad : List.of(Map.of(), Map.of("tenantId_EQ","2"), Map.of("buyer_LIKE", 1),
                Map.of("buyer_LIKE", List.of("a")), Map.of("buyer_LIKE","a".repeat(129)),
                Map.of("buyer_LIKE","%"), Map.of("issued_BEGIN","2026-02-29"),
                Map.of("price_BEGIN","9","price_END","2")))
            assertThrows(ServiceException.class, () -> schema.withCurrent(bad));
    }

    @Test void alternativesStayInsideOneDeclaredField() {
        var base = Map.of("buyer_LIKE",List.of("星河,办公","青禾商贸"));
        var result = schema.parse(TableDraft.JSON.valueToTree(base));
        assertEquals(base, result);
        var follow = schema.withCurrent(result);
        assertEquals(TableDraft.JSON.valueToTree(base), TableDraft.JSON.readTree(follow.input("只看十二月")).get("current"));
        assertEquals(base.get("buyer_LIKE"),follow.parse(TableDraft.JSON.valueToTree(
                Map.of("issued_BEGIN","2026-12-01"))).get("buyer_LIKE"));
        assertEquals(Map.of(), follow.parse(TableDraft.JSON.readTree("{\"buyer_LIKE\":null}")));
        for (var bad : List.of(List.of(), List.of("甲"), List.of("甲","甲"), List.of("甲","%"),
                List.of("甲"," "), List.of("甲",1), List.of("甲",List.of("乙")),
                List.of("1","2","3","4","5","6","7","8","9"))) {
            var values = Map.of("buyer_LIKE",bad);
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.valueToTree(values)));
            assertThrows(ServiceException.class, () -> schema.withCurrent(values));
        }
        for (String key : List.of("or","issued_END","price_BEGIN","tenantId_EQ","sql"))
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.valueToTree(
                    Map.of(key,List.of("1","2")))));
    }

    @Test void numericEqualityUsesDeclaredTypeEvenForOlderDictionaryFields() {
        var numeric = new FilterSchema(new String[]{"state:EQ:integer:状态","amount:EQ:number:金额","day:EQ:date:日期"});
        var values = Map.of("state_EQ",List.of("0","1"),"amount_EQ",List.of("0","9.99"));
        assertEquals(values,numeric.parse(TableDraft.JSON.valueToTree(values)));
        assertEquals(values,numeric.withCurrent(values).parse(TableDraft.JSON.valueToTree(values)));
        for (var invalid : List.of(Map.of("state_EQ",List.of("0","0.5")),
                Map.of("amount_EQ",List.of("1","2e7")),Map.of("day_EQ",List.of("2026-12-01","2026-12-02"))))
            assertThrows(ServiceException.class, () -> numeric.parse(TableDraft.JSON.valueToTree(invalid)));
    }

    @Test void dictionaryAlternativesUseCurrentOptionsOnly() {
        var a = new DictWrapper();
        a.setDictName("待核验");
        a.setDictValue("P");
        var b = new DictWrapper();
        b.setDictName("已核验");
        b.setDictValue("Y");
        try (var dict = mockStatic(DictUtil.class)) {
            dict.when(() -> DictUtil.getDictList("tdict_demo")).thenReturn(List.of(a,b));
            var options = Map.of("state_EQ",List.of("P","Y"));
            assertEquals(options,schema.parse(TableDraft.JSON.valueToTree(Map.of("state_EQ",List.of("待核验","已核验")))));
            dict.verify(() -> DictUtil.getDictList("tdict_demo"),times(1));
            assertFalse(schema.withCurrent(options).input("继续").contains("已核验"));
            var add = schema.withCurrent(Map.of("state_EQ","P"));
            assertEquals(options,add.parse(TableDraft.JSON.valueToTree(Map.of("state_EQ",List.of("P","已核验")))));
            assertThrows(ServiceException.class, () -> add.parse(TableDraft.JSON.valueToTree(Map.of("state_EQ","Y"))));
            dict.when(() -> DictUtil.getDictList("tdict_demo")).thenReturn(List.of(a));
            assertThrows(ServiceException.class, () -> schema.withCurrent(options));
        }
    }

    @Test void resolveOnlyCurrentDictionaryWithoutSendingOptions() {
        var value = new DictWrapper();
        value.setDictName("待核验");
        value.setDictValue("P");
        try (var dict = mockStatic(DictUtil.class)) {
            dict.when(() -> DictUtil.getDictList("tdict_demo")).thenReturn(List.of(value));
            assertFalse(schema.guide().contains("待核验"));
            var follow = schema.withCurrent(Map.of("state_EQ","P"));
            assertFalse(follow.input("只看星河").contains("待核验"));
            assertEquals(Map.of("state_EQ","P","buyer_LIKE","星河"),
                    follow.parse(TableDraft.JSON.valueToTree(Map.of("buyer_LIKE","星河"))));
            assertThrows(ServiceException.class, () -> schema.withCurrent(Map.of("state_EQ","其他租户")));
            dict.when(() -> DictUtil.getDictList("tdict_demo")).thenReturn(List.of());
            assertThrows(ServiceException.class, () -> schema.withCurrent(Map.of("state_EQ","P")));
            dict.when(() -> DictUtil.getDictList("tdict_demo")).thenReturn(List.of(value));
            assertEquals("P", schema.parse(TableDraft.JSON.readTree("{\"state_EQ\":\"待核验\"}")).get("state_EQ"));
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.readTree("{\"state_EQ\":\"其他\"}")));
        }
    }

    @AiFilter("buyer:LIKE:text:购方")
    @ApiRestController("/{ver}/biz/invoice")
    static class ListController {
        @PreAuthorize("hasAuthority('biz_invoice_select')")
        public void findPage() {}
    }

    @Test void checkRealHandlerAndEffectivePermissionBeforeAnyCall() throws Exception {
        var models = mock(TenantModels.class);
        var handlers = mock(RequestMappingHandlerMapping.class);
        var controller = new AiFilterController(models, () -> handlers);
        var input = Map.<String,Object>of("resource","biz/invoice","text","查询甲","version",0,"remote",false);
        var context = SecurityContextHolder.getContext();
        context.setAuthentication(new TestingAuthenticationToken("a","", "dev_generator_select"));
        assertThrows(AccessDeniedException.class, () -> controller.capabilities("biz/invoice"));
        assertThrows(AccessDeniedException.class, () -> controller.parse(input));
        context.setAuthentication(new TestingAuthenticationToken("b","", "biz_invoice_select","other_select"));
        assertThrows(AccessDeniedException.class, () -> controller.parse(input));
        when(handlers.getHandlerMethods()).thenReturn(Map.of(RequestMappingInfo.paths("/findPage").build(),
                new HandlerMethod(new ListController(), ListController.class.getMethod("findPage"))));
        assertThrows(AccessDeniedException.class, () -> controller.capabilities("other"));
        var extra = new java.util.HashMap<>(input);
        extra.put("fields", List.of("tenantId"));
        assertThrows(ServiceException.class, () -> controller.parse(extra));
        var follow = new java.util.HashMap<>(input);
        for (var bad : List.of(List.of("a"), Map.of("tenantId_EQ","3"), Map.of("buyer_LIKE", " "))) {
            follow.put("current", bad);
            assertThrows(ServiceException.class, () -> controller.parse(follow));
        }
        follow.put("current", Map.of("buyer_LIKE","甲"));
        context.setAuthentication(new TestingAuthenticationToken("a","", "other_select"));
        assertThrows(AccessDeniedException.class, () -> controller.capabilities("biz/invoice"));
        assertThrows(AccessDeniedException.class, () -> controller.parse(follow));
        verifyNoInteractions(models);
        context.setAuthentication(new TestingAuthenticationToken("b","", "biz_invoice_select"));
        controller.parse(input);
        verify(models).filter(eq("查询甲"),eq(0),eq(false),any(FilterSchema.class));
        controller.parse(follow);
        verify(models).filter(eq("查询甲"),eq(0),eq(false),argThat(v -> v.input("查").contains("current")));
    }

    @SmartTable(value = "name:LIKE:text:名称", ai = true)
    @ApiRestController("/{ver}/restricted")
    static class RestrictedList {
        @PreAuthorize("hasAuthority('test_select') and hasAuthority('test_extra')")
        public void findPage() {}
    }

    private static HandlerMethod list(Object controller) throws Exception {
        return new HandlerMethod(controller, controller.getClass().getMethod("findPage",
                Integer.class, Integer.class, jakarta.servlet.http.HttpServletRequest.class));
    }

    @Test void legacyPathUsesActualListPermissionAndSystemTablesStayLocal() throws Exception {
        var models = mock(TenantModels.class);
        var handlers = mock(RequestMappingHandlerMapping.class);
        var controller = new AiFilterController(models, () -> handlers);
        when(handlers.getHandlerMethods()).thenReturn(Map.of(
                RequestMappingInfo.paths("/restricted/findPage").build(),
                new HandlerMethod(new RestrictedList(), RestrictedList.class.getMethod("findPage")),
                RequestMappingInfo.paths("/test/findPage").build(), list(new TestRestController()),
                RequestMappingInfo.paths("/system/role/findPage").build(), list(new RoleRestController())));
        var context = SecurityContextHolder.getContext();
        context.setAuthentication(new TestingAuthenticationToken("a","", "test_select", "system_role_select"));
        assertThrows(AccessDeniedException.class, () -> controller.capabilities("restricted"));
        assertThrows(AccessDeniedException.class, () -> controller.capabilities("test"));
        assertThrows(AccessDeniedException.class, () -> controller.capabilities("system/role"));
        assertThrows(AccessDeniedException.class, () -> controller.parse(Map.of(
                "resource","system/role","text","查询","version",0,"remote",false)));
        verifyNoInteractions(models);
        context.setAuthentication(new TestingAuthenticationToken("a","", "gentest_test_select"));
        controller.capabilities("test");
        verify(models).filterAvailability();
        controller.parse(Map.of("resource","test","text","名称包含乙","version",1,"remote",true));
        verify(models).filter(eq("名称包含乙"),eq(1),eq(true),any(FilterSchema.class));
    }

    @AiFilter("buyer:LIKE:text:购方")
    @SmartTable("issued:RANGE:date:日期")
    static class LocalTable {}

    @Test void smartTableHasAnIndependentAllowListAndLegacyFallback() {
        for (var type : List.of(TestRestController.class, TestUserRestController.class, TestCarRestController.class)) {
            var fields = ListFilterFields.declarations(type, false);
            assertArrayEquals(fields, ListFilterFields.declarations(type, true));
            assertFalse(new ListFilterFields(fields).fields().isEmpty());
        }
        for (var type : List.of(RoleRestController.class, DictRestController.class, SysOptionsRestController.class, LocalTable.class)) {
            assertNull(ListFilterFields.declarations(type, true));
            var fields = new ListFilterFields(ListFilterFields.declarations(type, false)).fields();
            assertFalse(fields.isEmpty());
            assertFalse(fields.containsKey("optionValue_EQ"));
            assertFalse(fields.containsKey("buyer_LIKE"));
        }
        assertArrayEquals(ListFilterFields.declarations(ListController.class, true),
                ListFilterFields.declarations(ListController.class, false));
    }
}
