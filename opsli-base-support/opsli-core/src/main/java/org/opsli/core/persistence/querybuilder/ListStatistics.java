package org.opsli.core.persistence.querybuilder;

import cn.hutool.core.util.ReflectUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.opsli.common.annotation.SmartTable;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.utils.FieldUtil;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.persistence.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;

import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 仅用于带字段声明的标准 findPage，统计和下钻共用列表的查询包装器。 */
public final class ListStatistics<T extends BaseEntity> extends QueryWrapper<T> {
    public record Metric(String id, String label, List<String> aliases, String description,
                         String relationGroup, String dimension, String category) {
        Metric(String id, String label, List<String> aliases, String description) {
            this(id,label,aliases,description,null,null,null);
        }
    }
    public record Comparison(String period, String amount, String percent, String delta) {}
    public record Group(String key, String value, long count, String amount, Comparison previous, Comparison yearAgo) {}
    /** 仅对已授权汇总做确定性计算，百分比不经过浮点数。 */
    public record Insight(String kind, int groups, String percent) {}
    public record Result(String field, String detailKey, List<Group> groups, boolean more,
                         List<Metric> metrics, String metric, String amount, String grain, boolean compared, AnalysisWindow window, Comparison baseline, List<Insight> insights, PivotTable pivot) {}

    public static List<Metric> allowedMetrics(Class<?> controller, ListFilterFields fields) {
        return options(ListMetric.available(controller, null, fields), RelatedStatistics.available(controller, fields));
    }

    private static List<Metric> options(Map<String,ListMetric> ordinary, List<SmartTable.Relation> related) {
        var options = new ArrayList<Metric>();
        ordinary.values().forEach(m -> options.add(m.metadata()));
        related.forEach(r -> options.add(RelatedStatistics.metadata(r)));
        return List.copyOf(options);
    }

    private PivotTable.Request pivotRequest;
    private PivotTable pivot;
    private final SmartTable.Relation relation;
    private final AnalysisWindow window;
    private Comparison baseline;
    private boolean nonnegative;

    private final String field;
    private final String column;
    private final StatisticsPeriod period;
    private final boolean compare;
    private final ListMetric metric;
    private final List<Metric> metrics;
    private final String detailKey;

    static ServiceException invalid() {
        return new ServiceException(50181, "统计指标、分组或分页参数无效");
    }

    static String single(String[] values) {
        if (values == null || values.length != 1 || values[0] == null || values[0].isEmpty()) throw invalid();
        return values[0];
    }

