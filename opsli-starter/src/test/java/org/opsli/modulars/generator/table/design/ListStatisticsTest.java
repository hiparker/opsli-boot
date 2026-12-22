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
import org.opsli.api.wrapper.system.role.RoleModel;
import org.opsli.api.wrapper.system.user.UserOrgRefModel;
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
        private String state;
        private LocalDateTime issued;
        private java.math.BigDecimal paid;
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

    @SmartTable(value={"invoiceNo:LIKE:text:号码","buyer:LIKE:text:购方","issued:RANGE:datetime:日期",
            "paid:RANGE:number:实付","state:EQ:text:状态"},
            relations={
                @SmartTable.Relation(id="lines", label="明细金额", group="buyer",dimension="购方",
                        service=Service.class,target="invoiceNo",value="paid",permission="line_select",description="明细合计"),
                @SmartTable.Relation(id="industry",label="行业发票数",group="buyer",dimension="行业",
                        service=Service.class,target="buyer",value="state",permission="customer_select",lookup=true,description="行业汇总")},
            meanings=@SmartTable.Meaning(metric="sum.paid",aliases={"到账金额"},description="只统计已到账",
                    field="state", include="paid"), metrics={"paid:sum:实付合计","paid:avg:平均实付","paid:max:最高实付",
            "paid:min:最低实付","buyer:distinct:客户数","invoiceNo:distinct:单号数:invoice_audit"})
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
                    create table invoice(id varchar primary key, invoice_no varchar, buyer varchar, state varchar default 'paid', issued timestamp, paid decimal(24,4),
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
        try (var sql = session.getConnection().createStatement()) {
            sql.execute("update invoice set state = 'paid', paid = case id when '001' then 12.5 when '002' then 27.5 "
                    + "when '003' then 20 when '004' then null else 999999 end");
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

    @Test void restoredFollowUpAndDrillReapplyCurrentTenantOwnerAndPermission() throws Exception {
        var group = query(1,6,"statsGroup","buyer","buyer_LIKE","星河").getStatistics().groups().getFirst();
        String[] replay = {"statsGroup","buyer","statsKey",group.key(),"buyer_LIKE","星河"};
        assertEquals(2,query(1,6,replay).getTotal());
        var user = UserUtil.getUser();
        user.setTenantId("b");
        assertEquals(1,query(1,6,"statsGroup","buyer","buyer_LIKE","星河").getTotal());
        assertEquals(List.of("005"),query(1,6,replay).getRows().stream().map(r -> ((InvoiceModel)r).getId()).toList());
        user.setTenantId("a");
        user.setId("other");
        assertEquals(List.of("006"),query(1,6,replay).getRows().stream().map(r -> ((InvoiceModel)r).getId()).toList());
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("other","","unrelated_select"));
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> query(1,6,replay));
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> query(1,6,"statsGroup","buyer"));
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

    @Test void metricsAndPreviousPeriodsAreComputedWithinScopeAcrossPages() throws Exception {
        var first = query(1,1,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1").getStatistics();
        assertEquals("60", first.amount());
        assertEquals("month",first.grain());
        assertEquals("40", first.groups().getFirst().amount());
        assertEquals("20", first.groups().getFirst().previous().amount());
        assertEquals("100", first.groups().getFirst().previous().percent());
        assertNull(first.groups().getFirst().yearAgo().amount());
        assertTrue(first.more());
        assertEquals("20", query(1,1,"statsGroup","buyer","statsMetric","avg.paid").getStatistics().amount());
        assertEquals("12.5", query(1,1,"statsGroup","buyer","statsMetric","min.paid").getStatistics().amount());
        assertEquals("27.5", query(1,1,"statsGroup","buyer","statsMetric","max.paid").getStatistics().amount());
        assertEquals("2",query(1,1,"statsGroup","issued","statsMetric","distinct.buyer").getStatistics().amount());
        var filtered = query(1,5,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1",
                "buyer_LIKE","星河","issued_BEGIN","2026-12-01 00:00:00").getStatistics();
        assertEquals("12.5",filtered.amount());
        assertNull(filtered.groups().getFirst().previous().amount());
        var byBuyer = query(1,5,"statsGroup","buyer","statsMetric","sum.paid").getStatistics();
        assertEquals("32.5",byBuyer.groups().getFirst().amount());
        assertNull(byBuyer.groups().getLast().amount());
    }

    @Test void metricMeaningAppliesToSummaryBaselineAndDrill() throws Exception {
        try (var sql = session.getConnection().createStatement()) {
            sql.execute("update invoice set state='cancelled' where id='002'");
        }
        var result = query(1,6,"statsGroup","buyer","statsMetric","sum.paid",
                "statsWindow","issued:month:2026-12:previous:decrease").getStatistics();
        assertEquals("12.5",result.amount());
        assertEquals("20",result.baseline().amount());
        assertEquals("fall", result.insights().getFirst().kind());
        assertEquals("-37.5", result.insights().getFirst().percent());
        var meta = result.metrics().stream().filter(m -> m.id().equals("sum.paid")).findFirst().orElseThrow();
        assertEquals(List.of("到账金额"), meta.aliases());
        var rows = query(1,6,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1").getStatistics();
        assertEquals("32.5",rows.amount());
        assertEquals(1,query(1,6,"statsGroup","issued","statsMetric","sum.paid",
                "statsKey",rows.groups().getFirst().key()).getTotal());
        assertEquals(0,query(1,6,"statsGroup","buyer","statsMetric","sum.paid","state_EQ","cancelled").getTotal());
        assertEquals(4,query(1,6,"statsGroup","buyer").getTotal());
    }

    @Test void insightsUseWholeScopeAndNeverSumAveragesOrNegativeShares() throws Exception {
        var groups = query(1,6,"statsGroup","invoiceNo").getStatistics();
        assertEquals(3,groups.insights().getFirst().groups());
        assertEquals("75",groups.insights().getFirst().percent());
        assertTrue(query(2,1,"statsGroup","buyer").getStatistics().insights().isEmpty());
        assertTrue(query(1,6,"statsGroup","buyer","statsMetric","avg.paid").getStatistics().insights().isEmpty());
        var trend = query(1,6,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1").getStatistics();
        assertEquals("rise",trend.insights().getFirst().kind());
        assertEquals("100",trend.insights().getFirst().percent());
        try (var sql = session.getConnection().createStatement()) {
            sql.execute("update invoice set paid=-1 where id='001'");
        }
        assertTrue(query(1,6,"statsGroup","buyer","statsMetric","sum.paid").getStatistics().insights().isEmpty());
    }

    @Test void fluctuationRequiresANonzeroBaselineAndUnroundedThreshold() throws Exception {
        try (var sql = session.getConnection().createStatement()) {
            for (var base : List.of("0", "100")) {
                sql.execute("update invoice set paid = case id when '001' then 129.9999 when '002' then 0 "
                        + "when '003' then " + base + " end");
                // 直接用 JDBC 写测试数据，清除同一 MyBatis 会话中上次聚合的缓存。
                session.clearCache();
                var trend = query(1,6,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1").getStatistics();
                assertEquals(base,trend.groups().getFirst().previous().amount());
                assertEquals("129.9999",trend.groups().getFirst().amount());
                assertTrue(trend.insights().isEmpty());
            }
            sql.execute("update invoice set paid=130 where id='001'");
            session.clearCache();
            var trend = query(1,6,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1").getStatistics();
            assertEquals("130",trend.groups().getFirst().amount());
            assertEquals("100",trend.groups().getFirst().previous().amount());
            assertEquals("30",trend.insights().getFirst().percent());
        }
    }

    @Test void relatedAnalysisChecksBothScopesAndDeduplicatesOwners() throws Exception {
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","buyer","statsMetric","related.lines"));
        assertFalse(query(1,6,"statsGroup","buyer").getStatistics().metrics().stream().anyMatch(m -> m.category()!=null));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","invoice_select","line_select"));
        try (var spring = mockStatic(cn.hutool.extra.spring.SpringUtil.class);
             var sql = session.getConnection().createStatement()) {
            spring.when(() -> cn.hutool.extra.spring.SpringUtil.getBean(Service.class))
                    .thenReturn(new Service(session.getMapper(Mapper.class)));
            sql.execute("update invoice set invoice_no='001' where id in ('003','004','005','006','007')");
            sql.execute("update invoice set paid=5 where id='004'");
            session.clearCache();
            var page = query(1,6,"statsGroup","buyer","statsMetric","related.lines");
            assertEquals("25",page.getStatistics().amount());
            assertEquals(1,page.getTotal());
            var group = page.getStatistics().groups().getFirst();
            assertEquals(1, group.count());
            assertEquals("001",((InvoiceModel)query(1,6,"statsGroup","buyer","statsMetric","related.lines",
                    "statsKey",group.key()).getRows().getFirst()).getId());
            assertEquals(0,query(1,6,"statsGroup","buyer","statsMetric","related.lines","buyer_LIKE","青禾").getTotal());
            assertThrows(ServiceException.class,()->query(1,6,"statsGroup","buyer","statsMetric","related.industry"));
            SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","invoice_select","customer_select"));
            assertThrows(ServiceException.class,()->query(1,6,"statsGroup","buyer","statsMetric","related.lines","statsKey",group.key()));
            assertThrows(ServiceException.class,()->query(1,6,"statsGroup","buyer","statsMetric","related.industry"));
            var lookup = query(1,6,"statsGroup","buyer","statsMetric","related.industry","buyer_LIKE","青禾");
            assertEquals("paid",lookup.getStatistics().groups().getFirst().value());
            assertEquals("1",lookup.getStatistics().amount());
        }
    }

    @Test void calendarBoundariesAndPrecision() throws Exception {
        try (var sql = session.getConnection().createStatement()) {
            sql.execute("""
                    insert into invoice(id,invoice_no,paid,issued,tenant_id,create_by,deleted) values
                    ('p','AI330-p',0,'2025-12-31 12:00:00','a','u',0),
                    ('s','AI330-s',10,'2025-12-31 12:00:00','b','u',0),
                    ('n','AI330-n',-20,'2027-01-01 00:00:00','a','u',0),
                    ('l','AI330-l',9007199254740993.1234,'2024-02-29 00:00:00','a','u',0)
                    """);
        }
        var day = query(1,8,"statsGroup","issued","statsGrain","day","statsCompare","1","statsMetric","sum.paid")
                .getStatistics().groups();
        assertEquals("2027-01-01",day.getFirst().value());
        assertEquals("27.5",day.getFirst().previous().amount());
        assertEquals("-172.73",day.getFirst().previous().percent());
        assertEquals("0",day.get(1).yearAgo().amount());
        assertNull(day.get(1).yearAgo().percent());
        assertNull(day.get(1).previous().amount());
        assertNull(day.getLast().yearAgo());
        assertEquals("9007199254740993.1234",day.getLast().amount());
        var drilled = query(1,6,"statsGroup","issued","statsGrain","day","statsKey",day.get(1).key());
        assertEquals(1L,drilled.getTotal());
        assertEquals("002",((InvoiceModel)drilled.getRows().getFirst()).getId());
        var year = query(1,2,"statsGroup","issued","statsGrain","year","statsCompare","1").getStatistics();
        assertEquals("2026",year.groups().get(1).value());
        assertEquals("300",year.groups().get(1).previous().percent());
        assertEquals(4L,query(1,6,"statsGroup","issued","statsGrain","year",
                "statsKey",year.groups().get(1).key()).getTotal());
    }

    @Test void onlyDeclaredAndAuthorizedMetricsCanBeSelectedOrDrilled() throws Exception {
        var options = query(1,1,"statsGroup","buyer").getStatistics().metrics();
        assertFalse(options.stream().anyMatch(m -> m.label().equals("单号数")));
        for (String key : List.of("distinct.tenantId","sum.buyer","distinct.invoiceNo","SUM(paid)",""))
            assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","buyer","statsMetric",key));
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","buyer","statsMetric","distinct.invoiceNo","statsKey","n"));
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","buyer","statsGrain","month"));
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","issued","statsGrain","hour"));
        assertThrows(ServiceException.class, () -> query(1,6,"statsMetric","count"));
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","issued","statsCompare","yes"));
        assertThrows(ServiceException.class, () -> query(1,6,"statsGroup","issued","statsMetric","count","statsMetric","count"));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u","","invoice_select","invoice_audit"));
        assertEquals("4",query(1,1,"statsGroup","buyer","statsMetric","distinct.invoiceno").getStatistics().amount());
    }

    @Test void departmentAndTenantAreRecheckedForEveryPeriodAndDrill() throws Exception {
        try (var sql = session.getConnection().createStatement()) {
            sql.execute("update invoice set org_ids = case id when '001' then 'A/1/' when '003' then 'A/1/' "
                    + "when '002' then 'A/1/2/' when '005' then 'A/1/' else 'B/9/' end");
        }
        var role = new RoleModel();
        role.setDataScope("1");
        var org = new UserOrgRefModel();
        org.setOrgIds("A/1/");
        users.when(() -> UserUtil.getOrgListByUserId("u")).thenReturn(List.of(org));
        users.when(() -> UserUtil.getUserDefRoleByUserId("u")).thenReturn(role);
        var dept = query(1,2,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1");
        assertEquals(2L,dept.getTotal());
        assertEquals("32.5",dept.getStatistics().amount());
        assertEquals("-37.5",dept.getStatistics().groups().getFirst().previous().percent());
        role.setDataScope("2");
        var tree = query(1,2,"statsGroup","issued","statsMetric","sum.paid","statsCompare","1");
        assertEquals(3L,tree.getTotal());
        assertEquals("60",tree.getStatistics().amount());
        var key = tree.getStatistics().groups().getFirst().key();
        role.setDataScope("1");
        assertEquals(1L,query(1,6,"statsGroup","issued","statsKey",key,"statsMetric","sum.paid").getTotal());
        users.when(UserUtil::getUser).thenAnswer(call -> {
            var other = new UserModel();
            other.setTenantId("b");
            other.setId("u");
            other.setUsername("another");
            return other;
        });
        var switched = query(1,6,"statsGroup","issued","statsKey",key,"statsMetric","sum.paid");
        assertEquals(1L,switched.getTotal());
        assertEquals("005",((InvoiceModel)switched.getRows().getFirst()).getId());
    }
    @Test void compareBothPeriodsUnderSameDataScopeAndDrillOnlyCurrent() throws Exception {
        String window = "issued:month:2026-12:previous:decrease";
        var list = query(1,2,"statsGroup","buyer","statsMetric","sum.paid","statsWindow",window);
        assertEquals(2,list.getTotal());
        var result = list.getStatistics();
        assertEquals("40",result.amount());
        assertEquals("20",result.baseline().amount());
        assertEquals("100",result.baseline().percent());
        assertEquals("20",result.baseline().delta());
        assertTrue(result.more());
        var first = result.groups().getFirst();
        assertEquals("星河办公",first.value());
        assertEquals("-7.5",first.previous().delta());
        assertEquals("-37.5",first.previous().percent());
        var rows = query(1,5,"statsGroup","buyer","statsKey",first.key(),"statsWindow",window,"statsMetric","sum.paid");
        assertEquals(1,rows.getTotal());
        assertEquals("001",((InvoiceModel)rows.getRows().getFirst()).getId());
        var counts = query(1,6,"statsGroup","buyer","statsWindow",window).getStatistics();
        assertEquals("-1",counts.groups().getFirst().previous().delta());
        assertEquals(0,counts.groups().getFirst().count());
        var narrowed = query(1,6,"statsGroup","buyer","statsWindow",window,"buyer_LIKE","星河").getStatistics();
        assertEquals(1,narrowed.groups().size());
        assertEquals("1",narrowed.baseline().amount());
        assertEquals("1",narrowed.amount());
    }

    @Test void filteredWindowRestoresUniqueDeclaredDate() {
        var fields = new org.opsli.core.persistence.querybuilder.ListFilterFields(new String[]{"issueDate:RANGE:date:日期"});
        var value = org.opsli.core.persistence.querybuilder.AnalysisWindow.parse("issuedate:month:2026-10:yearago:decrease", fields);
        assertEquals("issueDate", value.field());
        assertEquals("yearAgo", value.mode());
        assertEquals("2025-10", value.baseline());
    }

    @Test void windowsRefuseUndeclaredDatesMetricsAndIncompatibleRequests() throws Exception {
        for (var invalid : List.of("tenantId:month:2026-12:previous:change","buyer:month:2026-12:previous:decrease",
                "issued:month:2026-12:previous:sql","issued:day:2026-02-29:previous:decrease","issued:month:2026-12:unknown:change"))
            assertThrows(ServiceException.class, () -> query(1,5,"statsGroup","buyer","statsWindow",invalid));
        String window = "issued:month:2026-12:previous:change";
        assertThrows(ServiceException.class, () -> query(1,5,"statsGroup","buyer","statsWindow",window,"statsMetric","distinct.invoiceNo"));
        var result = query(1,6,"statsGroup","issued","statsWindow",window,"statsMetric","avg.paid").getStatistics();
        assertEquals("20",result.amount());
        assertEquals("2026-12",result.groups().getFirst().value());
        assertEquals("0",result.baseline().percent());
    }

    @Test void pivotTotalsUseAuthorizedRowsAndDrillIntersectsBothAxes() throws Exception {
        var view = query(1,6,"statsGroup","buyer","statsColumn","issued","statsColumnGrain","month",
                "statsExtra","sum.paid,avg.paid,distinct.buyer");
        var stats = view.getStatistics();
        var pivot = stats.pivot();
        assertEquals(4L,view.getTotal());
        assertTrue(view.getRows().isEmpty());
        assertEquals(List.of("4","60","20","2"),pivot.totals());
        assertEquals("2026-12",pivot.columns().getFirst().value());
        assertEquals(List.of("2","40","20","2"),pivot.columns().getFirst().totals());
        assertEquals("星河办公", stats.groups().getFirst().value());
        var row = pivot.rows().getFirst();
        assertEquals(List.of("2","32.5","16.25","1"),row.totals());
        assertEquals(List.of("1","12.5","12.5","1"),row.cells().getFirst());
        String[] args = {"statsGroup","buyer","statsKey",stats.groups().getFirst().key(),"statsMetric","sum.paid",
                "statsColumn","issued","statsColumnGrain","month","statsColumnKey",pivot.columns().getFirst().key()};
        var drill = query(1,6,args);
        assertEquals(1L,drill.getTotal());
        assertEquals("001",((InvoiceModel)drill.getRows().getFirst()).getId());
        UserUtil.getUser().setTenantId("b");
        assertEquals("005",((InvoiceModel)query(1,6,args).getRows().getFirst()).getId());
        assertEquals("1", query(1,6,"statsGroup","buyer","statsColumn","issued").getStatistics().pivot().totals().getFirst());
    }

    @Test void pivotRechecksMetricAndMenuPermissionsOnReplay() throws Exception {
        var security = SecurityContextHolder.getContext();
        security.setAuthentication(new TestingAuthenticationToken("u","","invoice_select","invoice_audit"));
        String[] plan = {"statsGroup","buyer","statsColumn","issued","statsExtra","distinct.invoiceNo"};
        var report = query(1,6,plan).getStatistics();
        assertEquals(List.of("4","4"),report.pivot().totals());
        String[] cell = {"statsGroup","buyer","statsKey",report.groups().getFirst().key(),
                "statsColumn","issued","statsColumnKey",report.pivot().columns().getFirst().key(),
                "statsMetric","distinct.invoiceNo"};
        assertEquals(1,query(1,6,cell).getTotal());
        UserUtil.getUser().setId("other");
        assertEquals("006",((InvoiceModel)query(1,6,cell).getRows().getFirst()).getId());
        security.setAuthentication(new TestingAuthenticationToken("u","","invoice_select"));
        assertThrows(ServiceException.class, () -> query(1,6,plan));
        assertThrows(ServiceException.class, () -> query(1,6,cell));
        security.setAuthentication(new TestingAuthenticationToken("u","","invoice_audit"));
        assertThrows(AccessDeniedException.class, () -> query(1,6,plan));
        assertThrows(AccessDeniedException.class, () -> query(1,6,cell));
    }

    @Test void pivotIndependentPagesNullsAndConditionalMetrics() throws Exception {
        try (var sql = session.getConnection().createStatement()) {
            sql.execute("update invoice set state='void' where id='002'");
        }
        var first = query(1,1,"statsGroup","issued","statsColumn","buyer","statsMetric","sum.paid",
                "statsExtra","count,avg.paid").getStatistics();
        assertTrue(first.more());
        assertTrue(first.pivot().moreColumns());
        assertEquals(List.of("32.5","4","20"),first.pivot().totals());
        assertEquals(List.of("12.5","2","20"),first.pivot().rows().getFirst().totals());
        var next = query(2,1,"statsGroup","issued","statsColumn","buyer","statsColumnPage","2",
                "statsMetric","sum.paid","statsExtra","count,avg.paid").getStatistics();
        assertFalse(next.more());
        assertNotEquals(first.pivot().columns().getFirst().key(),next.pivot().columns().getFirst().key());
        assertEquals(first.pivot().totals(),next.pivot().totals());
        var only = query(1,6,"statsGroup","issued","statsColumn","buyer","statsMetric","sum.paid");
        assertEquals(3L,only.getTotal());
        assertEquals(2,only.getStatistics().pivot().columns().size());
        var november = only.getStatistics().groups().getLast();
        assertEquals("004",((InvoiceModel)query(1,6,"statsGroup","issued","statsKey",november.key(),
                "statsColumn","buyer","statsColumnKey","n","statsMetric","sum.paid").getRows().getFirst()).getId());
        var multi = query(1,6,"statsGroup","buyer","statsExtra","sum.paid,distinct.buyer","buyer_LIKE","星河");
        assertEquals(List.of("2","32.5","1"),multi.getStatistics().pivot().totals());
        var none = query(1,6,"statsGroup","buyer","statsExtra","sum.paid","buyer_LIKE","不存在");
        assertTrue(none.getStatistics().pivot().rows().isEmpty());
        assertNull(none.getStatistics().pivot().totals().getLast());
    }

    @Test void rejectsUnauthorizedOrMalformedPivotBeforeReturningData() {
        for (String[] args : List.of(
                new String[]{"statsColumn","issued"},
                new String[]{"statsGroup","buyer","statsColumn","tenantId"},
                new String[]{"statsGroup","buyer","statsColumn","buyer"},
                new String[]{"statsGroup","buyer","statsColumn","state","statsColumnGrain","day"},
                new String[]{"statsGroup","buyer","statsColumn","issued","statsColumnPage","0"},
                new String[]{"statsGroup","buyer","statsColumn","issued","statsColumnKey","n"},
                new String[]{"statsGroup","buyer","statsColumn","issued","statsKey","n"},
                new String[]{"statsGroup","buyer","statsExtra","distinct.invoiceNo"},
                new String[]{"statsGroup","buyer","statsExtra","count"},
                new String[]{"statsGroup","buyer","statsExtra","sum.paid,sum.paid"},
                new String[]{"statsGroup","buyer","statsExtra","sum.paid,avg.tenantId"},
                new String[]{"statsGroup","buyer","statsExtra","related.lines"},
                new String[]{"statsGroup","buyer","statsExtra","sum.paid","statsKey","n"}))
            assertThrows(ServiceException.class, () -> query(1,6,args));
    }
}
