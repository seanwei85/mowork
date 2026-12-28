package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.service.IDashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 中心看板（§11.7 / §11.8）：五项 KPI + 健康度预警
 * <p>
 * 权限点：mowork:board:view
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/dashboard")
public class DashboardController extends BaseController {

    private final IDashboardService dashboardService;

    /** 五项 KPI：全部 / 进行中 / 已完成 / 逾期 / 停滞 7 天+ */
    @SaCheckPermission("mowork:board:view")
    @GetMapping("/kpi")
    public R<Map<String, Object>> kpi() {
        return R.ok(dashboardService.kpi());
    }

    /** 需关注（逾期 + 停滞 7 天+） */
    @SaCheckPermission("mowork:board:view")
    @GetMapping("/attention")
    public R<List<Map<String, Object>>> attention() {
        return R.ok(dashboardService.attention());
    }

    /** 状态分布 */
    @SaCheckPermission("mowork:board:view")
    @GetMapping("/distribution")
    public R<Map<String, Object>> distribution() {
        return R.ok(dashboardService.statusDistribution());
    }
}