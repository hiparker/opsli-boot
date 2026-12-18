package org.opsli.modulars.generator.table.design;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.TenantDictionary.Option;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

import javax.lang.model.SourceVersion;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 单表草稿只描述业务字段。来自模型和用户编辑的结果经过同一套校验。 */
public record TableDraft(String tableName, String comments, List<Field> fields) {
    public record Field(String name, String label, String type, boolean required,
                        boolean query, boolean inList, boolean inForm, String dictionary, List<Option> options) {
        public Field(String name, String label, String type, boolean required, boolean query,
                     boolean inList, boolean inForm, String dictionary) {
            this(name, label, type, required, query, inList, inForm, dictionary, List.of());
        }
    }

    // 兼容未提供选项的旧客户端和模型，其他属性仍必须显式提供。
    static void defaults(JsonNode fields) {
        if (fields.isArray()) {
            for (var field : fields) {
                if (field instanceof ObjectNode node && !node.has("options")) node.putArray("options");
            }
        }
    }

    static void checkOptions(List<Option> options) {
        if (options == null || options.size() < 2 || options.size() > 20)
            throw invalid("字典需提供 2 至 20 个选项");
        var names = new HashSet<String>();
        var values = new HashSet<String>();
        for (var item : options) {
            if (item == null) throw invalid("缺少字典项");
            label(item.label(), "选项名称");
            if (item.value() == null || !item.value().matches("[A-Za-z0-9_-]{1,40}"))
                throw invalid("选项值仅允许 1 至 40 位字母、数字、下划线和短横线");
            if (!names.add(item.label().toLowerCase(java.util.Locale.ROOT))
                    || !values.add(item.value().toLowerCase(java.util.Locale.ROOT)))
                throw invalid("选项名称或值重复");
        }
    }

    static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(?:_[a-z0-9]+)*");
    private static final Pattern LABEL = Pattern.compile("[\\p{IsHan}a-zA-Z0-9][\\p{IsHan}a-zA-Z0-9 _（）()·-]{0,59}");
    private static final Set<String> TYPES = Set.of("varchar", "text", "int", "decimal", "date", "datetime");
    private static final Set<String> RESERVED = Set.of("id", "version", "deleted", "delected", "tenant_id",
            "org_id", "org_id_group", "parent_id", "create_by", "create_time", "update_by", "update_time",
            "serial_version_uid", "user_id", "role_id", "permissions", "password", "token", "is_admin",
            "select", "from", "where", "order", "group", "index", "key", "table", "limit", "primary",
            "insert", "update", "delete", "join", "values", "column", "desc", "as", "by", "rank");

    static ServiceException invalid(String message) {
        return new ServiceException(50181, message);
    }

    public static TableDraft parse(Object input) {
        TableDraft draft;
        try {
            JsonNode data = JSON.valueToTree(input);
            defaults(data.path("fields"));
            draft = JSON.treeToValue(data, TableDraft.class);
        } catch (RuntimeException ex) {
            throw invalid("草稿格式错误，请检查必填属性、字段类型及额外属性");
        }
        if (draft == null) throw invalid("请提供单表草稿");
        return draft.validate();
    }

    static void name(String value, String what) {
        if (value == null || value.length() > 64 || !NAME.matcher(value).matches())
            throw invalid(what + "须以小写字母开头，仅用小写字母、数字和单下划线，最多 64 位");
        if (SourceVersion.isKeyword(value) || RESERVED.contains(value) ||
                value.startsWith("sys_") || value.startsWith("gen_") || value.startsWith("opsli_"))
            throw invalid(what + "为系统保留名，请更换");
    }

    static void label(String value, String what) {
        if (value == null || !LABEL.matcher(value).matches() || !value.equals(value.strip()))
            throw invalid(what + "须为 1 至 60 个中英文、数字或常用命名字符");
    }

    public TableDraft validate() {
        name(tableName, "表名");
        label(comments, "表描述");
        if (fields == null || fields.isEmpty() || fields.size() > 30)
            throw invalid("请配置 1 至 30 个业务字段");
        var names = new HashSet<String>();
        int i = 0;
        for (var field : fields) {
            String at = "第 " + (++i) + " 行";
            if (field == null) throw invalid(at + "缺少字段");
            name(field.name, at + "字段名");
            if (!names.add(field.name.replaceAll("_(?=[0-9])", ""))) throw invalid(at + "字段名重复");
            label(field.label, at + "字段描述");
            if (field.type == null || !TYPES.contains(field.type)) throw invalid(at + "字段类型不支持");
            if (field.query && !field.inList) throw invalid(at + "查询字段需要显示在列表中");
            if (field.required && !field.inForm) throw invalid(at + "必填字段需要显示在表单中");
            if (field.dictionary == null) throw invalid(at + "缺少字典建议，未设置时请使用空字符串");
            if (field.options == null) throw invalid(at + "字典选项为空");
            if (!field.options.isEmpty()) {
                if (field.dictionary.isEmpty()) throw invalid(at + "字典选项需要编号");
                checkOptions(field.options);
            }
            if (!field.dictionary.isEmpty()) {
                if (!"varchar".equals(field.type)) throw invalid(at + "仅短文本支持字典");
                name(field.dictionary, at + "字典编号");
            }
        }
        return this;
    }
}
