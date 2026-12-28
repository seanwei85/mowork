package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.*;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IReportService;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 报表 服务实现（§10 P10-1~P10-6）
 * <p>**只读口径**（P10-5）：任何模块没记录就标「未记录」，绝不补写、不编造。</p>
 */
@RequiredArgsConstructor
@Service
public class ReportServiceImpl implements IReportService {

    private final WorkItemMapper workItemMapper;
    private final WorkItemAssigneeMapper assigneeMapper;
    private final WorkRecordMapper recordMapper;
    private final LogEntryMapper logEntryMapper;
    private final ReportSummaryMapper summaryMapper;
    private final MeetingMapper meetingMapper;
    private final MeetingAttendeeMapper meetingAttendeeMapper;
    private final MemberMapper memberMapper;
    private final DcimAlarmMapper dcimAlarmMapper;

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String NO_RECORD = "未记录";

    // ==================== 日报 ====================

    @Override
    public Map<String, Object> daily(Long memberId, LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        List<WorkItem> all = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0));
        Map<Long, String> names = memberNames();
        List<WorkItem> mine = scoped(all, memberId);

        // 1 已完成待办：当天闭环（status=3 且 record 验收记录在当天）
        List<WorkItem> done = new ArrayList<>();
        for (WorkItem w : mine) {
            if (w.getStatus() != null && w.getStatus() == 3 && closedOn(w.getId(), d)) {
                done.add(w);
            }
        }
        // 2 今日到期：due_date = 当天 且 未闭环
        List<WorkItem> dueToday = mine.stream()
            .filter(w -> !closed(w) && w.getDueDate() != null && w.getDueDate().equals(d))
            .collect(Collectors.toList());
        // 3 逾期未完成：due_date < 当天 且 未闭环
        List<WorkItem> overdue = mine.stream()
            .filter(w -> !closed(w) && w.getDueDate() != null && w.getDueDate().isBefore(d))
            .collect(Collectors.toList());
        // 4 工作进展：当天 default 口径 = 当天日志条目（log_entry）
        List<LogEntry> logs = logEntryMapper.selectList(new LambdaQueryWrapper<LogEntry>()
            .eq(LogEntry::getLogDate, d));
        List<LogEntry> scopedLogs = memberId == null ? logs
            : logs.stream().filter(l -> memberId.equals(l.getOwnerId())).collect(Collectors.toList());
        // 5 日程：当天会议
        List<Map<String, Object>> meetings = meetingsOn(d);
        // 6 当日小结：report_summary 当天
        List<ReportSummary> sums = summariesOn(d, memberId);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("kind", "day");
        r.put("date", YMD.format(d));
        r.put("title", "日报 · " + YMD.format(d));
        r.put("generatedAt", TS.format(LocalDateTime.now()));
        r.put("memberId", memberId);
        r.put("done", rows(done, names, d));
        r.put("dueToday", rows(dueToday, names, d));
        r.put("overdue", rows(overdue, names, d));
        r.put("progress", logsOut(scopedLogs, names));
        r.put("meetings", meetings);
        r.put("summaries", sumOut(sums, names));
        // 只读口径（P10-5）：空模块必须显式「未记录」，不补写
        r.put("empty", emptyFlags(done, dueToday, overdue, scopedLogs, meetings, sums));
        return r;
    }

    // ==================== 周报 ====================

    @Override
    public Map<String, Object> weekly(Long memberId, LocalDate date) {
        LocalDate base = date == null ? LocalDate.now() : date;
        LocalDate monday = base.minusDays(base.getDayOfWeek().getValue() - 1L);
        LocalDate sunday = monday.plusDays(6);

        List<WorkItem> all = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0));
        Map<Long, String> names = memberNames();
        List<WorkItem> mine = scoped(all, memberId);

        List<WorkItem> done = mine.stream()
            .filter(w -> w.getStatus() != null && w.getStatus() == 3
                && closedBetween(w.getId(), monday, sunday))
            .collect(Collectors.toList());
        // 本周到期 / 本周逾期（截止日落在本周）
        List<WorkItem> dueThisWeek = mine.stream()
            .filter(w -> w.getDueDate() != null && !w.getDueDate().isBefore(monday) && !w.getDueDate().isAfter(sunday))
            .collect(Collectors.toList());
        List<WorkItem> overdue = mine.stream()
            .filter(w -> !closed(w) && w.getDueDate() != null && w.getDueDate().isBefore(sunday))
            .collect(Collectors.toList());

        List<LogEntry> logs = logEntryMapper.selectList(new LambdaQueryWrapper<LogEntry>()
            .ge(LogEntry::getLogDate, monday).le(LogEntry::getLogDate, sunday));
        if (memberId != null) {
            logs = logs.stream().filter(l -> memberId.equals(l.getOwnerId())).collect(Collectors.toList());
        }
        List<ReportSummary> sums = summaryMapper.selectList(new LambdaQueryWrapper<ReportSummary>()
            .ge(ReportSummary::getSummaryDate, monday).le(ReportSummary::getSummaryDate, sunday));
        if (memberId != null) {
            sums = sums.stream().filter(s -> memberId.equals(s.getOwnerId())).collect(Collectors.toList());
        }
        // 本周日程
        List<Map<String, Object>> meetings = new ArrayList<>();
        for (LocalDate x = monday; !x.isAfter(sunday); x = x.plusDays(1)) {
            meetings.addAll(meetingsOn(x));
        }

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("kind", "week");
        r.put("date", YMD.format(base));
        r.put("rangeStart", YMD.format(monday));
        r.put("rangeEnd", YMD.format(sunday));
        r.put("title", "周报 · " + YMD.format(monday) + " ~ " + YMD.format(sunday));
        r.put("generatedAt", TS.format(LocalDateTime.now()));
        r.put("memberId", memberId);
        r.put("done", rows(done, names, base));
        r.put("dueThisWeek", rows(dueThisWeek, names, base));
        r.put("overdue", rows(overdue, names, base));
        r.put("progress", logsOut(logs, names));
        r.put("meetings", meetings);
        r.put("summaries", sumOut(sums, names));
        r.put("empty", emptyFlags(done, dueThisWeek, overdue, logs, meetings, sums));
        return r;
    }

    // ==================== 月报 ====================

    @Override
    public Map<String, Object> monthly(Long memberId, LocalDate date) {
        LocalDate base = date == null ? LocalDate.now() : date;
        LocalDate first = base.withDayOfMonth(1);
        LocalDate last = first.plusMonths(1).minusDays(1);

        List<WorkItem> all = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0));
        Map<Long, String> names = memberNames();
        List<WorkItem> mine = scoped(all, memberId);

        List<WorkItem> done = mine.stream()
            .filter(w -> w.getStatus() != null && w.getStatus() == 3
                && closedBetween(w.getId(), first, last))
            .collect(Collectors.toList());
        List<WorkItem> dueThisMonth = mine.stream()
            .filter(w -> w.getDueDate() != null && !w.getDueDate().isBefore(first) && !w.getDueDate().isAfter(last))
            .collect(Collectors.toList());
        List<WorkItem> overdue = mine.stream()
            .filter(w -> !closed(w) && w.getDueDate() != null && w.getDueDate().isBefore(last))
            .collect(Collectors.toList());

        List<LogEntry> logs = logEntryMapper.selectList(new LambdaQueryWrapper<LogEntry>()
            .ge(LogEntry::getLogDate, first).le(LogEntry::getLogDate, last));
        if (memberId != null) {
            logs = logs.stream().filter(l -> memberId.equals(l.getOwnerId())).collect(Collectors.toList());
        }
        List<ReportSummary> sums = summaryMapper.selectList(new LambdaQueryWrapper<ReportSummary>()
            .ge(ReportSummary::getSummaryDate, first).le(ReportSummary::getSummaryDate, last));
        if (memberId != null) {
            sums = sums.stream().filter(s -> memberId.equals(s.getOwnerId())).collect(Collectors.toList());
        }

        // 月度节奏：按天统计新增/完成/日志条数
        Map<LocalDate, Integer> doneByDay = new TreeMap<>();
        Map<LocalDate, Integer> logByDay = new TreeMap<>();
        for (LogEntry l : logs) {
            if (l.getLogDate() != null) {
                logByDay.merge(l.getLogDate(), 1, Integer::sum);
            }
        }
        for (WorkItem w : done) {
            LocalDate cd = closedDate(w.getId());
            if (cd != null) {
                doneByDay.merge(cd, 1, Integer::sum);
            }
        }
        List<Map<String, Object>> rhythm = new ArrayList<>();
        for (LocalDate x = first; !x.isAfter(last); x = x.plusDays(1)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", YMD.format(x));
            row.put("done", doneByDay.getOrDefault(x, 0));
            row.put("logs", logByDay.getOrDefault(x, 0));
            rhythm.add(row);
        }

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("kind", "month");
        r.put("date", YMD.format(base));
        r.put("rangeStart", YMD.format(first));
        r.put("rangeEnd", YMD.format(last));
        r.put("title", "月报 · " + base.getYear() + "-" + String.format("%02d", base.getMonthValue()));
        r.put("generatedAt", TS.format(LocalDateTime.now()));
        r.put("memberId", memberId);
        r.put("done", rows(done, names, base));
        r.put("dueThisMonth", rows(dueThisMonth, names, base));
        r.put("overdue", rows(overdue, names, base));
        r.put("progress", logsOut(logs, names));
        r.put("summaries", sumOut(sums, names));
        r.put("rhythm", rhythm);
        r.put("empty", emptyFlags(done, dueThisMonth, overdue, logs, List.of(), sums));
        return r;
    }

    // ==================== 纯文本（P10-6） ====================

    @Override
    public String plainText(String kind, Long memberId, LocalDate date) {
        String k = kind == null ? "day" : kind.trim();
        Map<String, Object> r = switch (k) {
            case "week" -> weekly(memberId, date);
            case "month" -> monthly(memberId, date);
            default -> daily(memberId, date);
        };
        StringBuilder sb = new StringBuilder();
        sb.append(r.get("title")).append("\n");
        sb.append("生成时间：").append(r.get("generatedAt")).append("\n\n");

        appendRows(sb, "【已完成】", r.get("done"));
        appendRows(sb, "【今日到期】", r.get("dueToday") != null ? r.get("dueToday") : r.get("dueThisWeek") != null ? r.get("dueThisWeek") : r.get("dueThisMonth"));
        appendRows(sb, "【逾期未完成】", r.get("overdue"));
        appendLogs(sb, (List<Map<String, Object>>) r.get("progress"));
        appendMeetings(sb, (List<Map<String, Object>>) r.get("meetings"));
        appendSummaries(sb, (List<Map<String, Object>>) r.get("summaries"));
        return sb.toString();
    }

    private void appendRows(StringBuilder sb, String head, Object o) {
        List<Map<String, Object>> list = (List<Map<String, Object>>) o;
        sb.append(head).append("\n");
        if (list == null || list.isEmpty()) {
            sb.append(NO_RECORD).append("\n\n");
            return;
        }
        for (Map<String, Object> m : list) {
            sb.append("- ").append(m.get("title"));
            if (m.get("code") != null) {
                sb.append("（").append(m.get("code")).append("）");
            }
            if (m.get("assigneeName") != null) {
                sb.append(" · ").append(m.get("assigneeName"));
            }
            if (m.get("dueDate") != null) {
                sb.append(" · 截止 ").append(m.get("dueDate"));
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private void appendLogs(StringBuilder sb, List<Map<String, Object>> logs) {
        sb.append("【工作进展】\n");
        if (logs == null || logs.isEmpty()) {
            sb.append(NO_RECORD).append("\n\n");
            return;
        }
        for (Map<String, Object> m : logs) {
            sb.append("- ").append(m.get("logDate")).append(" ").append(m.get("title"));
            if (m.get("content") != null && !String.valueOf(m.get("content")).isBlank()) {
                sb.append("：").append(m.get("content"));
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private void appendMeetings(StringBuilder sb, List<Map<String, Object>> meetings) {
        sb.append("【日程】\n");
        if (meetings == null || meetings.isEmpty()) {
            sb.append(NO_RECORD).append("\n\n");
            return;
        }
        for (Map<String, Object> m : meetings) {
            sb.append("- ").append(m.get("startAt")).append(" ").append(m.get("title"));
            if (m.get("location") != null) {
                sb.append(" @").append(m.get("location"));
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private void appendSummaries(StringBuilder sb, List<Map<String, Object>> sums) {
        sb.append("【小结】\n");
        if (sums == null || sums.isEmpty()) {
            sb.append(NO_RECORD).append("\n\n");
            return;
        }
        for (Map<String, Object> m : sums) {
            sb.append("- ").append(m.get("title")).append("\n");
        }
    }

    // ==================== 工具 ====================

    private static boolean closed(WorkItem w) {
        return w.getStatus() != null && w.getStatus() == 3;
    }

    private List<WorkItem> scoped(List<WorkItem> all, Long memberId) {
        if (memberId == null) {
            return all;
        }
        // 我负责的事（assignee）或我参与的（assignee 子表）或我派发的（createdBy）
        Set<Long> involved = assigneeMapper.selectList(new LambdaQueryWrapper<WorkItemAssignee>()
                .eq(WorkItemAssignee::getAssigneeId, memberId))
            .stream().map(WorkItemAssignee::getWorkItemId).collect(Collectors.toSet());
        return all.stream()
            .filter(w -> memberId.equals(w.getAssigneeId()) || memberId.equals(w.getCreatedBy()) || involved.contains(w.getId()))
            .collect(Collectors.toList());
    }

    private boolean closedOn(Long workItemId, LocalDate d) {
        List<WorkRecord> rs = recordMapper.selectList(new LambdaQueryWrapper<WorkRecord>()
            .eq(WorkRecord::getWorkItemId, workItemId)
            .eq(WorkRecord::getType, 4));
        return rs.stream().anyMatch(r -> r.getCreatedAt() != null && r.getCreatedAt().toLocalDate().equals(d));
    }

    private boolean closedBetween(Long workItemId, LocalDate from, LocalDate to) {
        List<WorkRecord> rs = recordMapper.selectList(new LambdaQueryWrapper<WorkRecord>()
            .eq(WorkRecord::getWorkItemId, workItemId)
            .eq(WorkRecord::getType, 4));
        return rs.stream().anyMatch(r -> r.getCreatedAt() != null
            && !r.getCreatedAt().toLocalDate().isBefore(from) && !r.getCreatedAt().toLocalDate().isAfter(to));
    }

    /** 获取闭环日期（验收记录 date） */
    private LocalDate closedDate(Long workItemId) {
        List<WorkRecord> rs = recordMapper.selectList(new LambdaQueryWrapper<WorkRecord>()
            .eq(WorkRecord::getWorkItemId, workItemId)
            .eq(WorkRecord::getType, 4)
            .orderByDesc(WorkRecord::getCreatedAt));
        return rs.isEmpty() || rs.get(0).getCreatedAt() == null ? null : rs.get(0).getCreatedAt().toLocalDate();
    }

    private List<Map<String, Object>> meetingsOn(LocalDate d) {
        List<Meeting> ms = meetingMapper.selectList(new LambdaQueryWrapper<Meeting>()
            .ge(Meeting::getStartAt, d.atStartOfDay())
            .lt(Meeting::getStartAt, d.plusDays(1).atStartOfDay())
            .orderByAsc(Meeting::getStartAt));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Meeting m : ms) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", m.getId());
            row.put("code", m.getCode());
            row.put("title", m.getTitle());
            row.put("startAt", m.getStartAt() == null ? null : TS.format(m.getStartAt()));
            row.put("endAt", m.getEndAt() == null ? null : TS.format(m.getEndAt()));
            row.put("location", m.getLocation());
            out.add(row);
        }
        return out;
    }

    private List<ReportSummary> summariesOn(LocalDate d, Long memberId) {
        List<ReportSummary> list = summaryMapper.selectList(new LambdaQueryWrapper<ReportSummary>()
            .eq(ReportSummary::getSummaryDate, d));
        if (memberId != null) {
            list = list.stream().filter(s -> memberId.equals(s.getOwnerId())).collect(Collectors.toList());
        }
        return list;
    }

    private Map<Long, String> memberNames() {
        return memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
    }

    private List<Map<String, Object>> rows(List<WorkItem> list, Map<Long, String> names, LocalDate base) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (WorkItem w : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", w.getId());
            m.put("code", w.getCode());
            m.put("title", w.getTitle());
            m.put("type", w.getType());
            m.put("priority", w.getPriority());
            m.put("status", w.getStatus());
            m.put("statusName", w.getStatus() == null ? null : w.getStatus() == 1 ? "在办" : w.getStatus() == 2 ? "待验收" : "已闭环");
            m.put("assigneeId", w.getAssigneeId());
            m.put("assigneeName", names.get(w.getAssigneeId()));
            m.put("dueDate", w.getDueDate() == null ? null : YMD.format(w.getDueDate()));
            m.put("overdue", !closed(w) && w.getDueDate() != null && w.getDueDate().isBefore(base));
            out.add(m);
        }
        return out;
    }

    private List<Map<String, Object>> logsOut(List<LogEntry> logs, Map<Long, String> names) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (LogEntry l : logs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("logDate", l.getLogDate() == null ? null : YMD.format(l.getLogDate()));
            m.put("title", l.getTitle());
            m.put("content", l.getContent());
            m.put("source", l.getSource());
            m.put("workItemId", l.getWorkItemId());
            m.put("ownerName", names.get(l.getOwnerId()));
            out.add(m);
        }
        // 日期升序
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("logDate"))));
        return out;
    }

    private List<Map<String, Object>> sumOut(List<ReportSummary> list, Map<Long, String> names) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ReportSummary s : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("title", s.getTitle());
            m.put("major", s.getMajor());
            m.put("summaryDate", s.getSummaryDate() == null ? null : YMD.format(s.getSummaryDate()));
            m.put("type", s.getType());
            m.put("content", s.getContent());
            m.put("gain", s.getGain());
            m.put("ownerName", names.get(s.getOwnerId()));
            out.add(m);
        }
        return out;
    }

    /** 只读口径（P10-5）：六块是否「未记录」 */
    private Map<String, Boolean> emptyFlags(List<WorkItem> done, List<WorkItem> due, List<WorkItem> overdue,
                                            List<LogEntry> logs, List<Map<String, Object>> meetings,
                                            List<ReportSummary> sums) {
        Map<String, Boolean> m = new LinkedHashMap<>();
        m.put("done", done.isEmpty());
        m.put("due", due.isEmpty());
        m.put("overdue", overdue.isEmpty());
        m.put("progress", logs.isEmpty());
        m.put("meetings", meetings == null || meetings.isEmpty());
        m.put("summaries", sums.isEmpty());
        return m;
    }
}