    ListStatistics(Class<? extends BaseEntity> entity, Map<String, String[]> params, HandlerMethod handler) {
        if (handler == null || !"findPage".equals(handler.getMethod().getName())
                || handler.getMethodAnnotation(PreAuthorize.class) == null) throw invalid();
        var declaration = ListFilterFields.declarations(handler.getBeanType(), false);
        if (declaration == null) throw invalid();
        // 可选 SQL 过滤会把请求值转成小写，只接受能唯一映射回声明的字段。
        String requested = single(params.get("statsGroup"));
        var fields = new ListFilterFields(declaration);
        var candidates = fields.fields().values().stream()
                .filter(f -> f.name().equalsIgnoreCase(requested)).distinct().toList();
        if (candidates.size() != 1) throw invalid();
        var spec = candidates.getFirst();
        field = spec.name();
        if (!ReflectUtil.hasField(entity, spec.name())) throw invalid();
        // 只从服务器声明构造列名。下钻值作为参数绑定，不能替换已生效的筛选条件。
        column = FieldUtil.humpToUnderline(spec.name());
        boolean temporal = "date".equals(spec.kind()) || "datetime".equals(spec.kind());
        if (!temporal && (params.containsKey("statsGrain") || params.containsKey("statsCompare"))) throw invalid();
        period = temporal ? StatisticsPeriod.parse(params.containsKey("statsGrain")
                ? single(params.get("statsGrain")) : "month") : null;
        compare = params.containsKey("statsCompare");
        if (compare && !"1".equals(single(params.get("statsCompare")))) throw invalid();
        var available = ListMetric.available(handler.getBeanType(), entity, fields);
        String id = params.containsKey("statsMetric") ? single(params.get("statsMetric")) : "count";
        var related = RelatedStatistics.available(handler.getBeanType(), fields);
        metrics = options(available, related);
        var selected = related.stream().filter(r -> ("related." + r.id()).equalsIgnoreCase(id)).toList();
        if (selected.size() > 1) throw invalid();
        relation = selected.isEmpty() ? null : selected.getFirst();
        detailKey = params.containsKey("statsKey") ? single(params.get("statsKey")) : null;
        boolean crossing = PivotTable.requested(params);
        if (crossing && (relation != null || compare || params.containsKey("statsWindow"))) throw invalid();
        if (relation != null) {
            if (!field.equals(relation.group()) || temporal || params.containsKey("statsWindow")) throw invalid();
            window = null;
            metric = new ListMetric("related." + relation.id(), relation.label(), "", "");
            return;
        }
        var matches = available.values().stream().filter(m -> m.id().equalsIgnoreCase(id)).toList();
        if (matches.size() != 1) throw invalid();
        metric = matches.getFirst();
        if (crossing) {
            pivotRequest = PivotTable.parse(entity, fields, params, field, metric, available, detailKey);
            if (detailKey == null) {
                window = null;
                return;
            }
            drill(pivotRequest.column().sql(), pivotRequest.column().period(), single(params.get("statsColumnKey")));
        }
        var rule = metric.meaning();
        if (rule != null && !rule.field().isEmpty()) {
            // 固定口径始终与列表条件取交集，跨期查询与明细共用此约束。
            in(FieldUtil.humpToUnderline(rule.field()), List.of(rule.include()));
        }
        window = params.containsKey("statsWindow") ? AnalysisWindow.parse(single(params.get("statsWindow")), fields) : null;
        if (window != null) {
            if (compare || !ReflectUtil.hasField(entity, window.field())
                    || period != null && (!field.equals(window.field()) || !period.id().equals(window.grain())))
                throw invalid();
            if (detailKey != null) eq(window.expression(), window.key(window.current()));
        }
        if (detailKey != null) drill(column, period, detailKey);
    }

    // 编码区分数据库 NULL、空字符串和包含特殊字符的分组值，不作为授权依据。
    static String key(String value) {
        return value == null ? "n" : "v" + HexFormat.of().formatHex(value.getBytes(StandardCharsets.UTF_8));
    }

    private void drill(String column, StatisticsPeriod period, String detailKey) {
        if ("n".equals(detailKey)) {
            isNull(column);
            return;
        }
        if (!detailKey.startsWith("v") || detailKey.length() > 4096) throw invalid();
        try {
            String value = new String(HexFormat.of().parseHex(detailKey.substring(1)), StandardCharsets.UTF_8);
            if (!key(value).equals(detailKey)) throw invalid();
            if (period != null) {
                var start = period.start(value);
                ge(column, start).lt(column, period.shift(start, 1));
            } else {
                eq(column, value);
            }
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            throw invalid();
        }
    }

