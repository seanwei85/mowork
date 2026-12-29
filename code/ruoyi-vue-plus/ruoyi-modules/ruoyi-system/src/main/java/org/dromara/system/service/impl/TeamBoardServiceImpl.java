package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.system.domain.SysDept;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.WorkItem;
import org.dromara.system.mapper.SysDeptMapper;
import org.dromara.system.mapper.MemberMapper;
import org.dromara.system.mapper.WorkItemMapper;
import org.dromara.system.service.ITeamBoardService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 团队看板 服务实现（组织树 / 业务树 双口径）
 * <p>
 * 口径（《数据库设计.md》§14）：
 * 组织树 = 我是某个 dept 的 leader（leader_id = me）→ 该 dept 子树（path LIKE 前缀）下所有成员；
 * 业务树 = 我派的单（work_item.created_by = me）。
 */
@RequiredArgsConstructor
@Service
public class TeamBoardServiceImpl implements ITeamBoardService {

    private final WorkItemMapper workItemMapper;
    private final MemberMapper memberMapper;
    private final SysDeptMapper sysDeptMapper;

    private static final int STALL_DAYS = 7;

    /** Phase 10 A3：组织树改走若依 sys_dept（leader = sys_dept.leader，status '0'=正常，ancestors='0,..,id'） */
    @Override
    public boolean isLeader(Long me) {
        if (me == null) {
            return false;
        }
        Long c = sysDeptMapper.selectCount(new LambdaQueryWrapper<SysDept>()
            .eq(SysDept::getLeader, me).eq(SysDept::getDelFlag, "0"));
        return c != null && c > 0;
    }

    /** 组织树：我作为 leader 的部门子树下所有成员 id */
    private List<Long> orgMemberIds(Long me) {
        if (me == null) {
            return List.of();
        }
        List<SysDept> myDepts = sysDeptMapper.selectList(new LambdaQueryWrapper<SysDept>()
            .eq(SysDept::getLeader, me).eq(SysDept::getStatus, "0").eq(SysDept::getDelFlag, "0"));
        if (myDepts.isEmpty()) {
            return List.of();
        }
        Set<Long> deptIds = new LinkedHashSet<>();
        for (SysDept d : myDepts) {
            // 子树 = ancestors 以 self.ancestors 为前缀（ancestors 形如 "0,d1" 已含自身），或自身
            String prefix = d.getAncestors() == null ? "0" : d.getAncestors();
            List<SysDept> sub = sysDeptMapper.selectList(new LambdaQueryWrapper<SysDept>()
                .eq(SysDept::getDelFlag, "0")
                .and(w -> w.eq(SysDept::getDeptId, d.getDeptId()).or().likeRight(SysDept::getAncestors, prefix)));
            sub.forEach(x -> deptIds.add(x.getDeptId()));
        }
        if (deptIds.isEmpty()) {
            return List.of();
        }
        List<Member> ms = memberMapper.selectList(new LambdaQueryWrapper<Member>()
            .in(Member::getDeptId, deptIds));
        return ms.stream().map(Member::getId).collect(Collectors.toList());
    }

