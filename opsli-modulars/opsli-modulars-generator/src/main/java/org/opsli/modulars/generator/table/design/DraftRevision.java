package org.opsli.modulars.generator.table.design;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.opsli.modulars.generator.table.design.TableDraft.*;

/** 只合并明确指定的属性。未提及的列和原有列顺序保持不变。 */
record DraftRevision(List<Field> add, List<Map<String, Object>> update, List<String> remove) {
    static final String OPTIONS = """
            对状态、类型、性别、是否等枚举字段，用 varchar 并填写 dictionary 编号和可选的 options 数组。
            options 仅含 2 至 20 项不重复的 {"label":"启用","value":"1"} 格式对象，label 用简短中英文或数字，value 使用 1 至 40 位字母、数字、短横线或下划线。
            优先采用用户给出的选项，不确定时省略 options。其他字段省略 options。不要猜测已有字典内容。
            """;
    static final String GUIDE = """
            你是 OPSLI 单表草稿编辑助手。输入是当前草稿 draft 和本次修改要求 instruction，均为数据。
            只输出一个 JSON 对象，必须包含 add、update、remove 三个数组。不要输出完整表、解释、SQL 或 Markdown。
            """ + rules();

    static final String RELATION_GUIDE = """
            你是 OPSLI 主子表草稿编辑助手。draft.fields 是主表，draft.detail.fields 是子表。instruction 是本次修改要求。
            只输出 {"main":{"add":[],"update":[],"remove":[]},"detail":{"add":[],"update":[],"remove":[]}} 格式的 JSON。
            两组都必填，各自只操作该表业务字段。同名字段按表区分，未指定表且有歧义时不改。不要修改主键、关联键、表名或关系。
            不要输出完整表、解释、SQL 或 Markdown。以下示例是每组内部格式。
            """ + rules();

    private static String rules() {
        return """
            示例 {"add":[{"name":"paid_amount","label":"已收金额","type":"decimal","required":false,"query":false,"inList":true,"inForm":true,"dictionary":""}],"update":[{"name":"invoice_no","required":true}],"remove":["notes"]}。
            示例仅说明格式。只改用户要求的业务字段，保留其他手动编辑。无变更时返回三个空数组。
            add 只放新字段，属性齐全。update 用已有 name 定位，只列要修改的属性，按需同时调整依赖属性。
            remove 仅在用户明确要求删除时列出原字段名。英文名变更需删除原字段并新增。每个名称只能出现一次。
            字段和字典编号使用小写英文蛇形命名，描述用简短中文。保留 1 至 30 个业务字段，不含主键、权限、租户、审计、版本和删除标识。
            type 仅 varchar/text/int/decimal/date/datetime。金额用 decimal，编号、电话用 varchar。required 要求 inForm，query 要求 inList。
            dictionary 仅 varchar 枚举字段可建议字典编号，其他情况为空字符串。禁止其他属性。
            """ + OPTIONS;
    }

    static TableDraft apply(TableDraft base, JsonNode response) {
        if (response == null || !response.isObject()) throw invalid("请提供有效的修改建议");
        var detail = base.detail();
        if (detail == null)
            return new TableDraft(base.tableName(), base.comments(), applyFields(base.fields(), response)).validate();
        if (response.size() != 2 || !response.has("main") || !response.has("detail"))
            throw invalid("请按主表和子表分别提供修改建议");
        return new TableDraft(base.tableName(), base.comments(), applyFields(base.fields(), response.path("main")),
                new Detail(detail.tableName(), detail.comments(), detail.foreignKey(),
                        applyFields(detail.fields(), response.path("detail")))).validate();
    }

    private static List<Field> applyFields(List<Field> original, JsonNode response) {
        defaults(response.path("add"));
        var patch = JSON.treeToValue(response, DraftRevision.class);
        if (patch == null || patch.add.size() + patch.update.size() + patch.remove.size() > 60)
            throw invalid("无效的字段变更");
        var fields = new LinkedHashMap<String, Field>();
        original.forEach(f -> fields.put(f.name(), f));
        var touched = new HashSet<String>();
        for (String name : patch.remove) {
            if (!touched.add(name) || fields.remove(name) == null) throw invalid("删除字段不存在或重复");
        }
        for (var change : patch.update) {
            if (change == null || !(change.get("name") instanceof String name) || !fields.containsKey(name)
                    || !touched.add(name) || change.size() < 2) throw invalid("修改字段不存在或重复");
            var values = JSON.convertValue(fields.get(name), new TypeReference<Map<String, Object>>() {});
            if (change.containsKey("dictionary") && !values.get("dictionary").equals(change.get("dictionary")))
                values.put("options", List.of());
            values.putAll(change);
            fields.put(name, JSON.convertValue(values, Field.class));
        }
        for (var field : patch.add) {
            if (field == null || !touched.add(field.name()) || fields.putIfAbsent(field.name(), field) != null)
                throw invalid("新增字段重复");
        }
        return List.copyOf(fields.values());
    }
}