    private List<Insight> insights(List<Group> groups, boolean more, String amount) {
        if (groups.isEmpty()) return List.of();
        var first = groups.getFirst();
        if (window != null || period != null) {
            var change = window != null ? baseline : first.previous();
            if (change == null || change.percent() == null || change.delta() == null) return List.of();
            var delta = new BigDecimal(change.delta());
            var base = new BigDecimal(change.amount()).abs();
            // 按未舍入的绝对变化率判断，零基期不推断涨跌幅。
            if (delta.abs().movePointRight(2).compareTo(base.multiply(BigDecimal.valueOf(30))) < 0)
                return List.of();
            return List.of(new Insight(delta.signum() > 0 ? "rise" : "fall", 0, change.percent()));
        }
        if (!nonnegative || amount == null || new BigDecimal(amount).signum() <= 0) return List.of();
        int top = groups.size() >= 3 && (groups.size() > 3 || more) ? 3 : 1;
        if (!more && groups.size() == 1) return List.of();
        BigDecimal sum = BigDecimal.ZERO;
        for (var group : groups.subList(0, top)) {
            if (group.amount() == null) return List.of();
            sum = sum.add(new BigDecimal(group.amount()));
        }
        var total = new BigDecimal(amount);
        if (sum.compareTo(total) > 0) return List.of();
        String share = sum.movePointRight(2).divide(total, 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return List.of(new Insight("share", top, share));
    }

    private Result result(List<Group> groups, boolean more, String amount) {
        return new Result(field, detailKey, groups, more, metrics, metric.id(), amount,
                period == null ? null : period.id(), compare || window != null, window, baseline, insights(groups, more, amount), pivot);
    }

    static Map<String, Object> values(Map<String, Object> row) {
        var values = new TreeMap<String, Object>(String.CASE_INSENSITIVE_ORDER);
        values.putAll(row);
        return values;
    }

    // 金额通过十进制字符串返回，避免浏览器将高精度金额或长整型四舍五入。
    private static String amount(Map<String, Object> row) {
        return amount(row, "stat_amount");
    }

    static String amount(Map<String, Object> row, String key) {
        Object raw = row.get(key);
        return raw == null ? null : new BigDecimal(raw.toString()).stripTrailingZeros().toPlainString();
    }

    String bind(Object value) {
        return formatParam(null, value);
    }

    /** 调用方已追加租户、组织及个人数据范围，明细继续走普通分页。 */
    public boolean summarize(Page<T, ?> page, BaseMapper<T> mapper) {
        int size = page.getPageSize();
        int number = page.getPageNo();
        if (size < 1 || size > 50 || number < 1) throw invalid();
        if (relation != null) {
            var report = RelatedStatistics.run(relation, this, mapper, number, size, detailKey, ListStatistics::key);
            if (detailKey == null) {
                page.setTotal(report.owners().size());
                page.setList(List.of());
                page.setStatistics(result(report.groups(), report.more(), report.amount()));
                return true;
            }
            if (report.owners().isEmpty()) throw invalid();
            in("id", report.owners()).orderByAsc("id");
        }
        if (detailKey != null) {
            page.setStatistics(result(List.of(), false, null));
            return false;
        }
        getExpression().getOrderBy().clear();
        if (pivotRequest != null) {
            var report = PivotTable.run(pivotRequest, new PivotTable.Axis(field, column, period), this, mapper, number, size);
            pivot = report.table();
            page.setTotal(report.total());
            page.setList(List.of());
            page.setStatistics(result(report.groups(), report.more(), pivot.totals().getFirst()));
            return true;
        }
        if (window != null) return compareWindow(page, mapper, number, size);
        String aggregate = metric.expression() + " AS stat_amount";
        // 全局平均值和去重数不能用本页各组的结果相加或再平均。
        boolean sum = metric.function().equals("SUM") && period == null;
        select("COUNT(*) AS stat_count", aggregate + (sum ? ", MIN(" + metric.column() + ") AS stat_min" : ""));
        var summary = values(mapper.selectMaps(this).getFirst());
        String min = amount(summary, "stat_min");
        nonnegative = number == 1 && (metric.id().equals("count") || min != null && new BigDecimal(min).signum() >= 0);
        long total = ((Number) summary.get("stat_count")).longValue();
        page.setTotal(total);
        page.setList(List.of());
        long offset = (number - 1L) * size;
        List<Group> groups = new ArrayList<>();
        boolean more = false;
        if (offset < total) {
            String expression = period == null ? column : period.expression(column);
            select(expression + " AS stat_value", "COUNT(*) AS stat_count", aggregate).groupBy(expression);
            if (period != null) orderByDesc("stat_value");
            else orderByDesc("stat_amount").orderByAsc("stat_value");
            last("LIMIT " + (size + 1) + " OFFSET " + offset);
            for (var row : mapper.selectMaps(this)) {
                if (groups.size() == size) {
                    more = true;
                    break;
                }
                var data = values(row);
                Object raw = data.get("stat_value");
                String value = raw == null ? null : period == null ? raw.toString()
                        : period.label(((Number) raw).intValue());
                groups.add(new Group(key(value), value, ((Number) data.get("stat_count")).longValue(),
                        amount(data), null, null));
            }
            if (compare) compare(mapper, groups, expression, aggregate);
        }
        page.setStatistics(result(groups, more, amount(summary)));
        return true;
    }

    /** 一次批量查询本页所需的基期，最多 2 × pageSize 个周期。保留完整 WHERE 和数据权限。 */
    private void compare(BaseMapper<T> mapper, List<Group> groups, String expression, String aggregate) {
        var periods = new LinkedHashSet<Integer>();
        for (var group : groups) {
            if (group.value == null) continue;
            periods.add(period.baseline(group.value, false));
            periods.add(period.baseline(group.value, true));
        }
        periods.remove(null);
        if (periods.isEmpty()) return;
        getExpression().getOrderBy().clear();
        last("");
        in("(" + expression + ")", periods);
        select(expression + " AS stat_value", aggregate);
        var amounts = new TreeMap<Integer, String>();
        for (var row : mapper.selectMaps(this)) {
            var data = values(row);
            amounts.put(((Number) data.get("stat_value")).intValue(), amount(data));
        }
        groups.replaceAll(g -> g.value == null ? g : new Group(g.key, g.value, g.count, g.amount,
                comparison(g, amounts, false), period == StatisticsPeriod.YEAR ? null : comparison(g, amounts, true)));
    }

    private Comparison comparison(Group group, Map<Integer, String> amounts, boolean yearAgo) {
        Integer key = period.baseline(group.value, yearAgo);
        if (key == null) return null;
        String base = amounts.get(key);
        return difference(period.label(key), group.amount, base);
    }

    private Comparison difference(String label, String amount, String base) {
        String percent = null;
        String delta = null;
        if (amount != null && base != null) {
            var denominator = new BigDecimal(base);
            var change = new BigDecimal(amount).subtract(denominator);
            delta = change.stripTrailingZeros().toPlainString();
            if (denominator.signum() != 0) percent = change.movePointRight(2)
                    .divide(denominator.abs(), 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        }
        return new Comparison(label, base, percent, delta);
    }

    // 同一授权范围内同时聚合两个周期，避免漏掉本期没有记录的分组。仅合计在整组缺席时补零。
    private String conditional(String test) {
        String amount = metric.within(test);
        return metric.function().equals("SUM") ? "CASE WHEN COUNT(CASE WHEN " + test
                + " THEN 1 END) = 0 THEN 0 ELSE " + amount + " END" : amount;
    }

    private boolean compareWindow(Page<T, ?> page, BaseMapper<T> mapper, int number, int size) {
        String time = window.expression();
        int current = window.key(window.current());
        int prior = window.key(window.baseline());
        in(time, current, prior);
        String test = time + " = " + current;
        String now = conditional(test);
        String before = conditional(time + " = " + prior);
        String counts = "COUNT(CASE WHEN " + test + " THEN 1 END) AS stat_count";
        String amounts = now + " AS stat_amount", bases = before + " AS stat_base";
        select(counts, amounts, bases);
        var summary = values(mapper.selectMaps(this).getFirst());
        page.setTotal(((Number) summary.get("stat_count")).longValue());
        page.setList(List.of());
        baseline = difference(window.baseline(), amount(summary), amount(summary, "stat_base"));
        var groups = new ArrayList<Group>();
        boolean more = false;
        if (period != null) {
            // 对比日期本身时仅展示所选周期，基期只作为参照。
            if (number == 1 && page.getTotal() > 0)
                groups.add(new Group(key(window.current()), window.current(), page.getTotal(), amount(summary), baseline, null));
        } else {
            // MySQL 的 COUNT 为无符号数，减少时也要允许负差值。
            String delta = metric.function().equals("COUNT")
                    ? "(CAST(" + now + " AS DECIMAL(30,0)) - CAST(" + before + " AS DECIMAL(30,0)))"
                    : "(" + now + " - " + before + ")";
            String rank = window.sort().equals("change") ? "ABS(" + delta + ")" : delta;
            select(column + " AS stat_value", counts, amounts, bases, rank + " AS stat_rank").groupBy(column);
            orderByDesc("CASE WHEN " + delta + " IS NULL THEN 0 ELSE 1 END");
            if (window.sort().equals("decrease")) orderByAsc("stat_rank");
            else orderByDesc("stat_rank");
            orderByAsc(column);
            last("LIMIT " + (size + 1) + " OFFSET " + (number - 1L) * size);
            for (var row : mapper.selectMaps(this)) {
                if (groups.size() == size) { more = true; break; }
                var data = values(row);
                String value = java.util.Objects.toString(data.get("stat_value"), null);
                var change = difference(window.baseline(), amount(data), amount(data, "stat_base"));
                groups.add(new Group(key(value), value, ((Number) data.get("stat_count")).longValue(),
                        amount(data), change, null));
            }
        }
        page.setStatistics(result(groups, more, amount(summary)));
        return true;
    }
}
