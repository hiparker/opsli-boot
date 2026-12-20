package org.opsli.plugins.generator.strategy.create;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class RelationTemplateTest {
    private GenTableColumnModel column(String name, boolean primary) {
        var field = new GenTableColumnModel();
        field.setFieldName(name);
        field.setJavaType("String");
        field.setFieldType("bigint");
        field.setIzPk(primary ? "1" : "0");
        field.setIzShowForm("1");
        field.setIzShowList("1");
        return field;
    }

    private final GenTableColumnModel fk = column("order_id", false);
    private final GenBuilderModel parent = new GenBuilderModel();

    RelationTemplateTest() {
        parent.setPackageName("org.example");
        parent.setModuleName("sales");
        parent.setSubModuleName("orders");
        parent.setTemplateId("2050101000000000100");
        parent.setForeignKey("order_id");
        parent.setModel(new GenTableAndColumnModel());
        parent.getModel().setColumnList(List.of(column("id", true)));
        var child = new GenBuilderModel();
        child.setModel(new GenTableAndColumnModel());
        child.getModel().setColumnList(List.of(column("id", true), fk, column("amount", false)));
        parent.setChild(child);
    }

    @Test
    void tenantProtectionMustMatchForBothTables() {
        assertThat(TenantTemplate.validate(parent)).isFalse();
        var owner = column("tenant_id", false);
        parent.getModel().setColumnList(List.of(column("id", true), owner));
        assertThatThrownBy(() -> TenantTemplate.validate(parent)).isInstanceOf(ServiceException.class);
        parent.getChild().getModel().setColumnList(List.of(fk, column("tenant_id", false)));
        assertThat(TenantTemplate.validate(parent)).isTrue();
        assertThat(owner.getIzShowForm()).isEqualTo("0");
        assertThat(owner.getIzShowList()).isEqualTo("0");
        parent.setChild(null);
        assertThat(TenantTemplate.validate(parent)).isTrue();
        assertThatThrownBy(() -> TenantTemplate.apply(parent, List.of())).isInstanceOf(ServiceException.class);
        owner.setFieldType("decimal");
        assertThatThrownBy(() -> TenantTemplate.validate(parent)).isInstanceOf(ServiceException.class);
    }

    @Test
    void ownerIsNotEditable() {
        RelationTemplate.validate(parent);
        assertThat(fk.getIzShowForm()).isEqualTo("0");
        assertThat(fk.getIzShowList()).isEqualTo("0");
    }

    @Test
    void rejectsUnknownAndReservedFieldsOrWrongTypes() {
        for (var name : List.of("id", "tenant_id", "missing", "org_ids", "a.b")) {
            parent.setForeignKey(name);
            assertThatThrownBy(() -> RelationTemplate.validate(parent)).isInstanceOf(ServiceException.class);
        }
        parent.setForeignKey("order_id");
        fk.setFieldType("varchar");
        assertThatThrownBy(() -> RelationTemplate.validate(parent)).isInstanceOf(ServiceException.class);
    }

    @Test
    void requiresSingleIdKeyAndReactTemplate() {
        parent.setTemplateId("custom");
        assertThatThrownBy(() -> RelationTemplate.validate(parent)).isInstanceOf(ServiceException.class);
        parent.setTemplateId("2050101000000000200");
        fk.setIzPk("1");
        assertThatThrownBy(() -> RelationTemplate.validate(parent)).isInstanceOf(ServiceException.class);
    }

    @Test
    void guardsEveryDeleteOverloadAndScopesAllDetailOperations() {
        parent.getModel().setTableHumpName("Invoice");
        parent.getChild().getModel().setTableHumpName("Line");
        fk.setFieldHumpName("orderId");
        RelationTemplate.validate(parent);
        var files = new ArrayList<>(List.of(new CodePreview.Source("service/InvoiceServiceImpl.java", "class InvoiceServiceImpl {}")));
        var children = List.of("Line.java", "LineModel.java", "LineMapper.java", "LineMapper.xml", "ILineService.java",
                "LineServiceImpl.java", "LineRestApi.java", "LineRestController.java").stream()
                .map(name -> new CodePreview.Source("detail/" + name, "")).toList();
        RelationTemplate.combine(parent, files, children);
        assertThat(files.getFirst().content()).contains("delete(InvoiceModel model)", "deleteAll(java.util.Collection<InvoiceModel>",
                "orderByAsc(\"id\")", "LIMIT 1 FOR UPDATE", "请先删除关联明细");
        assertThat(files).noneMatch(file -> file.path().endsWith("LineRestApi.java"));
        assertThat(files.getLast().content()).contains("details/{owner}", "requireDetail(owner, id, false)",
                "requireDetail(owner, row.getId(), true)", "requireDetail(owner, id, true)", "owner.equals(row.getOrderId())",
                "hasAuthority('sales_orders_select') and hasAuthority('sales_orders_delete')");
    }

    @Test
    void onlyDeclaredMainFiltersAreRegisteredInBothTemplates() {
        parent.getModel().setTableHumpName("Invoice");
        parent.setChild(null);
        var buyer = column("buyer", false);
        buyer.setFieldHumpName("buyer");
        buyer.setFieldComments("购方");
        buyer.setQueryType("LIKE");
        var secret = column("api_key", false);
        secret.setFieldHumpName("apiKey");
        secret.setQueryType("LIKE");
        parent.getModel().setColumnList(List.of(buyer,secret));
        for (String id : TenantTemplate.REACT) {
            parent.setTemplateId(id);
            var files = new ArrayList<>(List.of(new CodePreview.Source("web/InvoiceRestController.java", "@ApiRestController(")));
            ReactTemplate.register(parent, files);
            assertThat(files.getFirst().content()).contains("SmartTable(value = ", "ai = true", "SmartImport({\"buyer\"})", "buyer:LIKE:text:购方").doesNotContain("apiKey");
            var kv = com.jfinal.kit.Kv.create();
            ReactTemplate.bind(kv, parent);
            assertThat(kv.getStr("reactResource")).contains("\"smartImport\":true", "\"smartTable\":[\"buyer\"]", "\"aiFilter\":true");
        }
    }
}
