package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.enums.PushSourceEnum;
import org.dromara.common.core.enums.PushTypeEnum;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.api.MessageService;
import org.dromara.system.api.domain.PushPayloadDTO;
import org.dromara.system.domain.Member;
import org.dromara.system.mapper.MemberMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mowork 业务推送编排（Phase 10C 后续：B1 实时推送接入业务事件）
 * <p>
 * 统一走若依 MessageService → 存 sys_message（消息盒子，掉线可补）+ SSE 实时推送。
 * 接收人用「成员 member.id」指定，这里解析为平台账号 sys_user.user_id（SSE 按 user_id 推送）。
 * 成员未绑定平台账号（sys_user_id 为空）→ 跳过该人（不报错、不造假）。
 * <p>
 * 推送失败一律吞掉（推送是增强，业务主流程不受影响）。
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class MoworkPushHelper {

    /** 评论 @ 提及：#(成员ID) 或 @姓名 */
    private static final Pattern MENTION_ID = Pattern.compile("#\\((\\d+)\\)");
    private static final Pattern MENTION_NAME = Pattern.compile("@([\\u4e00-\\u9fa5A-Za-z0-9_]{1,16})");

    private final MessageService messageService;
    private final MemberMapper memberMapper;

    /**
     * 新增工作项 / 指派变更 → 通知责任人
     */
    public void notifyAssign(Long workItemId, String code, String title, Long assigneeMemberId, Long operatorMemberId, boolean assignChanged) {
        if (assigneeMemberId == null || assigneeMemberId.equals(operatorMemberId)) {
            return;
        }
        try {
            String label = assignChanged ? "工单指派" : "新任务";
            String msg = "[" + label + "] " + (StringUtils.isBlank(code) ? "" : code + " ") + safe(title);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("event", assignChanged ? "assign" : "new");
            data.put("workItemId", workItemId);
            data.put("code", code);
            data.put("title", title);
            publish(assigneeMemberId, message("工作项指派", msg, data, workItemPath(workItemId)));
        } catch (Exception e) {
            log.warn("[mowork-push] notifyAssign failed: {}", e.getMessage());
        }
    }

    /**
     * 手动追加处理记录 → 通知责任人 + 参与人 + note 里 @ 到的人（操作人除外）
     *
     * @param note          记录内容（可含 #(成员ID) 或 @姓名）
     * @param baseReceivers 基础接收人（责任人 + 参与人 member.id），由调用方查好传入
     */
    public void notifyComment(Long workItemId, String code, String title, String note,
                              Long operatorMemberId, Set<Long> baseReceivers) {
        try {
            Set<Long> receivers = new LinkedHashSet<>();
            if (baseReceivers != null) {
                receivers.addAll(baseReceivers);
            }
            receivers.addAll(extractMentions(note));
            receivers.remove(operatorMemberId);
            if (receivers.isEmpty()) {
                return;
            }
            String msg = "[新评论] " + (StringUtils.isBlank(code) ? "" : code + " ") + safe(title)
                + "：" + truncate(note, 60);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("event", "comment");
            data.put("workItemId", workItemId);
            data.put("code", code);
            data.put("title", title);
            data.put("note", truncate(note, 200));
            publishMembers(receivers, message("工作项评论", msg, data, workItemPath(workItemId)));
        } catch (Exception e) {
            log.warn("[mowork-push] notifyComment failed: {}", e.getMessage());
        }
    }

    /**
     * 工作进展五档 → 通知责任人 + 参与人（操作人除外）
     */
    public void notifyProgress(Long workItemId, String code, String title, String label, String note,
                               Long operatorMemberId, Set<Long> baseReceivers) {
        try {
            Set<Long> receivers = new LinkedHashSet<>();
            if (baseReceivers != null) {
                receivers.addAll(baseReceivers);
            }
            receivers.remove(operatorMemberId);
            if (receivers.isEmpty()) {
                return;
            }
            String msg = "[" + label + "] " + (StringUtils.isBlank(code) ? "" : code + " ") + safe(title)
                + (StringUtils.isBlank(note) ? "" : "：" + truncate(note, 60));
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("event", "progress");
            data.put("workItemId", workItemId);
            data.put("code", code);
            data.put("title", title);
            data.put("progress", label);
            data.put("note", truncate(note, 200));
            publishMembers(receivers, message("工作项进展", msg, data, workItemPath(workItemId)));
        } catch (Exception e) {
            log.warn("[mowork-push] notifyProgress failed: {}", e.getMessage());
        }
    }

    /**
     * 新增参与人 → 通知该参与人
     */
    public void notifyAddAssignee(Long workItemId, String code, String title, Long assigneeMemberId, Long operatorMemberId) {
        if (assigneeMemberId == null || assigneeMemberId.equals(operatorMemberId)) {
            return;
        }
        try {
            String msg = "[新参与] " + (StringUtils.isBlank(code) ? "" : code + " ") + safe(title);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("event", "add_assignee");
            data.put("workItemId", workItemId);
            data.put("code", code);
            data.put("title", title);
            publish(assigneeMemberId, message("工作项参与", msg, data, workItemPath(workItemId)));
        } catch (Exception e) {
            log.warn("[mowork-push] notifyAddAssignee failed: {}", e.getMessage());
        }
    }

    /**
     * 发送到期提醒（由定时任务调用，列表已查好）
     */
    public void sendDueReminder(List<org.dromara.system.domain.WorkItem> items, java.time.LocalDate today) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (org.dromara.system.domain.WorkItem w : items) {
            try {
                if (w.getAssigneeId() == null) {
                    continue;
                }
                boolean overdue = w.getDueDate() != null && w.getDueDate().isBefore(today);
                // 已闭环不提醒
                if (w.getStatus() != null && w.getStatus() == 3) {
                    continue;
                }
                String msg = "[待办提醒] " + (StringUtils.isBlank(w.getCode()) ? "" : w.getCode() + " ")
                    + safe(w.getTitle()) + " 将于 " + w.getDueDate() + " 到期";
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("event", "due");
                data.put("workItemId", w.getId());
                data.put("code", w.getCode());
                data.put("title", w.getTitle());
                data.put("dueDate", String.valueOf(w.getDueDate()));
                publish(w.getAssigneeId(), message("待办提醒", msg, data, workItemPath(w.getId())));
            } catch (Exception e) {
                log.warn("[mowork-push] sendDueReminder failed: item={} err={}", w.getId(), e.getMessage());
            }
        }
    }

    // ==================== 内部 ====================

    /** 单成员推送（解析 member → sys_user） */
    private void publish(Long memberId, PushPayloadDTO payload) {
        List<Long> userIds = resolveUserIds(List.of(memberId));
        if (userIds.isEmpty()) {
            return;
        }
        messageService.publishMessage(userIds, payload);
    }

    /** 多成员推送 */
    private void publishMembers(Set<Long> memberIds, PushPayloadDTO payload) {
        if (memberIds == null || memberIds.isEmpty()) {
            return;
        }
        List<Long> userIds = resolveUserIds(new ArrayList<>(memberIds));
        if (userIds.isEmpty()) {
            return;
        }
        messageService.publishMessage(userIds, payload);
    }

    /** member.id → sys_user.user_id（未绑定的跳过） */
    private List<Long> resolveUserIds(List<Long> memberIds) {
        List<Long> out = new ArrayList<>();
        if (memberIds == null || memberIds.isEmpty()) {
            return out;
        }
        List<Member> ms = memberMapper.selectBatchIds(memberIds);
        if (ms == null) {
            return out;
        }
        for (Member m : ms) {
            if (m.getSysUserId() != null) {
                out.add(m.getSysUserId());
            }
        }
        return out;
    }

    private PushPayloadDTO message(String source, String text, Object data, String path) {
        return PushPayloadDTO.of(PushTypeEnum.MESSAGE, PushSourceEnum.BACKEND, text, data, path);
    }

    private String workItemPath(Long workItemId) {
        // 工单中心页；带 keyword=编号 无法在路由里直接定位，统一回列表页（简单可靠）
        return "/work/work-order";
    }

    /** 从记录内容解析 @ 提及：#(成员ID) + @姓名（姓名 → member.id） */
    public Set<Long> extractMentions(String note) {
        Set<Long> ids = new LinkedHashSet<>();
        if (StringUtils.isBlank(note)) {
            return ids;
        }
        Matcher m1 = MENTION_ID.matcher(note);
        while (m1.find()) {
            try {
                ids.add(Long.valueOf(m1.group(1)));
            } catch (NumberFormatException ignore) {
            }
        }
        Matcher m2 = MENTION_NAME.matcher(note);
        while (m2.find()) {
            String name = m2.group(1);
            List<Member> ms = memberMapper.selectList(
                new LambdaQueryWrapper<Member>()
                    .eq(Member::getName, name).last("LIMIT 1"));
            if (!ms.isEmpty()) {
                ids.add(ms.get(0).getId());
            }
        }
        return ids;
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    private String truncate(String s, int n) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() <= n ? t : t.substring(0, n) + "…";
    }
}