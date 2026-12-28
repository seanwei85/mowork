package org.dromara.system.service.impl;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.system.config.MoworkDingtalkProperties;
import org.dromara.system.domain.IntegrationLog;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.WorkItem;
import org.dromara.system.domain.WorkItemAssignee;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IDingTalkService;
import org.dromara.system.service.ITodoDoneCallbackService;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

/**
 * V5-4：钉钉待办完成 → 平台回写（轮询 JD 待办查询接口，P14-5 事件回调）
 * <p>
 * 轮询地址：{@code POST https://api.dingtalk.com/v1.0/todo/users/{unionId}/org/tasks/query}
 * <ul>
 *   <li>必须传 {@code roleTypes: [["participant"]]}（不传 roleTypes 接口返回空，实测）；</li>
 *   <li>待办必须带 {@code detailUrl} 才是企业待办、才查得到（pushTodo 已补）；</li>
 *   <li>返回 todoCards[] 里 {@code sourceId} 即 {@code work_item_{id}_{memberId}}，按它回写
 *       {@code work_item_assignee.status=3}（该人已完成），{@code finishedAt=now}。</li>
 * </ul>
 * 需要应用开通 {@code Todo.Todo.Read} 权限（403 缺权限时自动降级为空结果，不抛异常）。
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class TodoDoneCallbackServiceImpl implements ITodoDoneCallbackService {

    private static final String API_BASE = "https://api.dingtalk.com";
    private static final int TIMEOUT = 15_000;
    private static final String SRC_PREFIX = "work_item_";

    private final MoworkDingtalkProperties props;
    private final IDingTalkService dingTalkService;
    private final MemberMapper memberMapper;
    private final WorkItemMapper workItemMapper;
    private final WorkItemAssigneeMapper assigneeMapper;
    private final IntegrationLogMapper logMapper;

    @Override
    public Map<String, Object> pollOnce(boolean dryRun) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        if (!props.isConfigured()) {
            out.put("ok", false);
            out.put("errMsg", "钉钉应用未配置");
            return out;
        }
        // 只查有 unionid 的成员（待办查询接口按 unionId 查）
        List<Member> members = memberMapper.selectList(new LambdaQueryWrapper<Member>()
            .isNotNull(Member::getUnionid).ne(Member::getUnionid, ""));
        int scannedMembers = 0, queriedTodos = 0, matched = 0, rewritten = 0;
        List<Map<String, Object>> detail = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (Member m : members) {
            scannedMembers++;
            List<Map<String, Object>> cards = queryDoneTodos(m.getUnionid());
            queriedTodos += cards.size();
            for (Map<String, Object> card : cards) {
                String sourceId = str(card.get("sourceId"));
                if (sourceId == null || !sourceId.startsWith(SRC_PREFIX) || !seen.add(sourceId)) {
                    continue;
                }
                // sourceId = work_item_{workItemId}_{memberId}（用正则取，不能用 split("_")：parts[1] 是 "item"）
                java.util.regex.Matcher mt = java.util.regex.Pattern.compile("^work_item_(\\d+)_(\\d+)$").matcher(sourceId);
                if (!mt.matches()) {
                    continue;
                }
                Long workItemId, memberId;
                try {
                    workItemId = Long.parseLong(mt.group(1));
                    memberId = Long.parseLong(mt.group(2));
                } catch (NumberFormatException e) {
                    continue;
                }
                // 校验待办确实属于该成员（unionId 一致），避免错配
                if (!m.getId().equals(memberId)) {
                    continue;
                }
                matched++;
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("sourceId", sourceId);
                d.put("memberId", memberId);
                d.put("workItemId", workItemId);
                d.put("receiver", m.getName());
                if (dryRun) {
                    d.put("dryRun", true);
                    detail.add(d);
                    continue;
                }
                boolean done = rewriteDone(workItemId, memberId, m.getName());
                d.put("rewritten", done);
                if (done) {
                    rewritten++;
                }
                detail.add(d);
            }
        }
        out.put("scannedMembers", scannedMembers);
        out.put("queriedTodos", queriedTodos);
        out.put("matched", matched);
        out.put("rewritten", rewritten);
        out.put("detail", detail);
        return out;
    }

    /** 查某成员「已完成」的企业待办（roleTypes=participant；不传 roleTypes 接口返回空） */
    private List<Map<String, Object>> queryDoneTodos(String unionId) {
        List<Map<String, Object>> all = new ArrayList<>();
        try {
            String url = API_BASE + "/v1.0/todo/users/" + enc(unionId) + "/org/tasks/query";
            String body = "{\"isDone\":true,\"nextToken\":\"0\",\"roleTypes\":[[\"participant\"]]}";
            String resp = post(url, body);
            Map<String, Object> json = parse(resp);
            Object cards = json.get("todoCards");
            if (cards instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Map<?, ?> mm) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> card = (Map<String, Object>) mm;
                        all.add(card);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("查询钉钉待办失败 unionId={}：{}", unionId, e.getMessage());
        }
        return all;
    }

    /** 回写某参与人已完成：work_item_assignee.status=3 + finished_at */
    private boolean rewriteDone(Long workItemId, Long memberId, String receiver) {
        List<WorkItemAssignee> wa = assigneeMapper.selectList(new LambdaQueryWrapper<WorkItemAssignee>()
            .eq(WorkItemAssignee::getWorkItemId, workItemId)
            .eq(WorkItemAssignee::getAssigneeId, memberId));
        if (wa.isEmpty()) {
            // 责任人不在参与人表里（单责任人场景）→ 也有 work_item.assignee_id，回写 work_item 状态
            WorkItem w = workItemMapper.selectById(workItemId);
            if (w == null) {
                return false;
            }
            // 责任人完成：若当前是在办(1)，置待验收(2)（不直接闭环，闭环需验收）
            if (w.getAssigneeId() != null && w.getAssigneeId().equals(memberId)
                && w.getStatus() != null && w.getStatus() == 1) {
                w.setStatus(2);
                w.setUpdatedAt(LocalDateTime.now());
                workItemMapper.updateById(w);
                writeLog(workItemId, "work_item_" + workItemId + "_" + memberId, receiver, "success", null);
                return true;
            }
            return false;
        }
        WorkItemAssignee a = wa.get(0);
        if (a.getStatus() != null && a.getStatus() == 3) {
            return false; // 已完成不重复回写
        }
        a.setStatus(3);
        a.setFinishedAt(LocalDateTime.now());
        a.setFinishNote("钉钉待办已完成（V5-4 轮询回写）");
        a.setUpdatedAt(LocalDateTime.now());
        assigneeMapper.updateById(a);
        writeLog(workItemId, "work_item_" + workItemId + "_" + memberId, receiver, "success", null);
        return true;
    }

    private void writeLog(Long bizId, String bizCode, String receiver, String result, String errMsg) {
        try {
            IntegrationLog l = new IntegrationLog();
            l.setChannel("todo");
            l.setBizType("work_item");
            l.setBizId(bizId);
            l.setBizCode(bizCode);
            l.setReceiver(receiver);
            l.setResult(result);
            l.setErrMsg(errMsg);
            l.setCreatedAt(LocalDateTime.now());
            l.setRetryCount(0);
            logMapper.insert(l);
        } catch (Exception e) {
            log.warn("写完成回写日志失败：{}", e.getMessage());
        }
    }

    private String post(String url, String body) {
        HttpResponse r = HttpRequest.post(url)
            .body(body)
            .header("Content-Type", "application/json")
            .header("x-acs-dingtalk-access-token", dingTalkService.getAccessToken())
            .timeout(TIMEOUT)
            .execute();
        return r.body();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String body) {
        try {
            Object o = JsonUtils.parseObject(body, Map.class);
            return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}