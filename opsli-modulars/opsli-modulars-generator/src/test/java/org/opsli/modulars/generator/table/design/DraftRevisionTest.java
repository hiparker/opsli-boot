package org.opsli.modulars.generator.table.design;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.table.web.TableDesignController;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.opsli.modulars.generator.table.design.TableDraft.*;

class DraftRevisionTest {
    private final TableDraft base = new TableDraft("biz_invoice", "开票记录", List.of(
            new Field("invoice_no", "手动修改的票号", "varchar", false, true, true, true, ""),
            new Field("notes", "备注", "text", false, false, false, true, "")));
    private final String patch = """
            {"add":[{"name":"paid","label":"收款额","type":"decimal","required":false,
            "query":false,"inList":true,"inForm":true,"dictionary":""}],
            "update":[{"name":"invoice_no","required":true}],"remove":["notes"]}
            """;

    @Test void successiveRequestsUseCurrentSchemaOnly() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var answer = new AtomicReference<>(patch);
        var input = new AtomicReference<byte[]>();
        server.createContext("/v1/chat/completions", exchange -> {
            input.set(exchange.getRequestBody().readAllBytes());
            var body = JSON.writeValueAsBytes(Map.of("usage", Map.of("total_tokens", 15),
                    "choices", List.of(Map.of("message", Map.of("content", answer.get())))));
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            var client = new LocalDesignModel(url, "mock", "", "");
            var first = client.revise(null, null, "mock", 5, "加收款额，票号必填，删除备注", base).draft();
            assertEquals(List.of("invoice_no", "paid"), first.fields().stream().map(Field::name).toList());
            assertTrue(first.fields().getFirst().required());
            assertFalse(base.fields().getFirst().required());
            assertEquals("手动修改的票号", first.fields().getFirst().label());
            answer.set("""
                    {"update":[{"name":"paid","query":true}],"add":[],"remove":[]}
                    """);
            var second = client.revise(null, null, "mock", 5, "收款额可查询", first).draft();
            assertTrue(second.fields().getLast().query());
            assertEquals(first.fields().getFirst(), second.fields().getFirst());
            var messages = JSON.readTree(input.get()).path("messages");
            assertEquals(2, messages.size());
            assertEquals(DraftRevision.GUIDE, messages.at("/0/content").asString());
            var sent = JSON.readTree(messages.at("/1/content").asString());
            assertEquals(2, sent.size());
            assertEquals(first, parse(sent.path("draft")));
            assertEquals("收款额可查询", sent.path("instruction").asString());
            for (var bad : List.of(JSON.writeValueAsString(base), "null", "{}", patch.replace("paid", "tenant_id"),
                    patch.replace("notes", "missing"), patch.replace("notes", "invoice_no"),
                    patch.replace("paid", "notes"), patch.replace("paid", "invoice_no"),
                    patch.replace("required", "permissions"), patch.replace("true}", "\"true\"}"),
                    patch.replace("true}", "null}"), patch.replace("true}", "true,\"sql\":\"bad\"}"),
                    patch.replace("true}", "true,\"inForm\":false}"))) {
                answer.set(bad);
                var rejected = client.revise(null, null, "mock", 5, "无效响应", base);
                assertEquals(LocalDesignModel.Outcome.INVALID, rejected.outcome(), bad);
                assertNull(rejected.draft());
                assertEquals(15L, rejected.usage().total());
            }
        } finally {
            server.stop(0);
        }
    }

    @Test void rejectInvalidOrAmbiguousChanges() {
        for (var bad : List.of("""
                {"add":[],"update":[],"remove":["invoice_no","notes"]}
                """, """
                {"add":[],"update":[{"name":"notes","label":"新版"},{"name":"notes","query":true}],"remove":[]}
                """, """
                {"add":[],"update":[{"name":"missing","label":"新列"}],"remove":[]}
                """))
            assertThrows(ServiceException.class, () -> DraftRevision.apply(base, JSON.readTree(bad)));
        assertEquals(base, DraftRevision.apply(base, JSON.readTree("""
                {"add":[],"update":[],"remove":[]}
                """)));
    }

    @Test void rejectInvalidRequestsBeforeCallingModel() {
        var models = mock(TenantModels.class);
        var designer = new TableDesigner(models);
        for (String bad : List.of(" ", "x".repeat(1001)))
            assertThrows(ServiceException.class, () -> designer.revise(bad, "model", 0, base));
        assertThrows(ServiceException.class, () -> designer.revise("增加备注", "offline", 0, base));
        assertThrows(ServiceException.class, () -> designer.revise("增加备注", "remote", -1, base));
        assertThrows(ServiceException.class, () -> designer.revise("增加备注", "remote", 1, Map.of("sql","bad")));
        var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
        var controller = new TableDesignController(designer) {{ globalProperties = props; }};
        var data = Map.of("tableName",base.tableName(),"comments",base.comments(),"fields",base.fields());
        var input = Map.<String,Object>of("mode","remote","version",2,"instruction"," 增加备注 ","draft",data);
        assertThrows(ServiceException.class, () -> controller.revise(input));
        when(props.getGenerator().getEnable()).thenReturn(true);
        assertThrows(ServiceException.class, () -> controller.revise(Map.of("mode","remote","draft",data)));
        try (var users = mockStatic(UserUtil.class)) {
            var user = new UserModel();
            user.setUsername("designer");
            users.when(UserUtil::getUser).thenReturn(user);
            when(props.isEnableDemo()).thenReturn(true);
            assertThrows(ServiceException.class, () -> controller.revise(input));
            verifyNoInteractions(models);
            when(props.isEnableDemo()).thenReturn(false);
            controller.revise(input);
            verify(models).revise("增加备注", base, 2, true);
        }
    }
}
