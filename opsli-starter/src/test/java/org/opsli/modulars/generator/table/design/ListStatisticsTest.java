package org.opsli.modulars.generator.table.design;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.github.pagehelper.PageInterceptor;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.annotation.SmartTable;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.base.service.impl.CrudServiceImpl;
import org.opsli.core.persistence.Page;
import org.opsli.core.persistence.querybuilder.ListStatistics.Group;
import org.opsli.core.persistence.querybuilder.WebQueryBuilder;
import org.opsli.core.utils.UserUtil;
import org.opsli.plugins.waf.servlet.WafHttpServletRequestWrapper;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

class ListStatisticsTest {
    @TableName("invoice")
    static class Invoice extends BaseEntity {
        private String invoiceNo;
        private String buyer;
        private LocalDateTime issued;
        private String tenantId;
        private String orgIds;
        @TableLogic private Integer deleted;
    }

    interface Mapper extends BaseMapper<Invoice> {}

    static class InvoiceModel extends org.opsli.api.base.warpper.ApiWrapper {}

    static class Service extends CrudServiceImpl<Mapper, Invoice, InvoiceModel> {
        Service(Mapper mapper) { this.baseMapper = mapper; }
        @Override public Class<Invoice> getEntityClass() { return Invoice.class; }
        @Override protected List<InvoiceModel> transformTs2Ms(List<Invoice> rows) {
            return rows.stream().map(row -> {
                var model = new InvoiceModel();
                model.setId(row.getId());
                return model;
            }).toList();
        }
    }

    @EnableMethodSecurity
    static class Security {}

    @SmartTable({"invoiceNo:LIKE:text:号码","buyer:LIKE:text:购方","issued:RANGE:datetime:日期"})
    static class Controller {
        private final Service service;
        Controller(Service service) { this.service = service; }

        @PreAuthorize("hasAuthority('invoice_select')")
        public Page.PageData findPage(int number, int size, MockHttpServletRequest request) {
            var query = new WebQueryBuilder<>(Invoice.class,request.getParameterMap()).build();
            return service.findPage(new Page<>(number,size,query)).getPageData();
        }
    }

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final MockedStatic<UserUtil> users = mockStatic(UserUtil.class);
    private SqlSession session;
    private Controller controller;

    @BeforeEach void setup() throws Exception {
        var db = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var config = new MybatisConfiguration();
        config.setEnvironment(new Environment("test",new JdbcTransactionFactory(),db));
        var interceptor = new PageInterceptor();
        interceptor.setProperties(new java.util.Properties());
        config.addInterceptor(interceptor);
        config.addMapper(Mapper.class);
        session = new MybatisSqlSessionFactoryBuilder().build(config).openSession();
        try (var sql = session.getConnection().createStatement()) {
            sql.execute("""
                    create table invoice(id varchar primary key, invoice_no varchar, buyer varchar, issued timestamp,
                      tenant_id varchar, org_ids varchar, create_by varchar, deleted int,
                      update_by varchar, update_time timestamp, create_time timestamp, version int)
                    """);
            sql.execute("""
                    insert into invoice(id,invoice_no,buyer,issued,tenant_id,create_by,deleted) values
                    ('001','AI330-001','星河办公','2026-12-01 00:00:00','a','u',0),
                    ('002','AI330-002','青禾商贸','2026-12-31 23:59:59.999','a','u',0),
                    ('003','AI330-003','星河办公','2026-11-30 23:00:00','a','u',0),
                    ('004','AI330-004',null,'2026-11-01 00:00:00','a','u',0),
                    ('005','AI330-001','星河办公','2026-12-01 00:00:00','b','u',0),
                    ('006','AI330-001','星河办公','2026-12-01 00:00:00','a','other',0),
                    ('007','AI330-001','星河办公','2026-12-01 00:00:00','a','u',1),
                    ('008','OTHER','星河办公',null,'a','u',0)
                    """);
        }
        var user = new UserModel();
        user.setTenantId("a");
        user.setId("u");
        user.setUsername("invoice-reader");
        users.when(UserUtil::getUser).thenReturn(user);
        users.when(() -> UserUtil.getOrgListByUserId("u")).thenReturn(List.of());
        context.register(Security.class);
        context.registerBean(Controller.class, () -> new Controller(new Service(session.getMapper(Mapper.class))));
        context.refresh();
        controller = context.getBean(Controller.class);
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","", "invoice_select"));
    }

