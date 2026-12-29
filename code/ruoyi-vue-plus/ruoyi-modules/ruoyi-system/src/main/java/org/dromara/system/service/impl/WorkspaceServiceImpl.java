package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.system.domain.*;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IBroadcastService;
import org.dromara.system.service.IWorkspaceService;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 工作台 服务实现（§5 今日总览）
 */
@RequiredArgsConstructor
@Service
public class WorkspaceServiceImpl implements IWorkspaceService {

    private final WorkItemMapper workItemMapper;
    private final WorkItemAssigneeMapper assigneeMapper;
    private final WorkRecordMapper recordMapper;
    private final LogEntryMapper logEntryMapper;
    private final MemberMapper memberMapper;
    private final SiteMapper siteMapper;
    private final DeviceMapper deviceMapper;
    private final ProjectMapper projectMapper;
    private final DcimAlarmMapper dcimAlarmMapper;
    private final MeetingMapper meetingMapper;
    private final IBroadcastService broadcastService;
    private final org.dromara.system.service.ISysConfigService configService;

    private static final String[] WEEKDAYS = {"星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"};
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // ==================== 总览 ====================

    @Override
    public Map<String, Object> overview(Long memberId) {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();

        List<WorkItem> all = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0));
        List<LogEntry> logs = logEntryMapper.selectList(new LambdaQueryWrapper<LogEntry>()
            .eq(LogEntry::getOwnerId, memberId));
        List<Map<String, Object>> broadcasts = broadcastService.active(memberId).stream().map(b -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", b.getId());
            m.put("title", b.getTitle());
            m.put("content", b.getContent());
            m.put("pinned", b.getPinned());
            m.put("startAt", b.getStartAt());
            m.put("endAt", b.getEndAt());
            return m;
        }).collect(Collectors.toList());

        Map<Long, String> memberNames = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));

        // ---- 四 KPI ----
        // 今日待办 = 未闭环 且 due_date = 今天
        List<WorkItem> todayDue = all.stream()
            .filter(w -> !closed(w) && w.getDueDate() != null && w.getDueDate().equals(today))
            .collect(Collectors.toList());
        // 未完成待办 = 未闭环
        List<WorkItem> open = all.stream().filter(w -> !closed(w)).collect(Collectors.toList());
        // 本周进展 = 本周一~周日 区间内 日志条数（含自动+手动）
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1L);
        LocalDate sunday = monday.plusDays(6);
        long weekLogs = logs.stream().filter(l -> l.getLogDate() != null
            && !l.getLogDate().isBefore(monday) && !l.getLogDate().isAfter(sunday)).count();
        // 今日日程 = 当天有会议的条数（meeting 表，start_at 在今天）
        List<Meeting> meetings = meetingMapper.selectList(new LambdaQueryWrapper<Meeting>()
            .orderByAsc(Meeting::getStartAt));
        long todayMeetings = meetings.stream()
            .filter(m -> m.getStartAt() != null && m.getStartAt().toLocalDate().equals(today)).count();

        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("todayDue", todayDue.size());
        kpis.put("openCount", open.size());
        kpis.put("weekProgress", weekLogs);
        kpis.put("todayMeeting", todayMeetings);

        // ---- 今天要做（到期 + 逾期优先，未闭环，按 due_date 升序） ----
        List<WorkItem> todayList = open.stream()
            .sorted(Comparator.comparing((WorkItem w) -> w.getDueDate() == null ? LocalDate.MAX : w.getDueDate())
                .thenComparing(w -> w.getPriority() == null ? 9 : w.getPriority())
                .thenComparing(WorkItem::getId))
            .limit(10)
            .collect(Collectors.toList());
        List<Map<String, Object>> todayRows = new ArrayList<>();
        for (WorkItem w : todayList) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", w.getId());
            m.put("code", w.getCode());
            m.put("title", w.getTitle());
            m.put("type", w.getType());
            m.put("priority", w.getPriority());
            m.put("status", w.getStatus());
            m.put("assigneeId", w.getAssigneeId());
            m.put("assigneeName", memberNames.get(w.getAssigneeId()));
            m.put("dueDate", w.getDueDate() == null ? null : w.getDueDate().toString());
            m.put("overdue", w.getDueDate() != null && w.getDueDate().isBefore(today));
            m.put("isMine", memberId != null && memberId.equals(w.getAssigneeId()));
            todayRows.add(m);
        }

        // ---- 未闭环总览（未闭环总数，其中逾期数） ----
        Map<String, Object> openOverview = new LinkedHashMap<>();
        openOverview.put("total", open.size());
        openOverview.put("overdue", open.stream()
            .filter(w -> w.getDueDate() != null && w.getDueDate().isBefore(today)).count());
        openOverview.put("stalled", open.stream()
            .filter(w -> w.getUpdatedAt() != null && w.getUpdatedAt().isBefore(now.minusDays(7))).count());

        // ---- 提前提醒条（15 分钟内开始的日程 + 今天到期事项） ----
        List<Map<String, Object>> reminders = new ArrayList<>();
        LocalDateTime nowPlus15 = now.plusMinutes(15);
        for (Meeting mt : meetings) {
            if (mt.getStartAt() == null) {
                continue;
            }
            if (!mt.getStartAt().isBefore(now) && !mt.getStartAt().isAfter(nowPlus15)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("kind", "meeting");
                m.put("id", mt.getId());
                m.put("title", mt.getTitle());
                m.put("startAt", TS.format(mt.getStartAt()));
                m.put("endAt", mt.getEndAt() == null ? null : TS.format(mt.getEndAt()));
                m.put("location", mt.getLocation());
                m.put("minutesLeft", Math.max(0, Duration.between(now, mt.getStartAt()).toMinutes()));
                reminders.add(m);
            }
        }
        for (WorkItem w : open) {
            if (w.getDueDate() != null && w.getDueDate().equals(today)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("kind", "due");
                m.put("id", w.getId());
                m.put("code", w.getCode());
                m.put("title", w.getTitle());
                m.put("dueDate", w.getDueDate().toString());
                m.put("minutesLeft", (int) Duration.between(now, LocalDateTime.of(w.getDueDate(), LocalTime.of(23, 59)))
                    .toMinutes());
                m.put("overdue", false);
                reminders.add(m);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("serverNow", TS.format(now));
        out.put("date", today.toString());
        out.put("weekday", WEEKDAYS[today.getDayOfWeek().getValue() - 1]);
        out.put("kpis", kpis);
        out.put("todayList", todayRows);
        out.put("openOverview", openOverview);
        out.put("reminders", reminders);
        out.put("broadcasts", broadcasts);
        out.put("alarmCard", alarmCard());
        out.put("memberId", memberId);
        out.put("memberName", memberId == null ? null : memberNames.get(memberId));
        return out;
    }

    // ==================== DCIM 告警卡 ====================

    /**
     * DCIM 是否已接入（Phase 7 口径）：开关 mowork.dcim.enabled=true 且镜像表有数据才算接入。
     * 注意：selectConfigByKey 带 @Cacheable(sys_config)，外部改库后需清缓存（CacheUtils.evict）
     */
    private boolean dcimConnected() {
        boolean enabled = false;
        try {
            enabled = "true".equalsIgnoreCase(configService.selectConfigByKey("mowork.dcim.enabled"));
        } catch (Exception e) {
            enabled = false;
        }
        if (!enabled) {
            return false;
        }
        try {
            return dcimAlarmMapper.selectCount(null) > 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    @Override
    public Map<String, Object> alarmCard() {
        List<DcimAlarm> alarms = dcimAlarmMapper.selectList(new LambdaQueryWrapper<DcimAlarm>()
            .orderByAsc(DcimAlarm::getAlarmTime).orderByAsc(DcimAlarm::getId));
        boolean connected = dcimConnected();
        // 未闭环 = status 1 待处理 / 2 已转工单 / 3 已合并（4 已恢复算闭环）
        List<DcimAlarm> openAlarms = alarms.stream()
            .filter(a -> a.getStatus() == null || a.getStatus() != 4)
            .collect(Collectors.toList());
        int minSeverity = 9;
        for (DcimAlarm a : openAlarms) {
            int s = a.getSeverity() == null ? 9 : a.getSeverity();
            if (s < minSeverity) {
                minSeverity = s;
            }
        }
        Map<String, Object> card = new LinkedHashMap<>();
        // Phase 7 占位口径（P5-6）：未接入时工作台显示「DCIM 未接入」，不算条数/级别
        card.put("connected", connected);
        card.put("hint", connected ? null : "DCIM 未接入（Phase 8 接入 DCIM 北向 API 后显示真实告警）");
        card.put("openCount", openAlarms.size());
        card.put("totalCount", alarms.size());
        card.put("urgentCount", openAlarms.stream().filter(a -> a.getSeverity() != null && a.getSeverity() == 1).count());
        card.put("highestLevel", minSeverity == 9 ? null : minSeverity);
        card.put("highestLevelName", minSeverity == 9 ? "无" : (minSeverity == 1 ? "紧急" : minSeverity == 2 ? "重要" : "提示"));
        Map<Long, String> siteNames = siteMapper.selectList(null).stream()
            .collect(Collectors.toMap(Site::getId, s -> s.getName() == null ? "" : s.getName(), (a2, b) -> a2));
        Map<Long, String> deviceNames = deviceMapper.selectList(null).stream()
            .collect(Collectors.toMap(Device::getId, d -> d.getName() == null ? "" : d.getName(), (a2, b) -> a2));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DcimAlarm a : openAlarms.stream().limit(3).collect(Collectors.toList())) {
            rows.add(alarmRow(a, siteNames, deviceNames));
        }
        card.put("items", rows);
        return card;
    }

    @Override
    public List<Map<String, Object>> alarmList() {
        List<DcimAlarm> alarms = dcimAlarmMapper.selectList(new LambdaQueryWrapper<DcimAlarm>()
            .orderByAsc(DcimAlarm::getAlarmTime).orderByAsc(DcimAlarm::getId));
        Map<Long, String> siteNames = siteMapper.selectList(null).stream()
            .collect(Collectors.toMap(Site::getId, s -> s.getName() == null ? "" : s.getName(), (a, b) -> a));
        Map<Long, String> deviceNames = deviceMapper.selectList(null).stream()
            .collect(Collectors.toMap(Device::getId, d -> d.getName() == null ? "" : d.getName(), (a, b) -> a));
        List<Map<String, Object>> out = new ArrayList<>();
        for (DcimAlarm a : alarms) {
            out.add(alarmRow(a, siteNames, deviceNames));
        }
        return out;
    }

    private Map<String, Object> alarmRow(DcimAlarm a, Map<Long, String> siteNames, Map<Long, String> deviceNames) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("alarmCode", a.getAlarmCode());
        m.put("severity", a.getSeverity());
        m.put("levelName", a.getLevelName() == null
            ? (a.getSeverity() == null ? null : a.getSeverity() == 1 ? "紧急" : a.getSeverity() == 2 ? "重要" : "提示")
            : a.getLevelName());
        m.put("title", a.getTitle());
        m.put("metric", a.getMetric());
        m.put("siteId", a.getSiteId());
        m.put("siteName", siteNames.get(a.getSiteId()));
        m.put("deviceId", a.getDeviceId());
        m.put("deviceName", deviceNames.get(a.getDeviceId()));
        m.put("alarmTime", a.getAlarmTime() == null ? null : TS.format(a.getAlarmTime()));
        m.put("status", a.getStatus());
        m.put("woId", a.getWoId());
        return m;
    }

    // ==================== 详情抽屉：关联链路 + 时间线 ====================

    @Override
    public Map<String, Object> itemDetail(Long workItemId) {
        WorkItem w = workItemMapper.selectById(workItemId);
        if (w == null || (w.getDeleted() != null && w.getDeleted() == 1)) {
            return null;
        }
        Map<Long, String> memberNames = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));

        Map<String, Object> base = new LinkedHashMap<>();
        base.put("id", w.getId());
        base.put("code", w.getCode());
        base.put("title", w.getTitle());
        base.put("type", w.getType());
        base.put("priority", w.getPriority());
        base.put("status", w.getStatus());
        base.put("assigneeId", w.getAssigneeId());
        base.put("assigneeName", memberNames.get(w.getAssigneeId()));
        base.put("createdBy", w.getCreatedBy());
        base.put("createdByName", memberNames.get(w.getCreatedBy()));
        base.put("dueDate", w.getDueDate() == null ? null : w.getDueDate().toString());
        base.put("source", w.getSource());
        base.put("srcRef", w.getSrcRef());
        base.put("isRepeat", w.getIsRepeat());
        base.put("createdAt", w.getCreatedAt() == null ? null : TS.format(w.getCreatedAt()));
        base.put("updatedAt", w.getUpdatedAt() == null ? null : TS.format(w.getUpdatedAt()));

        // 关联链路：机房 → 设备 → 项目 → 事项
        Site site = w.getSiteId() == null ? null : siteMapper.selectById(w.getSiteId());
        Device device = w.getDeviceId() == null ? null : deviceMapper.selectById(w.getDeviceId());
        Project project = w.getProjectId() == null ? null : projectMapper.selectById(w.getProjectId());
        Map<String, Object> chain = new LinkedHashMap<>();
        chain.put("siteId", w.getSiteId());
        chain.put("siteName", site == null ? null : site.getName());
        chain.put("building", site == null ? null : site.getBuilding());
        chain.put("floor", site == null ? null : site.getFloor());
        chain.put("deviceId", w.getDeviceId());
        chain.put("deviceName", device == null ? null : device.getName());
        chain.put("deviceType", device == null ? null : device.getType());
        chain.put("deviceModel", device == null ? null : device.getModel());
        chain.put("projectId", w.getProjectId());
        chain.put("projectName", project == null ? null : project.getName());
        chain.put("projectProgress", project == null ? null : project.getProgress());
        chain.put("workItemId", w.getId());
        chain.put("workItemCode", w.getCode());
        chain.put("workItemTitle", w.getTitle());

        // 时间线（处理记录，只追加）
        List<Map<String, Object>> timeline = recordMapper.selectList(new LambdaQueryWrapper<WorkRecord>()
                .eq(WorkRecord::getWorkItemId, w.getId())
                .orderByAsc(WorkRecord::getCreatedAt).orderByAsc(WorkRecord::getId))
            .stream().map(r -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", r.getId());
                m.put("type", r.getType());
                m.put("act", r.getAct());
                m.put("note", r.getNote());
                m.put("operatorId", r.getOperatorId());
                m.put("operatorName", r.getOperatorName());
                m.put("createdAt", r.getCreatedAt() == null ? null : TS.format(r.getCreatedAt()));
                return m;
            }).collect(Collectors.toList());

        // 参与人进度
        List<WorkItemAssignee> wa = assigneeMapper.selectList(new LambdaQueryWrapper<WorkItemAssignee>()
            .eq(WorkItemAssignee::getWorkItemId, w.getId()).orderByAsc(WorkItemAssignee::getId));
        Map<String, Object> progress = new LinkedHashMap<>();
        progress.put("total", wa.size());
        progress.put("done", (int) wa.stream().filter(x -> x.getStatus() != null && x.getStatus() == 3).count());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("base", base);
        out.put("chain", chain);
        out.put("timeline", timeline);
        out.put("progress", progress);
        out.put("assignees", wa.stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("assigneeId", a.getAssigneeId());
            m.put("assigneeName", memberNames.get(a.getAssigneeId()));
            m.put("subtaskDesc", a.getSubtaskDesc());
            m.put("status", a.getStatus());
            m.put("finishedAt", a.getFinishedAt());
            m.put("finishNote", a.getFinishNote());
            return m;
        }).collect(Collectors.toList()));
        return out;
    }

    private boolean closed(WorkItem w) {
        return w.getStatus() != null && w.getStatus() == 3;
    }
}