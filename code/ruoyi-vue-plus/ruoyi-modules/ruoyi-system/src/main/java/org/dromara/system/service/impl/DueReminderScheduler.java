package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.system.domain.SysMessage;
import org.dromara.system.domain.WorkItem;
import org.dromara.system.mapper.SysMessageMapper;
import org.dromara.system.mapper.WorkItemMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

import java.util.ArrayList;
import java.util.List;

/**
 * 待办到期提醒（B1 业务推送接入 · 定时任务）
 * <p>
 * 每天 09:00 扫一遍「今天到期 / 已逾期」的未闭环工作项 → 给责任人发站内消息（SSE 实时 + 消息盒子）。
 * 单日去重：同一工作项当天已发过（sys_message 里 data_json 含 event=due 且 workItemId 相同）则跳过。
 * 可用 {@code mowork.push.due-reminder-cron} 调整（如 "-" 关闭）。
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class DueReminderScheduler {

    private final WorkItemMapper workItemMapper;
    private final SysMessageMapper messageMapper;
    private final MoworkPushHelper pushHelper;
    private final org.dromara.system.mapper.MemberMapper memberMapper;

    @Scheduled(cron = "${mowork.push.due-reminder-cron:0 0 9 * * *}")
    public void remind() {
        try {
            LocalDate today = LocalDate.now();
            List<WorkItem> items = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
                .eq(WorkItem::getDeleted, 0)
                .ne(WorkItem::getStatus, 3)
                .isNotNull(WorkItem::getDueDate)
                .le(WorkItem::getDueDate, today)
                .orderByAsc(WorkItem::getDueDate));
            if (items == null || items.isEmpty()) {
                log.info("[mowork-push] 到期提醒：今日无到期/逾期待办");
                return;
            }
            // 只保留「责任人已绑定平台账号」的项（与推送口径一致；未绑定的不提醒也不重复扫）
            List<Long> assigneeIds = items.stream().map(WorkItem::getAssigneeId)
                .filter(java.util.Objects::nonNull).distinct().toList();
            java.util.Set<Long> bound = assigneeIds.isEmpty() ? java.util.Set.of()
                : memberMapper.selectBatchIds(assigneeIds).stream()
                    .filter(m -> m.getSysUserId() != null)
                    .map(org.dromara.system.domain.Member::getId)
                    .collect(java.util.stream.Collectors.toSet());
            items = items.stream().filter(w -> w.getAssigneeId() != null && bound.contains(w.getAssigneeId())).toList();
            if (items.isEmpty()) {
                log.info("[mowork-push] 到期提醒：今日到期待办的责任人均未绑定平台账号，跳过");
                return;
            }
            // 单日去重：当天已发过 this item 的跳过（消息前缀含编号，如 "[待办提醒] WO-20261230-001 ..."）
            List<WorkItem> pending = new ArrayList<>();
            for (WorkItem w : items) {
                Long sent = messageMapper.selectCount(new LambdaQueryWrapper<SysMessage>()
                    .eq(SysMessage::getType, "message")
                    .ge(SysMessage::getCreateTime, today.atStartOfDay())
                    .likeRight(SysMessage::getMessage, "[待办提醒] " + w.getCode() + " "));
                if (sent == null || sent == 0) {
                    pending.add(w);
                }
            }
            if (pending.isEmpty()) {
                log.info("[mowork-push] 到期提醒：今日已提醒过（{} 条跳过）", items.size());
                return;
            }
            pushHelper.sendDueReminder(pending, today);
            log.info("[mowork-push] 到期提醒：发送 {} 条（含逾期，跳过已提醒 {} 条）", pending.size(), items.size() - pending.size());
        } catch (Exception e) {
            log.warn("[mowork-push] 到期提醒任务失败：{}", e.getMessage());
        }
    }
}