package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.PageResult;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.vo.IntegrationLogVo;
import org.dromara.system.service.IIntegrationLogService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 集成日志（§14 P14-8 重试 / P14-6 配额监控 / 集成日志页）
 * <p>
 * 权限点：mowork:integration:view / mowork:integration:retry
 */
@Slf4j
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/integration")
public class IntegrationLogController extends BaseController {

    private final IIntegrationLogService integrationLogService;

    /** 统计四数：本月调用 / 成功率 / 失败 / 合并 */
    @SaCheckPermission("mowork:integration:view")
    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(integrationLogService.stats());
    }

    /** 分页列表 */
    @SaCheckPermission("mowork:integration:view")
    @GetMapping("/list")
    public R<PageResult<IntegrationLogVo>> list(@RequestParam(required = false) String channel,
                                                @RequestParam(required = false) String result,
                                                @RequestParam(required = false) String keyword,
                                                PageQuery pageQuery) {
        return R.ok(integrationLogService.list(channel, result, keyword, pageQuery));
    }

    /** 重试单条失败记录 */
    @SaCheckPermission("mowork:integration:retry")
    @Log(title = "集成日志重试", businessType = BusinessType.UPDATE)
    @PostMapping("/retry/{id}")
    public R<Map<String, Object>> retryOne(@PathVariable Long id) {
        return R.ok(integrationLogService.retryOne(id));
    }

    /** 批量重试所有失败记录（重试次数 < 3） */
    @SaCheckPermission("mowork:integration:retry")
    @Log(title = "集成日志批量重试", businessType = BusinessType.UPDATE)
    @PostMapping("/retry-all")
    public R<Map<String, Object>> retryAll() {
        return R.ok(integrationLogService.retryAllFailed());
    }
}