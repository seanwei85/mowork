package org.dromara.system.service.impl;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.system.config.MoworkDingtalkProperties;
import org.dromara.system.service.IDingTalkService;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 钉钉企业内部应用接口实现（Hutool Http，无额外 SDK 依赖）
 * <p>
 * 凭证未配置时所有方法抛 ServiceException("钉钉应用未配置")，调用方需先判断 isConfigured()。
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class DingTalkServiceImpl implements IDingTalkService {

    private static final String API_BASE = "https://api.dingtalk.com";
    private static final String OAPI_BASE = "https://oapi.dingtalk.com";
    private static final int TIMEOUT = 15_000;

    private final MoworkDingtalkProperties props;

    /** 简单内存缓存（单实例足够；多实例可换 Redis） */
    private volatile String cachedToken;
    private volatile long tokenExpireAt;

    @Override
    public boolean isConfigured() {
        return props.isConfigured();
    }

    @Override
    public synchronized String getAccessToken() {
        if (!props.isConfigured()) {
            throw new ServiceException("钉钉应用未配置（mowork.dingtalk.client-id/client-secret）");
        }
        long now = System.currentTimeMillis();
        if (cachedToken != null && now < tokenExpireAt - 60_000L) {
            return cachedToken;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("appKey", props.getClientId());
        body.put("appSecret", props.getClientSecret());
        Map<String, Object> res = postJson(API_BASE + "/v1.0/oauth2/accessToken", body, null);
        String token = str(res.get("accessToken"));
        if (token == null) {
            throw new ServiceException("钉钉 accessToken 获取失败：" + res);
        }
        Object expireIn = res.get("expireIn");
        long ttl = expireIn instanceof Number n ? n.longValue() * 1000L : 7_200_000L;
        cachedToken = token;
        tokenExpireAt = now + ttl;
        return token;
    }

    @Override
    public Map<String, Object> getDept(Long deptId) {
        Map<String, Object> res = oapiPost("/topapi/v2/department/get", Map.of("dept_id", deptId));
        return asMap(res.get("result"));
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listSubDepts(Long deptId) {
        Map<String, Object> res = oapiPost("/topapi/v2/department/listsub", Map.of("dept_id", deptId));
        Object result = res.get("result");
        return result instanceof List ? (List<Map<String, Object>>) result : new ArrayList<>();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listDeptUsers(Long deptId) {
        List<Map<String, Object>> all = new ArrayList<>();
        long cursor = 0L;
        int size = 100;
        for (int guard = 0; guard < 100; guard++) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("dept_id", deptId);
            body.put("cursor", cursor);
            body.put("size", size);
            Map<String, Object> res = oapiPost("/topapi/v2/user/list", body);
            Map<String, Object> result = asMap(res.get("result"));
            Object list = result.get("list");
            if (list instanceof List<?> l) {
                all.addAll((List<Map<String, Object>>) l);
            }
            Object hasMore = result.get("has_more");
            if (!Boolean.TRUE.equals(hasMore)) {
                break;
            }
            Object next = result.get("next_cursor");
            if (!(next instanceof Number n)) {
                break;
            }
            cursor = n.longValue();
        }
        return all;
    }

    @Override
    public Map<String, Object> getUser(String userid) {
        Map<String, Object> res = oapiPost("/topapi/v2/user/get", Map.of("userid", userid));
        return asMap(res.get("result"));
    }

    @Override
    public String getUserIdByAuthCode(String authCode) {
        if (!props.isConfigured()) {
            throw new ServiceException("钉钉应用未配置");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("clientId", props.getClientId());
        body.put("clientSecret", props.getClientSecret());
        body.put("code", authCode);
        body.put("grantType", "authorization_code");
        // 取 userAccessToken
        Map<String, Object> tokenRes = postJson(API_BASE + "/v1.0/oauth2/userAccessToken", body, null);
        String userAccessToken = str(tokenRes.get("accessToken"));
        if (userAccessToken == null) {
            String code = str(tokenRes.get("code"));
            String msg = str(tokenRes.get("message"));
            throw new ServiceException("钉钉免登失败：" + (code == null ? "" : code) + " " + (msg == null ? "" : msg));
        }
        // 用 userAccessToken 取当前用户 userid
        String url = API_BASE + "/v1.0/contact/users/me";
        HttpResponse resp = HttpRequest.get(url)
            .header("x-acs-dingtalk-access-token", userAccessToken)
            .timeout(TIMEOUT)
            .execute();
        String text = resp.body();
        Map<String, Object> me = parse(text);
        String unionId = str(me.get("unionId"));
        String userid = str(me.get("userId"));
        if (userid != null) {
            return userid;
        }
        if (unionId != null) {
            // 兜底：按 unionId 反查通讯录
            String token = getAccessToken();
            String u = OAPI_BASE + "/topapi/user/getbyunionid?access_token=" + enc(token);
            HttpResponse r2 = HttpRequest.post(u)
                .body(JsonUtils.toJsonString(Map.of("unionid", unionId)))
                .header("Content-Type", "application/json")
                .timeout(TIMEOUT)
                .execute();
            Map<String, Object> res2 = parse(r2.body());
            Map<String, Object> result = asMap(res2.get("result"));
            String uid = str(result.get("userid"));
            if (uid != null) {
                return uid;
            }
        }
        throw new ServiceException("钉钉免登失败：未能取到 userId（unionId=" + unionId + "）");
    }

    // ---------- 内部工具 ----------

    private Map<String, Object> oapiPost(String path, Map<String, Object> body) {
        String token = getAccessToken();
        String url = OAPI_BASE + path + "?access_token=" + enc(token);
        Map<String, Object> res = postJson(url, body, null);
        Object errcode = res.get("errcode");
        if (errcode instanceof Number n && n.intValue() != 0) {
            String sub = str(res.get("sub_msg"));
            String msg = str(res.get("errmsg"));
            throw new ServiceException("钉钉接口失败[" + path + "]：" + n.intValue() + " " + (sub != null ? sub : msg));
        }
        return res;
    }

    private Map<String, Object> postJson(String url, Map<String, Object> body, Map<String, String> headers) {
        HttpRequest req = HttpRequest.post(url)
            .body(JsonUtils.toJsonString(body))
            .header("Content-Type", "application/json")
            .timeout(TIMEOUT);
        if (headers != null) {
            headers.forEach(req::header);
        }
        HttpResponse resp = req.execute();
        return parse(resp.body());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String text) {
        try {
            Object o = JsonUtils.parseObject(text, Map.class);
            return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
        } catch (Exception e) {
            log.warn("钉钉响应解析失败：{}", text);
            return new LinkedHashMap<>();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}