package org.opsli.core.persistence.querybuilder;

import cn.hutool.core.util.ReflectUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.opsli.common.annotation.SmartTable;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.utils.FieldUtil;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.base.service.interfaces.CrudServiceInterface;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.*;

import static org.opsli.core.persistence.querybuilder.ListStatistics.invalid;

/** 固定关联路径。主表查询已应用权限，关联端必须经过自身服务的 findList。 */
final class RelatedStatistics {
    private static final int MAX_PARENT = 2000, MAX_RELATED = 10000;

    static List<SmartTable.Relation> available(Class<?> controller, ListFilterFields fields) {
        var table = controller.getAnnotation(SmartTable.class);
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (table == null || auth == null || !auth.isAuthenticated()) return List.of();
        var result = new ArrayList<SmartTable.Relation>();
        var ids = new HashSet<String>();
        for (var r : table.relations()) {
            if (!r.permission().matches("[a-zA-Z0-9_]+_select") ||
                    auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals(r.permission()))) continue;
            if (!r.id().matches("[a-zA-Z][a-zA-Z0-9_]{0,48}") || !ids.add(r.id())
                    || !CrudServiceInterface.class.isAssignableFrom(r.service())
                    || r.label().isBlank() || r.dimension().isBlank() || r.description().isBlank()
                    || fields.fields().values().stream().noneMatch(f -> f.name().equals(r.group())
                    && f.kind().equals("text"))) throw invalid();
            for (var name : List.of(r.target(), r.value()))
                if (!ListFilterFields.supported(name,"EQ","text","")) throw invalid();
            result.add(r);
        }
        return result;
    }

    static ListStatistics.Metric metadata(SmartTable.Relation r) {
        return new ListStatistics.Metric("related." + r.id(), r.label(), List.of(), r.description(),
                r.group(), r.dimension(), r.lookup() ? "跨表分析" : "主子表联合分析");
    }

    record Report(List<ListStatistics.Group> groups, Set<String> owners, String amount, boolean more) {}

    private static final class Bucket {
        final Set<String> owners = new LinkedHashSet<>();
        BigDecimal amount;
        void add(String id, Object value) {
            owners.add(id);
            if (value != null) amount = (amount == null ? BigDecimal.ZERO : amount).add(new BigDecimal(value.toString()));
        }
    }

    private static String key(Object value) {
        return value == null ? null : value.toString();
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    static <T extends BaseEntity> Report run(SmartTable.Relation rule, QueryWrapper<T> query, BaseMapper<T> mapper,
            int number, int size, String drill, java.util.function.Function<String,String> encode) {
        var service = (CrudServiceInterface) SpringUtil.getBean(rule.service());
        Class<?> target = service.getEntityClass();
        var valueField = ReflectUtil.getField(target, rule.value());
        if (valueField == null || !ReflectUtil.hasField(target, rule.target()) ||
                (!rule.lookup() && !Number.class.isAssignableFrom(valueField.getType()))) throw invalid();
        var copy = query;
        copy.getExpression().getOrderBy().clear();
        copy.select("id", FieldUtil.humpToUnderline(rule.group())).last("LIMIT " + (MAX_PARENT + 1));
        var parents = mapper.selectList(copy);
        query.last("").select("*");
        if (parents.size() > MAX_PARENT) throw new ServiceException(50181, "关联分析最多支持 2000 条主记录，请先缩小筛选范围");
        var keys = new LinkedHashSet<String>();
        for (T row : parents) {
            String id = rule.lookup() ? key(ReflectUtil.getFieldValue(row, rule.group())) : row.getId();
            if (id != null && !id.isBlank()) keys.add(id);
        }
        var matches = new HashMap<String, List<Object>>();
        if (!keys.isEmpty()) {
            String column = FieldUtil.humpToUnderline(rule.target());
            var scoped = new QueryWrapper<>().select(column,FieldUtil.humpToUnderline(rule.value()))
                    .in(column, keys).last("LIMIT " + (MAX_RELATED + 1));
            List<?> rows = service.findList(scoped);
            if (rows.size() > MAX_RELATED) throw new ServiceException(50181,"关联记录超过 10000 条，请先缩小筛选范围");
            for (var row : rows) {
                String id = key(ReflectUtil.getFieldValue(row, rule.target()));
                if (keys.contains(id)) matches.computeIfAbsent(id, ignored -> new ArrayList<>()).add(row);
            }
        }
        var buckets = new HashMap<String,Bucket>();
        for (T row : parents) {
            String group = key(ReflectUtil.getFieldValue(row, rule.group()));
            var rows = matches.get(rule.lookup() ? group : row.getId());
            if (rows == null) continue;
            if (rule.lookup() && rows.size() != 1) throw new ServiceException(50181,"关联编码不唯一，请核对关联表");
            for (Object related : rows) {
                var value = ReflectUtil.getFieldValue(related, rule.value());
                var bucket = buckets.computeIfAbsent(rule.lookup() ? key(value) : group, ignored -> new Bucket());
                bucket.add(row.getId(), rule.lookup() ? 1 : value);
            }
        }
        var owners = new LinkedHashSet<String>();
        var groups = new ArrayList<ListStatistics.Group>();
        BigDecimal amount = null;
        for (var entry : buckets.entrySet()) {
            var b = entry.getValue();
            String code = encode.apply(entry.getKey());
            if (drill == null || drill.equals(code)) owners.addAll(b.owners);
            if (b.amount != null) amount = (amount == null ? BigDecimal.ZERO : amount).add(b.amount);
            groups.add(new ListStatistics.Group(code, entry.getKey(), b.owners.size(), decimal(b.amount), null, null));
        }
        groups.sort(Comparator.comparing((ListStatistics.Group g) -> buckets.get(g.value()).amount,
                Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(ListStatistics.Group::key));
        long start = (number - 1L) * size;
        return new Report(groups.stream().skip(start).limit(size).toList(), owners, decimal(amount), start + size < groups.size());
    }
}
