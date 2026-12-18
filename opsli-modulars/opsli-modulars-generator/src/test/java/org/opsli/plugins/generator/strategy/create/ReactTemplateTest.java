package org.opsli.plugins.generator.strategy.create;

import cn.hutool.json.JSONUtil;
import com.jfinal.kit.Kv;
import org.junit.jupiter.api.Test;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.plugins.generator.utils.EnjoyUtil;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ReactTemplateTest {
    private GenBuilderModel sample() {
        var data = new GenBuilderModel();
        data.setModuleName("fleet");
        data.setCodeTitle("标题\"\n#(expression)");
        var col = new GenTableColumnModel();
        col.setFieldHumpName("carId");
        col.setJavaType("Long");
        col.setIzShowList("1");
        col.setQueryType("EQ");
        col.setShowType("2");
        col.setDictTypeCode("car");
        var table = new GenTableAndColumnModel();
        table.setColumnList(List.of(col));
        data.setModel(table);
        return data;
    }

    @Test void escapesTextAndPreservesIds() {
        var kv = Kv.create();
        var data = sample();
        ReactTemplate.bind(kv, data);
        var json = JSONUtil.parseObj(EnjoyUtil.renderByStr("#(reactResource)", kv));
        assertEquals(data.getCodeTitle(), json.getStr("title"));
        assertEquals("fleet", json.getStr("path"));
        assertTrue(EnjoyUtil.renderByStr("#(reactModel)", kv).contains("carId?: string"));
    }

    @Test void mapsMenuAndFieldFlags() {
        var kv = Kv.create();
        var data = sample();
        data.setSubModuleName("car");
        ReactTemplate.bind(kv, data);
        var json = JSONUtil.parseObj(kv.getStr("reactResource"));
        assertEquals(List.of("title", "path", "permission", "excel", "fields", "columns"),
                List.copyOf(json.keySet()));
        assertEquals("fleet_car", json.getStr("permission"));
        var field = json.getJSONArray("fields").getJSONObject(0);
        assertTrue(field.getBool("readonly"));
        assertEquals("car", field.getStr("dict"));
        assertTrue(field.getBool("autoRadio"));
        assertEquals("select", field.getStr("kind"));
        assertEquals("EQ", field.getStr("filter"));
    }

    @Test void rejectsInvalidModule() {
        var data = sample();
        data.setSubModuleName("../outside");
        assertThrows(IllegalArgumentException.class, () -> ReactTemplate.bind(Kv.create(), data));
    }
}
