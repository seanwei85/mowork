package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.PageResult;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.system.domain.*;
import org.dromara.system.domain.vo.IntegrationLogVo;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IDingTalkPushService;
import org.dromara.system.service.IIntegrationLogService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 集成日志服务（集成日志页：四数 + 列表 + 重试）
 * <p>
 * 重试口径：仅 fail 记录可重试；重试次数上限 3；每次重试后更新结果/retry_count/last_retry_at。
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class IntegrationLogServiceImpl implements IIntegrationLogService {

    private static final int MAX_RETRY = 3;
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final IntegrationLogMapper logMapper;
    private final IDingTalkPushService pushService;
    private final MemberMapper memberMapper;
    private final WorkItemMapper workItemMapper;
    private final MeetingMapper meetingMapper;
    private final MeetingAttendeeMapper meetingAttendeeMapper;
    private final org.dromara.system.config.MoworkDingtalkProperties dingtalkProperties;

    // ==================== 统计四数 ====================

    @Override
    public Map<String, Object> stats() {
        LocalDateTime monthStart = LocalDateTime.now().toLocalDate().withDayOfMonth(1).atStartOfDay();
        List<IntegrationLog> monthLogs = logMapper.selectList(new LambdaQueryWrapper<IntegrationLog>()
            .ge(IntegrationLog::getCreatedAt, monthStart));
        long total = monthLogs.size();
        long success = monthLogs.stream().filter(l -> "success".equals(l.getResult())).count();
        long fail = monthLogs.stream().filter(l -> "fail".equals(l.getResult())).count();
        long merged = monthLogs.stream().filter(l -> "merged".equals(l.getResult())).count();
        // 成功率 = (成功 + 合并) / 总调用
        double rate = total == 0 ? 0.0 : Math.round((success + merged) * 1000.0 / total) / 10.0;
        long todayCalls = monthLogs.stream().filter(l -> l.getCreatedAt() != null
            && l.getCreatedAt().toLocalDate().equals(LocalDateTime.now().toLocalDate())).count();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("monthCalls", total);
        out.put("successRate", rate);
        out.put("successCount", success);
        out.put("failCount", fail);
        out.put("mergedCount", merged);
        out.put("todayCalls", todayCalls);
        out.put("monthStart", monthStart.toLocalDate().toString());
        // 配额监控（V5-7）：月用量 / 月配额 / 使用率 / ≥80% 告警
        long quota = dingtalkProperties.getMonthlyQuota() == null || dingtalkProperties.getMonthlyQuota() <= 0
            ? 10000L : dingtalkProperties.getMonthlyQuota();
        double usagePercent = Math.round(total * 1000.0 / quota) / 10.0;
        out.put("monthQuota", quota);
        out.put("usagePercent", usagePercent);
        out.put("quotaAlert", usagePercent >= 80.0);
        return out;
    }

    // ==================== 列表 ====================

    @Override
    public PageResult<IntegrationLogVo> list(String channel, String result, String keyword, PageQuery pageQuery) {
        LambdaQueryWrapper<IntegrationLog> qw = new LambdaQueryWrapper<>();
        if (channel != null && !channel.isBlank()) {
            qw.eq(IntegrationLog::getChannel, channel.trim());
        }
        if (result != null && !result.isBlank()) {
            qw.eq(IntegrationLog::getResult, result.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            qw.and(w -> w.like(IntegrationLog::getBizCode, k)
                .or().like(IntegrationLog::getReceiver, k)
                .or().like(IntegrationLog::getErrMsg, k)
                .or().like(IntegrationLog::getErrCode, k));
        }
        qw.orderByDesc(IntegrationLog::getCreatedAt).orderByDesc(IntegrationLog::getId);
        Page<IntegrationLog> page = logMapper.selectPage(pageQuery.build(), qw);
        List<IntegrationLogVo> rows = page.getRecords().stream().map(this::toVo).toList();
        return new PageResult<>(rows, page.getTotal());
    }

    private IntegrationLogVo toVo(IntegrationLog l) {
        IntegrationLogVo v = new IntegrationLogVo();
        v.setId(l.getId());
        v.setChannel(l.getChannel());
        v.setBizType(l.getBizType());
        v.setBizId(l.getBizId());
        v.setBizCode(l.getBizCode());
        v.setReceiver(l.getReceiver());
        v.setResult(l.getResult());
        v.setErrCode(l.getErrCode());
        v.setErrMsg(l.getErrMsg());
        v.setCreatedAt(l.getCreatedAt());
        v.setRetryCount(l.getRetryCount() == null ? 0 : l.getRetryCount());
        v.setLastRetryAt(l.getLastRetryAt());
        v.setRetryable("fail".equals(l.getResult()) && v.getRetryCount() < MAX_RETRY);
        return v;
    }

    // ==================== 重试 ====================

    @Override
    public Map<String, Object> retryOne(Long logId) {
        IntegrationLog l = logMapper.selectById(logId);
        if (l == null) {
            throw new ServiceException("集成日志不存在：" + logId);
        }
        if (!"fail".equals(l.getResult())) {
            throw new ServiceException("只有失败记录可重试（当前结果：" + l.getResult() + "）");
        }
        int rc = l.getRetryCount() == null ? 0 : l.getRetryCount();
        if (rc >= MAX_RETRY) {
            throw new ServiceException("已达最大重试次数 " + MAX_RETRY + "，请人工排查");
        }
        Map<String, Object> res = doRetry(l);
        applyRetryResult(l, res, rc + 1);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", l.getId());
        out.put("ok", res.get("ok"));
        out.put("errCode", res.get("errCode"));
        out.put("errMsg", res.get("errMsg"));
        out.put("merged", res.getOrDefault("merged", false));
        out.put("retryCount", l.getRetryCount());
        out.put("result", l.getResult());
        return out;
    }

    @Override
    public Map<String, Object> retryAllFailed() {
        List<IntegrationLog> fails = logMapper.selectList(new LambdaQueryWrapper<IntegrationLog>()
            .eq(IntegrationLog::getResult, "fail")
            .lt(IntegrationLog::getRetryCount, MAX_RETRY)
            .orderByAsc(IntegrationLog::getId));
        int retried = 0, okCount = 0, failCount = 0;
        List<Map<String, Object>> detail = new ArrayList<>();
        for (IntegrationLog l : fails) {
            int rc = l.getRetryCount() == null ? 0 : l.getRetryCount();
            Map<String, Object> res;
            try {
                res = doRetry(l);
            } catch (Exception e) {
                res = new LinkedHashMap<>();
                res.put("ok", false);
                res.put("errCode", "RETRY_EX");
                res.put("errMsg", e.getMessage());
            }
            applyRetryResult(l, res, rc + 1);
            retried++;
            if (Boolean.TRUE.equals(res.get("ok"))) okCount++; else failCount++;
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("id", l.getId());
            d.put("ok", res.get("ok"));
            d.put("errCode", res.get("errCode"));
            d.put("errMsg", res.get("errMsg"));
            detail.add(d);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("retried", retried);
        out.put("ok", okCount);
        out.put("failed", failCount);
        out.put("detail", detail);
        return out;
    }

    private void applyRetryResult(IntegrationLog l, Map<String, Object> res, int newCount) {
        boolean ok = Boolean.TRUE.equals(res.get("ok"));
        boolean merged = Boolean.TRUE.equals(res.get("merged"));
        l.setRetryCount(newCount);
        l.setLastRetryAt(LocalDateTime.now());
        l.setResult(ok ? (merged ? "merged" : "success") : "fail");
        l.setErrCode(trunc(res.get("errCode") == null ? null : String.valueOf(res.get("errCode")), 32));
        l.setErrMsg(trunc(res.get("errMsg") == null ? null : String.valueOf(res.get("errMsg")), 300));
        logMapper.updateById(l);
    }

    /**
     * 按 channel 重新调钉钉接口，参数从 biz 反查当前最新业务数据（保证重试用的是最新内容）
     */
    private Map<String, Object> doRetry(IntegrationLog l) {
        String channel = l.getChannel() == null ? "" : l.getChannel();
        return switch (channel) {
            case "todo" -> retryTodo(l);
            case "calendar" -> retryCalendar(l);
            case "message" -> retryMessage(l);
            default -> fail("UNSUPPORTED", "该渠道暂不支持重试：" + channel);
        };
    }

    private Map<String, Object> retryTodo(IntegrationLog l) {
        Member m = findMemberByReceiver(l.getReceiver());
        if (m == null || m.getUnionid() == null || m.getUnionid().isBlank()) {
            return fail("NO_RECEIVER", "找不到接收人 / 缺少 unionId：" + l.getReceiver());
        }
        WorkItem w = l.getBizId() != null ? workItemMapper.selectById(l.getBizId()) : null;
        if (w == null) {
            return fail("NO_ITEM", "找不到工作项：" + l.getBizId());
        }
        String sourceId = l.getBizCode() != null && !l.getBizCode().isBlank()
            ? l.getBizCode() : "work_item_" + w.getId() + "_" + m.getId();
        String subject = (w.getCode() == null ? "" : w.getCode() + " ") + (w.getTitle() == null ? "" : w.getTitle());
        String desc = "重试推送；类型：" + w.getType() + "；优先级：" + w.getPriority();
        return pushService.pushTodo(m.getUnionid(), sourceId, subject, desc, null, "work_item", w.getId(), sourceId);
    }

    private Map<String, Object> retryCalendar(IntegrationLog l) {
        Member m = findMemberByReceiver(l.getReceiver());
        if (m == null || m.getUnionid() == null || m.getUnionid().isBlank()) {
            return fail("NO_RECEIVER", "找不到接收人 / 缺少 unionId：" + l.getReceiver());
        }
        Meeting mt = l.getBizId() != null ? meetingMapper.selectById(l.getBizId()) : null;
        if (mt == null) {
            return fail("NO_MEETING", "找不到会议：" + l.getBizId());
        }
        if (mt.getStartAt() == null || mt.getEndAt() == null) {
            return fail("NO_TIME", "会议缺少开始/结束时间");
        }
        String token = mt.getXClientToken() != null && !mt.getXClientToken().isBlank()
            ? mt.getXClientToken() : "meeting_" + mt.getId();
        String startIso = mt.getStartAt().format(ISO) + "+08:00";
        String endIso = mt.getEndAt().format(ISO) + "+08:00";
        // 按人取钉钉 eventId：主持人用 meeting.dingtalk_event_id，参与人用 meeting_attendee.dingtalk_event_id
        String eventId = null;
        if (m.getId() != null && m.getId().equals(mt.getHostId())) {
            eventId = mt.getDingtalkEventId();
        } else {
            List<MeetingAttendee> atts = meetingAttendeeMapper.selectList(new LambdaQueryWrapper<MeetingAttendee>()
                .eq(MeetingAttendee::getMeetingId, mt.getId())
                .eq(MeetingAttendee::getMemberId, m.getId()));
            if (!atts.isEmpty()) {
                eventId = atts.get(0).getDingtalkEventId();
            }
        }
        return pushService.writeCalendarEvent(m.getUnionid(), eventId, mt.getTitle(),
            "地点：" + (mt.getLocation() == null ? "—" : mt.getLocation()),
            startIso, endIso, token, "meeting", mt.getId(), mt.getCode());
    }

    private Map<String, Object> retryMessage(IntegrationLog l) {
        return pushService.sendWorkNotice(l.getReceiver(), "重试工作通知", "重试推送：" + l.getId());
    }

    /** receiver 可能是 unionId（pushService 写）也可能是姓名（notify 写） */
    private Member findMemberByReceiver(String receiver) {
        if (receiver == null || receiver.isBlank()) {
            return null;
        }
        List<Member> byUnion = memberMapper.selectList(new LambdaQueryWrapper<Member>()
            .eq(Member::getUnionid, receiver));
        if (!byUnion.isEmpty()) {
            return byUnion.get(0);
        }
        List<Member> byName = memberMapper.selectList(new LambdaQueryWrapper<Member>()
            .eq(Member::getName, receiver));
        return byName.isEmpty() ? null : byName.get(0);
    }

    private Map<String, Object> fail(String code, String msg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", false);
        m.put("errCode", code);
        m.put("errMsg", msg);
        return m;
    }

    private String trunc(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}