    /** 业务树：我派的单涉及的责任人 id */
    private List<Long> bizMemberIds(Long me) {
        if (me == null) {
            return List.of();
        }
        List<WorkItem> items = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
            .eq(WorkItem::getDeleted, 0).eq(WorkItem::getCreatedBy, me));
        return items.stream().map(WorkItem::getAssigneeId).filter(Objects::nonNull).distinct()
            .collect(Collectors.toList());
    }

    /** 取口径下的事项集合（未闭环 + 全部） */
    private List<WorkItem> scopeItems(String scope, Long me, boolean closedToo) {
        LambdaQueryWrapper<WorkItem> lqw = new LambdaQueryWrapper<WorkItem>().eq(WorkItem::getDeleted, 0);
        if ("org".equals(scope)) {
            List<Long> ids = orgMemberIds(me);
            if (ids.isEmpty()) {
                return List.of();
            }
            lqw.in(WorkItem::getAssigneeId, ids);
        } else if ("biz".equals(scope)) {
            lqw.eq(WorkItem::getCreatedBy, me);
        } else {
            throw new ServiceException("scope 只能为 org 或 biz");
        }
        if (!closedToo) {
            lqw.ne(WorkItem::getStatus, 3);
        }
        return workItemMapper.selectList(lqw);
    }

    @Override
    public Map<String, Object> kpi(String scope, Long me) {
        if (me == null) {
            throw new ServiceException("未登录"); 
        }
        List<WorkItem> all = scopeItems(scope, me, true);
        LocalDate today = LocalDate.now();
        LocalDateTime stallLine = LocalDateTime.now().minusDays(STALL_DAYS);
        long total = all.size();
        long inProgress = all.stream().filter(w -> w.getStatus() != null && (w.getStatus() == 1 || w.getStatus() == 2)).count();
        long pendingAccept = all.stream().filter(w -> w.getStatus() != null && w.getStatus() == 2).count();
        long overdue = all.stream().filter(w -> (w.getStatus() == null || w.getStatus() != 3)
            && w.getDueDate() != null && w.getDueDate().isBefore(today)).count();
        long stalled = all.stream().filter(w -> (w.getStatus() == null || w.getStatus() != 3)
            && w.getUpdatedAt() != null && w.getUpdatedAt().isBefore(stallLine)).count();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", total);
        out.put("inProgress", inProgress);
        out.put("pendingAccept", pendingAccept);
        out.put("overdue", overdue);
        out.put("stalled", stalled);
        return out;
    }

    @Override
    public List<Map<String, Object>> byMember(String scope, Long me) {
        if (me == null) {
            throw new ServiceException("未登录");
        }
        List<WorkItem> all = scopeItems(scope, me, true);
        LocalDate today = LocalDate.now();
        LocalDateTime stallLine = LocalDateTime.now().minusDays(STALL_DAYS);
        Map<Long, String> names = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
        Map<Long, List<WorkItem>> byAssignee = all.stream()
            .filter(w -> w.getAssigneeId() != null)
            .collect(Collectors.groupingBy(WorkItem::getAssigneeId, LinkedHashMap::new, Collectors.toList()));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<Long, List<WorkItem>> e : byAssignee.entrySet()) {
            List<WorkItem> ws = e.getValue();
            long open = ws.stream().filter(w -> w.getStatus() == null || w.getStatus() != 3).count();
            long overdue = ws.stream().filter(w -> (w.getStatus() == null || w.getStatus() != 3)
                && w.getDueDate() != null && w.getDueDate().isBefore(today)).count();
            long pending = ws.stream().filter(w -> w.getStatus() != null && w.getStatus() == 2).count();
            long stalled = ws.stream().filter(w -> (w.getStatus() == null || w.getStatus() != 3)
                && w.getUpdatedAt() != null && w.getUpdatedAt().isBefore(stallLine)).count();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("memberId", e.getKey());
            m.put("memberName", names.get(e.getKey()));
            m.put("open", open);
            m.put("overdue", overdue);
            m.put("pendingAccept", pending);
            m.put("stalled", stalled);
            m.put("total", ws.size());
            out.add(m);
        }
        return out;
    }

    @Override
    public List<Map<String, Object>> drillDown(String scope, Long me, Long targetMemberId) {
        if (me == null) {
            throw new ServiceException("未登录");
        }
        // 树范围反证（V3-17）：不在我树内直接 403
        List<Long> scopeMembers = "org".equals(scope) ? orgMemberIds(me) : bizMemberIds(me);
        if (targetMemberId == null || !scopeMembers.contains(targetMemberId)) {
            throw new ServiceException("无权查看该成员：不在你的团队树范围内", 403);
        }
        List<WorkItem> all = scopeItems(scope, me, false).stream()
            .filter(w -> targetMemberId.equals(w.getAssigneeId())).collect(Collectors.toList());
        Map<Long, String> names = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> out = new ArrayList<>();
        for (WorkItem w : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", w.getId());
            m.put("code", w.getCode());
            m.put("title", w.getTitle());
            m.put("type", w.getType());
            m.put("status", w.getStatus());
            m.put("dueDate", w.getDueDate());
            m.put("overdue", w.getDueDate() != null && w.getDueDate().isBefore(today));
            out.add(m);
        }
        return out;
    }
}