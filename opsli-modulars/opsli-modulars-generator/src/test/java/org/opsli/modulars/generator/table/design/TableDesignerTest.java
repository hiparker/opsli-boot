package org.opsli.modulars.generator.table.design;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.web.TableDesignController;
import org.springframework.security.access.prepost.PreAuthorize;

import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.opsli.modulars.generator.table.design.TableDraft.*;

class TableDesignerTest {
    private final TableDesigner designer = new TableDesigner(mock(TenantModels.class));
    private final String example = "帮我生成一个客户管理模块，包含客户名称、联系人、手机号、所属行业、跟进状态，支持查询、导入导出和权限控制";
    private final TableDraft draft = designer.generate("客户管理", "offline");

    @Test void businessFieldsOnly() {
        var result = designer.generate(example, "offline");
        assertEquals("biz_customer", result.tableName());
        assertEquals("客户管理", result.comments());
        assertEquals(List.of("customer_name","contact","mobile","industry","follow_status"),
                result.fields().stream().map(Field::name).toList());
        assertEquals("follow_status", result.fields().getLast().dictionary());
        assertTrue(result.fields().getFirst().required());
        assertEquals(result, parse(JSON.readTree(JSON.writeValueAsString(result))));
    }

    @Test void informalGoalsWithoutFieldList() {
        var result = designer.generate("我想做一个发票管理，开票记录 invoice，帮我设计一下", "offline");
        assertEquals("biz_invoice", result.tableName());
        assertEquals("发票管理", result.comments());
        assertTrue(result.fields().stream().anyMatch(f -> f.name().equals("invoice_date") && f.type().equals("date")));
        assertTrue(result.fields().stream().anyMatch(f -> f.name().equals("tax_amount") && f.type().equals("decimal")));
        assertEquals(result, designer.generate("开票记录", "offline"));
        assertEquals("biz_device", designer.generate("做个设备台账", "offline").tableName());
        assertEquals("访客登记", designer.generate("帮我做一个访客登记", "offline").comments());
        assertEquals(2, designer.generate("发票管理，包含发票号码、税额", "offline").fields().size());
    }

    @Test void modelReceivesFreeTextWithoutOfflineGuessing() {
        var models = mock(TenantModels.class);
        var assistant = new TableDesigner(models);
        String goal = "我想做个展厅预约系统，字段你来决定";
        when(models.generateRemote(goal, 8)).thenReturn(draft);
        assertSame(draft, assistant.generate(goal, "remote", 8));
        verify(models).generateRemote(goal, 8);
        verifyNoMoreInteractions(models);
    }

    @Test void explicitTypesAndArbitrarySubjects() {
        var result = designer.generate("设备管理，字段为：名称（可选）、数量、采购日期、单价、入库时间、备注（仅表单）", "offline");
        assertEquals(List.of("varchar","int","date","decimal","datetime","text"),
                result.fields().stream().map(Field::type).toList());
        assertFalse(result.fields().getFirst().required());
        assertFalse(result.fields().getLast().inList());
        assertEquals("biz_product", designer.generate("商品管理", "offline").tableName());
        assertEquals("biz_sales_order", designer.generate("订单管理", "offline").tableName());
    }

    @Test void keepEnumerationsAndModifiersTogether() {
        var result = designer.generate("设备管理，字段包含设备编号（必填、可查询）、状态（在用、维修、报废）以及采购日期", "offline");
        assertEquals(List.of("device_code","status","purchase_date"), result.fields().stream().map(Field::name).toList());
        assertTrue(result.fields().getFirst().query());
        assertEquals("status", result.fields().get(1).dictionary());
        assertThrows(ServiceException.class, () -> designer.generate("设备包含状态（启用、停用", "offline"));
        assertThrows(ServiceException.class, () -> designer.generate("设备包含租户ID、密码", "offline"));
        assertThrows(ServiceException.class, () -> designer.generate("设备包含item1、item_1", "offline"));
    }

    @Test void rejectInvalidInputAndReservedNames() {
        for (String text : List.of("", "x".repeat(1001), "订单主子表", "未知模块", "客户包含",
                "客户包含手机号、手机号", "客户包含tenant_id", "客户包含id", "客户包含class",
                "客户包含姓名、a;--", "客户包含姓名、备注（必填）（仅列表）"))
            assertThrows(ServiceException.class, () -> designer.generate(text,"offline"), text);
        assertThrows(ServiceException.class, () -> designer.generate(example,"http"));
        assertThrows(ServiceException.class, () -> new LocalDesignModel("","", "", "").invoke("mock", 3, example));
        for (String name : List.of("gen_table", "sys_user", "1bad", "x".repeat(65), "sales;drop", "order"))
            assertThrows(ServiceException.class, () -> new TableDraft(name,"订单",draft.fields()).validate());
        assertThrows(ServiceException.class, () -> new TableDraft("test","订单",List.of()).validate());
        assertThrows(ServiceException.class, () -> new TableDraft("test","订单",Collections.nCopies(31, draft.fields().getFirst())).validate());
    }

