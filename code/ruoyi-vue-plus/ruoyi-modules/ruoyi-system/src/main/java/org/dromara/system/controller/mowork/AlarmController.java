package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.service.IWorkspaceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * DCIM 异常接入（§9 / P5-6 工作台告警卡下钻目标）
 * <p>只读镜像：平台侧不提供增删改接口；Phase 8 接 DCIM 北向 API 后由同步任务写入</p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/alarm")
public class AlarmController extends BaseController {

    private final IWorkspaceService workspaceService;

    /** DCIM 告警列表（只读） */
    @SaCheckPermission("mowork:workspace:view")
    @GetMapping("/list")
    public R<List<Map<String, Object>>> list() {
        return R.ok(workspaceService.alarmList());
    }
}