package org.opsli.core.persistence.querybuilder;

import org.opsli.api.wrapper.system.dict.DictWrapper;
import org.opsli.common.annotation.AiFilter;
import org.opsli.common.annotation.SmartTable;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.DictUtil;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;

/** 列表和模型转换共用字段声明。普通查询使用字典编码，模型返回字典名称。 */
public final class ListFilterFields {
    public static final int MAX_OPTIONS = 8;
    /** 新声明优先，显式关闭 AI 时不能回退到旧模块的 AI 授权。 */
    public static String[] declarations(Class<?> controller, boolean forAi) {
        var table = controller.getAnnotation(SmartTable.class);
        if (table != null) return !forAi || table.ai() ? table.value() : null;
        var legacy = controller.getAnnotation(AiFilter.class);
        return legacy == null ? null : legacy.value();
    }

    private static ServiceException invalid(String message) {
        return new ServiceException(50181, message);
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    public record Field(String name, String op, String kind, String label, String dict) {
        public boolean multiple() {
            // 旧版生成器将数字型字典声明为 integer 或 number，仍按原类型校验每一项。
            return "text".equals(kind) || "select".equals(kind)
                    || ("EQ".equals(op) && ("integer".equals(kind) || "number".equals(kind)));
        }
    }
    private final Map<String, Field> keys;

    public static boolean supported(String key, String op, String kind, String dict) {
        if (!key.matches("[a-zA-Z][a-zA-Z0-9_]{0,63}") ||
                key.replace("_","").matches("(?i)id|version|deleted|delected|createBy|updateBy|orgId|constructor|prototype|.*(password|passwd|secret|token|apiKey|privateKey|tenant|credential|salt).*"))
            return false;
        return switch (kind) {
            case "text" -> "LIKE".equals(op) || "EQ".equals(op);
            case "date", "datetime", "number", "integer" -> "RANGE".equals(op) || "EQ".equals(op);
            case "select" -> "EQ".equals(op) && dict.matches("[a-zA-Z0-9_-]{1,64}");
            default -> false;
        };
    }

    public ListFilterFields(String[] declarations) {
        keys = new LinkedHashMap<>();
        if (declarations.length == 0 || declarations.length > 64) throw invalid("筛选字段数量有误");
        for (var declaration : declarations) {
            var p = declaration.split(":", -1);
            String dict = p.length == 5 ? p[4] : "";
            if ((p.length != 4 && p.length != 5) || !supported(p[0], p[1], p[2], dict)
                    || !p[3].matches("[\\p{IsHan}a-zA-Z0-9_ ()（）-]{1,64}")) throw invalid("筛选字段配置有误");
            var field = new Field(p[0], p[1], p[2], p[3], dict);
            for (var op : "RANGE".equals(field.op) ? List.of("BEGIN", "END") : List.of(field.op)) {
                if (keys.putIfAbsent(field.name + "_" + op, field) != null) throw invalid("重复筛选字段");
            }
        }
    }

    public Map<String, Field> fields() {
        return Collections.unmodifiableMap(keys);
    }

    public Map<String, Object> validate(JsonNode input) {
        return checked(input, Map.of(), false);
    }

    public Map<String, Object> merge(Map<String, Object> current, JsonNode patch) {
        return checked(patch, current, true);
    }

    private Map<String, Object> checked(JsonNode result, Map<String, Object> current, boolean fromModel) {
        if (!result.isObject() || result.isEmpty() || result.size() > keys.size()) throw invalid("无法转换筛选条件");
        Map<String, Object> values = new LinkedHashMap<>(current);
        var dictionaries = new HashMap<String, List<DictWrapper>>();
        for (String key : result.propertyNames()) {
            var f = keys.get(key);
            var node = result.get(key);
            if (fromModel && node.isNull() && current.containsKey(key)) {
                values.remove(key);
                continue;
            }
            if (f == null) throw invalid("不支持的筛选字段或操作");
            if (node.isArray()) {
                if (!f.multiple() || node.size() < 2 || node.size() > MAX_OPTIONS)
                    throw invalid("仅文本、字典和数字等值条件可选多个值，每组支持 2 至 8 项");
                var options = new LinkedHashSet<String>();
                for (var part : node) {
                    if (!options.add(scalar(f, part, fromModel, current.get(key), dictionaries))) throw invalid("同一条件的选项不能重复");
                }
                values.put(key, List.copyOf(options));
            } else {
                values.put(key, scalar(f, node, fromModel, current.get(key), dictionaries));
            }
        }
        for (var f : keys.values()) {
            if (!"RANGE".equals(f.op)) continue;
            String from = (String) values.get(f.name + "_BEGIN"), to = (String) values.get(f.name + "_END");
            if (from != null && to != null && (f.kind.equals("number") || f.kind.equals("integer")
                    ? new BigDecimal(from).compareTo(new BigDecimal(to)) : from.compareTo(to)) > 0)
                throw invalid("起止顺序错误");
        }
        return values;
    }

    private String scalar(Field f, JsonNode node, boolean fromModel, Object previous,
                          Map<String, List<DictWrapper>> dictionaries) {
        if (!node.isString()) throw invalid("不支持跨字段或嵌套条件");
        String raw = node.asString();
        String value = fromModel ? raw.strip() : raw;
        if (value.isBlank() || value.length() > 128 || value.chars().anyMatch(Character::isISOControl))
            throw invalid("筛选值无效");
        try {
            switch (f.kind) {
                case "date" -> LocalDate.parse(value);
                case "datetime" -> LocalDateTime.parse(value, TIME);
                case "number", "integer" -> {
                    if (!value.matches("-?\\d{1,18}(\\.\\d{1,8})?") || ("integer".equals(f.kind) && value.contains(".")))
                        throw invalid("数字格式错误");
                }
                case "select" -> {
                    var options = dictionaries.computeIfAbsent(f.dict, DictUtil::getDictList);
                    if (options == null) throw invalid("未找到字典");
                    // 追加或移除部分选项时，模型可以原样保留本字段已授权的编码。
                    boolean existing = raw.equals(previous) || previous instanceof List<?> list && list.contains(raw);
                    var option = options.stream().filter(o -> !fromModel || existing
                            ? raw.equals(o.getDictValue())
                            : raw.strip().equals(o.getDictName())).toList();
                    if (option.size() != 1) throw invalid("未能匹配唯一的字典值");
                    value = option.getFirst().getDictValue();
                    if (value == null || value.isBlank()) throw invalid("字典值无效");
                }
                default -> {
                    if ("LIKE".equals(f.op) && (value.contains("%") || value.contains("_") || value.contains("\\")))
                        throw invalid("不支持通配符");
                }
            }
        } catch (DateTimeParseException e) {
            throw invalid("日期格式错误");
        }
        return value;
    }
}
