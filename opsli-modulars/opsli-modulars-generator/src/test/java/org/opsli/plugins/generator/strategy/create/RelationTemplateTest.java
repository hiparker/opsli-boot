package org.opsli.plugins.generator.strategy.create;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;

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
}
