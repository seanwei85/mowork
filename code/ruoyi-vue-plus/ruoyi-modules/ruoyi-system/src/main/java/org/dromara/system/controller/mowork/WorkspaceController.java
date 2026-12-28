package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.service.IWorkspaceService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 工作台（§5 今日总览）
 * <p>权限点：mowork:workspace:view（V10 菜单 30008）</p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/workspace")
public class WorkspaceController extends BaseController {

    private final IWorkspaceService workspaceService;
    private final MoworkUserContext userContext;

    /** 工作台总览（日期/四 KPI/今天要做/未闭环总览/DCIM 告警卡/提前提醒/跑马灯） */
    @SaCheckPermission("mowork:workspace:view")
    @GetMapping("/overview")
    public R<Map<String, Object>> overview() {
        return R.ok(workspaceService.overview(userContext.currentMemberId(null)));
    }

    /** 今日告警卡（P5-6） */
    @SaCheckPermission("mowork:workspace:view")
    @GetMapping("/alarm-card")
    public R<Map<String, Object>> alarmCard() {
        return R.ok(workspaceService.alarmCard());
    }

    /** DCIM 异常接入列表（P5-6 下钻） */
    @SaCheckPermission("mowork:workspace:view")
    @GetMapping("/alarms")
    public R<List<Map<String, Object>>> alarms() {
        return R.ok(workspaceService.alarmList());
    }

    /** 工单详情抽屉：基本信息 + 关联链路（机房→设备→项目→事项）+ 时间线（P6-12） */
    @SaCheckPermission("mowork:item:query")
    @GetMapping("/item/{id}/detail")
    public R<Map<String, Object>> itemDetail(@PathVariable Long id) {
        Map<String, Object> d = workspaceService.itemDetail(id);
        if (d == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        return R.ok(d);
    }
}