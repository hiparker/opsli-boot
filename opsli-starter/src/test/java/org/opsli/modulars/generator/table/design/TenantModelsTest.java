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
import org.opsli.modulars.search.AiFilterController;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
        db.execute("CREATE TABLE gen_ai_global(id INT PRIMARY KEY,enabled BOOLEAN,allowed_endpoints TEXT,allowlist_enabled BOOLEAN,"
                + "key_initialized BOOLEAN DEFAULT FALSE,version INT DEFAULT 0,updated_by VARCHAR)");
        db.update("INSERT INTO gen_ai_global(id) VALUES(1)");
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

    @Test void managementEndpointsRequireBothAuthoritiesAndUnswitchedPlatform() throws Exception {
        var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
        when(props.getGenerator().getEnable()).thenReturn(true);
        var target = new ModelController(models);
        ReflectionTestUtils.setField(target, "globalProperties", props);
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        var controller = (ModelController) factory.getProxy();
        try {
            var context = SecurityContextHolder.createEmptyContext();
            SecurityContextHolder.setContext(context);
            for (String permission : List.of("dev_generator_select", "dev_generator_model", "system_options_update")) {
                context.setAuthentication(new TestingAuthenticationToken("actor", "", permission));
                assertThrows(AccessDeniedException.class, controller::configuration);
                assertThrows(AccessDeniedException.class, () -> controller.history(1, 1, "", ""));
                assertThrows(AccessDeniedException.class, () -> controller.usage(1));
                assertThrows(AccessDeniedException.class, () -> controller.testConnection(Map.of()));
            }
            context.setAuthentication(new TestingAuthenticationToken("actor", "",
                    "dev_generator_select", "dev_generator_model"));
            assertEquals(0, controller.configuration().getCode());
            assertThrows(AccessDeniedException.class,controller::globalSettings);
            assertThrows(AccessDeniedException.class,() -> controller.initializeKey(Map.of("version",0)));
            assertThrows(AccessDeniedException.class,() -> controller.saveGlobalSettings(Map.of()));
            var mvc = MockMvcBuilders.standaloneSetup(controller).build();
            mvc.perform(get("/v1/generator/models/history").param("days", "7").param("page", "1"))
                    .andExpect(status().isOk());
            mvc.perform(get("/v1/generator/models/usage").param("days", "30"))
                    .andExpect(status().isOk());
            source.setSwitchTenantId("42");
            assertThrows(ServiceException.class, controller::configuration);
            assertThrows(ServiceException.class, () -> controller.history(1, 1, "", ""));
            assertThrows(ServiceException.class, () -> controller.usage(1));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test void usageAndFiltersCountTheWholePeriodWithoutCallingTheModel() {
        assertTrue(models.usage(1).isEmpty());
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).atStartOfDay();
        for (int i = 0; i < 16; i++) {
            db.update("INSERT INTO gen_ai_call(id,tenant_id,user_id,model_name,purpose,outcome,started_at,total_tokens)"
                            + " VALUES(?,?,?,?,?,?,?,?)",
                    "id-" + i, i == 15 ? "42" : "0", "71", "one", i == 14 ? "IMPORT" : "FILTER",
                    i == 11 ? "PENDING" : i == 12 ? "SUCCESS" : "TIMEOUT",
                    i == 13 ? today.minusDays(1) : today, i == 12 ? 21L : null);
        }
        var usage = models.usage(1);
        assertEquals(2, usage.size());
        assertEquals(new TenantModels.UsageGroup("FILTER", new TenantModels.Summary(13,1,11,0,21L,1)), usage.getFirst());
        assertNull(usage.getLast().summary().tokens());
        assertEquals(14, models.usage(7).getFirst().summary().calls());
        var failed = models.history(1,2,"FILTER","FAILED");
        assertEquals(11, failed.summary().calls());
        assertEquals(1, failed.rows().size());
        assertEquals("TIMEOUT", failed.rows().getFirst().outcome());
        assertEquals(1, models.history(1,1,"","PENDING").summary().calls());
        assertEquals(1, models.history(1,1,"FILTER","SUCCESS").summary().calls());
        assertTrue(models.history(1,1,"IMPORT","SUCCESS").rows().isEmpty());
        assertThrows(ServiceException.class, () -> models.usage(0));
        assertThrows(ServiceException.class, () -> models.history(1,1,"UNKNOWN",""));
        assertThrows(ServiceException.class, () -> models.history(1,1,"","UNKNOWN"));
        verifyNoInteractions(client);
    }

    @Test void usageAndLogsRejectTenantAndBothSwitchedIdentities() {
        source.setTenantId("42");
        assertThrows(ServiceException.class, () -> models.usage(1));
        source.setTenantId("0");
        source.setSwitchTenantId("42");
        assertThrows(ServiceException.class, () -> models.usage(7));
        source.setSwitchTenantId(null);
        source.setSwitchTenantUserId("72");
        assertThrows(ServiceException.class, () -> models.usage(30));
        assertThrows(ServiceException.class, () -> models.history(1,1,"FILTER","SUCCESS"));
        assertThrows(ServiceException.class, models::configuration);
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

    @Test void followUpSendsOnlyApprovedValuesAndRequestOnce() throws Exception {
        var received = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            received.add(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            var patch = "{\"buyer_LIKE\":null,\"code_LIKE\":[\"AI330\",\"AI331\"],\"issued_BEGIN\":\"2026-11-01\"}";
            var body = TableDraft.JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content", patch)))));
            exchange.sendResponseHeaders(200,body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            var service = new TenantModels(new LocalDesignModel(url,"mock","",""),db,credentials);
            service.save(new Setting("mock",true,5,1,0));
            source.setTenantId("42");
            var base = Map.of("buyer_LIKE",List.of("星河办公","青禾商贸"),"code_LIKE","AI330");
            var follow = new FilterSchema(new String[]{"buyer:LIKE:text:购方","issued:RANGE:date:开票日期",
                    "code:LIKE:text:发票号"}).withCurrent(base);
            String text = "不限购方，从十一月起，发票号包含 AI330 或 AI331";
            assertEquals(Map.of("code_LIKE",List.of("AI330","AI331"),"issued_BEGIN","2026-11-01"),service.filter(text,1,false,follow));
            assertThrows(ServiceException.class, () -> service.filter(text,1,false,follow));
            assertEquals(1, received.size());
            var messages = TableDraft.JSON.readTree(received.getFirst()).get("messages");
            assertEquals(2, messages.size());
            assertFalse(messages.get(0).get("content").asString().contains("星河办公"));
            assertEquals(TableDraft.JSON.valueToTree(Map.of("current",base,"request",text)),
                    TableDraft.JSON.readTree(messages.get(1).get("content").asString()));
            var logs = db.queryForList("select * from gen_ai_call where purpose='FILTER'");
            assertEquals(1, logs.size());
            assertFalse(logs.toString().contains("AI330") || logs.toString().contains(text));
        } finally {
            server.stop(0);
        }
    }

    @Test void filterExplainsMissingDisabledAndRemovedModelsWithoutInvokingThem() {
        when(client.defaultModel()).thenReturn("");
        assertEquals("平台尚未配置可用模型", models.filterAvailability().reason());
        models.save(new Setting("one", false, 5, 3, 0));
        assertEquals("平台尚未启用模型调用", models.filterAvailability().reason());
        models.save(new Setting("one", true, 5, 3, 1));
        when(client.models()).thenReturn(List.of("two"));
        assertEquals("平台当前选择的模型不可用，请联系管理员检查配置", models.filterAvailability().reason());
        assertEquals(0, db.queryForObject("select count(*) from gen_ai_call", Integer.class));
    }

    @Test void businessFilterUsesOnePlatformCallWithoutDesignPrivilegesOrStoredText() throws Exception {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            var messages = TableDraft.JSON.readTree(exchange.getRequestBody().readAllBytes()).get("messages");
            assertEquals(2, messages.size());
            assertTrue(messages.get(0).get("content").asString().contains("buyer_LIKE"));
            assertFalse(messages.toString().contains("tenantId"));
            assertEquals("查星河", messages.get(1).get("content").asString());
            var reply = calls.incrementAndGet() == 1 ? "{\"buyer_LIKE\":\"星河\"}" : "{\"tenantId\":\"42\"}";
            var body = TableDraft.JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content", reply))),
                    "usage", Map.of("total_tokens", 7)));
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            var service = new TenantModels(new LocalDesignModel(url,"mock","",""),db,credentials);
            service.save(new Setting("mock",true,5,2,0));
            source.setTenantId("42");
            var schema = new FilterSchema(new String[]{"buyer:LIKE:text:购方"});
            assertThrows(ServiceException.class, service::configuration);
            var handlers = mock(RequestMappingHandlerMapping.class);
            when(handlers.getHandlerMethods()).thenReturn(Map.of(RequestMappingInfo.paths("/findPage").build(),
                    new HandlerMethod(new AiFilterTest.ListController(), AiFilterTest.ListController.class.getMethod("findPage"))));
            var controller = new AiFilterController(service, () -> handlers);
            SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("user","", "biz_invoice_select"));
            assertEquals(new TenantModels.FilterAvailability(true,false,1,null),
                    controller.capabilities("biz/invoice").getData());
            assertThrows(ServiceException.class, () -> service.filter("查星河",0,false,schema));
            assertThrows(ServiceException.class, () -> service.filter("查星河",1,true,schema));
            assertEquals(0, calls.get());
            assertEquals(Map.of("buyer_LIKE","星河"),controller.parse(Map.of(
                    "resource","biz/invoice","text","查星河","version",1,"remote",false)).getData());
            assertTrue(service.filterAvailability().enabled());
            assertThrows(ServiceException.class, () -> service.filter("查星河",1,false,schema));
            source.setTenantId("17");
            assertEquals(new TenantModels.FilterAvailability(false,false,1,"平台今日 AI 调用额度已用完，北京时间零点重置"),
                    controller.capabilities("biz/invoice").getData());
            assertThrows(ServiceException.class, () -> service.filter("查星河",1,false,schema));
            assertEquals(2, calls.get());
            var rows = db.queryForList("select * from gen_ai_call where user_id='71' and tenant_id='0' and purpose='FILTER' and total_tokens=7");
            assertEquals(2,rows.size());
            assertFalse(rows.toString().contains("星河"));
            assertTrue(rows.toString().contains("INVALID"));
        } finally {
            SecurityContextHolder.clearContext();
            server.stop(0);
        }
    }

    @Test void smartImportOnlySendsPendingHeadersAndAcceptsUniqueDeclaredTargets() {
        var input = new HeaderMapping(List.of("客户名称","对接人","忽略项","备用负责人"),
                List.of("name","","-",""),List.of(
                new org.opsli.core.base.controller.SmartExcel.Column("name","名称",true,"文本"),
                new org.opsli.core.base.controller.SmartExcel.Column("contact","联系人",true,"文本")));
        assertFalse(input.input().contains("客户名称"));
        assertFalse(input.input().contains("忽略项"));
        assertTrue(input.input().contains("对接人"));
        assertEquals(Map.of("2","contact"),input.parse(TableDraft.JSON.readTree("{\"2\":\"contact\"}")));
        for (String json:List.of("{\"2\":\"name\"}","{\"2\":\"tenantId\"}","{\"1\":\"contact\"}",
                "{\"3\":\"contact\"}","{\"2\":\"contact\",\"4\":\"contact\"}","[]"))
            assertThrows(ServiceException.class, ()->input.parse(TableDraft.JSON.readTree(json)));
        source.setTenantId("9");
        when(client.filter(isNull(),isNull(),eq("one"),eq(20),eq(input.input()),same(input)))
                .thenReturn(new LocalDesignModel.Reply(LocalDesignModel.Outcome.SUCCESS,
                        new LocalDesignModel.Usage(2L,3L,5L),null,Map.of("2","contact")));
        assertEquals(Map.of("2","contact"),models.matchHeaders(0,false,input));
        assertEquals("IMPORT",db.queryForObject("select purpose from gen_ai_call",String.class));
        assertThrows(ServiceException.class,()->models.matchHeaders(0,true,input));
    }

    @Test void deploymentAndNewInstallFailClosedWithoutAUsableKey(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        var path = tmp.toRealPath().resolve("private");
        var missing = new ModelCredentials("", "", "");
        assertEquals("NO_DIRECTORY", missing.keyState(false));
        assertEquals("RESTORE", new ModelCredentials("invalid", "",path.toString()).keyState(false));
        var file = new ModelCredentials("", "", path.toString());
        assertFalse(file.allowed("https://localhost"));
        assertFalse(file.allowed("https://foo.local"));
        assertThrows(ServiceException.class, () -> file.validateEndpoints(List.of(BASE + "/v1?key=x")));
        assertThrows(ServiceException.class, () -> file.validateEndpoints(List.of("https://user@gateway.example.invalid")));
        assertThrows(ServiceException.class, () -> file.validateEndpoints(java.util.Collections.nCopies(33,BASE)));
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> create = () -> {
                try { file.initializeKey(); return true; }
                catch (ServiceException ignored) { return false; }
            };
            var one = pool.submit(create);
            var two = pool.submit(create);
            assertNotEquals(one.get(5,TimeUnit.SECONDS),two.get(5,TimeUnit.SECONDS));
            assertEquals("READY",file.keyState(true));
            java.nio.file.Files.setPosixFilePermissions(path.resolve("model.key"),
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));
            assertEquals("RESTORE",file.keyState(true));
            assertFalse(file.scoped(BASE+"/v1/chat/completions").ready());
        } finally {
            pool.shutdownNow();
        }
    }

    private void asAdmin(Runnable test) {
        String previous = UserUtil.SUPER_ADMIN;
        try {
            UserUtil.SUPER_ADMIN = "test-admin";
            source.setUsername(UserUtil.SUPER_ADMIN);
            test.run();
        } finally {
            UserUtil.SUPER_ADMIN = previous;
        }
    }

    @Test void globalStopBlocksEveryNewInvocationBeforeQuotaAndPreservesSettings() {
        asAdmin(() -> {
            models.save(new Setting("two", true, 8, 7, 0));
            var global = models.globalSettings();
            assertTrue(global.view().enabled());
            assertEquals("EXTERNAL", global.view().keyState());
            global.save(Map.of("enabled", false, "version", 0, "endpoints", List.of(BASE)));
            assertFalse(models.configuration().globalEnabled());
            assertTrue(models.configuration().setting().enabled());
            assertFalse(models.available());
            assertFalse(models.filterStatus().enabled());
            assertEquals("平台已关闭 AI 服务", models.filterAvailability().reason());
            assertThrows(ServiceException.class, () -> models.generate("测试"));
            assertThrows(ServiceException.class, () -> models.test(1));
            assertThrows(ServiceException.class, () -> models.analyze("按客户汇总",1,false,
                    new AnalysisSchema(AiFilterTest.BusinessList.class),"a".repeat(32)));
            assertThrows(ServiceException.class, () -> models.generateRemote("测试",1));
            var headers = new HeaderMapping(List.of("姓名"),List.of(""),List.of(
                    new org.opsli.core.base.controller.SmartExcel.Column("name","名称",true,"文本")));
            var schema = mock(FilterSchema.class);
            when(schema.input("测试")).thenReturn("测试");
            source.setTenantId("9");
            assertThrows(ServiceException.class, () -> models.matchHeaders(1,false,headers));
            assertThrows(ServiceException.class, () -> models.filter("测试",1,false,schema));
            source.setTenantId("0");
            assertEquals(0,models.history(1,1).summary().calls());
            verify(client,never()).invoke(anyString(),anyInt(),anyString());
            assertThrows(ServiceException.class, () -> global.save(Map.of("enabled",true,"version",0,"endpoints",List.of())));
            assertFalse(global.view().enabled());
            global.save(Map.of("enabled", true, "version", 1, "endpoints", List.of()));
            assertTrue(models.available());
            models.generate("测试");
            assertEquals(1, models.configuration().usedToday());
        });
    }

    @Test void globalPolicyCannotExpandDeploymentOrBypassPlatformIdentity() {
        var global = models.globalSettings();
        assertThrows(ServiceException.class, global::view);
        asAdmin(() -> {
            source.setSwitchTenantId("13");
            assertThrows(ServiceException.class, global::view);
            assertThrows(ServiceException.class, () -> global.initializeKey(0));
            source.setSwitchTenantId(null);
            for (var bad : List.of(List.of("https://other.example.invalid"),List.of(BASE,BASE+"/v1"),
                    List.of(BASE+"?apiKey=x"), List.of("http://example.invalid"))) {
                assertThrows(ServiceException.class, () -> global.save(Map.of("enabled",true,"endpoints",bad,"version",0)));
            }
            assertThrows(ServiceException.class, () -> global.initializeKey(0));
            models.saveCustom(custom(0,BASE,"fake-credential"));
            global.save(Map.of("enabled",true,"endpoints",List.of(),"version",0));
            assertFalse(models.capabilities().remoteModel());
            assertFalse(models.configuration().customReady());
            assertTrue(models.configuration().keyConfigured());
            assertThrows(ServiceException.class, () -> models.test(1));
            assertEquals(0, models.configuration().usedToday());
        });
    }

    @Test void publicServiceNeedsOnlyOneAddressAndAllowlistCanBeReenabled() {
        when(client.configured()).thenReturn(false);
        var vault = new ModelCredentials(java.util.Base64.getEncoder().encodeToString(new byte[32]), "");
        var service = new TenantModels(client, db, vault);
        var global = service.globalSettings();
        asAdmin(() -> {
            assertFalse(global.view().enabled());
            assertFalse(global.view().allowlistEnabled());
            assertTrue(service.configuration().customReady());
            global.save(Map.of("enabled", true, "allowlistEnabled", false, "version", 0));
            service.saveCustom(custom(0, BASE, "fake-credential"));
            assertTrue(service.capabilities().remoteModel());
            assertEquals(new TenantModels.FilterAvailability(true,true,1,null), service.filterAvailability());
            String another = BASE + "/second/v1";
            global.save(Map.of("enabled", true, "allowlistEnabled", true, "version", 1, "endpoints", List.of(another)));
            assertFalse(service.configuration().permitted());
            assertEquals("平台未允许当前模型服务地址，请联系管理员", service.filterAvailability().reason());
            assertThrows(ServiceException.class, () -> service.test(1));
            assertEquals(0, service.configuration().usedToday());
            assertThrows(ServiceException.class, () -> global.save(Map.of("enabled", true, "allowlistEnabled", false, "version", 1)));
            assertTrue(global.view().allowlistEnabled());
            global.save(Map.of("enabled", true, "allowlistEnabled", false, "version", 2));
            assertEquals(List.of(another + "/chat/completions"), global.view().endpoints());
            assertTrue(service.configuration().permitted());
            global.save(Map.of("enabled", true, "allowlistEnabled", true, "version", 3, "endpoints", List.of(BASE)));
            assertTrue(service.configuration().permitted());
            global.save(Map.of("enabled", true, "allowlistEnabled", true, "version", 4, "endpoints", List.of()));
            assertFalse(service.configuration().customReady());
            assertTrue(service.configuration().keyConfigured());
        });
    }

    @Test void privateHttpsFollowsTheSameAllowlistAsPublicHttps() {
        String master = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        var defaults = new ModelCredentials(master, "");
        String lan = "https://10.0.0.1";
        assertTrue(defaults.permitsEndpoint(lan));
        assertDoesNotThrow(() -> defaults.checkDestination(lan));
        assertDoesNotThrow(() -> defaults.checkDestination("https://[fd00::1]"));
        assertThrows(ServiceException.class, () -> defaults.checkDestination("https://169.254.169.254"));
        var approved = defaults.scoped(defaults.validateEndpoints(List.of(lan, "https://gateway.internal",
                "https://[fd00::1]", "https://169.254.169.254", "https://0.0.0.0")));
        assertDoesNotThrow(() -> approved.checkDestination(lan));
        assertDoesNotThrow(() -> approved.checkDestination("https://[fd00::1]"));
        assertTrue(approved.allowed("https://gateway.internal/v1/chat/completions"));
        for (var blocked : List.of(lan+"/other",lan+":8080","https://169.254.169.254","https://0.0.0.0"))
            assertThrows(ServiceException.class, () -> approved.checkDestination(blocked));
        for (var url : List.of("http://example.invalid", "http://10.0.0.1", "http://localhost.example.invalid",
                "http://localhost@other.invalid", "http://127.0.0.1?secret=x", "http://[::]"))
            assertThrows(ServiceException.class, () -> defaults.validateEndpoints(List.of(url)));
        var restricted = new ModelCredentials(master, BASE);
        assertThrows(ServiceException.class, () -> restricted.validateEndpoints(List.of(lan)));
        assertThrows(ServiceException.class, () -> restricted.validateEndpoints(List.of("http://localhost")));
        assertFalse(restricted.scoped(approved.addresses().getFirst()).allowed(lan));
    }

    @Test void customLoopbackUsesNoBearerWhenKeylessAndStopsOnRevocation() throws Exception {
        var requests = new CopyOnWriteArrayList<Boolean>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            requests.add(exchange.getRequestHeaders().containsKey("Authorization"));
            exchange.getRequestBody().readAllBytes();
            var body = TableDraft.JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message",
                    Map.of("content", """
                            {"metric":"sum.paid","group":"buyer","chart":"bar"}
                            """)))));
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            String url = "http://localhost:" + server.getAddress().getPort();
            var vault = new ModelCredentials(java.util.Base64.getEncoder().encodeToString(new byte[32]), "");
            var service = new TenantModels(new LocalDesignModel("","","",""), db, vault);
            var global = service.globalSettings();
            asAdmin(() -> {
                assertTrue(vault.allowed(url));
                global.save(Map.of("enabled",true,"version",0,"allowlistEnabled",false));
                assertThrows(ServiceException.class, () -> service.saveCustom(custom(0, BASE, "")));
                service.saveCustom(custom(0, url, ""));
                assertTrue(service.configuration().keyless());
                assertTrue(service.configuration().endpoint().startsWith("http://127.0.0.1:"));
                var schema = new AnalysisSchema(AiFilterTest.BusinessList.class);
                assertEquals("sum.paid", service.analyze("汇总实付",1,true,schema,"d".repeat(32)).get("metric"));
                service.saveCustom(custom(1, url, "fake-credential"));
                assertFalse(service.configuration().keyless());
                service.analyze("汇总实付",2,true,schema,"e".repeat(32));
                assertEquals(List.of(false,true), requests);
                db.update("UPDATE gen_ai_provider SET sealed_key='invalid'");
                assertTrue(service.configuration().keyNeedsUpdate());
                service.saveCustom(custom(2, url, "replacement"));
                assertFalse(service.configuration().keyNeedsUpdate());
                global.save(Map.of("enabled",true,"version",1,"allowlistEnabled",true,"endpoints",List.of(BASE)));
                assertThrows(ServiceException.class, () -> service.test(3));
                global.save(Map.of("enabled",true,"version",2,"allowlistEnabled",false));
                assertTrue(service.configuration().permitted());
                assertEquals(2,service.configuration().usedToday());
                assertEquals(2,requests.size());
            });
        } finally { server.stop(0); }
    }

    @Test void disablingPageAllowlistCannotOverrideDeploymentOrNetworkRules() {
        var unlisted = new ModelCredentials(java.util.Base64.getEncoder().encodeToString(new byte[32]), "");
        for (String valid : List.of("https://localhost", "https://127.0.0.1", "https://[::1]",
                "https://host.local", "https://host.internal", "http://[::1]"))
            assertTrue(unlisted.allowed(valid), valid);
        for (String invalid : List.of("http://gateway.example.invalid", BASE+"?x=y", BASE+"#fragment",
                "https://user@gateway.example.invalid", BASE+"/../other")) {
            assertFalse(unlisted.allowed(invalid), invalid);
            assertThrows(ServiceException.class, () -> unlisted.endpoint(invalid));
        }
        assertDoesNotThrow(() -> unlisted.checkDestination("https://127.0.0.1"));
        asAdmin(() -> {
            var global = models.globalSettings();
            assertTrue(global.view().restricted());
            global.save(Map.of("enabled", true, "allowlistEnabled", false, "version", 0));
            assertThrows(ServiceException.class, () -> models.saveCustom(custom(0, BASE+"/other","fake-credential")));
            models.saveCustom(custom(0, BASE, "fake-credential"));
            assertTrue(models.configuration().permitted());
        });
    }

    @Test void legacyPolicyPreservesEmptyAndExplicitListsAndRejectsMalformedSwitches() {
        asAdmin(() -> {
            var global = models.globalSettings();
            db.update("UPDATE gen_ai_global SET allowed_endpoints=? WHERE id=1", BASE+"/v1/chat/completions");
            assertTrue(global.view().allowlistEnabled());
            assertFalse(global.read(false).credentials().allowed(BASE+"/second/v1"));
            db.update("UPDATE gen_ai_global SET allowed_endpoints='' WHERE id=1");
            assertTrue(global.view().allowlistEnabled());
            assertFalse(models.configuration().customReady());
            assertThrows(ServiceException.class, () -> global.save(Map.of("enabled",true,"version",0,"allowlistEnabled","false")));
            assertThrows(ServiceException.class, () -> global.save(Map.of("enabled",true,"version",0,"allowlistEnabled",true)));
            assertThrows(ServiceException.class, () -> global.save(Map.of("enabled",true,"version",0,"allowlistEnabled",false,"endpoints",List.of())));
            global.save(Map.of("enabled",true,"version",0,"endpoints",List.of(BASE)));
            assertTrue(global.view().allowlistEnabled());
            assertTrue(models.configuration().customReady());
        });
    }

    @Test void initIsPrivateDurableAndNeverOverwritesOrSilentlyRekeys(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        var directory = temp.toRealPath().resolve("keys");
        var vault = new ModelCredentials("", "", directory.toString());
        var service = new TenantModels(client,db,vault);
        when(client.configured()).thenReturn(false);
        var global = service.globalSettings();
        asAdmin(() -> {
            assertFalse(global.view().enabled());
            assertEquals("EMPTY", global.view().keyState());
            global.initializeKey(0);
            assertEquals("READY", global.view().keyState());
            assertThrows(ServiceException.class, () -> global.initializeKey(1));
            assertTrue(global.read(false).credentials().allowed("https://127.0.0.1"));
            global.save(Map.of("enabled",true,"version",1,"endpoints",List.of(BASE)));
            assertTrue(service.configuration().customReady());
            service.saveCustom(custom(0, BASE, "fake-credential"));
            assertTrue(service.capabilities().remoteModel());
        });
        var file = directory.resolve("model.key");
        assertEquals("rw-------",java.nio.file.attribute.PosixFilePermissions.toString(java.nio.file.Files.getPosixFilePermissions(file)));
        var restarted = new ModelCredentials("", "", directory.toString()).scoped(BASE+"/v1/chat/completions");
        assertEquals("fake-credential",restarted.open("0",BASE,db.queryForObject("SELECT sealed_key FROM gen_ai_provider",String.class)));
        java.nio.file.Files.delete(file);
        asAdmin(() -> {
            assertEquals("RESTORE",global.view().keyState());
            assertThrows(ServiceException.class, () -> global.initializeKey(2));
            assertFalse(service.filterStatus().enabled());
            assertEquals("模型加密密钥不可用，请联系管理员", service.filterAvailability().reason());
        });
    }

    @Test void initializingWithDeploymentAllowlistDoesNotEnableModels(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        when(client.configured()).thenReturn(false);
        var vault = new ModelCredentials("", BASE, tmp.toRealPath().resolve("keys").toString());
        var service = new TenantModels(client,db,vault);
        asAdmin(() -> {
            assertFalse(service.globalSettings().view().enabled());
            service.globalSettings().initializeKey(0);
            assertTrue(service.configuration().customReady());
            assertFalse(service.configuration().globalEnabled());
            service.saveCustom(custom(0,BASE,"fake-credential"));
            assertFalse(service.filterStatus().enabled());
            assertThrows(ServiceException.class, () -> service.test(1));
            assertEquals(0, service.configuration().usedToday());
        });
    }

    @Test void adminPolicyApiDoesNotExposeKeyAndChecksVersion(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        var path = temp.toRealPath().resolve("private");
        var settings = new TenantModels(client, db, new ModelCredentials("", "", path.toString()));
        var target = new ModelController(settings);
        var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
        when(props.getGenerator().getEnable()).thenReturn(true);
        when(props.isEnableDemo()).thenReturn(true);
        ReflectionTestUtils.setField(target,"globalProperties",props);
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        var controller = (ModelController) factory.getProxy();
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        String previous = UserUtil.SUPER_ADMIN;
        String uri = "/v1/generator/models/global";
        try {
            UserUtil.SUPER_ADMIN = "test-admin";
            session.when(UserUtil::getUser).thenReturn(source);
            SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("actor","",
                    "dev_generator_select","dev_generator_model","system_options_select","system_options_update"));
            source.setUsername("other");
            assertThrows(ServiceException.class, controller::globalSettings);
            assertThrows(ServiceException.class, () -> controller.initializeKey(Map.of("version",0)));
            source.setUsername(UserUtil.SUPER_ADMIN);
            var init = mvc.perform(post(uri+"/initialize").contentType("application/json").content("{\"version\":0}"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            var key = java.nio.file.Files.readString(path.resolve("model.key"));
            assertFalse(init.contains(key));
            var saved = mvc.perform(post(uri).contentType("application/json")
                    .content("{\"version\":1,\"enabled\":false,\"endpoints\":[]}"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertFalse(saved.contains(key));
            var json = mvc.perform(get(uri)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertFalse(json.contains(key));
            var data = TableDraft.JSON.readTree(json).get("data");
            assertEquals("READY",data.get("keyState").asString());
            assertFalse(data.get("enabled").asBoolean());
            assertEquals(2,data.get("version").asInt());
            assertTrue(data.get("endpoints").isArray());
            assertTrue(data.get("allowlistEnabled").asBoolean());
            assertThrows(ServiceException.class, () -> controller.saveGlobalSettings(Map.of("enabled",true,
                    "version",1,"endpoints",List.of())));
            source.setSwitchTenantUserId("7");
            assertThrows(ServiceException.class, controller::globalSettings);
        } finally {
            UserUtil.SUPER_ADMIN = previous;
            SecurityContextHolder.clearContext();
        }
    }
    @Test void analysisChargesOncePerQuestionAndNeverRetriesBadPlans() throws Exception {
        var received = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            received.add(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            String answer = received.size() == 1 ? """
                    {"metric":"sum.paid","group":"buyer","chart":"bar"}
                    """ : "{\"sql\":\"x\"}";
            var body = TableDraft.JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content",answer)))));
            exchange.sendResponseHeaders(200,body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            var service = new TenantModels(new LocalDesignModel(url,"mock","",""),db,credentials);
            service.save(new Setting("mock",true,5,2,0));
            source.setTenantId("42");
            var schema = new AnalysisSchema(AiFilterTest.BusinessList.class);
            String question = "按客户汇总实付";
            String id = "a".repeat(32);
            assertEquals("sum.paid",service.analyze(question,1,false,schema,id).get("metric"));
            assertThrows(ServiceException.class, () -> service.analyze(question,1,false,schema,id));
            assertEquals(1,received.size());
            var messages = TableDraft.JSON.readTree(received.getFirst()).get("messages");
            assertEquals(2,messages.size());
            assertEquals(question,messages.get(1).get("content").asString());
            assertFalse(received.getFirst().contains("受限平均值"));
            assertThrows(ServiceException.class, () -> service.analyze(question,1,false,schema,"b".repeat(32)));
            assertThrows(ServiceException.class, () -> service.analyze(question,1,false,schema,"c".repeat(32)));
            assertEquals(2,received.size());
            assertEquals(2,db.queryForObject("select count(*) from gen_ai_call where purpose='ANALYSIS' and user_id='71' and tenant_id='0'",Integer.class));
            source.setTenantId("0");
            assertEquals(2,service.history(1,1,"ANALYSIS","").rows().size());
        } finally { server.stop(0); }
    }

    @Test void assistantUsesOneRequestForIntentAndPlanAndReplaysDoNotCharge() throws Exception {
        var received = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            received.add(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            String answer = received.size() == 1 ? """
                    {"intent":"analyze","metric":"sum.paid","group":"buyer","column":"issued","columnGrain":"month","chart":"pivot","extraMetrics":["count"]}
                    """ : "{\"intent\":\"delete\"}";
            var body = TableDraft.JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content",answer)))));
            exchange.sendResponseHeaders(200,body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            var service = new TenantModels(new LocalDesignModel("http://127.0.0.1:" + server.getAddress().getPort()
                    + "/v1/chat/completions","mock","",""),db,credentials);
            service.save(new Setting("mock",true,5,2,0));
            source.setTenantId("42");
            var schema = new AssistantSchema(AiFilterTest.BusinessList.class, Map.of("plan",
                    Map.of("group","buyer","metric","sum.paid","chart","bar"), "keys",List.of("buyer_LIKE"), "editable",List.of("buyer_LIKE")));
            String id = "a".repeat(32);
            assertEquals("analyze",service.ask("按客户和月份看实付与笔数",1,false,schema,id).get("intent"));
            assertThrows(ServiceException.class, () -> service.ask("按客户和月份看实付与笔数",1,false,schema,id));
            assertEquals(1,received.size());
            var messages = TableDraft.JSON.readTree(received.getFirst()).get("messages");
            assertEquals(2,messages.size());
            var data = TableDraft.JSON.readTree(messages.get(1).get("content").asString());
            assertEquals(4,data.size());
            assertEquals("buyer_LIKE",data.at("/editable/0").asString());
            assertEquals("sum.paid",data.at("/previous/metric").asString());
            assertEquals("buyer_LIKE",data.at("/keys/0").asString());
            assertEquals("按客户和月份看实付与笔数",data.get("question").asString());
            assertThrows(ServiceException.class, () -> service.ask("非法结果",1,false,schema,"b".repeat(32)));
            assertThrows(ServiceException.class, () -> service.ask("限额",1,false,schema,"c".repeat(32)));
            assertEquals(2,received.size());
            source.setTenantId("0");
            assertEquals(2,service.history(1,1,"ASSISTANT","").rows().size());
        } finally { server.stop(0); }
    }
}
