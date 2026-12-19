package org.opsli.modulars.generator.table.design;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.dict.DictWrapper;
import org.opsli.common.annotation.AiFilter;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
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

    @Test void resolveOnlyCurrentDictionaryWithoutSendingOptions() {
        var value = new DictWrapper();
        value.setDictName("待核验");
        value.setDictValue("P");
        try (var dict = mockStatic(DictUtil.class)) {
            dict.when(() -> DictUtil.getDictList("tdict_demo")).thenReturn(List.of(value));
            assertFalse(schema.guide().contains("待核验"));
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
        var controller = new AiFilterController(models, new GlobalProperties(), () -> handlers);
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
        verifyNoInteractions(models);
        controller.parse(input);
        verify(models).filter(eq("查询甲"),eq(0),eq(false),any(FilterSchema.class));
    }
}
