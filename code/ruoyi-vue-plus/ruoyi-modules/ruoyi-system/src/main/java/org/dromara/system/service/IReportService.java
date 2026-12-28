package org.dromara.system.service;

import java.time.LocalDate;
import java.util.Map;

/**
 * 报表 服务层（§10 P10-1~P10-6：日报 / 周报 / 月报；只读口径，不补写）
 */
public interface IReportService {

    /**
     * 日报（P10-1）：按选定日期汇总六块
     * <p>已完成待办 / 今日到期 / 逾期未完成 / 工作进展 / 日程 / 当日小结</p>
     *
     * @param memberId 当前成员（可为 null = 全平台口径）
     * @param date     选定日期
     */
    Map<String, Object> daily(Long memberId, LocalDate date);

    /**
     * 周报（P10-2）：按周汇总本周进展 / 完成情况 / 小结
     */
    Map<String, Object> weekly(Long memberId, LocalDate date);

    /**
     * 月报（P10-3）：按月汇总，可看月度节奏
     */
    Map<String, Object> monthly(Long memberId, LocalDate date);

    /**
     * 纯文本（P10-6 一键复制）：日报/周报/月报拼接为可粘贴钉钉文档的纯文本
     *
     * @param kind day / week / month
     */
    String plainText(String kind, Long memberId, LocalDate date);
}