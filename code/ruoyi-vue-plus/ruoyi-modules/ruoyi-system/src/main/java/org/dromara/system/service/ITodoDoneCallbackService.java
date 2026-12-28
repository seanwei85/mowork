package org.dromara.system.service;

import java.util.Map;

/**
 * 钉钉待办完成 → 平台回写（V5-4：钉钉端点完成 → 回写平台，P14-5 事件回调）
 * <p>
 * 实现方式：轮询钉钉「查询企业下用户待办列表」接口 {@code POST /v1.0/todo/users/{unionId}/org/tasks/query}
 * （需应用开通 Todo.Todo.Read 权限），按 {@code sourceId}（= work_item_{id}_{memberId}）匹配
 * {@code work_item_assignee}，把已完成的参与人回写为 status=3 并写集成日志。
 * <p>
 * 前提：待办必须带 detailUrl（pushTodo 已补），否则钉钉不把它当「企业待办」，查询接口查不到。
 */
public interface ITodoDoneCallbackService {

    /**
     * 执行一次完成回写轮询：对每个有 unionid 的在职成员查「已完成」企业待办 → 回写 platform。
     *
     * @param dryRun true 只统计不写库（排查用）
     * @return {ok, scannedMembers, queriedTodos, matched, rewritten, detail[]}
     */
    Map<String, Object> pollOnce(boolean dryRun);
}