package org.dromara.system.service;

import java.util.Map;

/**
 * 钉钉业务推送编排（§14 P14-2/3/4/5：待办、日程、按人推送、防骚扰、回写）
 */
public interface IDingTalkNotifyService {

    /**
     * 把工作项推钉钉待办（责任人 + 参与人，按人推送）。
     * <p>
     * sourceId 规则：
     * - 责任人：`work_item_{id}`
     * - 参与人：`work_item_{id}_{memberId}`（P6-23 工单号_参与人ID，一任务一待办）
     * <p>
     * 防骚扰：同人同内容 24h 内最多 1 条（本地拦截，记 merged）；超 100 条/天拦截（本地拦）。
     *
     * @return {ok, pushed, merged, failed, detail:[{receiver, sourceId, result, errCode}]}
     */
    Map<String, Object> pushWorkItem(Long workItemId, Long operatorId);

    /**
     * 把会议写入参与人钉钉日程（calendarId=primary，x-client-token 幂等）。
     *
     * @return {ok, pushed, failed, detail}
     */
    Map<String, Object> syncMeeting(Long meetingId);

    /**
     * 只推某一个人（用于重试/单人推送）。
     */
    Map<String, Object> pushWorkItemToOne(Long workItemId, Long memberId, Long operatorId);

    /** 生成稳定 sourceId */
    String sourceIdFor(Long workItemId, Long memberId);

    /** 测试用：直接推一条待办给某 member（不走工作项） */
    Map<String, Object> pushTestTodo(Long memberId, String subject, String desc);
}