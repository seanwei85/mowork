package org.dromara.system.service;

import java.util.Map;

/**
 * 钉钉推送（§14 钉钉集成 P14-2 待办 / P14-4 日程 / 工作通知）
 * <p>
 * 所有方法在成功/失败时都会落 integration_log（channel=todo/calendar/message），并返回统一结果 Map：
 * {ok, errCode, errMsg, merged, data}
 */
public interface IDingTalkPushService {

    /**
     * 给一个成员推钉钉待办。
     *
     * @param unionId  接收人 unionId（成员 unionid）
     * @param sourceId 稳定幂等键（业务类型_业务ID，不能随机）
     * @param subject  标题
     * @param desc     描述
     * @param dueTime  截止时间（未用）
     * @return 结果 {ok, errCode, errMsg, merged, data}
     */
    Map<String, Object> pushTodo(String unionId, String sourceId, String subject, String desc, String dueTime);

    /**
     * 带业务信息的待办推送（日志写 bizType/bizId/bizCode，便于集成日志页定位与重试）。
     */
    Map<String, Object> pushTodo(String unionId, String sourceId, String subject, String desc, String dueTime,
                                 String bizType, Long bizId, String bizCode);

    /**
     * 给一个成员写钉钉日程（calendarId=primary）。
     *
     * @param unionId       接收人 unionId
     * @param eventId       已有钉钉日程 ID（改期时传，走更新接口；新建传 null）
     * @param summary       主题
     * @param desc          描述
     * @param startIso      开始时间 ISO（如 2026-12-28T10:00:00+08:00）
     * @param endIso        结束时间 ISO
     * @param xClientToken  幂等 token（1 天内同 token 视为同一次请求）
     * @return {ok, errCode, errMsg, data:{eventId}}
     */
    Map<String, Object> writeCalendarEvent(String unionId, String eventId, String summary, String desc,
                                           String startIso, String endIso, String xClientToken);

    /**
     * 带业务信息的日程写入（日志写 bizType/bizId/bizCode）。
     */
    Map<String, Object> writeCalendarEvent(String unionId, String eventId, String summary, String desc,
                                           String startIso, String endIso, String xClientToken,
                                           String bizType, Long bizId, String bizCode);

    /**
     * 工作通知（给一个钉钉 userid 发消息）。
     *
     * @return {ok, errCode, errMsg, data}
     */
    Map<String, Object> sendWorkNotice(String userId, String title, String content);

    /** 取钉钉 unionId → userid（通讯录兜底） */
    String getUseridByUnionId(String unionId);

    /** 钉钉通讯录：取所有成员（根部门起） */
    java.util.List<java.util.Map<String, Object>> listAllUsers();
}