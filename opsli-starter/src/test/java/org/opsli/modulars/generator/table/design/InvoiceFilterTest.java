package org.opsli.modulars.generator.table.design;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.opsli.common.annotation.AiFilter;
import org.opsli.common.exception.ServiceException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.persistence.querybuilder.WebQueryBuilder;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 让每次预览确认后的参数经过实际列表查询构造器，检查命中的发票及数量。 */
class InvoiceFilterTest {
    @TableName("invoice")
    static class Invoice extends BaseEntity {
        private String invoiceNo;
        private String buyer;
        private java.time.LocalDate issued;
    }

    interface InvoiceMapper extends BaseMapper<Invoice> {}

    @AiFilter({"invoiceNo:LIKE:text:发票号码", "buyer:LIKE:text:购方", "issued:RANGE:date:开票日期"})
    static class InvoiceController {
        public void findPage() {}
    }

    @RestController
    @AiFilter({"buyer:EQ:text:购方", "invoiceNo:LIKE:text:发票号码"})
    static class ExactBuyerList {
        private final InvoiceMapper mapper;
        ExactBuyerList(InvoiceMapper mapper) { this.mapper = mapper; }

        @GetMapping("/findPage")
        public String findPage(HttpServletRequest request) {
            var query = new WebQueryBuilder<>(Invoice.class, request.getParameterMap(), "").build();
            return String.valueOf(mapper.selectCount(query.eq("tenant_id","a")));
        }
    }

    private final FilterSchema schema = new FilterSchema(InvoiceController.class.getAnnotation(AiFilter.class).value());

    private void bindList() throws Exception {
        var request = new MockHttpServletRequest();
        request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE,
                new HandlerMethod(new InvoiceController(), InvoiceController.class.getMethod("findPage")));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach void cleanup() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test void rejectUnsupportedGroupsAndInvalidRanges() throws Exception {
        bindList();
        for (var key : List.of("tenantId_EQ","buyer_EQ","buyer_ORDER","issued_BEGIN","unknown_LIKE")) {
            var bad = Map.of(key, new String[]{"a","b"});
            assertThrows(ServiceException.class, () -> new WebQueryBuilder<>(Invoice.class,bad).build());
        }
        var invalid = Map.of("buyer_LIKE", new String[]{"甲","乙"},
                "issued_BEGIN",new String[]{"2026-11-30"},"issued_END",new String[]{"2026-11-01"});
        assertThrows(ServiceException.class, () -> new WebQueryBuilder<>(Invoice.class,invalid).build());
    }

    @Test void followUpAndUndoKeepListScope() throws Exception {
        bindList();
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var config = new MybatisConfiguration();
        config.setEnvironment(new Environment("test", new JdbcTransactionFactory(), source));
        config.addMapper(InvoiceMapper.class);
        try (var session = new MybatisSqlSessionFactoryBuilder().build(config).openSession();
             var statement = session.getConnection().createStatement()) {
            statement.execute("create table invoice(invoice_no varchar, buyer varchar, issued date, tenant_id varchar)");
            statement.execute("""
                    insert into invoice values
                    ('AI330-001','星河办公','2026-12-01','a'),('AI330-002','青禾商贸','2026-12-31','a'),
                    ('AI330-003','星河办公','2026-11-30','a'),('AI330-004','其他','2026-11-01','a'),
                    ('OTHER','星河办公','2026-11-30','a'),('AI330-005','星河办公','2026-11-30','b')
                    """);
            var mapper = session.getMapper(InvoiceMapper.class);
            var mvc = MockMvcBuilders.standaloneSetup(new ExactBuyerList(mapper)).build();
            var response = mvc.perform(get("/findPage").param("invoiceNo_LIKE","AI330")
                    .param("buyer_EQ","星河办公","青禾商贸","办公")).andReturn().getResponse();
            assertEquals(200, response.getStatus());
            assertEquals("3", response.getContentAsString());
            var initial = Map.of("invoiceNo_LIKE","AI330");
            check(mapper, initial, "001", "002", "003", "004");
            var december = month(initial, "2026-12-01","2026-12-31");
            check(mapper, december, "001", "002");
            var buyer = schema.withCurrent(december).parse(TableDraft.JSON.valueToTree(Map.of("buyer_LIKE","星河办公")));
            check(mapper, buyer, "001");
            var november = month(buyer, "2026-11-01","2026-11-30");
            check(mapper, november, "003");
            var anyBuyer = schema.withCurrent(november).parse(TableDraft.JSON.readTree("{\"buyer_LIKE\":null}"));
            check(mapper, anyBuyer, "003", "004");
            check(mapper, november, "003");
            var buyers = schema.withCurrent(initial).parse(TableDraft.JSON.readTree("""
                    {"buyer_LIKE":["星河办公","青禾商贸"]}
                    """));
            check(mapper, buyers, "001", "002", "003");
            var lastMonth = month(buyers, "2026-12-01","2026-12-31");
            check(mapper, lastMonth, "001", "002");
            var narrower = schema.withCurrent(lastMonth).parse(TableDraft.JSON.readTree("{\"buyer_LIKE\":\"青禾商贸\"}"));
            check(mapper, narrower, "002");
            check(mapper, Map.of("buyer_LIKE",List.of("其他","星河办公"),
                    "invoiceNo_LIKE",List.of("AI330-001","AI330-003")), "001","003");
        }
    }

    private Map<String,Object> month(Map<String,?> current, String from, String to) {
        return schema.withCurrent(current).parse(TableDraft.JSON.valueToTree(Map.of("issued_BEGIN",from,"issued_END",to)));
    }

    private void check(InvoiceMapper mapper, Map<String,?> values, String... numbers) {
        var params = new HashMap<String,String[]>();
        values.forEach((key,value) -> params.put(key, value instanceof List<?> options ? options.toArray(String[]::new) : new String[]{(String) value}));
        var query = new WebQueryBuilder<>(Invoice.class, params, "").build().eq("tenant_id","a");
        assertEquals((long) numbers.length, mapper.selectCount(query));
        List<String> rows = mapper.selectObjs(query.select("invoice_no").orderByAsc("invoice_no"));
        assertEquals(List.of(numbers).stream().map(n -> "AI330-" + n).toList(), rows);
    }
}
