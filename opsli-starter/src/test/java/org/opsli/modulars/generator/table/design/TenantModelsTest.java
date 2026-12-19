package org.opsli.modulars.generator.table.design;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.table.design.TenantModels.Setting;
import org.opsli.modulars.generator.table.web.ModelController;
import org.opsli.modulars.generator.table.web.TableDesignController;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.prepost.PreAuthorize;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantModelsTest {
    private final JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""));
    private final LocalDesignModel client = mock(LocalDesignModel.class);
    private final UserModel source = new UserModel();
    private static final String BASE = "https://gateway.example.invalid";
    private final ModelCredentials credentials = new ModelCredentials(
            java.util.Base64.getEncoder().encodeToString(new byte[32]), BASE + "," + BASE + "/second/v1");
    private final TenantModels models = new TenantModels(client, db, credentials);
    private MockedStatic<UserUtil> session;

    @BeforeEach void init() {
        db.execute("""
                CREATE TABLE gen_ai_setting(tenant_id VARCHAR PRIMARY KEY,model_name VARCHAR,enabled BOOLEAN,
                timeout_seconds INT,daily_limit INT,version INT,updated_by VARCHAR)
                """);
        db.execute("""
                CREATE TABLE gen_ai_call(id VARCHAR PRIMARY KEY,tenant_id VARCHAR,user_id VARCHAR,
                model_name VARCHAR,purpose VARCHAR,outcome VARCHAR,started_at TIMESTAMP,elapsed_ms BIGINT,
                prompt_tokens BIGINT,completion_tokens BIGINT,total_tokens BIGINT)
                """);
        db.execute("CREATE TABLE gen_ai_provider(tenant_id VARCHAR PRIMARY KEY,endpoint VARCHAR,sealed_key VARCHAR)");
        source.setTenantId("0");
        source.setId("71");
        session = mockStatic(UserUtil.class);
        session.when(UserUtil::getUserBySource).thenReturn(source);
        when(client.configured()).thenReturn(true);
        when(client.models()).thenReturn(List.of("one","two"));
        when(client.defaultModel()).thenReturn("one");
        when(client.invoke(anyString(),anyInt(),anyString())).thenReturn(new LocalDesignModel.Reply(
                LocalDesignModel.Outcome.SUCCESS,new LocalDesignModel.Usage(4L,5L,9L),mock(TableDraft.class)));
    }

    @AfterEach void close() {
        session.close();
        db.execute("SHUTDOWN");
    }

    @Test void assistantDescribesOnlyTheEnabledModelAndNeverFallsBack() {
        assertEquals("one", models.capabilities().model());
        models.save(new Setting("two", true, 8, 1, 0));
        assertEquals("two", models.capabilities().model());
        models.generate("设备登记");
        assertThrows(ServiceException.class, () -> models.generate("设备登记"));
        models.save(new Setting("two", false, 8, 10, 1));
        assertEquals("", models.capabilities().model());
        assertThrows(ServiceException.class, () -> models.generate("设备登记"));
        verify(client, times(1)).invoke("two", 8, "设备登记");
    }

    @Test void platformDevelopersShareSettingsAndSwitchedSessionsAreDenied() {
        assertEquals("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_model')",
                ModelController.class.getAnnotation(PreAuthorize.class).value());
        assertTrue(models.available());
        models.save(new Setting("two",true,8,1,0));
        assertThrows(ServiceException.class, () -> models.save(new Setting("one",true,2,1,0)));
        assertThrows(ServiceException.class, () -> models.test(0));
        models.generate("虚构需求");
        assertEquals(1,models.configuration().usedToday());
        assertThrows(ServiceException.class, () -> models.test(1));
        source.setId("72");
        assertEquals(1, models.configuration().usedToday());
        assertEquals("two", models.configuration().setting().model());
        source.setTenantId("42");
        assertThrows(ServiceException.class, models::configuration);
        assertThrows(ServiceException.class, () -> models.history(7,1));
        assertThrows(ServiceException.class, () -> models.save(new Setting("one",false,5,20,0)));
        source.setTenantId("0");
        source.setSwitchTenantId("42");
        assertThrows(ServiceException.class, () -> models.generate("虚构需求"));
        assertThrows(ServiceException.class, () -> models.test(1));
        source.setSwitchTenantId(null);
        assertEquals("two",models.configuration().setting().model());
        var history = models.history(1,1);
        assertEquals(1,history.summary().calls());
        assertEquals(0,history.summary().tests());
        assertEquals("71",history.rows().getFirst().operator());
        assertFalse(history.toString().contains("虚构需求"));
        verify(client,times(1)).invoke(anyString(),anyInt(),anyString());
    }

    @Test void errorsAreCountedWithoutInventingUsageOrLeakingContent() {
        when(client.invoke(anyString(),anyInt(),anyString()))
                .thenReturn(LocalDesignModel.Reply.failure(LocalDesignModel.Outcome.TIMEOUT))
                .thenThrow(new IllegalStateException("private-body"));
        for (int i=0;i<2;i++) {
            var ex = assertThrows(ServiceException.class, () -> models.generate("private-input"));
            assertFalse(ex.getMessage().contains("private"));
        }
        var history = models.history(1,1);
        assertFalse(history.toString().contains("private"));
        assertEquals(2,history.summary().failed());
        assertNull(history.summary().tokens());
        assertEquals(0,history.summary().reported());
        assertEquals(2,models.configuration().usedToday());
    }

    @Test void unconfiguredOrStaleRequestsDoNotInitializeTenant() {
        when(client.configured()).thenReturn(false);
        assertThrows(ServiceException.class, () -> models.generate("虚构业务"));
        when(client.configured()).thenReturn(true);
        assertThrows(ServiceException.class, () -> models.test(1));
        when(client.defaultModel()).thenReturn("");
        assertThrows(ServiceException.class, () -> models.test(0));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM gen_ai_setting", Integer.class));
        assertEquals(0, models.configuration().usedToday());
        verify(client, never()).invoke(anyString(), anyInt(), anyString());
    }

    @Test void datesPagingAndAggregate() {
        for(int i=0;i<12;i++) models.test(0);
        assertEquals(10,models.history(1,1).rows().size());
        assertEquals(2,models.history(1,2).rows().size());
        db.update("UPDATE gen_ai_call SET started_at=DATEADD(DAY,-8,started_at)");
        assertEquals(0,models.configuration().usedToday());
        assertTrue(models.history(7,1).rows().isEmpty());
        assertEquals(108,models.history(30,1).summary().tokens());
    }

    @Test void inputsCannotSelectAnotherTenantOrEndpoint() {
        assertThrows(ServiceException.class,()->TenantModels.parse(Map.of("tenantId","42","version",0)));
        assertThrows(ServiceException.class,()->TenantModels.testVersion(Map.of("version",0,"url","other")));
        assertThrows(ServiceException.class,()->TenantModels.parse(Map.of("enabled",true,"model","one","dailyLimit",10,"timeoutSeconds",5,"version",0,"apiKey","x")));
        assertThrows(ServiceException.class,()->models.save(new Setting("unknown",true,10,4,0)));
        assertThrows(ServiceException.class,()->models.save(new Setting("two",true,21,4,0)));
        assertThrows(ServiceException.class,()->models.save(new Setting("two",true,10,0,0)));
        assertThrows(ServiceException.class,()->models.history(6,1));
        assertThrows(ServiceException.class,()->models.history(1,0));
        source.setTenantId(null);
        assertThrows(ServiceException.class,models::configuration);
        verify(client,never()).invoke(anyString(),anyInt(),anyString());
    }

    private Map<String,Object> custom(int version, String endpoint, String key) {
        return Map.of("model","sample/model","dailyLimit",12,"enabled",true,"timeoutSeconds",9,
                "version",version,"endpoint",endpoint,"apiKey",key);
    }

    @Test void normalizedTargetFitsDatabaseAndCanBeReused() {
        String path = BASE + "/" + "a".repeat(512 - BASE.length() - "/chat/completions".length() - 1);
        String master = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        ModelCredentials vault = new ModelCredentials(master, path);
        String target = vault.endpoint(path);
        assertEquals(512, target.length());
        assertEquals(target, vault.endpoint(target));
        assertFalse(new ModelCredentials(master, path + "b").ready());
    }

    @Test void authenticatedStorageAndTrustedTargets() {
        String address = credentials.endpoint(BASE);
        for (String other : List.of("http://gateway.example.invalid",BASE+".invalid",BASE+"?key=x",BASE+"#x",
                BASE+"/v1/../chat/completions",BASE+"/v1%2Fchat/completions",BASE+"/something",
                "https://name@gateway.example.invalid",BASE+":99","file:///tmp/model"))
            assertThrows(ServiceException.class, () -> credentials.endpoint(other), other);
        String first = credentials.seal("41",address,"fake-credential");
        String second = credentials.seal("41",address,"fake-credential");
        assertNotEquals(first,second);
        assertEquals("fake-credential",credentials.open("41",address,first));
        assertThrows(ServiceException.class, () -> credentials.open("42",address,first));
        assertThrows(ServiceException.class, () -> credentials.open("41",BASE+"/second/v1",first));
        assertThrows(ServiceException.class, () -> credentials.open("41",address,first.substring(0,first.length()-4)));
        assertFalse(new ModelCredentials("bad-key",BASE).ready());
        assertFalse(new ModelCredentials("","").ready());
    }

    @Test void customLifecycleAndConsent() {
        when(client.configured()).thenReturn(false);
        when(client.defaultModel()).thenReturn("");
        assertThrows(ServiceException.class, () -> models.saveCustom(custom(0,BASE,"")));
        assertEquals(0,models.configuration().setting().version());
        models.saveCustom(custom(0,BASE,"fake-credential"));
        String cipher = db.queryForObject("SELECT sealed_key FROM gen_ai_provider", String.class);
        assertFalse(cipher.contains("fake-credential"));
        assertTrue(models.configuration().keyConfigured());
        assertFalse(models.configuration().toString().contains("fake-credential"));
        assertTrue(models.capabilities().remoteModel());
        assertFalse(models.capabilities().localModel());
        assertThrows(ServiceException.class, () -> models.generate("本机请求禁止外发"));
        assertThrows(ServiceException.class, () -> models.generateRemote("旧版本",0));
        assertThrows(ServiceException.class, () -> models.saveCustom(custom(1,BASE+"/second/v1","")));
        assertThrows(ServiceException.class, () -> models.saveCustom(custom(0,BASE,"other")));
        assertEquals(1,models.configuration().setting().version());
        assertEquals(0,models.configuration().usedToday());
        models.saveCustom(custom(1,BASE+"/v1",""));
        assertEquals(cipher, db.queryForObject("SELECT sealed_key FROM gen_ai_provider", String.class));
        var reply = new LocalDesignModel.Reply(LocalDesignModel.Outcome.SUCCESS,
                new LocalDesignModel.Usage(2L,3L,5L),mock(TableDraft.class));
        when(client.request(eq(java.net.URI.create(BASE+"/v1/chat/completions")),eq("fake-credential"),
                eq("sample/model"),eq(9),anyString())).thenReturn(reply);
        assertEquals(5,models.test(2).tokens());
        assertSame(reply.draft(),models.generateRemote("客户管理",2));
        assertEquals(2,models.configuration().usedToday());
        source.setSwitchTenantId("42");
        assertThrows(ServiceException.class,models::configuration);
        assertThrows(ServiceException.class, () -> models.generateRemote("虚构",2));
        source.setSwitchTenantId(null);
        models.saveCustom(custom(2,BASE+"/second/v1","replacement"));
        assertNotEquals(cipher, db.queryForObject("SELECT sealed_key FROM gen_ai_provider", String.class));
        assertThrows(ServiceException.class, () -> models.removeCustom(2));
        models.removeCustom(3);
        assertFalse(models.configuration().keyConfigured());
        assertFalse(models.configuration().setting().enabled());
        assertEquals(2,models.history(1,1).summary().calls());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM gen_ai_provider",Integer.class));
    }

    @Test void revisionControllerThroughTenantServiceAndLoopbackModel() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var answers = new java.util.ArrayDeque<>(List.of("""
                {"update":[{"name":"invoice_no","required":true}],"add":[],"remove":[]}
                """, """
                {"update":[{"name":"invoice_no","query":true}],"add":[],"remove":[]}
                """, "invalid"));
        server.createContext("/v1/chat/completions", exchange -> {
            exchange.getRequestBody().readAllBytes();
            var bytes = TableDraft.JSON.writeValueAsBytes(Map.of("usage", Map.of("total_tokens", 7),
                    "choices", List.of(Map.of("message", Map.of("content", answers.remove())))));
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            var service = new TenantModels(new LocalDesignModel(url,"mock","",""),db,credentials);
            var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
            when(props.getGenerator().getEnable()).thenReturn(true);
            var controller = new TableDesignController(new TableDesigner(service)) {{ globalProperties = props; }};
            var draft = new TableDraft("biz_invoice","开票记录",List.of(
                    new TableDraft.Field("invoice_no","票号","varchar",false,false,true,true,"")));
            for (var instruction : List.of("票号必填","票号可查询","无效建议")) {
                var request = Map.<String,Object>of("draft", TableDraft.JSON.convertValue(draft, Map.class),
                        "mode","model","version",0,"instruction",instruction);
                if (instruction.equals("无效建议")) {
                    assertThrows(ServiceException.class, () -> controller.revise(request));
                } else {
                    draft = (TableDraft) controller.revise(request).getData();
                    assertTrue(draft.fields().getFirst().required());
                }
            }
            assertTrue(draft.fields().getFirst().query());
            var summary = service.history(1,1).summary();
            assertEquals(3,summary.calls());
            assertEquals(2,summary.success());
            assertEquals(1,summary.failed());
            assertEquals(21L,summary.tokens());
        } finally {
            server.stop(0);
        }
    }

    @Test void revisionsShareQuotaAndCheckDestinationAndVersion() {
        var base = new TableDesigner(models).generate("客户管理", "offline");
        var reply = new LocalDesignModel.Reply(LocalDesignModel.Outcome.SUCCESS,
                new LocalDesignModel.Usage(2L,3L,5L),base);
        models.save(new Setting("two",true,8,1,0));
        when(client.revise(null,null,"two",8,"新增备注",base)).thenReturn(reply);
        assertThrows(ServiceException.class, () -> models.revise("新增备注",base,0,false));
        assertThrows(ServiceException.class, () -> models.revise("新增备注",base,1,true));
        assertEquals(0,models.configuration().usedToday());
        assertSame(base,models.revise("新增备注",base,1,false));
        assertThrows(ServiceException.class, () -> models.generate("订单管理"));
        assertEquals(5L,models.history(1,1).summary().tokens());
        assertFalse(models.history(1,1).toString().contains("新增备注"));
        source.setSwitchTenantId("42");
        assertThrows(ServiceException.class, () -> models.saveCustom(custom(0,BASE,"fake-credential")));
        source.setSwitchTenantId(null);
        models.saveCustom(custom(1,BASE,"fake-credential"));
        assertThrows(ServiceException.class, () -> models.revise("新增备注",base,2,false));
        assertEquals(1,models.configuration().usedToday());
        when(client.revise(java.net.URI.create(BASE+"/v1/chat/completions"),"fake-credential",
                "sample/model",9,"新增备注",base)).thenReturn(reply);
        assertSame(base,models.revise("新增备注",base,2,true));
        assertEquals(2,models.history(1,1).summary().calls());
    }

    @Test void lastQuotaIsSharedAcrossInstances() throws Exception {
        models.save(new Setting("one",true,4,1,0));
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> invoke = () -> {
                try(var scope = mockStatic(UserUtil.class)) {
                    scope.when(UserUtil::getUserBySource).thenReturn(source);
                    start.await(5,TimeUnit.SECONDS);
                    try {
                        new TenantModels(client,db,credentials).test(1);
                        return true;
                    } catch (ServiceException ex) {
                        assertTrue(ex.getMessage().contains("额度"));
                        return false;
                    }
                }
            };
            var first = pool.submit(invoke);
            var second = pool.submit(invoke);
            assertNotEquals(first.get(8,TimeUnit.SECONDS),second.get(8,TimeUnit.SECONDS));
        }
        assertEquals(1,models.configuration().usedToday());
        verify(client).invoke(anyString(),anyInt(),anyString());
    }

    @Test void relationDesignAndScopedRevisionsUseOneRequestEach() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var sent = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var answer = new java.util.concurrent.atomic.AtomicReference<String>();
        var json = TableDraft.JSON;
        server.createContext("/v1/chat/completions", exchange -> {
            sent.add(json.readTree(exchange.getRequestBody().readAllBytes()).at("/messages/1/content").asString());
            var bytes = json.writeValueAsBytes(Map.of("usage", Map.of("total_tokens", 7),
                    "choices", List.of(Map.of("message", Map.of("content", answer.get())))));
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            var service = new TenantModels(new LocalDesignModel(url,"mock","",""),db,credentials);
            var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
            when(props.getGenerator().getEnable()).thenReturn(true);
            var controller = new TableDesignController(new TableDesigner(service)) {{ globalProperties = props; }};
            var fields = List.of(new TableDraft.Field("status","状态","varchar",false,false,true,true,"status_code",
                    List.of(new org.opsli.core.utils.TenantDictionary.Option("启用","1"),
                            new org.opsli.core.utils.TenantDictionary.Option("停用","0"))));
            var single = new TableDraft("biz_invoice","开票记录",fields);
            var pair = new TableDraft(single.tableName(),single.comments(),fields,
                    new TableDraft.Detail("biz_line","明细","invoice_id",fields));
            var request = Map.<String,Object>of("description","发票主子表","mode","model","relations",true);
            assertTrue(service.capabilities().relations());
            assertThrows(ServiceException.class, () -> controller.draft(Map.of("description","发票主子表","mode","model")));
            assertThrows(ServiceException.class, () -> service.design("旧版本",5,true));
            assertThrows(ServiceException.class, () -> controller.draft(Map.of("description","发票","mode","remote","relations",true)));
            assertTrue(sent.isEmpty());
            answer.set(json.writeValueAsString(single));
            assertEquals(single, controller.draft(Map.of("description","登记发票","mode","model","relations",true)).getData());
            assertFalse(json.valueToTree(single).has("detail"));
            answer.set(json.writeValueAsString(pair));
            assertEquals(pair, controller.draft(request).getData());
            assertEquals(2, sent.size());
            var draft = pair;
            for (var scope : List.of("detail","main")) {
                var empty = Map.of("add",List.of(),"remove",List.of(),"update",List.of());
                var change = Map.of("add",List.of(),"remove",List.of(),"update",List.of(Map.of("name","status","required",true)));
                answer.set(json.writeValueAsString(Map.of("main",scope.equals("main") ? change : empty,
                        "detail",scope.equals("detail") ? change : empty)));
                draft = (TableDraft) controller.revise(Map.of("mode","model","version",0,"draft",
                        json.convertValue(draft, Map.class),"instruction",scope+" 状态必填")).getData();
                assertEquals(scope.equals("main"),draft.fields().getFirst().required());
                assertTrue(draft.detail().fields().getFirst().required());
                assertEquals(2,draft.detail().fields().getFirst().options().size());
                assertFalse(sent.getLast().contains("options"));
                assertFalse(sent.getLast().contains("启用"));
            }
            assertTrue(json.readTree(sent.getLast()).at("/draft/detail/fields/0/required").asBoolean());
            answer.set("""
                    {"add":[],"remove":["status"],"update":[]}
                    """);
            assertThrows(ServiceException.class, () -> service.revise("歧义修改",pair,0,false));
            answer.set(json.writeValueAsString(pair));
            assertThrows(ServiceException.class, () -> service.generate("旧客户端"));
            assertEquals(6,sent.size());
            var summary = service.history(1,1).summary();
            assertEquals(6, summary.calls());
            assertEquals(2, summary.failed());
            assertEquals(42L, summary.tokens());
        } finally {
            server.stop(0);
        }
    }
}
