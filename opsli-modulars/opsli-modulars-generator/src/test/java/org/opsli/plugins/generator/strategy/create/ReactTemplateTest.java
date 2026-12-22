package org.opsli.plugins.generator.strategy.create;

import cn.hutool.json.JSONUtil;
import com.jfinal.kit.Kv;
import org.junit.jupiter.api.Test;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.plugins.generator.utils.EnjoyUtil;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipInputStream;
import javax.tools.ToolProvider;
import org.springframework.mock.web.MockHttpServletResponse;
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

    @Test void generatedMetricsCompileFromDownloadedZip(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        for (String template : TenantTemplate.REACT) {
            for (boolean related : List.of(false, true)) {
                var data = sample();
                data.setTemplateId(template);
                data.getModel().setTableHumpName("Order");
                var fields = new ArrayList<>(data.getModel().getColumnList());
                for (String name : List.of("paid", "hidden", "tenantId", "apiKey", "customerId", "status")) {
                    var col = new GenTableColumnModel();
                    col.setFieldHumpName(name);
                    col.setFieldComments(name.equals("paid") ? "实付" : name);
                    col.setJavaType("BigDecimal");
                    col.setQueryType("EQ");
                    col.setIzShowList(name.equals("hidden") ? "0" : "1");
                    if (name.equals("status")) {
                        col.setShowType("2");
                        col.setDictTypeCode("status");
                    }
                    fields.add(col);
                }
                data.getModel().setColumnList(fields);
                if (related) {
                    var child = sample();
                    child.getModel().getColumnList().getFirst().setFieldName("owner_id");
                    data.setForeignKey("owner_id");
                    data.setChild(child);
                }
                var kv = Kv.create();
                ReactTemplate.bind(kv, data);
                var resource = JSONUtil.parseObj(kv.getStr("reactResource"));
                assertTrue(resource.getJSONArray("smartTable").contains("paid"));
                if (related) assertFalse(resource.getJSONObject("detail").containsKey("smartTable"));
                var files = new ArrayList<>(List.of(new CodePreview.Source("web/OrderRestController.java",
                        "import org.opsli.common.annotation.ApiRestController;\n"
                                + "@ApiRestController(\"/{ver}/fleet\")\npublic class OrderRestController {}")));
            ReactTemplate.register(data, files);
                var response = new MockHttpServletResponse();
                CodeBuilder.INSTANCE.download("20261221000000", files, response);
                try (var zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
                    assertTrue(zip.getNextEntry().getName().endsWith("/web/OrderRestController.java"));
                    String source = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                    assertTrue(source.contains("paid:sum:实付合计"));
                    assertTrue(source.contains("Meaning(metric = \"sum.paid\""));
                    assertTrue(source.contains("实付总计"));
                    assertTrue(source.contains("paid:avg:实付平均值"));
                    assertTrue(source.contains("status:distinct:status去重数"));
                    assertFalse(source.contains("status:sum"));
                    assertFalse(source.contains("customerId:sum"));
                    assertFalse(source.contains("tenantId") || source.contains("apiKey") || source.contains("hidden"));
                    var file = directory.resolve("OrderRestController.java");
                    Files.writeString(file, source);
                    assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                            "-proc:none", "-encoding", "UTF-8", file.toString()));
                    assertNull(zip.getNextEntry());
                }
            }
        }
    }
}
