package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.service.IReportService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/**
 * 报表（§10 P10-1~P10-6：日报 / 周报 / 月报 + 一键复制纯文本）
 * <p>只读口径：报表不可编辑，没记录的模块显示「未记录」，不补写、不编造</p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/report")
public class ReportController extends BaseController {

    private final IReportService reportService;
    private final MoworkUserContext userContext;

    /** 日报（P10-1）：按选定日期汇总六块 */
    @SaCheckPermission("mowork:report:view")
    @GetMapping("/daily")
    public R<Map<String, Object>> daily(@RequestParam(required = false) String date,
                                        @RequestParam(required = false) Long memberId) {
        Long me = memberId != null ? memberId : userContext.currentMemberId(null);
        return R.ok(reportService.daily(me, parseDate(date)));
    }

    /** 周报（P10-2） */
    @SaCheckPermission("mowork:report:view")
    @GetMapping("/weekly")
    public R<Map<String, Object>> weekly(@RequestParam(required = false) String date,
                                         @RequestParam(required = false) Long memberId) {
        Long me = memberId != null ? memberId : userContext.currentMemberId(null);
        return R.ok(reportService.weekly(me, parseDate(date)));
    }

    /** 月报（P10-3） */
    @SaCheckPermission("mowork:report:view")
    @GetMapping("/monthly")
    public R<Map<String, Object>> monthly(@RequestParam(required = false) String date,
                                          @RequestParam(required = false) Long memberId) {
        Long me = memberId != null ? memberId : userContext.currentMemberId(null);
        return R.ok(reportService.monthly(me, parseDate(date)));
    }

    /** 一键复制（P10-6）：纯文本，可粘贴钉钉文档 */
    @SaCheckPermission("mowork:report:view")
    @GetMapping("/copy")
    public R<Map<String, Object>> copy(@RequestParam(defaultValue = "day") String kind,
                                       @RequestParam(required = false) String date,
                                       @RequestParam(required = false) Long memberId) {
        Long me = memberId != null ? memberId : userContext.currentMemberId(null);
        LocalDate d = parseDate(date);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("kind", kind);
        out.put("date", d.toString());
        out.put("text", reportService.plainText(kind, me, d));
        return R.ok(out);
    }

    private LocalDate parseDate(String date) {
        return date == null || date.isBlank() ? LocalDate.now() : LocalDate.parse(date.trim());
    }
}