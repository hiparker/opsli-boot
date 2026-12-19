package org.opsli.modulars.generator.table.design;

import org.junit.jupiter.api.Test;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.web.TableDesignController;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.opsli.modulars.generator.table.design.TableDraft.*;

class RelationDraftTest {
    private final Field item = new Field("item_1", "商品", "varchar", false, false, true, true, "");
    private final TableDraft draft = new TableDraft("biz_invoice", "发票", List.of(item),
            new Detail("biz_invoice_item", "发票明细", "invoice_id", List.of(item)));

    @Test void relationRequiresDistinctNamesAndAnEditableChild() {
        assertEquals(draft, parse(draft));
        for (String key : List.of("item_1", "item1", "id", "org_ids", "ts", "tenant_id", "class", "a-b", "")) {
            var bad = new Detail("biz_item", "明细", key, List.of(item));
            assertThrows(ServiceException.class, () -> parse(new TableDraft("biz_invoice", "发票", List.of(item), bad)));
        }
        var reserved = new Field("ts", "系统字段", "varchar", false, false, true, true, "");
        var hidden = new Field("notes", "备注", "text", false, false, true, false, "");
        for (var bad : List.of(new Detail("biz_invoice", "明细", "invoice_id", List.of(item)),
                new Detail("bizinvoice", "明细", "invoice_id", List.of(item)),
                new Detail("biz_item", "明细", "invoice_id", List.of(hidden)),
                new Detail("biz_item", "明细", "invoice_id", List.of(reserved)),
                new Detail("biz_item", "明细", "invoice_id", List.of(item, item)),
                new Detail("biz_item", "明细", "invoice_id", List.of()))) {
            assertThrows(ServiceException.class, () -> parse(new TableDraft("biz_invoice", "发票", List.of(item), bad)));
        }
        var value = JSON.writeValueAsString(draft);
        for (String bad : List.of(value.replace("\"foreignKey\"", "\"parent\""),
                value.replace("\"foreignKey\"", "\"detail\":{},\"foreignKey\""),
                value.replace("\"foreignKey\"", "\"sql\":\"bad\",\"foreignKey\""),
                value.replace("\"detail\":", "\"detail\":null,\"other\":"),
                value.replace("\"foreignKey\":\"invoice_id\"", "\"foreignKey\":null"))) {
            assertThrows(ServiceException.class, () -> parse(JSON.readTree(bad)));
        }
    }

    @Test void rejectInvalidChangesWithoutOverwritingEitherTable() {
        var empty = JSON.readTree("""
                {"add":[],"update":[],"remove":[]}
                """);
        assertEquals(draft, DraftRevision.apply(draft, JSON.valueToTree(Map.of("main", empty, "detail", empty))));
        for (var change : List.of(Map.of("detail", empty), Map.of("main",empty,"detail",empty,"extra",empty),
                Map.of("main",empty,"detail",Map.of("add",List.of(),"update",List.of(),"remove",List.of("item_1"))),
                Map.of("main",empty,"detail",Map.of("add",List.of(item),"update",List.of(),"remove",List.of())))) {
            assertThrows(ServiceException.class, () -> DraftRevision.apply(draft, JSON.valueToTree(change)));
        }
        assertEquals(List.of(item), draft.fields());
        assertEquals(List.of(item), draft.detail().fields());
        assertThrows(tools.jackson.core.JacksonException.class, () -> JSON.readTree("""
                {"main":{},"main":{},"detail":{}}
                """));
    }

    @Test void validationChecksBothNamesWithoutWriting() {
        var props = mock(GlobalProperties.class, RETURNS_DEEP_STUBS);
        when(props.getGenerator().getEnable()).thenReturn(true);
        var tables = mock(IGenTableService.class);
        var controller = new TableDesignController(mock(TableDesigner.class)) {{
            globalProperties = props;
            IService = tables;
        }};
        var request = Map.<String,Object>of("tableName", draft.tableName(), "comments", draft.comments(),
                "fields", draft.fields(), "detail", draft.detail());
        when(tables.findAllByTableName()).thenReturn(List.of("BIZ_INVOICE_ITEM"))
                .thenReturn(List.of("biz_invoice")).thenReturn(List.of());
        assertThrows(ServiceException.class, () -> controller.validateDraft(request));
        assertThrows(ServiceException.class, () -> controller.validateDraft(request));
        assertEquals(draft, controller.validateDraft(request).getData());
        verify(tables, times(3)).findAllByTableName();
        verifyNoMoreInteractions(tables);
    }
}
