package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.bo.BroadcastBo;
import org.dromara.system.domain.vo.BroadcastVo;
import org.dromara.system.service.IBroadcastService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 广播（§12 P12-1~5：发布 / 范围 / 有效期 / 跑马灯 / 撤回）
 * <p>发布/撤回：权限点 mowork:broadcast:manage + 业务角色管理员（member.role 1 超管 / 2 管理员）</p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/broadcast")
public class BroadcastController extends BaseController {

    private final IBroadcastService broadcastService;
    private final MoworkUserContext userContext;
    private final org.dromara.system.mapper.MemberMapper memberMapper;

    /** 生效中广播（跑马灯数据源，按当前人范围过滤，置顶优先） */
    @SaCheckPermission("mowork:workspace:view")
    @GetMapping("/active")
    public R<List<BroadcastVo>> active() {
        return R.ok(broadcastService.active(userContext.currentMemberId(null)));
    }

    /** 全量列表（含已撤回/过期；仅管理员） */
    @SaCheckPermission("mowork:broadcast:manage")
    @GetMapping("/list")
    public R<List<BroadcastVo>> list() {
        requireManager();
        return R.ok(broadcastService.selectAll());
    }

    /** 发布广播（仅管理员：权限点 + 业务角色 member.role 1 超管 / 2 管理员） */
    @SaCheckPermission("mowork:broadcast:manage")
    @Log(title = "广播", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Long> publish(@RequestBody BroadcastBo bo) {
        Long me = requireManager();
        return R.ok(broadcastService.publish(bo, me));
    }

    /** 撤回广播（仅管理员） */
    @SaCheckPermission("mowork:broadcast:manage")
    @Log(title = "广播", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}/revoke")
    public R<Void> revoke(@PathVariable Long id) {
        requireManager();
        broadcastService.revoke(id, userContext.requireMemberId(null));
        return R.ok();
    }

    /** 业务角色闸门：member.role 必须是 超管(1) 或 管理员(2)（需求 §3.2 广播只有超管/管理员可发） */
    private Long requireManager() {
        Long me = userContext.requireMemberId(null);
        org.dromara.system.domain.Member m = memberMapper.selectById(me);
        if (m == null || m.getRole() == null || (m.getRole() != 1 && m.getRole() != 2)) {
            throw new ServiceException("只有管理员可以管理广播", 403);
        }
        return me;
    }
}