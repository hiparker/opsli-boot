package org.opsli.core.persistence.querybuilder;

import cn.hutool.core.util.ReflectUtil;
import org.opsli.common.annotation.SmartTable;
import org.opsli.common.utils.FieldUtil;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.HashSet;

/** 所有 SQL 表达式均由控制器声明和固定聚合函数生成。请求只能选择指标编号。 */
record ListMetric(String id, String label, String function, String column, SmartTable.Meaning meaning) {
    ListMetric(String id, String label, String function, String column) {
        this(id, label, function, column, null);
    }

    ListStatistics.Metric metadata() {
        return new ListStatistics.Metric(id, label, meaning == null ? List.of() : List.of(meaning.aliases()),
                meaning == null ? "" : meaning.description());
    }

    private static void validate(SmartTable.Meaning rule, Class<?> entity, ListFilterFields fields) {
        if (rule.description().length() > 160 || rule.description().chars().anyMatch(Character::isISOControl)
                || rule.aliases().length > 8) throw ListStatistics.invalid();
        for (String name : rule.aliases())
            if (name.isBlank() || !name.matches("[\\p{IsHan}a-zA-Z0-9_ ()（）-]{1,70}")) throw ListStatistics.invalid();
        if (rule.field().isEmpty() && rule.include().length == 0) return;
        var field = fields.fields().get(rule.field() + "_EQ");
        if (field == null || !List.of("select", "text", "integer").contains(field.kind())
                || entity != null && !ReflectUtil.hasField(entity, field.name())
                || rule.description().isBlank() || rule.include().length == 0 || rule.include().length > 32)
            throw ListStatistics.invalid();
        for (String value : rule.include())
            if (value.isBlank() || value.length() > 64 || value.chars().anyMatch(Character::isISOControl)
                    || field.kind().equals("integer") && !value.matches("-?[0-9]{1,18}")) throw ListStatistics.invalid();
    }

    String expression() {
        return id.startsWith("distinct.") ? "COUNT(DISTINCT " + column + ")" : function + "(" + column + ")";
    }

    String within(String condition) {
        String value = column.equals("*") ? "1" : column;
        String argument = "CASE WHEN " + condition + " THEN " + value + " END";
        if (id.startsWith("distinct.")) return "COUNT(DISTINCT " + argument + ")";
        return function + "(" + argument + ")";
    }

    static Map<String, ListMetric> available(Class<?> controller, Class<?> entity, ListFilterFields fields) {
        var metrics = new LinkedHashMap<String, ListMetric>();
        metrics.put("count", new ListMetric("count", "记录数", "COUNT", "*"));
        var table = controller.getAnnotation(SmartTable.class);
        if (table == null) return metrics;
        var auth = SecurityContextHolder.getContext().getAuthentication();
        var declared = new HashSet<String>();
        declared.add("count");
        for (String definition : table.metrics()) {
            String[] parts = definition.split(":", -1);
            if (parts.length < 3 || parts.length > 4 || parts[2].isBlank() || parts[2].length() > 80)
                throw ListStatistics.invalid();
            if (!declared.add(parts[1] + "." + parts[0])) throw ListStatistics.invalid();
            if (parts.length == 4 && (parts[3].isBlank() || auth == null || !auth.isAuthenticated()
                    || auth.getAuthorities().stream().noneMatch(a -> parts[3].equals(a.getAuthority())))) continue;
            var spec = fields.fields().values().stream().filter(f -> f.name().equals(parts[0]))
                    .findFirst().orElseThrow(ListStatistics::invalid);
            if (entity != null && !ReflectUtil.hasField(entity, spec.name())) throw ListStatistics.invalid();
            String column = FieldUtil.humpToUnderline(spec.name());
            String operation = parts[1];
            if (!operation.equals("distinct") && !spec.kind().equals("integer") && !spec.kind().equals("number"))
                throw ListStatistics.invalid();
            String function = switch (operation) {
                case "sum", "avg", "min", "max" -> operation.toUpperCase(java.util.Locale.ROOT);
                case "distinct" -> "COUNT";
                default -> throw ListStatistics.invalid();
            };
            String id = operation + "." + spec.name();
            if (metrics.putIfAbsent(id, new ListMetric(id, parts[2], function, column)) != null)
                throw ListStatistics.invalid();
        }
        for (var rule : table.meanings()) {
            if (!declared.remove(rule.metric())) throw ListStatistics.invalid();
            var metric = metrics.get(rule.metric());
            if (metric == null) continue;
            validate(rule, entity, fields);
            metrics.put(rule.metric(), new ListMetric(metric.id, metric.label, metric.function, metric.column, rule));
        }
        return metrics;
    }
}
