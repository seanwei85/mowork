package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.utils.IdGeneratorUtil;
import org.dromara.system.domain.*;
import org.dromara.system.domain.bo.WorkItemBo;
import org.dromara.system.domain.vo.*;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IWorkItemService;
import org.dromara.system.service.IWorkLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 工作项 服务实现（待办 / 问题 / 工单 三合一，对应需求 §6）
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class WorkItemServiceImpl implements IWorkItemService {

    private final WorkItemMapper workItemMapper;
    private final WorkItemAssigneeMapper assigneeMapper;
    private final WorkRecordMapper recordMapper;
    private final MemberMapper memberMapper;
    private final SiteMapper siteMapper;
    private final DeviceMapper deviceMapper;
    private final ProjectMapper projectMapper;
    private final IWorkLogService workLogService;
    private final MoworkUserContext userContext;
    private final MoworkPushHelper pushHelper;

    /** 停滞判定阈值（天） */
    private static final int STALL_DAYS = 7;
    private static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyyMMdd");

    // ==================== 查询 ====================

    @Override
    public List<WorkItemVo> selectList(WorkItemBo bo) {
        LambdaQueryWrapper<WorkItem> lqw = new LambdaQueryWrapper<>();
        lqw.eq(WorkItem::getDeleted, 0);
        if (bo != null) {
            if (bo.getType() != null) {
                lqw.eq(WorkItem::getType, bo.getType());
            }
            if (bo.getStatus() != null) {
                lqw.eq(WorkItem::getStatus, bo.getStatus());
            }
            if (bo.getPriority() != null) {
                lqw.eq(WorkItem::getPriority, bo.getPriority());
            }
            if (bo.getAssigneeId() != null) {
                lqw.eq(WorkItem::getAssigneeId, bo.getAssigneeId());
            }
            if (bo.getProjectId() != null) {
                lqw.eq(WorkItem::getProjectId, bo.getProjectId());
            }
            if (bo.getSiteId() != null) {
                lqw.eq(WorkItem::getSiteId, bo.getSiteId());
            }
            if (bo.getDeviceId() != null) {
                lqw.eq(WorkItem::getDeviceId, bo.getDeviceId());
            }
            if (bo.getCreatedBy() != null) {
                lqw.eq(WorkItem::getCreatedBy, bo.getCreatedBy());
            }
            if (StringUtils.isNotBlank(bo.getKeyword())) {
                String kw = bo.getKeyword().trim();
                lqw.and(w -> w.like(WorkItem::getCode, kw).or().like(WorkItem::getTitle, kw)
                    .or().like(WorkItem::getSource, kw));
            }
            // 业务视图
            String view = bo.getView();
            if ("mine".equals(view)) {
                Long me = bo.getCurrentMemberId();
                if (me != null) {
                    if (Boolean.TRUE.equals(bo.getIncludeClosed())) {
                        // 不排除闭环
                    } else {
                        lqw.ne(WorkItem::getStatus, 3);
                    }
                    if (Boolean.TRUE.equals(bo.getWithParticipation())) {
                        // 责任人 or 参与人（且自己那行未完成）
                        List<Long> itemIds = assigneeMapper.selectList(
                                new LambdaQueryWrapper<WorkItemAssignee>()
                                    .eq(WorkItemAssignee::getAssigneeId, me)
                                    .ne(WorkItemAssignee::getStatus, 3))
                            .stream().map(WorkItemAssignee::getWorkItemId).collect(Collectors.toList());
                        lqw.and(w -> {
                            w.eq(WorkItem::getAssigneeId, me);
                            if (!itemIds.isEmpty()) {
                                w.or().in(WorkItem::getId, itemIds);
                            }
                        });
                    } else {
                        lqw.eq(WorkItem::getAssigneeId, me);
                    }
                }
            } else if ("work".equals(view)) {
                lqw.eq(WorkItem::getType, 3);
            } else if ("issue".equals(view)) {
                lqw.eq(WorkItem::getType, 2);
            }
            // 逾期：due_date < 今天 且 未闭环
            if (Boolean.TRUE.equals(bo.getOverdueOnly())) {
                lqw.isNotNull(WorkItem::getDueDate).lt(WorkItem::getDueDate, LocalDate.now())
                    .ne(WorkItem::getStatus, 3);
            }
            // 未闭环（看板 KPI「进行中」下钻）
            if (Boolean.TRUE.equals(bo.getOpenOnly())) {
                lqw.ne(WorkItem::getStatus, 3);
            }
            // 今日待办下钻：未闭环且今天到期
            if (Boolean.TRUE.equals(bo.getDueTodayOnly())) {
                lqw.eq(WorkItem::getDueDate, LocalDate.now()).ne(WorkItem::getStatus, 3);
            }
            // 今日日程下钻：今天有会议来源（meeting_id 非空 且 今天）
            if (Boolean.TRUE.equals(bo.getMeetingTodayOnly())) {
                lqw.isNotNull(WorkItem::getMeetingId).ge(WorkItem::getCreatedAt, LocalDate.now().atStartOfDay())
                    .lt(WorkItem::getCreatedAt, LocalDate.now().plusDays(1).atStartOfDay());
            }
            // 停滞：未闭环 且 updated_at < 今天-7天
            if (Boolean.TRUE.equals(bo.getStalledOnly())) {
                lqw.ne(WorkItem::getStatus, 3).lt(WorkItem::getUpdatedAt,
                    LocalDateTime.now().minusDays(STALL_DAYS));
            }
        }
        lqw.orderByAsc(WorkItem::getStatus).orderByAsc(WorkItem::getDueDate).orderByDesc(WorkItem::getId);
        List<WorkItemVo> list = workItemMapper.selectVoList(lqw);
        fill(list);
        return list;
    }

    @Override
    public WorkItemVo selectDetail(Long id) {
        WorkItemVo v = workItemMapper.selectVoById(id);
        if (v == null || (v.getDeleted() != null && v.getDeleted() == 1)) {
            return null;
        }
        fill(List.of(v));
        return v;
    }

    /** 批量补冗余名称 + 逾期/停滞/进度 */
    private void fill(List<WorkItemVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> memberNames = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
        Map<Long, String> siteNames = siteMapper.selectList(null).stream()
            .collect(Collectors.toMap(Site::getId, s -> s.getName() == null ? "" : s.getName(), (a, b) -> a));
        Map<Long, String> deviceNames = deviceMapper.selectList(null).stream()
            .collect(Collectors.toMap(Device::getId, d -> d.getName() == null ? "" : d.getName(), (a, b) -> a));
        Map<Long, String> projectNames = projectMapper.selectList(null).stream()
            .collect(Collectors.toMap(Project::getId, p -> p.getName() == null ? "" : p.getName(), (a, b) -> a));
        LocalDate today = LocalDate.now();
        LocalDateTime stallLine = LocalDateTime.now().minusDays(STALL_DAYS);
        Long me = userContext.currentMemberId(null);

        // 参与人进度
        List<Long> ids = list.stream().map(WorkItemVo::getId).collect(Collectors.toList());
        Map<Long, List<WorkItemAssignee>> waByItem = assigneeMapper.selectList(
                new LambdaQueryWrapper<WorkItemAssignee>().in(WorkItemAssignee::getWorkItemId, ids))
            .stream().collect(Collectors.groupingBy(WorkItemAssignee::getWorkItemId));

        for (WorkItemVo v : list) {
            v.setAssigneeName(memberNames.get(v.getAssigneeId()));
            v.setCreatedByName(memberNames.get(v.getCreatedBy()));
            v.setSiteName(siteNames.get(v.getSiteId()));
            v.setDeviceName(deviceNames.get(v.getDeviceId()));
            v.setProjectName(projectNames.get(v.getProjectId()));
            boolean closed = v.getStatus() != null && v.getStatus() == 3;
            boolean overdue = !closed && v.getDueDate() != null && v.getDueDate().isBefore(today);
            v.setOverdue(overdue);
            boolean stalled = !closed && v.getUpdatedAt() != null && v.getUpdatedAt().isBefore(stallLine);
            v.setStalled(stalled);
            v.setIsOwner(me != null && me.equals(v.getAssigneeId()));
            List<WorkItemAssignee> wa = waByItem.get(v.getId());
            if (wa != null && !wa.isEmpty()) {
                v.setAssigneeTotal(wa.size());
                v.setAssigneeDone((int) wa.stream().filter(x -> x.getStatus() != null && x.getStatus() == 3).count());
            }
        }
    }

    // ==================== 增删改 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long insert(WorkItemBo bo, Long operatorMemberId) {
        if (bo == null || StringUtils.isBlank(bo.getTitle())) {
            throw new ServiceException("事项描述不能为空");
        }
        if (bo.getType() == null || bo.getType() < 1 || bo.getType() > 3) {
            throw new ServiceException("类型必须为 1 待办 / 2 问题 / 3 工单");
        }
        if (bo.getAssigneeId() == null) {
            throw new ServiceException("责任人不能为空");
        }
        if (memberMapper.selectById(bo.getAssigneeId()) == null) {
            throw new ServiceException("责任人不存在：" + bo.getAssigneeId());
        }
        // 问题（type=2）必须带 project_id
        if (bo.getType() == 2 && bo.getProjectId() == null) {
            throw new ServiceException("问题（type=2）必须指定所属项目 projectId");
        }
        WorkItem w = new WorkItem();
        w.setType(bo.getType());
        w.setTitle(bo.getTitle());
        w.setPriority(bo.getPriority() == null ? 2 : bo.getPriority());
        w.setStatus(bo.getStatus() == null ? 1 : bo.getStatus());
        w.setSiteId(bo.getSiteId());
        w.setDeviceId(bo.getDeviceId());
        w.setProjectId(bo.getProjectId());
        w.setAssigneeId(bo.getAssigneeId());
        w.setCreatedBy(bo.getCreatedBy() != null ? bo.getCreatedBy() : operatorMemberId);
        w.setSource(bo.getSource());
        w.setSrcRef(bo.getSrcRef());
        w.setDdStatus(0);
        w.setIsRepeat(bo.getIsRepeat() == null ? 0 : bo.getIsRepeat());
        w.setRepeatUnit(bo.getRepeatUnit());
        w.setRepeatRule(bo.getRepeatRule());
        w.setMeetingId(bo.getMeetingId());
        w.setDeleted(0);
        // 周期：截止日为空 → 按规则推下一个周期日（P6-5）
        if (w.getIsRepeat() == 1) {
            if (bo.getDueDate() != null) {
                w.setDueDate(bo.getDueDate());
            } else {
                LocalDate next = RepeatDateUtil.nextDate(w.getRepeatUnit(), w.getRepeatRule(), LocalDate.now());
                if (next != null) {
                    w.setDueDate(next);
                }
            }
        } else {
            w.setDueDate(bo.getDueDate());
        }
        LocalDateTime now = LocalDateTime.now();
        w.setCreatedAt(now);
        w.setUpdatedAt(now);
        // id 先取雪花号，再生成编号，一次 insert 落库（code 列 NOT NULL）
        w.setId(IdGeneratorUtil.nextLongId());
        w.setCode(buildCode(w.getType(), w.getId(), now));
        workItemMapper.insert(w);
        appendRecord(w.getId(), 2, "新建" + typeLabel(w.getType()), null, operatorMemberId);
        workLogService.autoRecord(operatorMemberId, LocalDate.now(), w.getId(), w.getTitle(), "新建" + typeLabel(w.getType()));
        // 新任务/工单指派：实时通知责任人（若已绑定平台账号）
        pushHelper.notifyAssign(w.getId(), w.getCode(), w.getTitle(), w.getAssigneeId(), operatorMemberId, w.getType() == 3);
        return w.getId();
    }

    /** 编号生成：WO-20261227-001（前缀-yyyyMMdd-3位序号，按当天同前缀最大号 +1，唯一约束不撞号） */
    private String buildCode(int type, Long id, LocalDateTime now) {
        String prefix = type == 2 ? "IS" : type == 3 ? "WO" : "TK";
        String day = YMD.format(now);
        String head = prefix + "-" + day + "-";
        // 查当天同前缀的最大序号（含已软删的工作项，避免 code 唯一键冲突）
        List<WorkItem> sameDay = workItemMapper.selectList(
            new LambdaQueryWrapper<WorkItem>()
                .likeRight(WorkItem::getCode, head)
                .orderByDesc(WorkItem::getCode)
                .last("LIMIT 1"));
        int next = 1;
        if (!sameDay.isEmpty() && sameDay.get(0).getCode() != null) {
            String tail = sameDay.get(0).getCode().substring(head.length());
            try {
                next = Integer.parseInt(tail) + 1;
            } catch (NumberFormatException ignore) {
                next = sameDay.size() + 1;
            }
        }
        return head + String.format("%03d", next);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(WorkItemBo bo, Long operatorMemberId) {
        if (bo == null || bo.getId() == null) {
            throw new ServiceException("工作项 id 不能为空");
        }
        WorkItem w = workItemMapper.selectById(bo.getId());
        if (w == null) {
            throw new ServiceException("工作项不存在：" + bo.getId());
        }
        Long oldAssigneeId = w.getAssigneeId();
        if (bo.getTitle() != null) {
            if (StringUtils.isBlank(bo.getTitle())) {
                throw new ServiceException("事项描述不能为空");
            }
            w.setTitle(bo.getTitle());
        }
        if (bo.getPriority() != null) {
            w.setPriority(bo.getPriority());
        }
        if (bo.getSiteId() != null) {
            w.setSiteId(bo.getSiteId());
        }
        if (bo.getDeviceId() != null) {
            w.setDeviceId(bo.getDeviceId());
        }
        if (bo.getProjectId() != null) {
            w.setProjectId(bo.getProjectId());
        }
        if (bo.getAssigneeId() != null) {
            if (memberMapper.selectById(bo.getAssigneeId()) == null) {
                throw new ServiceException("责任人不存在：" + bo.getAssigneeId());
            }
            w.setAssigneeId(bo.getAssigneeId());
        }
        if (bo.getDueDate() != null) {
            w.setDueDate(bo.getDueDate());
        }
        if (bo.getSource() != null) {
            w.setSource(bo.getSource());
        }
        if (bo.getSrcRef() != null) {
            w.setSrcRef(bo.getSrcRef());
        }
        if (bo.getIsRepeat() != null) {
            w.setIsRepeat(bo.getIsRepeat());
        }
        if (bo.getRepeatUnit() != null) {
            w.setRepeatUnit(bo.getRepeatUnit());
        }
        if (bo.getRepeatRule() != null) {
            w.setRepeatRule(bo.getRepeatRule());
        }
        w.setUpdatedAt(LocalDateTime.now());
        workItemMapper.updateById(w);
        // 责任人变更 → 通知新责任人
        if (w.getAssigneeId() != null && !w.getAssigneeId().equals(oldAssigneeId)) {
            pushHelper.notifyAssign(w.getId(), w.getCode(), w.getTitle(), w.getAssigneeId(), operatorMemberId, true);
        }
    }

    /** 该工作项的通知基础接收人（责任人 + 参与人 member.id） */
    private Set<Long> receiversOf(Long workItemId) {
        Set<Long> out = new LinkedHashSet<>();
        WorkItem w = workItemMapper.selectById(workItemId);
        if (w != null && w.getAssigneeId() != null) {
            out.add(w.getAssigneeId());
        }
        List<WorkItemAssignee> wa = assigneeMapper.selectList(
            new LambdaQueryWrapper<WorkItemAssignee>().eq(WorkItemAssignee::getWorkItemId, workItemId));
        for (WorkItemAssignee a : wa) {
            if (a.getAssigneeId() != null) {
                out.add(a.getAssigneeId());
            }
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByIds(Collection<Long> ids, Long operatorMemberId) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<WorkItem> list = workItemMapper.selectBatchIds(ids);
        for (WorkItem w : list) {
            w.setDeleted(1);
            w.setUpdatedAt(LocalDateTime.now());
            workItemMapper.updateById(w);
            appendRecord(w.getId(), 2, "删除（软删除）", null, operatorMemberId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void restore(Long id, Long operatorMemberId) {
        if (id == null) {
            throw new ServiceException("工作项 id 不能为空");
        }
        WorkItem w = workItemMapper.selectById(id);
        if (w == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        if (w.getDeleted() == null || w.getDeleted() != 1) {
            throw new ServiceException("该事项未被删除，无需还原");
        }
        w.setDeleted(0);
        w.setUpdatedAt(LocalDateTime.now());
        workItemMapper.updateById(w);
        appendRecord(id, 2, "撤销删除（还原）", null, operatorMemberId);
    }

    // ==================== 记录（只追加） ====================

    @Override
    public List<WorkRecordVo> selectRecords(Long workItemId) {
        if (workItemId == null) {
            return List.of();
        }
        List<WorkRecord> list = recordMapper.selectList(new LambdaQueryWrapper<WorkRecord>()
            .eq(WorkRecord::getWorkItemId, workItemId)
            .orderByAsc(WorkRecord::getCreatedAt).orderByAsc(WorkRecord::getId));
        return list.stream().map(r -> {
            WorkRecordVo v = new WorkRecordVo();
            v.setId(r.getId());
            v.setWorkItemId(r.getWorkItemId());
            v.setType(r.getType());
            v.setAct(r.getAct());
            v.setNote(r.getNote());
            v.setOperatorId(r.getOperatorId());
            v.setOperatorName(r.getOperatorName());
            v.setCreatedAt(r.getCreatedAt());
            return v;
        }).collect(Collectors.toList());
    }

    @Override
    public Long appendRecord(Long workItemId, Integer type, String act, String note, Long operatorId) {
        WorkRecord r = new WorkRecord();
        r.setWorkItemId(workItemId);
        r.setType(type == null ? 1 : type);
        r.setAct(act);
        r.setNote(note);
        r.setOperatorId(operatorId);
        if (operatorId != null) {
            Member m = memberMapper.selectById(operatorId);
            r.setOperatorName(m == null ? null : m.getName());
        } else {
            r.setOperatorName("系统");
        }
        r.setCreatedAt(LocalDateTime.now());
        recordMapper.insert(r);
        return r.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long appendManualRecord(Long workItemId, String act, String note, Long operatorId) {
        if (workItemId == null) {
            throw new ServiceException("工作项 id 不能为空");
        }
        if (StringUtils.isBlank(note)) {
            throw new ServiceException("记录内容不能为空");
        }
        WorkItem w = workItemMapper.selectById(workItemId);
        if (w == null || (w.getDeleted() != null && w.getDeleted() == 1)) {
            throw new ServiceException("工作项不存在：" + workItemId);
        }
        String a = StringUtils.isBlank(act) ? "处理记录" : act.trim();
        Long id = appendRecord(workItemId, 1, a, note.trim(), operatorId);
        workLogService.autoRecord(operatorId, LocalDate.now(), workItemId, w.getTitle(), a + "：" + note.trim());
        // 评论：通知责任人 + 参与人 + note 中 @ 到的人（操作人除外）
        pushHelper.notifyComment(workItemId, w.getCode(), w.getTitle(), note.trim(), operatorId, receiversOf(workItemId));
        return id;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addProgress(Long workItemId, String progress, String note, Long operatorId) {
        if (workItemId == null) {
            throw new ServiceException("工作项 id 不能为空");
        }
        if (progress == null || progress.isBlank()) {
            throw new ServiceException("进展类型不能为空");
        }
        String p = progress.trim();
        String label;
        switch (p) {
            case "advance", "推进" -> label = "推进";
            case "coordinate", "协调" -> label = "协调";
            case "wait", "等待" -> label = "等待";
            case "blocked", "受阻" -> label = "受阻";
            case "done", "完成" -> label = "完成";
            default -> throw new ServiceException("进展类型只能为 推进/协调/等待/受阻/完成");
        }
        WorkItem w = workItemMapper.selectById(workItemId);
        if (w == null || (w.getDeleted() != null && w.getDeleted() == 1)) {
            throw new ServiceException("工作项不存在：" + workItemId);
        }
        // 五档进展 → 时间线（type=1 记录；「完成」额外回写状态）
        String text = label + (StringUtils.isBlank(note) ? "" : "：" + note.trim());
        Long recId = appendRecord(workItemId, 1, "进展·" + label, StringUtils.isBlank(note) ? null : note.trim(), operatorId);
        workLogService.autoRecord(operatorId, LocalDate.now(), workItemId, w.getTitle(), text);
        // 完成 → 状态回写为「待验收」(2)；已闭环不动
        if ("done".equals(p)) {
            if (w.getStatus() != null && w.getStatus() == 3) {
                return;
            }
            Integer old = w.getStatus();
            w.setStatus(2);
            w.setUpdatedAt(LocalDateTime.now());
            workItemMapper.updateById(w);
            if (old == null || old != 2) {
                appendRecord(workItemId, 2, "状态变更：" + statusLabel(old) + " → " + statusLabel(2), null, operatorId);
            }
        }
        // 受阻：仅记录，不改状态（V4-9 明确不误改）
        // 推进/协调/等待：仅记录
        if (recId == null) {
            throw new ServiceException("进展记录写入失败");
        }
        // 进展：通知责任人 + 参与人（操作人除外）
        pushHelper.notifyProgress(workItemId, w.getCode(), w.getTitle(), label,
            StringUtils.isBlank(note) ? null : note.trim(), operatorId, receiversOf(workItemId));
    }

    // ==================== 状态回写 / 闭环 ====================

    /**
     * 状态变更（列表状态只读，只能通过此方法回写，P6-4）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, Integer status, Long operatorMemberId) {
        if (status == null || status < 1 || status > 3) {
            throw new ServiceException("状态只能为 1 在办 / 2 待验收 / 3 已闭环");
        }
        WorkItem w = workItemMapper.selectById(id);
        if (w == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        if (w.getStatus() != null && w.getStatus() == 3) {
            throw new ServiceException("已闭环的事项不可再变更状态");
        }
        if (status == 3) {
            // 闭环前校验：多人协作时参与人必须全部完成（P6-20）
            List<WorkItemAssignee> wa = assigneeMapper.selectList(
                new LambdaQueryWrapper<WorkItemAssignee>().eq(WorkItemAssignee::getWorkItemId, id));
            if (!wa.isEmpty()) {
                long undone = wa.stream().filter(x -> x.getStatus() == null || x.getStatus() != 3).count();
                if (undone > 0) {
                    throw new ServiceException("还有 " + undone + " 人未完成，不能闭环");
                }
            }
        }
        Integer old = w.getStatus();
        w.setStatus(status);
        w.setUpdatedAt(LocalDateTime.now());
        workItemMapper.updateById(w);
        appendRecord(id, 2, "状态变更：" + statusLabel(old) + " → " + statusLabel(status), null, operatorMemberId);
        workLogService.autoRecord(operatorMemberId, LocalDate.now(), id, w.getTitle(),
            "状态变更：" + statusLabel(old) + " → " + statusLabel(status));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void close(Long id, Long operatorMemberId) {
        WorkItem w = workItemMapper.selectById(id);
        if (w == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        if (w.getStatus() != null && w.getStatus() == 3) {
            throw new ServiceException("事项已闭环，无需重复验收");
        }
        // P6-20 闭环门槛：参与人全部完成
        List<WorkItemAssignee> wa = assigneeMapper.selectList(
            new LambdaQueryWrapper<WorkItemAssignee>().eq(WorkItemAssignee::getWorkItemId, id));
        if (!wa.isEmpty()) {
            long undone = wa.stream().filter(x -> x.getStatus() == null || x.getStatus() != 3).count();
            if (undone > 0) {
                throw new ServiceException("还有 " + undone + " 人未完成，不能闭环");
            }
        }
        w.setStatus(3);
        w.setUpdatedAt(LocalDateTime.now());
        workItemMapper.updateById(w);
        appendRecord(id, 4, "验收通过并销项", null, operatorMemberId);
        workLogService.autoRecord(operatorMemberId, LocalDate.now(), id, w.getTitle(), "验收通过并销项");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void startNextRound(Long id, Long operatorMemberId) {
        WorkItem w = workItemMapper.selectById(id);
        if (w == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        if (w.getIsRepeat() == null || w.getIsRepeat() != 1) {
            throw new ServiceException("非周期事项，不能开始下一轮");
        }
        LocalDate base = w.getDueDate() == null ? LocalDate.now() : w.getDueDate();
        LocalDate next = RepeatDateUtil.nextDate(w.getRepeatUnit(), w.getRepeatRule(), base);
        if (next == null) {
            throw new ServiceException("周期规则非法，无法推算下一轮日期");
        }
        // 上一轮进展保留在时间线：写一条「上一轮」标记记录（P6-6）
        appendRecord(id, 2, "上一轮（" + base + "）→ 开始下一轮", "上一轮进展见本时间线", operatorMemberId);
        w.setStatus(1);
        w.setDueDate(next);
        w.setUpdatedAt(LocalDateTime.now());
        workItemMapper.updateById(w);
        // 参与人进度清零
        List<WorkItemAssignee> wa = assigneeMapper.selectList(
            new LambdaQueryWrapper<WorkItemAssignee>().eq(WorkItemAssignee::getWorkItemId, id));
        for (WorkItemAssignee a : wa) {
            a.setStatus(1);
            a.setFinishedAt(null);
            a.setFinishNote(null);
            a.setUpdatedAt(LocalDateTime.now());
            assigneeMapper.updateById(a);
        }
        workLogService.autoRecord(operatorMemberId, LocalDate.now(), id, w.getTitle(),
            "上一轮（" + base + "）→ 开始下一轮，新截止 " + next);
    }

    private String typeLabel(Integer type) {
        if (type == null) {
            return "";
        }
        return switch (type) {
            case 1 -> "待办";
            case 2 -> "问题";
            case 3 -> "工单";
            default -> String.valueOf(type);
        };
    }

    private String statusLabel(Integer s) {
        if (s == null) {
            return "";
        }
        return switch (s) {
            case 1 -> "在办";
            case 2 -> "待验收";
            case 3 -> "已闭环";
            default -> String.valueOf(s);
        };
    }
}