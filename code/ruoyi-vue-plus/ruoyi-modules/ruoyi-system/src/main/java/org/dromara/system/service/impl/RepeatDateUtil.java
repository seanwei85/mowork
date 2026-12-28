package org.dromara.system.service.impl;

import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/**
 * 周期性待办截止日推算（需求 P6-5，规则格式见《数据库设计.md》§6）
 * <p>
 * repeat_unit：1 周 / 2 月 / 3 季度 / 4 半年
 * repeat_rule：wd=5;time=17:00 | md=31 | q=2;md=15 | h=2;md=15
 * <p>
 * 口径：从「今天」起算下一个应发生日；**已过本周期该日则自动跳下周期**（严格大于今天）。
 * 无规则/规则非法 → 返回 null（保持原截止日不动）。
 */
public final class RepeatDateUtil {

    private RepeatDateUtil() {
    }

    /**
     * 计算「下一个应发生日」。
     *
     * @param unit  1 周 / 2 月 / 3 季度 / 4 半年
     * @param rule  repeat_rule 原文
     * @param today 基准日
     * @return 下一个日期；非法返回 null
     */
    public static LocalDate nextDate(Integer unit, String rule, LocalDate today) {
        if (unit == null || today == null) {
            return null;
        }
        Integer wd = null, md = null, q = null, h = null;
        if (rule != null) {
            for (String seg : rule.split(";")) {
                String[] kv = seg.split("=", 2);
                if (kv.length != 2) {
                    continue;
                }
                String k = kv[0].trim();
                String v = kv[1].trim();
                try {
                    switch (k) {
                        case "wd" -> wd = Integer.parseInt(v);
                        case "md" -> md = Integer.parseInt(v);
                        case "q" -> q = Integer.parseInt(v);
                        case "h" -> h = Integer.parseInt(v);
                        default -> {
                            // time=HH:mm 不参与日期推算
                        }
                    }
                } catch (NumberFormatException ignore) {
                    return null;
                }
            }
        }
        switch (unit) {
            case 1: // 周：下周的星期 wd（1=周一 ... 7=周日）
                return nextWeekday(today, wd == null ? today.getDayOfMonth() : wd);
            case 2: // 月：本月或下月的 md 日（31 日遇短月自动落月末）
                return nextMonthly(today, md == null ? today.getDayOfMonth() : md);
            case 3: { // 季度：本季度或下一季度的第 q 个月内 md 日（q ∈ 1..3，缺省 1）
                int qq = (q == null || q < 1 || q > 3) ? 1 : q;
                return nextQuarterly(today, qq, md == null ? 1 : md);
            }
            case 4: { // 半年：本半年或下半年的第 h 个月内 md 日（h ∈ 1..6，缺省 1）
                int hh = (h == null || h < 1 || h > 6) ? 1 : h;
                return nextHalfYearly(today, hh, md == null ? 1 : md);
            }
            default:
                return null;
        }
    }

    /** 下一个星期 wd（1=周一…7=周日），严格晚于 today */
    private static LocalDate nextWeekday(LocalDate today, int wd) {
        int target = Math.max(1, Math.min(7, wd));
        int cur = today.getDayOfWeek().getValue(); // 1=周一…7=周日
        int delta = target - cur;
        if (delta <= 0) {
            delta += 7;
        }
        return today.plusDays(delta);
    }

    /** 下一个「md 日」，严格晚于 today；短月落月末 */
    private static LocalDate nextMonthly(LocalDate today, int md) {
        int day = Math.max(1, Math.min(31, md));
        LocalDate cand = clampMonth(today.getYear(), today.getMonthValue(), day);
        if (cand.isAfter(today)) {
            return cand;
        }
        LocalDate next = today.plusMonths(1);
        return clampMonth(next.getYear(), next.getMonthValue(), day);
    }

    /** 下一个「季度第 q 个月的 md 日」，严格晚于 today */
    private static LocalDate nextQuarterly(LocalDate today, int q, int md) {
        int curQuarter = (today.getMonthValue() - 1) / 3; // 0..3
        for (int k = 0; k <= 1; k++) {
            int qi = curQuarter + k;
            int year = today.getYear() + (qi >= 4 ? 1 : 0);
            int month = (qi % 4) * 3 + q;
            LocalDate cand = clampMonth(year, month, md);
            if (cand.isAfter(today)) {
                return cand;
            }
        }
        int qi = curQuarter + 1;
        return clampMonth(today.getYear() + (qi >= 4 ? 1 : 0), (qi % 4) * 3 + q, md);
    }

    /** 下一个「半年第 h 个月的 md 日」，严格晚于 today */
    private static LocalDate nextHalfYearly(LocalDate today, int h, int md) {
        int curHalf = today.getMonthValue() <= 6 ? 0 : 1;
        for (int k = 0; k <= 1; k++) {
            int hi = curHalf + k;
            int year = today.getYear() + (hi >= 2 ? 1 : 0);
            int month = (hi % 2) * 6 + h;
            LocalDate cand = clampMonth(year, month, md);
            if (cand.isAfter(today)) {
                return cand;
            }
        }
        return clampMonth(today.getYear() + 1, h, md);
    }

    /** 把「年-月-日」定到该月最后一天（如 2 月 31 日 → 2 月 28/29 日） */
    private static LocalDate clampMonth(int year, int month, int day) {
        LocalDate first = LocalDate.of(year, month, 1);
        int lastDay = first.with(TemporalAdjusters.lastDayOfMonth()).getDayOfMonth();
        return first.withDayOfMonth(Math.min(day, lastDay));
    }
}