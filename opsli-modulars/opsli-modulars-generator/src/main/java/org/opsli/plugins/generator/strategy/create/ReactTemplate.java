package org.opsli.plugins.generator.strategy.create;

import cn.hutool.json.JSONUtil;
import com.jfinal.kit.Kv;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;

import java.util.*;

/** React 模板只接收序列化后的元数据，注释和标题不能拼成可执行代码。 */
final class ReactTemplate {
    private ReactTemplate() {}

    static void bind(Kv kv, GenBuilderModel data) {
        var resource = resource(kv, data, false);
        if (data.getChild() != null) {
            var child = resource(Kv.create(), data.getChild(), true);
            child.put("excel", false);
            child.put("single", true);
            String field = data.getChild().getModel().getColumnList().stream()
                    .filter(c -> data.getForeignKey().equals(c.getFieldName())).findFirst().orElseThrow().getFieldHumpName();
            child.put("ownerField", field);
            resource.put("detail", child);
        }
        kv.set("reactResource", JSONUtil.toJsonStr(resource));
    }

    private static Map<String, Object> resource(Kv kv, GenBuilderModel data, boolean detail) {
        String module = data.getModuleName();
        String sub = Objects.toString(data.getSubModuleName(), "");
        if (module == null || !module.matches("[A-Za-z]\\w*") ||
                (!sub.isEmpty() && !sub.matches("[A-Za-z]\\w*"))) {
            throw new IllegalArgumentException("无效模块或子模块");
        }
        String path = sub.isEmpty() ? module : module + "/" + sub;
        List<Map<String, Object>> fields = new ArrayList<>();
        List<String> columns = new ArrayList<>();
        StringBuilder model = new StringBuilder("export interface Entity {\n  id?: string\n  version?: number\n");
        Set<String> seen = new HashSet<>(List.of("id", "version"));
        for (GenTableColumnModel col : data.getModel().getColumnList()) {
            String key = col.getFieldHumpName();
            if ("tenantId".equals(key) || !seen.add(key)) continue;
            if (!key.matches("[a-zA-Z_]\\w*") || "__proto__".equals(key)) {
                throw new IllegalArgumentException("无效字段名");
            }
            String javaType = Objects.toString(col.getJavaType(), "");
            String ts = switch (javaType) {
                case "Integer", "Double", "Float", "Short", "int" -> "number";
                case "Boolean", "boolean" -> "boolean";
                default -> "string";
            };
            model.append("  ").append(key).append("?: ").append(ts).append("\n");
            boolean visible = "1".equals(col.getIzShowList());
            boolean editable = "1".equals(col.getIzShowForm());
            if (!visible && !editable) continue;
            if (visible) columns.add(key);
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("key", key);
            field.put("label", Objects.toString(col.getFieldComments(), key));
            field.put("required", "1".equals(col.getIzNotNull()));
            field.put("readonly", !editable);
            String validators = Objects.toString(col.getValidateType(), "").toUpperCase(Locale.ROOT);
            String kind = switch (Objects.toString(col.getShowType(), "")) {
                case "1" -> "textarea";
                case "2" -> {
                    field.put("dict", col.getDictTypeCode());
                    field.put("autoRadio", true);
                    yield "select";
                }
                case "3" -> "datetime";
                case "4" -> "date";
                default -> validators.contains("EMAIL") ? "email" :
                        validators.contains("MOBILE") ? "mobile" : ts.equals("number") ? "number" : "text";
            };
            field.put("kind", kind);
            if (validators.contains("IS_MONEY")) field.put("rule", "money");
            else if (validators.contains("IS_INTEGER")) field.put("rule", "integer");
            if (!detail && visible && col.getQueryType() != null && !col.getQueryType().isBlank()) {
                field.put("filter", col.getQueryType());
            }
            fields.add(field);
        }
        kv.set("reactModel", model.append("}\n").toString());
        // Map.of 的迭代顺序在不同 JVM 之间可能变化，保持生成文件的属性顺序稳定。
        Map<String, Object> resource = new LinkedHashMap<>();
        resource.put("title", Objects.toString(data.getCodeTitle(), module));
        resource.put("path", path);
        resource.put("permission", path.replace('/', '_'));
        resource.put("excel", true);
        resource.put("fields", fields);
        resource.put("columns", columns);
        return resource;
    }
}
