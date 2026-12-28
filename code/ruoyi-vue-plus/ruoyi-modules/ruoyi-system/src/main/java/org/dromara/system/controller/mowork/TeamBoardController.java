package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.service.ITeamBoardService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 团队看板（§11.12）：组织树 / 业务树 双口径
 * <p>
 * 权限点：mowork:teamboard:view
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/teamboard")
public class TeamBoardController extends BaseController {

    private final ITeamBoardService teamBoardService;
    private final MoworkUserContext userContext;

    /** KPI（scope = org / biz） */
    @SaCheckPermission("mowork:teamboard:view")
    @GetMapping("/kpi")
    public R<Map<String, Object>> kpi(@RequestParam(defaultValue = "org") String scope) {
        Long me = userContext.requireMemberId(null);
        return R.ok(teamBoardService.kpi(scope, me));
    }

    /** 按人聚合明细 */
    @SaCheckPermission("mowork:teamboard:view")
    @GetMapping("/by-member")
    public R<List<Map<String, Object>>> byMember(@RequestParam(defaultValue = "org") String scope) {
        Long me = userContext.requireMemberId(null);
        return R.ok(teamBoardService.byMember(scope, me));
    }

    /** 下钻到某人（不在树内 → 403） */
    @SaCheckPermission("mowork:teamboard:view")
    @GetMapping("/drill")
    public R<List<Map<String, Object>>> drill(@RequestParam(defaultValue = "org") String scope,
                                               @RequestParam Long memberId) {
        Long me = userContext.requireMemberId(null);
        return R.ok(teamBoardService.drillDown(scope, me, memberId));
    }

    /** 我是否部门主管 */
    @SaCheckPermission("mowork:teamboard:view")
    @GetMapping("/is-leader")
    public R<Map<String, Object>> isLeader() {
        Long me = userContext.currentMemberId(null);
        return R.ok(Map.of("leader", me != null && teamBoardService.isLeader(me)));
    }
}