    @AfterEach void close() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
        users.close();
        context.close();
        if (session != null) session.close();
    }

    private Page.PageData query(int page, int size, String... params) throws Exception {
        var request = new MockHttpServletRequest();
        request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE,
                new HandlerMethod(controller, Controller.class.getMethod("findPage",int.class,int.class,MockHttpServletRequest.class)));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        request.addParameter("invoiceNo_LIKE","AI330");
        for (int i = 0; i < params.length; i += 2) request.addParameter(params[i],params[i+1]);
        return controller.findPage(page,size,request);
    }

    @Test void totalsIgnorePaginationAndDrillKeepsAllRestrictions() throws Exception {
        var list = query(1,1);
        assertEquals(4L,list.getTotal());
        assertEquals(1,list.getRows().size());
        assertFalse(TableDraft.JSON.valueToTree(list).has("statistics"));
        var first = query(1,1,"statsGroup","issued","invoiceNo_ORDER","DESC");
        assertEquals(4L,first.getTotal());
        assertTrue(first.getRows().isEmpty());
        assertTrue(first.getStatistics().more());
        Group december = first.getStatistics().groups().getFirst();
        assertEquals("2026-12",december.value());
        assertEquals(2,december.count());
        var second = query(2,1,"statsGroup","issued");
        assertEquals(4L,second.getTotal());
        assertFalse(second.getStatistics().more());
        assertEquals("2026-11",second.getStatistics().groups().getFirst().value());
        assertEquals(2,second.getStatistics().groups().getFirst().count());
        var details = query(1,5,"statsGroup","issued","statsKey",december.key());
        assertEquals(2L,details.getTotal());
        assertEquals(List.of("001","002"),details.getRows().stream().map(i -> ((InvoiceModel)i).getId()).sorted().toList());
        var narrowed = query(1,5,"statsGroup","issued","statsKey",december.key(),"issued_BEGIN","2026-12-02 00:00:00");
        assertEquals(1L,narrowed.getTotal());
        assertEquals("002",((InvoiceModel)narrowed.getRows().getFirst()).getId());
    }

    @Test void combinationsEmptyAndMissingValues() throws Exception {
        var groups = query(1,5,"statsGroup","buyer").getStatistics().groups();
        assertEquals(3,groups.size());
        assertEquals("星河办公",groups.getFirst().value());
        var missing = groups.stream().filter(g -> g.value() == null).findFirst().orElseThrow();
        assertEquals("004",((InvoiceModel)query(1,2,"statsGroup","buyer","statsKey",missing.key()).getRows().getFirst()).getId());
        var combined = query(1,5,"statsGroup","buyer","buyer_LIKE","星河","buyer_LIKE","青禾");
        assertEquals(3L, combined.getTotal());
        assertEquals(2, combined.getStatistics().groups().size());
        assertEquals(2L,query(1,5,"statsGroup","buyer","statsKey",groups.getFirst().key(),
                "buyer_LIKE","星河","buyer_LIKE","青禾").getTotal());
        var empty = query(1,5,"statsGroup","buyer","buyer_LIKE","无结果");
        assertEquals(0L,empty.getTotal());
        assertTrue(empty.getStatistics().groups().isEmpty());
    }

    @Test void optionalRequestFilteringKeepsCaseSensitiveGroupKeys() throws Exception {
        var request = new MockHttpServletRequest();
        request.addParameter("statsGroup","invoiceNo");
        request.addParameter("buyer_LIKE","星河");
        var filtered = new WafHttpServletRequestWrapper(request, true, true);
        String field = filtered.getParameterMap().get("statsGroup")[0];
        assertEquals("invoiceno", field);
        var response = query(1,6,"statsGroup",field);
        assertEquals("invoiceNo",response.getStatistics().field());
        var first = response.getStatistics().groups().getFirst();
        assertEquals("AI330-001",first.value());
        request.addParameter("statsKey", first.key());
        String key = filtered.getParameterMap().get("statsKey")[0];
        assertEquals(first.key(),key);
        var detail = query(1,6,"statsGroup",field,"statsKey",key);
        assertEquals(1L,detail.getTotal());
        assertEquals("001",((InvoiceModel)detail.getRows().getFirst()).getId());
    }

    @Test void rejectInvalidGroupsAndRevokedAccess() throws Exception {
        for (String name : List.of("tenantId","createBy","buyer_ORDER","COUNT(*)","unknown",""))
            assertThrows(ServiceException.class, () -> query(1,6,"statsGroup",name));
        assertThrows(ServiceException.class, () -> query(1,6,"statsKey","n"));
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","issued","statsKey","vYQ"));
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","buyer","statsGroup","issued"));
        assertThrows(ServiceException.class, () -> query(1,51,"statsGroup","buyer"));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","other_select"));
        assertThrows(AccessDeniedException.class, () -> query(1,1));
        assertThrows(AccessDeniedException.class, () -> query(1,1,"statsGroup","buyer"));
        assertThrows(AccessDeniedException.class, () -> query(1,1,"statsGroup","buyer","statsKey","n"));
    }
}
