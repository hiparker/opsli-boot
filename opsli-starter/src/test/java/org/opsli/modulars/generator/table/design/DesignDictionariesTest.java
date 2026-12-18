package org.opsli.modulars.generator.table.design;

import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.utils.TenantDictionary;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.table.web.DesignDictionaryController;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DesignDictionariesTest {
    private final JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""));
    private final UserModel user = new UserModel();
    private final DesignDictionaries dictionaries = new DesignDictionaries(db);
    private final TenantDictionary reader = new TenantDictionary(db);
    private MockedStatic<UserUtil> session;

    @BeforeEach void init() {
        db.execute("CREATE TABLE sys_dict(type_code VARCHAR,type_name VARCHAR,deleted CHAR)");
        db.execute("CREATE TABLE sys_dict_detail(type_code VARCHAR,deleted CHAR)");
        db.execute("""
                CREATE TABLE gen_design_dict(tenant_id VARCHAR,type_code VARCHAR,type_name VARCHAR,
                    options_json TEXT,create_by VARCHAR,PRIMARY KEY(tenant_id,type_code),UNIQUE(tenant_id,type_name))
                """);
        db.update("INSERT INTO sys_dict VALUES ('no_yes','否是','0'),('empty','性别','0'),('old','性别','1'),('sex','性别','0')");
        db.update("INSERT INTO sys_dict_detail VALUES ('no_yes','0'),('empty','1'),('old','0'),('sex','0')");
        user.setId("15");
        user.setTenantId("11");
        user.setUsername("designer");
        session = mockStatic(UserUtil.class);
        session.when(UserUtil::getUserBySource).thenReturn(user);
        session.when(UserUtil::getUser).thenReturn(user);
    }

    @AfterEach void close() {
        session.close();
        db.execute("SHUTDOWN");
    }

    private Map<String,Object> input(String code,String name,String first) {
        return Map.of("code",code,"name",name,"options",List.of(
                Map.of("label",first,"value","0"),Map.of("label","已开票","value","1")));
    }

    @Test void onlyUsableSharedAndCurrentTenantOptions() {
        assertEquals(List.of("sex"), dictionaries.matches("gender","客户性别","").stream()
                .map(DesignDictionaries.Match::code).toList());
        assertEquals("no_yes", dictionaries.matches("is_paid","是否回款","").getFirst().code());
        var created = dictionaries.create(input("invoice_status","开票状态","待开票"));
        assertEquals("tdict_invoice_status",created.code());
        assertFalse(created.shared());
        assertEquals(created,dictionaries.matches("invoice_status","状态","").getFirst());
        assertEquals(1,dictionaries.matches("other","其他","开票").size());
        assertEquals("待开票",reader.lookup(created.code()).getFirst().getDictName());
        user.setSwitchTenantId("12");
        assertTrue(reader.lookup(created.code()).isEmpty());
        assertTrue(dictionaries.matches("invoice_status","开票状态","").isEmpty());
        dictionaries.create(input("invoice_status","开票状态","未开"));
        assertEquals("未开",reader.lookup(created.code()).getFirst().getDictName());
        user.setSwitchTenantId(null);
        assertEquals("待开票",reader.lookup(created.code()).getFirst().getDictName());
        assertEquals(4,db.queryForObject("select count(*) from sys_dict",Integer.class));
        assertEquals(2,db.queryForObject("select count(*) from gen_design_dict where create_by='15'",Integer.class));
    }

    @Test void invalidAndDuplicateInputsLeaveNoPartialRows() {
        var data = input("invoice_status","开票状态","待开票");
        var otherTenant = new java.util.HashMap<>(data);
        otherTenant.put("tenantId","12");
        for (var bad : List.of(otherTenant,input("no_yes","冲突","未开"),input("x","性别","未开"),
                input("bad-code","错误","未开"),input("x","错误","已开票"),input("x","错误","<script>")))
            assertThrows(ServiceException.class, () -> dictionaries.create(bad));
        for (var options : List.of(List.of(),List.of(Map.of("label","单项","value","0")),
                List.of(Map.of("label","通过","value","a"),Map.of("label","失败","value","A")),
                List.of(Map.of("label","通过","value","0"),Map.of("label","失败","value","x,y")))) {
            var bad = new java.util.HashMap<>(data);
            bad.put("options",options);
            assertThrows(ServiceException.class, () -> dictionaries.create(bad));
        }
        assertEquals(0,db.queryForObject("select count(*) from gen_design_dict",Integer.class));
        dictionaries.create(data);
        assertThrows(ServiceException.class, () -> dictionaries.create(input("invoice_status","其他","未开")));
        assertThrows(ServiceException.class, () -> dictionaries.create(input("other","开票状态","未开")));
        assertEquals(1,db.queryForObject("select count(*) from gen_design_dict",Integer.class));
    }

    @Test void oneRequestSuppliesOptionsAndLocalActionsDoNotCallModel() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var sent = new java.util.concurrent.atomic.AtomicReference<String>();
        var response = new java.util.concurrent.atomic.AtomicReference<>("""
                {"tableName":"biz_invoice","comments":"开票","fields":[
                {"name":"status","type":"varchar","label":"开票状态","required":false,"inList":true,
                "inForm":true,"query":true,"dictionary":"invoice_status",
                "options":[{"label":"待出票","value":"pending"},{"label":"已出票","value":"issued"}]}]}
                """);
        server.createContext("/v1/chat/completions", exchange -> {
            calls.incrementAndGet();
            var payload = TableDraft.JSON.readTree(exchange.getRequestBody());
            sent.set(payload.at("/messages/1/content").asString());
            var bytes = TableDraft.JSON.writeValueAsBytes(Map.of("choices",List.of(Map.of("message",
                    Map.of("content",response.get())))));
            exchange.sendResponseHeaders(200,bytes.length);
            try (var out=exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var local = new LocalDesignModel("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/chat/completions",
                    "mock","","");
            var draft = local.invoke("mock",5,"需要开票管理").draft();
            var field = draft.fields().getFirst();
            assertEquals("待出票",field.options().getFirst().label());
            assertTrue(dictionaries.matches(field.dictionary(),field.label(),"").isEmpty());
            var match = dictionaries.create(Map.of("name",field.label(),"code",field.dictionary(),"options",field.options()));
            assertEquals(match,dictionaries.matches(field.dictionary(),field.label(),"").getFirst());
            assertEquals("issued",reader.lookup(match.code()).getLast().getDictValue());
            assertEquals(1,calls.get());
            response.set("""
                    {"add":[],"update":[{"name":"status","required":true}],"remove":[]}
                    """);
            var revised = local.revise(null,null,"mock",5,"改为必填",draft).draft();
            assertEquals(field.options(),revised.fields().getFirst().options());
            assertFalse(sent.get().contains("待出票"));
            assertFalse(sent.get().contains("options"));
            assertEquals(2,calls.get());
            response.set("""
                    {"add":[],"update":[{"name":"status","options":[{"label":"非法","value":"a"}]}],"remove":[]}
                    """);
            assertEquals(LocalDesignModel.Outcome.INVALID,local.revise(null,null,"mock",5,"变更选项",draft).outcome());
            assertEquals(3,calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test void simultaneousCreationKeepsOneCompleteDictionary() throws Exception {
        var start = new CyclicBarrier(2);
        Callable<Boolean> create = () -> {
            try (var users = mockStatic(UserUtil.class)) {
                users.when(UserUtil::getUserBySource).thenReturn(user);
                start.await(5,TimeUnit.SECONDS);
                dictionaries.create(input("status","开票状态","未开"));
                return true;
            } catch (ServiceException duplicate) {
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(create);
            var second = pool.submit(create);
            assertNotEquals(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS));
            assertEquals(2,reader.lookup("tdict_status").size());
        }
    }

    @Test void generatorAndDictionaryPermissionsAndDemoMode() throws Exception {
        var type = DesignDictionaryController.class;
        String read = type.getMethod("matches",String.class,String.class,String.class).getAnnotation(PreAuthorize.class).value();
        assertEquals("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_insert') and hasAuthority('system_dict_select')",read);
        assertEquals(read+" and hasAuthority('system_dict_insert')",type.getMethod("create",Map.class).getAnnotation(PreAuthorize.class).value());
        var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
        var api = new DesignDictionaryController(dictionaries) {{ globalProperties = props; }};
        assertThrows(ServiceException.class, () -> api.matches("status","状态",""));
        when(props.getGenerator().getEnable()).thenReturn(true);
        when(props.isEnableDemo()).thenReturn(true);
        assertThrows(ServiceException.class, () -> api.create(input("status","开票状态","未开")));
        assertTrue(reader.lookup("tdict_status").isEmpty());
    }
}
