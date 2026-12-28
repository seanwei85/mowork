package org.dromara.system.service;

import java.util.List;
import java.util.Map;

/**
 * 中心看板（§11.7 / §11.8）五项 KPI + 健康度预警
 */
public interface IDashboardService {

    /**
     * 中心看板 KPI（全量，不限人）
     * 返回：total 全部 / inProgress 进行中(1,2) / done 已完成(3) / overdue 逾期 / stalled 停滞7天+
     */
    Map<String, Object> kpi();

    /**
     * 「需关注」列表：逾期 + 停滞 7 天+
     */
    List<Map<String, Object>> attention();

    /**
     * 按状态分布（看板小图）：{1: n, 2: n, 3: n}
     */
    Map<String, Object> statusDistribution();
}