    @Test void rejectPartialOrPrivilegedDrafts() {
        var good = JSON.writeValueAsString(draft);
        for (String bad : List.of(good.replace("varchar","sql"), good.replace("customer_name","tenant_id"),
                good.replace("customer_name","mobile"), good.replace("customer_name","select"),
                good.replace("\"query\":true,", ""), good.replace("\"query\":true", "\"query\":\"true\""),
                good.replace("\"inList\":true", "\"inList\":false"), good.replace("客户名称","<script>"),
                good.replace("\"fields\":", "\"sql\":\"SELECT 1\",\"fields\":"),
                good.replace("\"required\":", "\"izPk\":true,\"required\":")))
            assertThrows(ServiceException.class, () -> parse(JSON.readTree(bad)), bad);
    }

    @Test void tokenCountersKeepMissingUsageDistinctFromZero() {
        assertNull(LocalDesignModel.Usage.read(JSON.readTree("{}")).total());
        assertEquals(0L, LocalDesignModel.Usage.read(JSON.readTree("{\"total_tokens\":0}")).total());
        assertEquals(7L, LocalDesignModel.Usage.read(JSON.readTree("{\"prompt_tokens\":3,\"completion_tokens\":4}")).total());
        assertNull(LocalDesignModel.Usage.read(JSON.readTree("{\"total_tokens\":-1}")).total());
    }

    @Test void timeoutAndServiceCredential() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var authorization = new AtomicReference<String>();
        var body = new AtomicReference<String>();
        server.createContext("/v1/chat/completions", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
            // 不发送响应头，等待调用方超时
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            var local = new LocalDesignModel(url, "mock", "", "test-only-key");
            var result = local.invoke("mock", 1, example);
            assertEquals(LocalDesignModel.Outcome.TIMEOUT, result.outcome());
            assertEquals("Bearer test-only-key", authorization.get());
            assertFalse(body.get().contains("test-only-key"));
            assertFalse(result.toString().contains("test-only-key"));
        } finally {
            server.stop(0);
        }
    }

    @Test void localModelProtocolAndFailures() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var answer = new AtomicReference<>(JSON.writeValueAsString(draft));
        var request = new AtomicReference<String>();
        server.createContext("/v1/chat/completions", exchange -> {
            request.set(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
            byte[] body = JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content", answer.get())))));
            exchange.sendResponseHeaders(answer.get().equals("unavailable") ? 503 : 200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            for (String bad : List.of(url+"?url=bad",url.replace("127.0.0.1","external.invalid"),"file:///tmp/example"))
                assertFalse(new LocalDesignModel(bad,"mock","","").configured());
            var local = new LocalDesignModel(url,"mock","mock,second","");
            assertTrue(local.configured());
            assertEquals(draft, local.invoke("mock", 5, example).draft());
            var payload = JSON.readTree(request.get());
            assertEquals(example, payload.at("/messages/1/content").asString());
            assertEquals("mock", payload.at("/model").asString());
            assertEquals(3, payload.size());
            for (String bad : List.of("unavailable", "invalid-json", "{\"sql\":\"drop table\"}", "x".repeat(140000))) {
                answer.set(bad);
                assertNotEquals(LocalDesignModel.Outcome.SUCCESS, local.invoke("mock", 5, example).outcome());
            }
        } finally {
            server.stop(0);
        }
    }

    @Test void accessGuardAndNoWrites() {
        var auth = TableDesignController.class.getAnnotation(PreAuthorize.class).value();
        assertEquals("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_insert')", auth);
        var tables = mock(IGenTableService.class);
        var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
        var controller = new TableDesignController(designer) {{
            globalProperties = props;
            IService = tables;
        }};
        assertThrows(ServiceException.class, controller::capabilities);
        when(props.getGenerator().getEnable()).thenReturn(true);
        controller.capabilities();
        controller.draft(Map.of("mode","offline","description",example));
        assertThrows(ServiceException.class, () -> controller.draft(Map.of("mode","model","description",example,"url","bad")));
        verifyNoInteractions(tables);
        var data = Map.<String,Object>of("tableName",draft.tableName(),"comments",draft.comments(),"fields",draft.fields());
        when(tables.findAllByTableName()).thenReturn(List.of("BIZ_CUSTOMER")).thenReturn(List.of());
        assertThrows(ServiceException.class, () -> controller.validateDraft(data));
        controller.validateDraft(data);
        verify(tables,times(2)).findAllByTableName();
        verifyNoMoreInteractions(tables);
    }
}
