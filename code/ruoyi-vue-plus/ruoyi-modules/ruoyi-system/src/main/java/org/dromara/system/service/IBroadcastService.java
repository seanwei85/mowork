package org.dromara.system.service;

import org.dromara.system.domain.bo.BroadcastBo;
import org.dromara.system.domain.vo.BroadcastVo;

import java.util.List;

/**
 * 广播 服务层（需求 §12）
 */
public interface IBroadcastService {

    /**
     * 当前登录人可见的生效中广播（跑马灯数据源）
     * <p>条件：status=1 且（start_at 为空 或 <= 现在）且（end_at 为空 或 >= 现在），置顶优先</p>
     *
     * @param memberId 当前 member.id（可空，空则仅看 scope=all）
     */
    List<BroadcastVo> active(Long memberId);

    /** 管理端全量列表（含已撤回、已过期） */
    List<BroadcastVo> selectAll();

    /** 发布广播 */
    Long publish(BroadcastBo bo, Long operatorMemberId);

    /** 撤回广播（status 0 → 跑马灯立即停播） */
    void revoke(Long id, Long operatorMemberId);
}