package org.opsli.core.persistence.querybuilder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;

/** 日、月、年统一使用左闭右开区间。去年没有 2 月 29 日时不替换成 2 月 28 日。 */
enum StatisticsPeriod {
    DAY, MONTH, YEAR;

    static StatisticsPeriod parse(String value) {
        return switch (value) {
            case "day" -> DAY;
            case "month" -> MONTH;
            case "year" -> YEAR;
            default -> throw ListStatistics.invalid();
        };
    }

    String id() { return name().toLowerCase(Locale.ROOT); }

    String expression(String column) {
        String year = "EXTRACT(YEAR FROM " + column + ")";
        String month = year + " * 100 + EXTRACT(MONTH FROM " + column + ")";
        return switch (this) {
            case YEAR -> year;
            case MONTH -> month;
            case DAY -> "(" + month + ") * 100 + EXTRACT(DAY FROM " + column + ")";
        };
    }

    String label(int key) {
        return switch (this) {
            case DAY -> LocalDate.of(key / 10000, key / 100 % 100, key % 100).toString();
            case MONTH -> YearMonth.of(key / 100, key % 100).toString();
            case YEAR -> Integer.toString(key);
        };
    }

    LocalDate start(String value) {
        var date = LocalDate.parse(value + switch (this) {
            case YEAR -> "-01-01";
            case MONTH -> "-01";
            case DAY -> "";
        });
        if (date.getYear() < 1000 || date.getYear() > 9999) throw ListStatistics.invalid();
        return date;
    }

    LocalDate shift(LocalDate date, int steps) {
        return switch (this) {
            case DAY -> date.plusDays(steps);
            case MONTH -> date.plusMonths(steps);
            case YEAR -> date.plusYears(steps);
        };
    }

    int key(LocalDate date) {
        int month = date.getYear() * 100 + date.getMonthValue();
        return switch (this) {
            case YEAR -> date.getYear();
            case MONTH -> month;
            case DAY -> month * 100 + date.getDayOfMonth();
        };
    }

    Integer baseline(String value, boolean yearAgo) {
        var date = start(value);
        var prior = yearAgo ? date.minusYears(1) : shift(date, -1);
        return yearAgo && date.getDayOfMonth() != prior.getDayOfMonth() ? null : key(prior);
    }
}
