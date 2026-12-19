package org.opsli.core.persistence.querybuilder;

import cn.hutool.core.util.ReflectUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.opsli.common.annotation.AiFilter;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.utils.FieldUtil;
import org.opsli.core.base.entity.BaseEntity;
import org.opsli.core.persistence.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 仅用于带字段声明的标准 findPage，统计和下钻共用列表的查询包装器。 */
public final class ListStatistics<T extends BaseEntity> extends QueryWrapper<T> {
    public record Group(String key, String value, long count) {}
    public record Result(String field, String detailKey, List<Group> groups, boolean more) {}

    private final String field;
    private final String column;
    private final boolean monthly;
    private final String detailKey;

    private static ServiceException invalid() {
        return new ServiceException(50181, "统计字段、分组或分页参数无效");
    }

    private static String single(String[] values) {
        if (values == null || values.length != 1 || values[0] == null || values[0].isEmpty()) throw invalid();
        return values[0];
    }

    ListStatistics(Class<? extends BaseEntity> entity, Map<String, String[]> params, HandlerMethod handler) {
        if (handler == null || !"findPage".equals(handler.getMethod().getName())
                || handler.getMethodAnnotation(PreAuthorize.class) == null) throw invalid();
        var declaration = handler.getBeanType().getAnnotation(AiFilter.class);
        if (declaration == null) throw invalid();
        // 可选 SQL 过滤会把请求值转成小写，只接受能唯一映射回声明的字段。
        String requested = single(params.get("statsGroup"));
        var candidates = new ListFilterFields(declaration.value()).fields().values().stream()
                .filter(f -> f.name().equalsIgnoreCase(requested)).distinct().toList();
        if (candidates.size() != 1) throw invalid();
        var spec = candidates.getFirst();
        field = spec.name();
        if (!ReflectUtil.hasField(entity, spec.name())) throw invalid();
        // 只从服务器声明构造列名。下钻值作为参数绑定，不能替换已生效的筛选条件。
        column = FieldUtil.humpToUnderline(spec.name());
        monthly = "date".equals(spec.kind()) || "datetime".equals(spec.kind());
        detailKey = params.containsKey("statsKey") ? single(params.get("statsKey")) : null;
        if (detailKey != null) drill();
    }

    // 编码区分数据库 NULL、空字符串和包含特殊字符的分组值，不作为授权依据。
    private String key(String value) {
        return value == null ? "n" : "v" + HexFormat.of().formatHex(value.getBytes(StandardCharsets.UTF_8));
    }

    private void drill() {
        if ("n".equals(detailKey)) {
            isNull(column);
            return;
        }
        if (!detailKey.startsWith("v") || detailKey.length() > 4096) throw invalid();
        try {
            String value = new String(HexFormat.of().parseHex(detailKey.substring(1)), StandardCharsets.UTF_8);
            if (!key(value).equals(detailKey)) throw invalid();
            if (monthly) {
                if (!value.matches("[0-9]{4}-[0-9]{2}")) throw invalid();
                var month = YearMonth.parse(value);
                ge(column, month.atDay(1)).lt(column, month.plusMonths(1).atDay(1));
            } else {
                eq(column, value);
            }
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            throw invalid();
        }
    }

    /** 调用方已追加租户、组织及个人数据范围，明细继续走普通分页。 */
    public boolean summarize(Page<T, ?> page, BaseMapper<T> mapper) {
        int size = page.getPageSize();
        int number = page.getPageNo();
        if (size < 1 || size > 50 || number < 1) throw invalid();
        if (detailKey != null) {
            page.setStatistics(new Result(field, detailKey, List.of(), false));
            return false;
        }
        getExpression().getOrderBy().clear();
        long total = mapper.selectCount(this);
        page.setTotal(total);
        page.setList(List.of());
        long offset = (number - 1L) * size;
        List<Group> groups = new ArrayList<>();
        boolean more = false;
        if (offset < total) {
            String expression = monthly
                    ? "EXTRACT(YEAR FROM " + column + ") * 100 + EXTRACT(MONTH FROM " + column + ")"
                    : column;
            select(expression + " AS stat_value", "COUNT(*) AS stat_count").groupBy(expression);
            if (monthly) orderByDesc("stat_value");
            else orderByDesc("stat_count").orderByAsc("stat_value");
            // 多取一组判断下一页，避免将高基数字段的全部分组读入内存。
            last("LIMIT " + (size + 1) + " OFFSET " + offset);
            for (var row : mapper.selectMaps(this)) {
                if (groups.size() == size) {
                    more = true;
                    break;
                }
                var values = new TreeMap<String, Object>(String.CASE_INSENSITIVE_ORDER);
                values.putAll(row);
                var raw = values.get("stat_value");
                String value = raw == null ? null : raw.toString();
                if (monthly && raw instanceof Number n)
                    value = YearMonth.of(n.intValue() / 100, n.intValue() % 100).toString();
                groups.add(new Group(key(value), value, ((Number) values.get("stat_count")).longValue()));
            }
        }
        page.setStatistics(new Result(field, null, groups, more));
        return true;
    }
}
