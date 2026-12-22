package org.opsli.core.persistence.querybuilder;

import org.opsli.common.utils.FieldUtil;

import java.time.DateTimeException;
import java.util.Set;

/** 仅接受声明过的日期列和完整自然周期。SQL 中的周期键从校验后的日期计算。 */
public record AnalysisWindow(String field, String grain, String current, String baseline, String mode, String sort) {
    public static AnalysisWindow parse(String value, ListFilterFields fields) {
        var parts = value.split(":", -1);
        if (parts.length != 5) throw ListStatistics.invalid();
        var dates = fields.fields().values().stream().filter(f -> f.name().equalsIgnoreCase(parts[0])
                && ("date".equals(f.kind()) || "datetime".equals(f.kind()))).distinct().toList();
        if (dates.size() != 1) throw ListStatistics.invalid();
        parts[0] = dates.getFirst().name();
        if ("yearago".equals(parts[3])) parts[3] = "yearAgo";
        var period = StatisticsPeriod.parse(parts[1]);
        if (!Set.of("previous", "yearAgo").contains(parts[3])
                || !Set.of("decrease", "rise", "change").contains(parts[4])) throw ListStatistics.invalid();
        try {
            var start = period.start(parts[2]);
            if (!period.label(period.key(start)).equals(parts[2])) throw ListStatistics.invalid();
            Integer prior = period.baseline(parts[2], parts[3].equals("yearAgo"));
            if (prior == null) throw ListStatistics.invalid();
            period.start(period.label(prior));
            return new AnalysisWindow(parts[0], parts[1], parts[2], period.label(prior), parts[3], parts[4]);
        } catch (DateTimeException | IllegalArgumentException e) {
            throw ListStatistics.invalid();
        }
    }

    String expression() {
        return "(" + StatisticsPeriod.parse(grain).expression(FieldUtil.humpToUnderline(field)) + ")";
    }

    int key(String label) {
        var period = StatisticsPeriod.parse(grain);
        return period.key(period.start(label));
    }
}
