package org.opsli.plugins.generator.strategy.create;

import cn.hutool.json.JSONUtil;
import com.jfinal.kit.Kv;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;

import org.opsli.modulars.generator.table.design.FilterSchema;

import java.util.*;

/** React 模板只接收序列化后的元数据，注释和标题不能拼成可执行代码。 */
final class ReactTemplate {
    private ReactTemplate() {}

    static void register(GenBuilderModel data, List<CodePreview.Source> files) {
        if (!TenantTemplate.REACT.contains(Objects.toString(data.getTemplateId(), ""))) return;
        Kv kv = Kv.create();
        resource(kv, data, false);
        List<String> declarations = kv.getAs("tableDeclarations");
        List<String> imports = kv.getAs("importFields");
        List<String> metrics = kv.getAs("tableMetrics");
        if (declarations.isEmpty() && imports.isEmpty()) return;
        String suffix = "/" + data.getModel().getTableHumpName() + "RestController.java";
        for (int i = 0; i < files.size(); i++) {
            var file = files.get(i);
            if (!file.path().endsWith(suffix) || !file.content().contains("@ApiRestController(")) continue;
            String metricAttribute = metrics.isEmpty() ? "" : ", metrics = {\"" + String.join("\", \"", metrics) + "\"}";
            List<String> meanings = kv.getAs("tableMeanings");
            if (!meanings.isEmpty()) metricAttribute += ", meanings = {" + String.join(", ", meanings) + "}";
            String annotation = declarations.isEmpty() ? "" : "@org.opsli.common.annotation.SmartTable(value = {\"" + String.join("\", \"", declarations) + "\"}, ai = true" + metricAttribute + ")\n";
            if (!imports.isEmpty()) {
                annotation += "@org.opsli.common.annotation.SmartImport({\"" + String.join("\", \"", imports) + "\"})\n";
            }
            files.set(i, new CodePreview.Source(file.path(),
                    file.content().replace("@ApiRestController(", annotation + "@ApiRestController(")));
            return;
        }
        throw new IllegalArgumentException("未找到可注册智能表格的列表控制器，请检查内置模板");
    }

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
        Map<String, String> declarations = new LinkedHashMap<>();
        List<String> imports = new ArrayList<>();
        List<String> metrics = new ArrayList<>();
        List<String> meanings = new ArrayList<>();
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
                String type = switch (javaType) {
                    case "Integer", "Long", "Short", "int", "long" -> "integer";
                    case "Double", "Float", "BigDecimal" -> "number";
                    default -> "textarea".equals(kind) ? "text" : kind;
                };
                String dict = Objects.toString(col.getDictTypeCode(), "");
                String label = field.get("label").toString();
                if (FilterSchema.supported(key, col.getQueryType(), type, dict)
                        && !label.matches(".*(密码|口令|密钥|令牌|凭证|身份证|租户).*")) {
                    if (!label.matches("[\\p{IsHan}a-zA-Z0-9_ ()（）-]{1,64}")) label = key;
                    // 仅对列表声明中的普通业务字段提供基础聚合，不推断业务口径或展开子表。
                    if (!"1".equals(col.getIzPk()) && !key.matches(".*(?:Id|ID|_id|Code|No)$")
                            && !key.matches("(?i).*(phone|mobile|email|salary|bank|identity|cardNumber).*")
                            && !label.matches(".*(手机|电话|邮箱|薪资|工资|银行卡|证件|编号|编码).*")) {
                        boolean numeric = ("number".equals(type) || "integer".equals(type))
                                && !"select".equals(kind) && dict.isBlank();
                        if (numeric) {
                            metrics.add(key + ":sum:" + label + "合计");
                            meanings.add("@org.opsli.common.annotation.SmartTable.Meaning(metric = \"sum." + key
                                    + "\", aliases = {\"总" + label + "\", \"" + label + "总计\"}, description = \"按可见记录的"
                                    + label + "求和，空值不计\")");
                            metrics.add(key + ":avg:" + label + "平均值");
                            metrics.add(key + ":min:" + label + "最小值");
                            metrics.add(key + ":max:" + label + "最大值");
                        } else if ("text".equals(type) || "select".equals(kind)) {
                            metrics.add(key + ":distinct:" + label + "去重数");
                        }
                    }
                    declarations.put(key, String.join(":", key, col.getQueryType(), type, label)
                            + ("select".equals(type) ? ":" + dict : ""));
                }
            }
            if (!detail && editable && FilterSchema.supported(key, "EQ", "text", "")
                    && !key.matches("(?i)createTime|updateTime|orgIds|ts|izManual|encryptData")
                    && !field.get("label").toString().matches(".*(密码|口令|密钥|令牌|凭证|租户).*")) {
                imports.add(key);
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
        if (declarations.size() > 64) declarations.clear();
        if (imports.size() > 64) imports.clear();
        kv.set("importFields", List.copyOf(imports));
        if (!imports.isEmpty() && TenantTemplate.REACT.contains(Objects.toString(data.getTemplateId(), ""))) {
            resource.put("smartImport", true);
        }
        kv.set("tableMeanings", declarations.isEmpty() ? List.of() : List.copyOf(meanings));
        kv.set("tableMetrics", declarations.isEmpty() ? List.of() : List.copyOf(metrics));
        kv.set("tableDeclarations", List.copyOf(declarations.values()));
        if (!declarations.isEmpty() && TenantTemplate.REACT.contains(Objects.toString(data.getTemplateId(), ""))) {
            resource.put("smartTable", List.copyOf(declarations.keySet()));
            resource.put("aiFilter", true);
        }
        return resource;
    }
}
