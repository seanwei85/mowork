package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.system.domain.WorkItem;
import org.dromara.system.domain.WorkItemAssignee;
import org.dromara.system.domain.vo.WorkItemAssigneeVo;
import org.dromara.system.domain.bo.WorkItemAssigneeBo;
import org.dromara.system.mapper.MemberMapper;
import org.dromara.system.mapper.WorkItemAssigneeMapper;
import org.dromara.system.mapper.WorkItemMapper;
import org.dromara.system.service.IWorkItemAssigneeService;
import org.dromara.system.service.IWorkItemService;
import org.dromara.system.service.IWorkLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 工单参与人 服务实现（多人协作 §6.3）
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class WorkItemAssigneeServiceImpl implements IWorkItemAssigneeService {

    private final WorkItemAssigneeMapper assigneeMapper;
    private final WorkItemMapper workItemMapper;
    private final MemberMapper memberMapper;
    private final IWorkItemService workItemService;
    private final IWorkLogService workLogService;
    private final MoworkPushHelper pushHelper;

    @Override
    public List<WorkItemAssigneeVo> selectByWorkItem(Long workItemId) {
        if (workItemId == null) {
            return List.of();
        }
        List<WorkItemAssignee> list = assigneeMapper.selectList(new LambdaQueryWrapper<WorkItemAssignee>()
            .eq(WorkItemAssignee::getWorkItemId, workItemId).orderByAsc(WorkItemAssignee::getId));
        Map<Long, String> names = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(m -> m.getId(), m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
        return list.stream().map(a -> {
            WorkItemAssigneeVo v = new WorkItemAssigneeVo();
            v.setId(a.getId());
            v.setWorkItemId(a.getWorkItemId());
            v.setAssigneeId(a.getAssigneeId());
            v.setSubtaskDesc(a.getSubtaskDesc());
            v.setStatus(a.getStatus());
            v.setFinishedAt(a.getFinishedAt());
            v.setFinishNote(a.getFinishNote());
            v.setCreatedAt(a.getCreatedAt());
            v.setUpdatedAt(a.getUpdatedAt());
            v.setAssigneeName(names.get(a.getAssigneeId()));
            return v;
        }).collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long insert(WorkItemAssigneeBo bo, Long operatorMemberId) {
        if (bo == null || bo.getWorkItemId() == null || bo.getAssigneeId() == null) {
            throw new ServiceException("工单与参与人不能为空");
        }
        WorkItem w = workItemMapper.selectById(bo.getWorkItemId());
        if (w == null) {
            throw new ServiceException("工单不存在：" + bo.getWorkItemId());
        }
        if (w.getStatus() != null && w.getStatus() == 3) {
            throw new ServiceException("工单已闭环，不能再添加参与人");
        }
        if (memberMapper.selectById(bo.getAssigneeId()) == null) {
            throw new ServiceException("参与人不存在：" + bo.getAssigneeId());
        }
        Long dup = assigneeMapper.selectCount(new LambdaQueryWrapper<WorkItemAssignee>()
            .eq(WorkItemAssignee::getWorkItemId, bo.getWorkItemId())
            .eq(WorkItemAssignee::getAssigneeId, bo.getAssigneeId()));
        if (dup != null && dup > 0) {
            throw new ServiceException("该成员已在此工单的参与人列表，不能重复添加");
        }
        WorkItemAssignee a = new WorkItemAssignee();
        a.setWorkItemId(bo.getWorkItemId());
        a.setAssigneeId(bo.getAssigneeId());
        a.setSubtaskDesc(bo.getSubtaskDesc());
        a.setStatus(bo.getStatus() == null ? 1 : bo.getStatus());
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        assigneeMapper.insert(a);
        workItemService.appendRecord(bo.getWorkItemId(), 2, "新增参与人", "参与人 id=" + bo.getAssigneeId(), operatorMemberId);
        // 新增参与人 → 通知该参与人
        pushHelper.notifyAddAssignee(bo.getWorkItemId(), w.getCode(), w.getTitle(), bo.getAssigneeId(), operatorMemberId);
        return a.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long id, Long operatorMemberId) {
        WorkItemAssignee a = assigneeMapper.selectById(id);
        if (a == null) {
            throw new ServiceException("参与人记录不存在：" + id);
        }
        // 留痕（P6-24）：记录里写明被移除的人；行不物理删（唯一索引限制，靠 status 置 3 语义？——此处直接删并把留痕写 record）
        assigneeMapper.deleteById(id);
        workItemService.appendRecord(a.getWorkItemId(), 2, "移除参与人",
            "参与人 id=" + a.getAssigneeId(), operatorMemberId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void finish(Long id, String finishNote, Long operatorMemberId) {
        WorkItemAssignee a = assigneeMapper.selectById(id);
        if (a == null) {
            throw new ServiceException("参与人记录不存在：" + id);
        }
        // P6-18：只能改自己那行
        if (operatorMemberId == null || !operatorMemberId.equals(a.getAssigneeId())) {
            throw new ServiceException("只能完成自己的那部分，不能替他人完成");
        }
        if (a.getStatus() != null && a.getStatus() == 3) {
            throw new ServiceException("你已完成该部分，无需重复提交");
        }
        a.setStatus(3);
        a.setFinishedAt(LocalDateTime.now());
        a.setFinishNote(finishNote);
        a.setUpdatedAt(LocalDateTime.now());
        assigneeMapper.updateById(a);
        // P6-22 留痕
        workItemService.appendRecord(a.getWorkItemId(), 1, "参与人完成",
            (finishNote == null || finishNote.isBlank()) ? null : finishNote, operatorMemberId);
        // P6-20：全部完成才把主表推到「待验收」
        long total = assigneeMapper.selectCount(new LambdaQueryWrapper<WorkItemAssignee>()
            .eq(WorkItemAssignee::getWorkItemId, a.getWorkItemId()));
        long done = assigneeMapper.selectCount(new LambdaQueryWrapper<WorkItemAssignee>()
            .eq(WorkItemAssignee::getWorkItemId, a.getWorkItemId())
            .eq(WorkItemAssignee::getStatus, 3));
        if (total > 0 && total == done) {
            WorkItem w = workItemMapper.selectById(a.getWorkItemId());
            if (w != null && w.getStatus() != null && w.getStatus() == 1) {
                w.setStatus(2);
                w.setUpdatedAt(LocalDateTime.now());
                workItemMapper.updateById(w);
                workItemService.appendRecord(w.getId(), 2, "全部参与人已完成，状态变更为待验收", null, operatorMemberId);
            }
        }
        // V3-18 自动记工作日志（参与人视角）
        WorkItem wi = workItemMapper.selectById(a.getWorkItemId());
        workLogService.autoRecord(operatorMemberId, LocalDate.now(), a.getWorkItemId(),
            wi == null ? null : wi.getTitle(), "完成参与部分" + (finishNote == null || finishNote.isBlank() ? "" : "：" + finishNote));
    }

    @Override
    public Map<String, Integer> progress(Long workItemId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (workItemId == null) {
            out.put("total", 0);
            out.put("done", 0);
            out.put("undone", 0);
            return out;
        }
        List<WorkItemAssignee> list = assigneeMapper.selectList(new LambdaQueryWrapper<WorkItemAssignee>()
            .eq(WorkItemAssignee::getWorkItemId, workItemId));
        int total = list.size();
        int done = (int) list.stream().filter(x -> x.getStatus() != null && x.getStatus() == 3).count();
        out.put("total", total);
        out.put("done", done);
        out.put("undone", total - done);
        return out;
    }
}