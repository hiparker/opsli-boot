package org.opsli.core.persistence.querybuilder;

import cn.hutool.core.util.ReflectUtil;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.opsli.common.utils.FieldUtil;
import org.opsli.core.base.entity.BaseEntity;

import java.util.*;
import java.util.stream.Collectors;

import static org.opsli.core.persistence.querybuilder.ListStatistics.*;

/** 与 groups 同序的行，每组数值与 ids 同序。行、列、总计各自聚合，不能累加均值或去重数。 */
public record PivotTable(List<String> ids, String column, String columnGrain, List<Header> columns,
                         boolean moreColumns, List<Line> rows, List<String> totals) {
    public record Header(String key, String value, List<String> totals) {}
    public record Line(List<String> totals, List<List<String>> cells) {}
    record Report(PivotTable table, long total, List<Group> groups, boolean more) {}
    record Axis(String name, String sql, StatisticsPeriod period) {
        String expression() { return period == null ? sql : period.expression(sql); }
        String label(Object raw) {
            return raw == null ? null : period == null ? raw.toString() : period.label(((Number) raw).intValue());
        }
    }
    record Request(Axis column, int page, List<ListMetric> measures) {}

    static boolean requested(Map<String, String[]> params) {
        return params.containsKey("statsColumn") || params.containsKey("statsColumnGrain")
                || params.containsKey("statsColumnPage") || params.containsKey("statsColumnKey")
                || params.containsKey("statsExtra");
    }

    static Request parse(Class<?> entity, ListFilterFields fields, Map<String, String[]> params, String row,
                         ListMetric primary, Map<String,ListMetric> available, String detail) {
        var measures = new ArrayList<ListMetric>();
        measures.add(primary);
        if (params.containsKey("statsExtra")) {
            if (detail != null) throw invalid();
            for (var id : single(params.get("statsExtra")).split(",", -1)) {
                var matches = available.values().stream().filter(m -> m.id().equalsIgnoreCase(id)).toList();
                if (matches.size() != 1 || measures.contains(matches.getFirst())) throw invalid();
                measures.add(matches.getFirst());
            }
        }
        if (!params.containsKey("statsColumn")) {
            if (measures.size() == 1 || params.containsKey("statsColumnGrain") || params.containsKey("statsColumnPage")
                    || params.containsKey("statsColumnKey")) throw invalid();
            return new Request(null, 1, measures);
        }
        String name = single(params.get("statsColumn"));
        var matches = fields.fields().values().stream().distinct().filter(f -> f.name().equalsIgnoreCase(name)).toList();
        if (matches.size() != 1 || name.equalsIgnoreCase(row) || !ReflectUtil.hasField(entity, matches.getFirst().name())
                || (detail != null) != params.containsKey("statsColumnKey")) throw invalid();
        var field = matches.getFirst();
        boolean date = Set.of("date", "datetime").contains(field.kind());
        if (!date && params.containsKey("statsColumnGrain")) throw invalid();
        var period = !date ? null : params.containsKey("statsColumnGrain")
                ? StatisticsPeriod.parse(single(params.get("statsColumnGrain"))) : StatisticsPeriod.MONTH;
        int page = 1;
        if (params.containsKey("statsColumnPage")) {
            try { page = Integer.parseInt(single(params.get("statsColumnPage"))); }
            catch (NumberFormatException e) { throw invalid(); }
            if (page < 1 || detail != null) throw invalid();
        }
        return new Request(new Axis(field.name(), FieldUtil.humpToUnderline(field.name()), period), page, measures);
    }

    // CASE 仅使用声明列和 MyBatis 绑定参数。不同指标的固定口径不能互相覆盖。
    private record Measure(ListMetric metric, String condition) {
        String aggregate(String cell) {
            String test = cell == null ? condition : condition == null ? cell : condition + " AND " + cell;
            return test == null ? metric.expression() : metric.within(test);
        }
    }

    private static List<String> amounts(Map<String,Object> row, int size, String prefix) {
        var result = new ArrayList<String>(size);
        for (int i = 0; i < size; i++) result.add(amount(row, prefix + i));
        return result;
    }

    private static <T extends BaseEntity> List<Map<String,Object>> page(Axis axis, ListStatistics<T> query,
            BaseMapper<T> mapper, List<String> select, int page, int size) {
        query.getExpression().getGroupBy().clear();
        query.getExpression().getOrderBy().clear();
        var columns = new ArrayList<>(select);
        columns.add(axis.expression() + " AS stat_value");
        query.select(columns).groupBy(axis.expression());
        if (axis.period == null) query.orderByDesc("stat_m0").orderByAsc("stat_value");
        else query.orderByDesc("stat_value");
        query.last("LIMIT " + (size + 1) + " OFFSET " + ((page - 1L) * size));
        return mapper.selectMaps(query);
    }

    /** 至多三次聚合。只为当前列页构造条件聚合，避免拉取明细或按单元格逐个查询。 */
    static <T extends BaseEntity> Report run(Request request, Axis row, ListStatistics<T> query,
                                             BaseMapper<T> mapper, int number, int size) {
        var measures = new ArrayList<Measure>();
        var select = new ArrayList<String>();
        select.add("COUNT(*) AS stat_count");
        for (var metric : request.measures) {
            var rule = metric.meaning();
            String scope = null;
            if (rule != null && !rule.field().isEmpty()) {
                String params = Arrays.stream(rule.include()).map(query::bind).collect(Collectors.joining(","));
                scope = FieldUtil.humpToUnderline(rule.field()) + " IN (" + params + ")";
            }
            var measure = new Measure(metric, scope);
            select.add(measure.aggregate(null) + " AS stat_m" + measures.size());
            measures.add(measure);
        }
        if (measures.stream().allMatch(m -> m.condition != null)) {
            query.and(q -> measures.forEach(m -> {
                var rule = m.metric.meaning();
                q.or().in(FieldUtil.humpToUnderline(rule.field()), List.of(rule.include()));
            }));
        }
        query.select(select);
        var summary = values(mapper.selectMaps(query).getFirst());
        long total = ((Number) summary.get("stat_count")).longValue();
        var headers = new ArrayList<Header>();
        boolean moreColumns = false;
        var col = request.column;
        if (col != null && total > 0) {
            for (var entry : page(col, query, mapper, select, request.page, size)) {
                if (headers.size() == size) { moreColumns = true; break; }
                var data = values(entry);
                Object raw = data.get("stat_value");
                String value = col.label(raw);
                String match = "(" + col.expression() + ")" + (raw == null ? " IS NULL" : " = " + query.bind(raw));
                for (int m = 0; m < measures.size(); m++)
                    select.add(measures.get(m).aggregate(match) + " AS stat_c" + headers.size() + "_" + m);
                headers.add(new Header(key(value), value, amounts(data, measures.size(), "stat_m")));
            }
        }
        var groups = new ArrayList<Group>();
        var lines = new ArrayList<Line>();
        boolean more = false;
        if (total > 0) {
            for (var entry : page(row, query, mapper, select, number, size)) {
                if (groups.size() == size) { more = true; break; }
                var data = values(entry);
                String value = row.label(data.get("stat_value"));
                var totals = amounts(data, measures.size(), "stat_m");
                groups.add(new Group(key(value), value, ((Number) data.get("stat_count")).longValue(), totals.getFirst(), null, null));
                var cells = new ArrayList<List<String>>();
                for (int c = 0; c < headers.size(); c++) cells.add(amounts(data, measures.size(), "stat_c" + c + "_"));
                lines.add(new Line(totals, cells));
            }
        }
        var table = new PivotTable(request.measures.stream().map(ListMetric::id).toList(),
                col == null ? null : col.name, col == null || col.period == null ? null : col.period.id(),
                headers, moreColumns, lines, amounts(summary, measures.size(), "stat_m"));
        return new Report(table, total, groups, more);
    }
}
