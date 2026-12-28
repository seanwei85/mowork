package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.service.IDingTalkNotifyService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 会议与日程（§8 会议与日程；Phase 5 写钉钉日程 P14-4/P14-5/P14-7）
 * <p>
 * 权限点：mowork:item:push（与工作项推送共用）
 */
@Slf4j
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/meeting")
public class MeetingController extends BaseController {

    private final IDingTalkNotifyService dingTalkNotifyService;

    /**
     * 会议写入钉钉日程（参与人各写 primary；x-client-token 幂等；改期走更新接口）
     */
    @SaCheckPermission("mowork:item:push")
    @Log(title = "会议日程同步", businessType = BusinessType.INSERT)
    @PostMapping("/{id}/sync")
    public R<Map<String, Object>> sync(@PathVariable Long id) {
        return R.ok(dingTalkNotifyService.syncMeeting(id));
    }
}