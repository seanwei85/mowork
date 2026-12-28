package org.dromara.system.service;

import java.util.List;
import java.util.Map;

/**
 * 团队看板（§11.12）：组织树 / 业务树双口径
 */
public interface ITeamBoardService {

    /**
     * 团队 KPI
     *
     * @param scope org 组织树 / biz 业务树
     * @param me    当前登录人的 member.id
     * @return total / inProgress / pendingAccept / overdue / stalled
     */
    Map<String, Object> kpi(String scope, Long me);

    /**
     * 团队明细：按人聚合（组织树 = 下属成员；业务树 = 我派的单按责任人聚合）
     */
    List<Map<String, Object>> byMember(String scope, Long me);

    /**
     * 下钻到某人：返回该人未闭环事项；**不在我树内 → 抛异常（403）**
     */
    List<Map<String, Object>> drillDown(String scope, Long me, Long targetMemberId);

    /**
     * 我是否是某部门主管（用于前端判断是否显示团队看板）
     */
    boolean isLeader(Long me);
}