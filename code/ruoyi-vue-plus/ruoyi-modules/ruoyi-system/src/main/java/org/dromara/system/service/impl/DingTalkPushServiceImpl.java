package org.dromara.system.service.impl;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.system.config.MoworkDingtalkProperties;
import org.dromara.system.domain.IntegrationLog;
import org.dromara.system.mapper.IntegrationLogMapper;
import org.dromara.system.service.IDingTalkPushService;
import org.dromara.system.service.IDingTalkService;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 钉钉推送实现（待办 / 日程 / 工作通知）
 * <p>
 * 约定：
 * - 待办 sourceId 幂等：同一 sourceId 重复推送钉钉会返回「task existed sourceId」，视为「已存在=幂等成功」；
 * - 日程 x-client-token 幂等：必须放请求头（放 query 无效，会重复建会）；同 header token 1 天内同请求；
 * - 所有调用结果写 integration_log（channel=todo/calendar/message）。
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class DingTalkPushServiceImpl implements IDingTalkPushService {

    private static final String API_BASE = "https://api.dingtalk.com";
    private static final String OAPI_BASE = "https://oapi.dingtalk.com";
    private static final int TIMEOUT = 15_000;

    private final MoworkDingtalkProperties props;
    private final IDingTalkService dingTalkService;
    private final IntegrationLogMapper integrationLogMapper;

    // ==================== 待办 ====================

    @Override
    public Map<String, Object> pushTodo(String unionId, String sourceId, String subject, String desc, String dueTime) {
        return pushTodo(unionId, sourceId, subject, desc, dueTime, "work_item", null, sourceId);
    }

    @Override
    public Map<String, Object> pushTodo(String unionId, String sourceId, String subject, String desc, String dueTime,
                                        String bizType, Long bizId, String bizCode) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!props.isConfigured()) {
            out.put("ok", false);
            out.put("errCode", "NO_CONFIG");
            out.put("errMsg", "钉钉应用未配置");
            return out;
        }
        if (unionId == null || unionId.isBlank()) {
            out.put("ok", false);
            out.put("errCode", "NO_UNIONID");
            out.put("errMsg", "接收人缺少钉钉 unionId");
            return out;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("subject", subject);
        body.put("description", desc == null ? "" : desc);
        body.put("sourceId", sourceId);
        // V5-4 前提：钉钉自 2024-02-01 起 detailUrl 为必填（工作待办）；
        // 且只有带 detailUrl 的待办才能被 org/tasks/query 查到 → 完成回写轮询才拿得到 isDone。
        Map<String, Object> detailUrl = new LinkedHashMap<>();
        detailUrl.put("pcUrl", props.getTodoDetailPcUrl());
        detailUrl.put("appUrl", props.getTodoDetailAppUrl());
        body.put("detailUrl", detailUrl);
        if (dueTime != null) {
            body.put("dueTime", dueTime);
        }
        String url = API_BASE + "/v1.0/todo/users/" + enc(unionId) + "/tasks";
        HttpResp resp = postJson(url, body, null);
        String errCode = null;
        String errMsg = null;
        boolean ok = false;
        boolean merged = false;
        if (resp.status >= 200 && resp.status < 300 && resp.code == null) {
            ok = true;
        } else {
            errCode = resp.code;
            errMsg = resp.message != null ? resp.message : resp.raw;
            // 幂等：同一 sourceId 已存在 → 视为成功（合并）
            if (errMsg != null && (errMsg.contains("existed") || errMsg.contains("task existed"))) {
                ok = true;
                merged = true;
                errCode = null;
            }
        }
        out.put("ok", ok);
        out.put("merged", merged);
        out.put("errCode", errCode);
        out.put("errMsg", errMsg);
        out.put("data", resp.json);
        writeLog("todo", bizType, bizId, bizCode, unionId, ok, merged, errCode, errMsg);
        return out;
    }

    // ==================== 日程 ====================

    @Override
    public Map<String, Object> writeCalendarEvent(String unionId, String eventId, String summary, String desc,
                                                  String startIso, String endIso, String xClientToken) {
        return writeCalendarEvent(unionId, eventId, summary, desc, startIso, endIso, xClientToken,
            "meeting", null, xClientToken);
    }

    @Override
    public Map<String, Object> writeCalendarEvent(String unionId, String eventId, String summary, String desc,
                                                  String startIso, String endIso, String xClientToken,
                                                  String bizType, Long bizId, String bizCode) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!props.isConfigured()) {
            out.put("ok", false);
            out.put("errCode", "NO_CONFIG");
            out.put("errMsg", "钉钉应用未配置");
            return out;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("summary", summary);
        if (desc != null) {
            body.put("description", desc);
        }
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("dateTime", startIso);
        start.put("timeZone", "Asia/Shanghai");
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("dateTime", endIso);
        end.put("timeZone", "Asia/Shanghai");
        body.put("start", start);
        body.put("end", end);

        Map<String, String> headers = new LinkedHashMap<>();
        if (xClientToken != null && !xClientToken.isBlank()) {
            headers.put("x-client-token", xClientToken);
        }
        HttpResp resp;
        if (eventId != null && !eventId.isBlank()) {
            // 改期：走更新接口（不新建）；钉钉要求 body 必带 id（与 path 中的 eventId 一致）
            body.put("id", eventId);
            String url = API_BASE + "/v1.0/calendar/users/" + enc(unionId) + "/calendars/primary/events/" + enc(eventId);
            resp = putJson(url, body, headers);
        } else {
            String url = API_BASE + "/v1.0/calendar/users/" + enc(unionId) + "/calendars/primary/events";
            resp = postJson(url, body, headers);
        }
        boolean ok = resp.status >= 200 && resp.status < 300 && resp.code == null;
        String errCode = ok ? null : resp.code;
        String errMsg = ok ? null : (resp.message != null ? resp.message : resp.raw);
        out.put("ok", ok);
        out.put("errCode", errCode);
        out.put("errMsg", errMsg);
        out.put("data", resp.json);
        writeLog("calendar", bizType, bizId, bizCode, unionId, ok, false, errCode, errMsg);
        return out;
    }

    // ==================== 工作通知 ====================

    @Override
    public Map<String, Object> sendWorkNotice(String userId, String title, String content) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!props.isConfigured()) {
            out.put("ok", false);
            out.put("errCode", "NO_CONFIG");
            out.put("errMsg", "钉钉应用未配置");
            return out;
        }
        if (props.getAgentId() == null || props.getAgentId().isBlank()) {
            out.put("ok", false);
            out.put("errCode", "NO_AGENTID");
            out.put("errMsg", "钉钉应用未配置 agentId（工作通知用）");
            return out;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("agent_id", Long.parseLong(props.getAgentId().trim()));
        body.put("userid_list", userId);
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("title", title);
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("content", content);
        msg.put("text", text);
        msg.put("msgtype", "text");
        body.put("msg", msg);
        String accessToken = dingTalkService.getAccessToken();
        String url = OAPI_BASE + "/topapi/message/corpconversation/asyncsend_v2?access_token=" + enc(accessToken);
        HttpResp resp = postJson(url, body, null);
        boolean ok = resp.code == null && "0".equals(String.valueOf(resp.json.get("errcode")));
        String errCode = ok ? null : (resp.json.get("errcode") == null ? "UNKNOWN" : String.valueOf(resp.json.get("errcode")));
        String errMsg = ok ? null : String.valueOf(resp.json.get("errmsg"));
        out.put("ok", ok);
        out.put("errCode", errCode);
        out.put("errMsg", errMsg);
        out.put("data", resp.json);
        writeLog("message", "work_item", null, null, userId, ok, false, errCode, errMsg);
        return out;
    }

    // ==================== 通讯录辅助 ====================

    @Override
    public String getUseridByUnionId(String unionId) {
        if (unionId == null || unionId.isBlank()) {
            return null;
        }
        try {
            String token = dingTalkService.getAccessToken();
            Map<String, Object> res = postJson(OAPI_BASE + "/topapi/user/getbyunionid?access_token=" + enc(token),
                Map.of("unionid", unionId), null).json;
            Map<String, Object> result = asMap(res.get("result"));
            Object uid = result.get("userid");
            return uid == null ? null : String.valueOf(uid);
        } catch (Exception e) {
            log.warn("unionId→userid 失败：{}", e.getMessage());
            return null;
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listAllUsers() {
        List<Map<String, Object>> all = new ArrayList<>();
        Long root = props.getRootDeptId() == null ? 1L : props.getRootDeptId();
        Deque<Long> depts = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        depts.add(root);
        while (!depts.isEmpty()) {
            Long d = depts.poll();
            if (!seen.add(d)) {
                continue;
            }
            try {
                all.addAll(dingTalkService.listDeptUsers(d));
                for (Map<String, Object> sub : dingTalkService.listSubDepts(d)) {
                    Object id = sub.get("dept_id");
                    if (id instanceof Number n) {
                        depts.add(n.longValue());
                    }
                }
            } catch (Exception e) {
                log.warn("拉取部门 {} 成员失败：{}", d, e.getMessage());
            }
        }
        return all;
    }

    // ==================== 内部工具 ====================

    private void writeLog(String channel, String bizType, Long bizId, String bizCode, String receiver,
                          boolean ok, boolean merged, String errCode, String errMsg) {
        try {
            IntegrationLog l = new IntegrationLog();
            l.setChannel(channel);
            l.setBizType(bizType);
            l.setBizId(bizId);
            l.setBizCode(bizCode);
            l.setReceiver(receiver);
            l.setResult(ok ? (merged ? "merged" : "success") : "fail");
            l.setErrCode(errCode == null ? null : (errCode.length() > 32 ? errCode.substring(0, 32) : errCode));
            l.setErrMsg(errMsg == null ? null : (errMsg.length() > 300 ? errMsg.substring(0, 300) : errMsg));
            l.setCreatedAt(LocalDateTime.now());
            l.setRetryCount(0);
            integrationLogMapper.insert(l);
        } catch (Exception e) {
            log.warn("写集成日志失败：{}", e.getMessage());
        }
    }

    private HttpResp postJson(String url, Map<String, Object> body, Map<String, String> headers) {
        try {
            HttpRequest req = HttpRequest.post(url)
                .body(JsonUtils.toJsonString(body))
                .header("Content-Type", "application/json")
                .timeout(TIMEOUT);
            req.header("x-acs-dingtalk-access-token", dingTalkService.getAccessToken());
            if (headers != null) {
                headers.forEach(req::header);
            }
            HttpResponse r = req.execute();
            return new HttpResp(r.getStatus(), r.body());
        } catch (ServiceException e) {
            return new HttpResp(0, "{\"code\":\"EXCEPTION\",\"message\":\"" + e.getMessage() + "\"}");
        } catch (Exception e) {
            return new HttpResp(0, "{\"code\":\"EXCEPTION\",\"message\":\"" + e.getMessage() + "\"}");
        }
    }

    private HttpResp putJson(String url, Map<String, Object> body, Map<String, String> headers) {
        try {
            HttpRequest req = HttpRequest.put(url)
                .body(JsonUtils.toJsonString(body))
                .header("Content-Type", "application/json")
                .timeout(TIMEOUT);
            req.header("x-acs-dingtalk-access-token", dingTalkService.getAccessToken());
            if (headers != null) {
                headers.forEach(req::header);
            }
            HttpResponse r = req.execute();
            return new HttpResp(r.getStatus(), r.body());
        } catch (Exception e) {
            return new HttpResp(0, "{\"code\":\"EXCEPTION\",\"message\":\"" + e.getMessage() + "\"}");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    private String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** 一次 HTTP 调用的解析结果 */
    private class HttpResp {
        final int status;
        final Map<String, Object> json;
        final String code;
        final String message;
        final String raw;

        HttpResp(int status, String body) {
            this.status = status;
            this.raw = body;
            Map<String, Object> m = new LinkedHashMap<>();
            try {
                Object o = JsonUtils.parseObject(body, Map.class);
                if (o instanceof Map) {
                    m = (Map<String, Object>) o;
                }
            } catch (Exception ignore) {
            }
            this.json = m;
            Object c = m.get("code");
            Object msg = m.get("message");
            this.code = c == null ? null : String.valueOf(c);
            this.message = msg == null ? null : String.valueOf(msg);
        }
    }
}