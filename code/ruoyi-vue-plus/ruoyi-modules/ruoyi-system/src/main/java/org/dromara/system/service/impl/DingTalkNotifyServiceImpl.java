package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.system.domain.*;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IDingTalkNotifyService;
import org.dromara.system.service.IDingTalkPushService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * 钉钉业务推送编排实现
 * <p>
 * - 待办：责任人 sourceId=work_item_{id}；参与人 sourceId=work_item_{id}_{memberId}（P6-23）
 * - 防骚扰：同人同内容 24h 只推 1 条（本地预检，命中记 merged）；同人单日 >100 条拦截（本地预检）
 * - 日程：给会议参与人各写 primary 日历；x-client-token = meeting_{id}（幂等）
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class DingTalkNotifyServiceImpl implements IDingTalkNotifyService {

    /** 同人同内容 24h 最多 1 条（P14-3 → 400001） */
    private static final int FANOUT_24H_LIMIT = 1;
    /** 同人单日最多 100 条（P14-3 → 400002） */
    private static final int DAILY_LIMIT = 100;

    private final IDingTalkPushService pushService;
    private final WorkItemMapper workItemMapper;
    private final WorkItemAssigneeMapper assigneeMapper;
    private final MemberMapper memberMapper;
    private final MeetingMapper meetingMapper;
    private final MeetingAttendeeMapper meetingAttendeeMapper;
    private final IntegrationLogMapper integrationLogMapper;

    @Override
    public String sourceIdFor(Long workItemId, Long memberId) {
        // P6-23：多人按人推送时 sourceId = 工单号_参与人ID，一人一条
        // 责任人与参与人都带 memberId 后缀（同一人既是责任人又是参与人时同一 sourceId 只推 1 条，避免钉钉去重报错）
        return memberId == null ? "work_item_" + workItemId : "work_item_" + workItemId + "_" + memberId;
    }

    @Override
    public Map<String, Object> pushWorkItem(Long workItemId, Long operatorId) {
        WorkItem w = workItemMapper.selectById(workItemId);
        if (w == null) {
            throw new ServiceException("工作项不存在：" + workItemId);
        }
        List<Map<String, Object>> detail = new ArrayList<>();
        int pushed = 0, merged = 0, failed = 0;

        // 责任人
        if (w.getAssigneeId() != null) {
            Map<String, Object> r = pushWorkItemToOne(workItemId, w.getAssigneeId(), operatorId);
            detail.add(r);
            if (Boolean.TRUE.equals(r.get("ok"))) {
                if (Boolean.TRUE.equals(r.get("merged"))) merged++; else pushed++;
            } else failed++;
        }
        // 参与人（按人推送，P6-23）
        List<WorkItemAssignee> assignees = assigneeMapper.selectList(
            new LambdaQueryWrapper<WorkItemAssignee>().eq(WorkItemAssignee::getWorkItemId, workItemId));
        for (WorkItemAssignee a : assignees) {
            if (a.getAssigneeId() == null || a.getAssigneeId().equals(w.getAssigneeId())) {
                continue;
            }
            Map<String, Object> r = pushWorkItemToOne(workItemId, a.getAssigneeId(), operatorId);
            detail.add(r);
            if (Boolean.TRUE.equals(r.get("ok"))) {
                if (Boolean.TRUE.equals(r.get("merged"))) merged++; else pushed++;
            } else failed++;
        }

        // 回写 dd_status：全部成功且无失败 → 已推(1)；有失败 → 失败(2)
        boolean allOk = failed == 0 && (pushed + merged) > 0;
        w.setDdStatus(failed > 0 ? 2 : (allOk ? 1 : 0));
        w.setDdPushedAt(LocalDateTime.now());
        if (w.getDdSourceId() == null && w.getAssigneeId() != null) {
            // dd_source_id 记责任人的 sourceId（P6-23：work_item_{id}_{责任人ID}）
            w.setDdSourceId(sourceIdFor(workItemId, w.getAssigneeId()));
        }
        workItemMapper.updateById(w);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", failed == 0);
        out.put("pushed", pushed);
        out.put("merged", merged);
        out.put("failed", failed);
        out.put("detail", detail);
        return out;
    }

    @Override
    public Map<String, Object> pushWorkItemToOne(Long workItemId, Long memberId, Long operatorId) {
        Map<String, Object> r = new LinkedHashMap<>();
        WorkItem w = workItemMapper.selectById(workItemId);
        if (w == null) {
            r.put("ok", false); r.put("errCode", "NO_ITEM"); r.put("errMsg", "工作项不存在");
            return r;
        }
        Member m = memberMapper.selectById(memberId);
        if (m == null || m.getUnionid() == null || m.getUnionid().isBlank()) {
            r.put("ok", false); r.put("errCode", "NO_UNIONID"); r.put("errMsg", "成员缺少钉钉 unionId");
            r.put("receiver", m == null ? String.valueOf(memberId) : m.getName());
            return r;
        }
        String sourceId = sourceIdFor(workItemId, memberId);
        // 本地防骚扰：24h 内同接收人同内容（同 bizCode/source 语义）只推 1 条
        if (isThrottled(m.getUnionid(), sourceId)) {
            r.put("ok", true); r.put("merged", true); r.put("errCode", null); r.put("errMsg", "24h 内同内容已推过，已合并");
            r.put("receiver", m.getName()); r.put("sourceId", sourceId);
            writeLocalLog("todo", "work_item", workItemId, sourceId, m.getUnionid(), true, true, null, "24h 内已推过（防骚扰本地拦截）");
            return r;
        }
        if (isDailyLimitExceeded(m.getUnionid())) {
            r.put("ok", false); r.put("errCode", "400002"); r.put("errMsg", "同人单日超过 100 条，已拦截（防骚扰）");
            r.put("receiver", m.getName()); r.put("sourceId", sourceId);
            writeLocalLog("todo", "work_item", workItemId, sourceId, m.getUnionid(), false, false, "400002", "单日超过 100 条拦截");
            return r;
        }
        String subject = (w.getCode() == null ? "" : w.getCode() + " ") + (w.getTitle() == null ? "" : w.getTitle());
        String desc = "类型：" + typeLabel(w.getType()) + "；优先级：" + prioLabel(w.getPriority())
            + (w.getDueDate() == null ? "" : "；截止：" + w.getDueDate());
        Map<String, Object> res = pushService.pushTodo(m.getUnionid(), sourceId, subject, desc, null,
            "work_item", workItemId, sourceId);
        r.put("ok", res.get("ok"));
        r.put("merged", res.getOrDefault("merged", false));
        r.put("errCode", res.get("errCode"));
        r.put("errMsg", res.get("errMsg"));
        r.put("receiver", m.getName());
        r.put("sourceId", sourceId);
        // 统一日志里补上 biz 信息（pushService 已写一条，这里补写 bizCode 便于查询）
        return r;
    }

    @Override
    public Map<String, Object> syncMeeting(Long meetingId) {
        Meeting mt = meetingMapper.selectById(meetingId);
        if (mt == null) {
            throw new ServiceException("会议不存在：" + meetingId);
        }
        List<MeetingAttendee> atts = meetingAttendeeMapper.selectList(
            new LambdaQueryWrapper<MeetingAttendee>().eq(MeetingAttendee::getMeetingId, meetingId));
        List<Map<String, Object>> detail = new ArrayList<>();
        int pushed = 0, failed = 0;
        String xClientToken = mt.getXClientToken() != null && !mt.getXClientToken().isBlank()
            ? mt.getXClientToken() : "meeting_" + meetingId;
        DateTimeFormatter iso = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
        LocalDateTime s = mt.getStartAt();
        LocalDateTime e = mt.getEndAt();
        if (s == null || e == null) {
            throw new ServiceException("会议缺少开始/结束时间");
        }
        String startIso = s.format(iso) + "+08:00";
        String endIso = e.format(iso) + "+08:00";
        // 参会人（按人）：主持人用 meeting.dingtalk_event_id；参与人用 meeting_attendee.dingtalk_event_id
        Map<Long, String> existingEventId = new LinkedHashMap<>();
        Map<Long, MeetingAttendee> attByMember = new LinkedHashMap<>();
        for (MeetingAttendee a : atts) {
            if (a.getMemberId() != null) {
                attByMember.put(a.getMemberId(), a);
                if (a.getDingtalkEventId() != null && !a.getDingtalkEventId().isBlank()) {
                    existingEventId.put(a.getMemberId(), a.getDingtalkEventId());
                }
            }
        }
        if (mt.getHostId() != null && mt.getDingtalkEventId() != null && !mt.getDingtalkEventId().isBlank()) {
            existingEventId.put(mt.getHostId(), mt.getDingtalkEventId());
        }
        Set<Long> memberIds = new LinkedHashSet<>();
        if (mt.getHostId() != null) memberIds.add(mt.getHostId());
        memberIds.addAll(attByMember.keySet());

        for (Long memberId : memberIds) {
            Map<String, Object> r = new LinkedHashMap<>();
            Member m = memberMapper.selectById(memberId);
            if (m == null || m.getUnionid() == null || m.getUnionid().isBlank()) {
                r.put("ok", false); r.put("errCode", "NO_UNIONID"); r.put("errMsg", "成员缺少 unionId");
                r.put("receiver", m == null ? String.valueOf(memberId) : m.getName());
                detail.add(r);
                failed++;
                continue;
            }
            String eventId = existingEventId.get(memberId);
            Map<String, Object> res = pushService.writeCalendarEvent(m.getUnionid(), eventId,
                mt.getTitle(), "地点：" + (mt.getLocation() == null ? "—" : mt.getLocation()),
                startIso, endIso, xClientToken, "meeting", meetingId, mt.getCode());
            r.put("ok", res.get("ok"));
            r.put("errCode", res.get("errCode"));
            r.put("errMsg", res.get("errMsg"));
            r.put("receiver", m.getName());
            detail.add(r);
            if (Boolean.TRUE.equals(res.get("ok"))) {
                pushed++;
                Map<String, Object> data = asMap(res.get("data"));
                String newEventId = data.get("id") == null ? null : String.valueOf(data.get("id"));
                if (newEventId != null) {
                    if (memberId.equals(mt.getHostId())) {
                        mt.setDingtalkEventId(newEventId);
                    } else {
                        MeetingAttendee att = attByMember.get(memberId);
                        if (att != null) {
                            att.setDingtalkEventId(newEventId);
                            meetingAttendeeMapper.updateById(att);
                        }
                    }
                }
            } else {
                failed++;
            }
        }
        mt.setDdSync(failed > 0 ? 2 : (pushed > 0 ? 1 : 0));
        mt.setXClientToken(xClientToken);
        mt.setUpdatedAt(LocalDateTime.now());
        meetingMapper.updateById(mt);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", failed == 0);
        out.put("pushed", pushed);
        out.put("failed", failed);
        out.put("detail", detail);
        return out;
    }

    @Override
    public Map<String, Object> pushTestTodo(Long memberId, String subject, String desc) {
        Member m = memberMapper.selectById(memberId);
        if (m == null || m.getUnionid() == null) {
            throw new ServiceException("成员不存在或缺 unionId：" + memberId);
        }
        String sourceId = "test_" + memberId + "_" + System.currentTimeMillis();
        return pushService.pushTodo(m.getUnionid(), sourceId, subject, desc, null);
    }

    // ==================== 防骚扰本地预检 ====================

    private boolean isThrottled(String unionId, String sourceId) {
        LocalDateTime since = LocalDateTime.now().minusHours(24);
        Long c = integrationLogMapper.selectCount(new LambdaQueryWrapper<IntegrationLog>()
            .eq(IntegrationLog::getChannel, "todo")
            .eq(IntegrationLog::getReceiver, unionId)
            .eq(IntegrationLog::getBizCode, sourceId)
            .ge(IntegrationLog::getCreatedAt, since)
            .in(IntegrationLog::getResult, "success", "merged"));
        return c != null && c >= FANOUT_24H_LIMIT;
    }

    private boolean isDailyLimitExceeded(String unionId) {
        LocalDateTime startOfDay = LocalDateTime.now().toLocalDate().atStartOfDay();
        Long c = integrationLogMapper.selectCount(new LambdaQueryWrapper<IntegrationLog>()
            .eq(IntegrationLog::getChannel, "todo")
            .eq(IntegrationLog::getReceiver, unionId)
            .ge(IntegrationLog::getCreatedAt, startOfDay));
        return c != null && c >= DAILY_LIMIT;
    }

    private void writeLocalLog(String channel, String bizType, Long bizId, String bizCode, String receiver,
                               boolean ok, boolean merged, String errCode, String errMsg) {
        try {
            IntegrationLog l = new IntegrationLog();
            l.setChannel(channel);
            l.setBizType(bizType);
            l.setBizId(bizId);
            l.setBizCode(bizCode);
            l.setReceiver(receiver);
            l.setResult(ok ? (merged ? "merged" : "success") : "fail");
            l.setErrCode(errCode);
            l.setErrMsg(errMsg);
            l.setCreatedAt(LocalDateTime.now());
            l.setRetryCount(0);
            integrationLogMapper.insert(l);
        } catch (Exception e) {
            log.warn("写本地集成日志失败：{}", e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    private String typeLabel(Integer t) {
        if (t == null) return "—";
        return switch (t) {
            case 1 -> "待办";
            case 2 -> "问题";
            case 3 -> "工单";
            default -> "—";
        };
    }

    private String prioLabel(Integer p) {
        if (p == null) return "—";
        return switch (p) {
            case 1 -> "高";
            case 2 -> "中";
            case 3 -> "低";
            default -> "—";
        };
    }
}