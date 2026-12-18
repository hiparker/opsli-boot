package org.opsli.modulars.generator.table.design;

import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.table.design.TenantModels.Setting;
import org.opsli.modulars.generator.table.web.ModelController;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.prepost.PreAuthorize;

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
        source.setTenantId("41");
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

    @Test void tenantSwitchAndStaleVersion() {
        assertEquals("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_model')",
                ModelController.class.getAnnotation(PreAuthorize.class).value());
        assertTrue(models.available());
        models.save(new Setting("two",true,8,1,0));
        assertThrows(ServiceException.class, () -> models.save(new Setting("one",true,2,1,0)));
        assertThrows(ServiceException.class, () -> models.test(0));
        models.generate("虚构需求");
        assertEquals(1,models.configuration().usedToday());
        assertThrows(ServiceException.class, () -> models.test(1));
        source.setSwitchTenantId("42");
        assertEquals(0,models.history(7,1).summary().calls());
        assertEquals("one",models.configuration().setting().model());
        assertEquals(0,models.configuration().usedToday());
        models.save(new Setting("one",false,5,20,0));
        assertFalse(models.available());
        assertThrows(ServiceException.class, () -> models.generate("虚构需求"));
        assertEquals(9L,models.test(1).tokens());
        assertEquals(1,models.history(30,1).summary().tests());
        source.setSwitchTenantId(null);
        assertEquals("two",models.configuration().setting().model());
        var history = models.history(1,1);
        assertEquals(1,history.summary().calls());
        assertEquals(0,history.summary().tests());
        assertEquals("71",history.rows().getFirst().operator());
        assertFalse(history.toString().contains("虚构需求"));
        verify(client,times(2)).invoke(anyString(),anyInt(),anyString());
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
        assertFalse(models.configuration().keyConfigured());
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
}
