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
import java.util.Set;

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
    @SmartTable(value={"buyer:LIKE:text:客户","paid:RANGE:number:实付","issued:RANGE:date:开票日期"},ai=true,
            meanings={@SmartTable.Meaning(metric="sum.paid",aliases="到账金额",description="已到账实付之和"),
                    @SmartTable.Meaning(metric="avg.paid",aliases="内部均价")},
            metrics={"paid:sum:实付合计","paid:avg:受限平均值:audit"})
    @ApiRestController("/{ver}/biz/orders")
    static class BusinessList {
        @PreAuthorize("hasAuthority('orders_select')")
        public void findPage() {}
    }

    @Test void analysisChecksMenuAndRejectsExtraContextBeforeCharging() throws Exception {
        var service = mock(TenantModels.class);
        var handlers = mock(RequestMappingHandlerMapping.class);
        when(handlers.getHandlerMethods()).thenReturn(Map.of(RequestMappingInfo.paths("/findPage").build(),
                new HandlerMethod(new BusinessList(), BusinessList.class.getMethod("findPage"))));
        var controller = new AiFilterController(service, () -> handlers);
        var input = new java.util.HashMap<String,Object>(Map.of("text","按客户分析","resource","biz/orders",
                "remote",false,"version",0,"nonce","a".repeat(32)));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","other_select"));
        assertThrows(AccessDeniedException.class, () -> controller.analysis(input));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","orders_select"));
        input.put("current", Map.of("tenantId","b"));
        assertThrows(ServiceException.class, () -> controller.analysis(input));
        input.remove("current");
        verifyNoInteractions(service);
        controller.analysis(input);
        verify(service).analyze(eq("按客户分析"),eq(0),eq(false),any(AnalysisSchema.class),eq("a".repeat(32)));
        assertThrows(ServiceException.class, () -> new AnalysisSchema(LocalTable.class));
    }

    @Test void analysisAllowsOnlyDeclaredPlansAndHonorsMetricPermissions() {
        var schema = new AnalysisSchema(BusinessList.class);
        assertFalse(schema.guide().contains("受限平均值"));
        assertFalse(schema.guide().contains("内部均价"));
        assertTrue(schema.guide().contains("到账金额"));
        assertTrue(schema.guide().contains("已到账实付之和"));
        assertFalse(schema.guide().contains("audit"));
        var valid = Map.<String,Object>of("metric","sum.paid","group","buyer","chart","bar",
                "window","issued:month:2026-12:previous:decrease","filters",Map.of("paid_BEGIN","10"));
        assertEquals(valid, schema.parse(TableDraft.JSON.valueToTree(valid)));
        for (var bad : List.of(Map.of("metric","avg.paid"), Map.of("group","tenantId"),Map.of("sql","x"),
                Map.of("filters",Map.of("tenantId_EQ","b")),Map.of("filters",Map.of("issued_BEGIN","2026-12-01")),
                Map.of("chart","line"), Map.of("window","buyer:month:2026-12:previous:decrease"),
                Map.of("window","issued:month:2026-13:previous:decrease"), Map.of("grain","week"))) {
            var plan = new java.util.HashMap<>(valid);
            plan.putAll(bad);
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.valueToTree(plan)));
        }
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","audit"));
        var permitted = new AnalysisSchema(BusinessList.class);
        assertTrue(permitted.guide().contains("受限平均值"));
        var trend = Map.of("group","issued","metric","avg.paid","grain","month","chart","line");
        assertEquals(trend, permitted.parse(TableDraft.JSON.valueToTree(trend)));
    }

    @Test void pivotPlansRecheckBothAxesAndEveryMetricIncludingFollowUps() {
        var schema = new AssistantSchema(BusinessList.class, PREVIOUS);
        var pivot = Map.<String,Object>of("chart","pivot","group","buyer","column","issued","columnGrain","month",
                "metric","count","extraMetrics",List.of("sum.paid"));
        var answer = new java.util.HashMap<>(pivot);
        answer.put("intent","analyze");
        assertEquals(pivot, schema.parse(TableDraft.JSON.valueToTree(answer)).get("plan"));
        var next = new AssistantSchema(BusinessList.class,Map.of("plan",pivot,"keys",List.of()));
        assertFalse(next.guide().contains("内部均价"));
        for (var bad : List.of(Map.of("column","tenantId"), Map.of("column","buyer"), Map.of("column","paid"),
                Map.of("columnGrain","week"), Map.of("chart","bar"), Map.of("extraMetrics","sum.paid"),
                Map.of("extraMetrics",List.of("avg.paid")), Map.of("extraMetrics",List.of("count")),
                Map.of("extraMetrics",List.of("sum.paid","sum.paid")), Map.of("extraMetrics",List.of("sum.paid;select 1")),
                Map.of("window","issued:month:2026-12:previous:rise"))) {
            var plan = new java.util.HashMap<>(pivot);
            plan.putAll(bad);
            assertThrows(ServiceException.class, () -> new AssistantSchema(BusinessList.class, Map.of("plan",plan,"keys",List.of())));
            plan.put("intent","analyze");
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.valueToTree(plan)));
        }
    }

    private static final Map<String,Object> PREVIOUS = Map.of("plan",
            Map.of("group","buyer","metric","sum.paid","chart","bar"), "keys",List.of("buyer_LIKE"));

    @Test void unifiedAssistantRechecksContextAndNeverAcceptsRowsOrUnauthorizedMetrics() throws Exception {
        var service = mock(TenantModels.class);
        var handlers = mock(RequestMappingHandlerMapping.class);
        when(handlers.getHandlerMethods()).thenReturn(Map.of(RequestMappingInfo.paths("/findPage").build(),
                new HandlerMethod(new BusinessList(), BusinessList.class.getMethod("findPage"))));
        var controller = new AiFilterController(service, () -> handlers);
        var input = new java.util.HashMap<String,Object>(Map.of("text","改按月份","resource","biz/orders",
                "remote",false,"version",0,"nonce","a".repeat(32),"context",PREVIOUS));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","other_select"));
        assertThrows(AccessDeniedException.class, () -> controller.ask(input));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","orders_select"));
        for (var invalid : List.of(
                Map.of("plan",PREVIOUS.get("plan"),"keys",List.of("buyer_LIKE"),"editable",List.of("tenantId_EQ")),
                Map.of("plan",PREVIOUS.get("plan"),"keys",List.of("buyer_LIKE"),"editable",List.of("paid_BEGIN")),
                Map.of("plan",PREVIOUS.get("plan"),"keys",List.of("buyer_LIKE"),"editable",Map.of("buyer_LIKE","旧值")),
                Map.of("plan",PREVIOUS.get("plan"),"keys",List.of(),"editable",List.of(),"history",List.of("隐私")),
                Map.of("rows",List.of("敏感值")), Map.of("plan",PREVIOUS.get("plan"),"keys",List.of("tenantId_EQ")),
                Map.of("plan",Map.of("group","buyer","metric","avg.paid","chart","bar"),"keys",List.of()),
                Map.of("plan",Map.of("group","buyer","metric","count","chart","bar","filters", Map.of("buyer_LIKE","甲")),"keys",List.of()))) {
            input.put("context",invalid);
            assertThrows(ServiceException.class, () -> controller.ask(input));
        }
        verifyNoInteractions(service);
        input.put("context",PREVIOUS);
        controller.ask(input);
        verify(service).ask(eq("改按月份"),eq(0),eq(false),any(AssistantSchema.class),eq("a".repeat(32)));
        assertThrows(ServiceException.class, () -> new AssistantSchema(LocalTable.class,PREVIOUS));
    }

    @SmartTable(value="paid:RANGE:number:实付",ai=true,metrics="paid:sum:实付",
            meanings=@SmartTable.Meaning(metric="sum.paid",field="tenantId",include="a",description="非法范围"))
    static class UnknownScope {}

    @SmartTable(value="paid:RANGE:number:实付",ai=true,metrics="paid:sum:实付",
            meanings=@SmartTable.Meaning(metric="sum.paid",field="paid",include="1",description="非等值字段"))
    static class UnsupportedScope {}

    @Test void invalidMetricScopesCannotSilentlyBroadenTheQuery() {
        for (var type : List.of(UnknownScope.class, UnsupportedScope.class))
            assertThrows(ServiceException.class, () -> new AnalysisSchema(type));
    }

    @Test void onlyStructuredIntentAndSafeClarificationReachTheBrowser() {
        var schema = new AssistantSchema(BusinessList.class,PREVIOUS);
        assertFalse(schema.guide().contains("受限平均值"));
        assertFalse(schema.guide().contains("内部均价"));
        assertTrue(schema.guide().contains("到账金额"));
        assertTrue(schema.guide().contains("已到账实付之和"));
        var trend = Map.of("group","issued","grain","month","metric","sum.paid","chart","line");
        var response = new java.util.HashMap<>(trend);
        response.put("intent","analyze");
        assertEquals(trend, schema.parse(TableDraft.JSON.valueToTree(response)).get("plan"));
        for (var valid : List.of(Map.of("intent","filter","filters",Map.of("buyer_LIKE","甲")),
                Map.of("intent","overview"),Map.of("intent","detail","index",2),Map.of("intent","clarify","reason","date")))
            assertEquals(valid,schema.parse(TableDraft.JSON.valueToTree(valid)));
        for (var invalid : List.of(Map.of("intent","delete"),Map.of("intent","overview","sql","x"),
                Map.of("intent","filter","filters",Map.of("tenantId_EQ","1")),Map.of("intent","filter","filters",Map.of()),
                Map.of("intent","detail","index",7),Map.of("intent","clarify","reason","任意文本"),
                Map.of("intent","analyze","metric","avg.paid","group","buyer","chart","bar")))
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.valueToTree(invalid)));
    }

    @Test void followUpsOnlyChangeAuthorizedConversationFields() {
        var schema = new AssistantSchema(BusinessList.class, Map.of("plan", PREVIOUS.get("plan"),
                "keys", List.of("issued_END","buyer_LIKE","paid_BEGIN"), "editable", List.of("buyer_LIKE","paid_BEGIN")));
        var prompt = TableDraft.JSON.readTree(schema.input("也包含乙"));
        assertEquals(Set.of("keys","question","previous","editable"), prompt.propertyNames());
        assertEquals("paid_BEGIN", prompt.at("/editable/1").asString());
        var patch = Map.of("intent","filter","filters",Map.of("buyer_LIKE","乙"),
                "append",List.of("buyer_LIKE"),"remove",List.of("paid_BEGIN"));
        assertEquals(patch, schema.parse(TableDraft.JSON.valueToTree(patch)));
        var remove = Map.of("intent","filter","remove",List.of("buyer_LIKE"));
        assertEquals(remove, schema.parse(TableDraft.JSON.valueToTree(remove)));
        var change = Map.of("intent","analyze","metric","count","group","buyer","chart","bar",
                "remove",List.of("paid_BEGIN"),"filters",Map.of("buyer_LIKE","丙"));
        var result = schema.parse(TableDraft.JSON.valueToTree(change));
        assertEquals(List.of("paid_BEGIN"), result.get("remove"));
        assertEquals(Map.of("buyer_LIKE","丙"), ((Map<?,?>)result.get("plan")).get("filters"));
        var legacy = new AssistantSchema(BusinessList.class, PREVIOUS);
        assertThrows(ServiceException.class, () -> legacy.parse(TableDraft.JSON.valueToTree(remove)));
        for (var invalid : List.of(
                Map.of("intent","filter","remove",List.of("issued_END")),
                Map.of("intent","filter","remove",List.of("tenantId_EQ")),
                Map.of("intent","filter","remove",List.of("buyer_LIKE","buyer_LIKE")),
                Map.of("intent","filter","remove",List.of("paid_BEGIN"),"filters",Map.of("paid_BEGIN","5")),
                Map.of("intent","filter","append",List.of("paid_BEGIN"),"filters",Map.of("paid_BEGIN","5")),
                Map.of("intent","filter","append",List.of("buyer_LIKE"),"filters",Map.of("paid_END","5")),
                Map.of("intent","filter","filters",Map.of("issued_END","2026-12-31")),
                Map.of("intent","filter","filters",Map.of("buyer_LIKE","乙"),"sql","x"),
                Map.of("intent","analyze","metric","count","group","buyer","chart","bar","remove",List.of("issued_END")),
                Map.of("intent","analyze","metric","avg.paid","group","buyer","chart","bar","remove",List.of("buyer_LIKE"))))
            assertThrows(ServiceException.class, () -> schema.parse(TableDraft.JSON.valueToTree(invalid)));
    }
}
