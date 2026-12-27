package org.dromara.system.service;

import java.util.List;
import java.util.Map;

/**
 * 钉钉企业内部应用接口封装（通讯录 + 免登）
 * <p>
 * 所有调用走 api.dingtalk.com / oapi.dingtalk.com，需要应用已开通对应权限。
 */
public interface IDingTalkService {

    /** 是否已配置钉钉应用凭证 */
    boolean isConfigured();

    /** 取企业内部应用 accessToken（缓存 2h 内） */
    String getAccessToken();

    /** 部门详情：返回 {dept_id, name, parent_id, order} */
    Map<String, Object> getDept(Long deptId);

    /** 部门直属子部门列表 */
    List<Map<String, Object>> listSubDepts(Long deptId);

    /** 某部门下成员列表（分页合并全量） */
    List<Map<String, Object>> listDeptUsers(Long deptId);

    /** 成员详情（含 leader_in_dept / role_list 等） */
    Map<String, Object> getUser(String userid);

    /**
     * 免登：authCode → 钉钉 userId
     *
     * @param authCode 钉钉客户端 JSSDK 拿到的临时授权码
     * @return 钉钉 userId
     */
    String getUserIdByAuthCode(String authCode);
}