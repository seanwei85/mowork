package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.bo.LlmConfigBo;
import org.dromara.system.domain.bo.LogEntryBo;
import org.dromara.system.domain.vo.LlmConfigVo;
import org.dromara.system.domain.vo.LogEntryVo;
import org.dromara.system.domain.vo.LogSummaryVo;
import org.dromara.system.service.IWorkLogService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 工作日志（§8.5）：条目 / 总结 / 大模型配置
 * <p>
 * 权限点：mowork:log:list / add / remove / summary / llm
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/log")
public class WorkLogController extends BaseController {

    private final IWorkLogService workLogService;
    private final MoworkUserContext userContext;

    // ==================== 条目 ====================

    /** 日志时间线（本人） */
    @SaCheckPermission("mowork:log:list")
    @GetMapping("/entries")
    public R<List<LogEntryVo>> entries(@RequestParam(required = false) String from,
                                       @RequestParam(required = false) String to) {
        Long me = userContext.requireMemberId(null);
        LocalDate f = from == null ? null : LocalDate.parse(from);
        LocalDate t = to == null ? null : LocalDate.parse(to);
        return R.ok(workLogService.selectEntries(me, f, t));
    }

    /** 手动添加条目 */
    @SaCheckPermission("mowork:log:add")
    @Log(title = "工作日志", businessType = BusinessType.INSERT)
    @PostMapping("/entries")
    public R<Long> addEntry(@RequestBody LogEntryBo bo) {
        Long me = userContext.requireMemberId(null);
        return R.ok(workLogService.addManualEntry(bo, me));
    }

    /** 删除手动条目（只能删自己的 manual） */
    @SaCheckPermission("mowork:log:remove")
    @Log(title = "工作日志", businessType = BusinessType.DELETE)
    @DeleteMapping("/entries/{id}")
    public R<Void> removeEntry(@PathVariable Long id) {
        Long me = userContext.requireMemberId(null);
        workLogService.deleteManualEntry(id, me);
        return R.ok();
    }

    // ==================== 总结 ====================

    /** 生成总结（草稿，不落库）：kind = day / week / month；llm = true 走大模型 */
    @SaCheckPermission("mowork:log:summary")
    @GetMapping("/summary/generate")
    public R<LogSummaryVo> generate(@RequestParam(defaultValue = "day") String kind,
                                    @RequestParam(required = false) String date,
                                    @RequestParam(defaultValue = "false") boolean llm) {
        Long me = userContext.requireMemberId(null);
        LocalDate d = date == null ? LocalDate.now() : LocalDate.parse(date);
        return R.ok(workLogService.generate(me, kind, d, llm));
    }

    /** 保存修订（revision +1） */
    @SaCheckPermission("mowork:log:summary")
    @Log(title = "工作日志总结", businessType = BusinessType.UPDATE)
    @PostMapping("/summary/save")
    public R<LogSummaryVo> saveSummary(@RequestBody Map<String, String> body) {
        Long me = userContext.requireMemberId(null);
        String kind = body.get("kind");
        String periodKey = body.get("periodKey");
        String content = body.get("content");
        String generatedBy = body.getOrDefault("generatedBy", "rule");
        return R.ok(workLogService.saveRevision(me, kind, periodKey, content, generatedBy));
    }

    /** 某周期历史版本（只读） */
    @SaCheckPermission("mowork:log:summary")
    @GetMapping("/summary/revisions")
    public R<List<LogSummaryVo>> revisions(@RequestParam String kind, @RequestParam String periodKey) {
        Long me = userContext.requireMemberId(null);
        return R.ok(workLogService.listRevisions(me, kind, periodKey));
    }

    // ==================== 大模型配置 ====================

    /** 读取我的大模型配置（api_key 打码） */
    @SaCheckPermission("mowork:log:llm")
    @GetMapping("/llm")
    public R<LlmConfigVo> llmConfig() {
        Long me = userContext.requireMemberId(null);
        return R.ok(workLogService.getLlmConfig(me));
    }

    /** 保存我的大模型配置（api_key 只在保存时接收） */
    @SaCheckPermission("mowork:log:llm")
    @Log(title = "大模型配置", businessType = BusinessType.UPDATE)
    @PutMapping("/llm")
    public R<Void> saveLlmConfig(@RequestBody LlmConfigBo bo) {
        Long me = userContext.requireMemberId(null);
        // 防止越权改别人的配置
        if (bo.getOwnerId() != null && !bo.getOwnerId().equals(me)) {
            throw new ServiceException("只能修改自己的大模型配置", 403);
        }
        bo.setOwnerId(me);
        workLogService.saveLlmConfig(me, bo);
        return R.ok();
    }
}