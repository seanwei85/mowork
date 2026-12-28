package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.WorkItem;
import org.dromara.system.mapper.MemberMapper;
import org.dromara.system.mapper.WorkItemMapper;
import org.dromara.system.service.IDashboardService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 中心看板 服务实现（五项 KPI + 需关注）
 */
@RequiredArgsConstructor
@Service
public class DashboardServiceImpl implements IDashboardService {

    private final WorkItemMapper workItemMapper;
    private final MemberMapper memberMapper;

    private static final int STALL_DAYS = 7;

    @Override
    public Map<String, Object> kpi() {
        List<WorkItem> all = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0));
        LocalDate today = LocalDate.now();
        LocalDateTime stallLine = LocalDateTime.now().minusDays(STALL_DAYS);
        long total = all.size();
        long inProgress = all.stream().filter(w -> w.getStatus() != null && (w.getStatus() == 1 || w.getStatus() == 2)).count();
        long done = all.stream().filter(w -> w.getStatus() != null && w.getStatus() == 3).count();
        long overdue = all.stream().filter(w -> (w.getStatus() == null || w.getStatus() != 3)
            && w.getDueDate() != null && w.getDueDate().isBefore(today)).count();
        long stalled = all.stream().filter(w -> (w.getStatus() == null || w.getStatus() != 3)
            && w.getUpdatedAt() != null && w.getUpdatedAt().isBefore(stallLine)).count();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", total);
        out.put("inProgress", inProgress);
        out.put("done", done);
        out.put("overdue", overdue);
        out.put("stalled", stalled);
        return out;
    }

    @Override
    public List<Map<String, Object>> attention() {
        List<WorkItem> all = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0).ne(WorkItem::getStatus, 3));
        LocalDate today = LocalDate.now();
        LocalDateTime stallLine = LocalDateTime.now().minusDays(STALL_DAYS);
        Map<Long, String> names = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
        List<Map<String, Object>> out = new ArrayList<>();
        for (WorkItem w : all) {
            boolean overdue = w.getDueDate() != null && w.getDueDate().isBefore(today);
            boolean stalled = w.getUpdatedAt() != null && w.getUpdatedAt().isBefore(stallLine);
            if (!overdue && !stalled) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", w.getId());
            m.put("code", w.getCode());
            m.put("title", w.getTitle());
            m.put("type", w.getType());
            m.put("status", w.getStatus());
            m.put("assigneeName", names.get(w.getAssigneeId()));
            m.put("dueDate", w.getDueDate());
            m.put("overdue", overdue);
            m.put("stalled", stalled);
            m.put("reason", overdue && stalled ? "逾期且停滞" : overdue ? "逾期" : "停滞 7 天+");
            out.add(m);
        }
        return out;
    }

    @Override
    public Map<String, Object> statusDistribution() {
        List<WorkItem> all = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("1", all.stream().filter(w -> w.getStatus() != null && w.getStatus() == 1).count());
        out.put("2", all.stream().filter(w -> w.getStatus() != null && w.getStatus() == 2).count());
        out.put("3", all.stream().filter(w -> w.getStatus() != null && w.getStatus() == 3).count());
        return out;
    }
}