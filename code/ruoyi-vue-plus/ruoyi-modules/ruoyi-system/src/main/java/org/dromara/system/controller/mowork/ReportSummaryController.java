package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.bo.ReportSummaryBo;
import org.dromara.system.domain.vo.ReportSummaryVo;
import org.dromara.system.service.IReportSummaryService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 工作小结（§10 P10-7）：富文本 + Word/TXT 导入
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/report/summary")
public class ReportSummaryController extends BaseController {

    private final IReportSummaryService summaryService;
    private final MoworkUserContext userContext;

    /** 列表（本人；可按日期/类型/关键词筛） */
    @SaCheckPermission("mowork:report:view")
    @GetMapping("/list")
    public R<List<ReportSummaryVo>> list(@RequestParam(required = false) String date,
                                         @RequestParam(required = false) String type,
                                         @RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) Boolean withAll) {
        Long me = Boolean.TRUE.equals(withAll) ? null : userContext.currentMemberId(null);
        LocalDate d = date == null || date.isBlank() ? null : LocalDate.parse(date.trim());
        return R.ok(summaryService.list(me, d, type, keyword));
    }

    /** 详情 */
    @SaCheckPermission("mowork:report:view")
    @GetMapping("/{id}")
    public R<ReportSummaryVo> detail(@PathVariable Long id) {
        return R.ok(summaryService.detail(id));
    }

    /** 新增 */
    @SaCheckPermission("mowork:report:edit")
    @Log(title = "工作小结", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Long> add(@RequestBody ReportSummaryBo bo) {
        Long me = userContext.requireMemberId(null);
        return R.ok(summaryService.create(bo, me));
    }

    /** 编辑 */
    @SaCheckPermission("mowork:report:edit")
    @Log(title = "工作小结", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody ReportSummaryBo bo) {
        Long me = userContext.requireMemberId(null);
        summaryService.update(bo, me);
        return R.ok();
    }

    /** 删除 */
    @SaCheckPermission("mowork:report:edit")
    @Log(title = "工作小结", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}")
    public R<Void> remove(@PathVariable Long id) {
        Long me = userContext.requireMemberId(null);
        summaryService.remove(id, me);
        return R.ok();
    }

    /**
     * 导入 Word/TXT 内容（P10-7）：前端已把 Word 转 HTML / TXT 原文传上来，
     * 这里落库并保留排版（加粗 / 列表 / 表格）。
     */
    @SaCheckPermission("mowork:report:edit")
    @Log(title = "工作小结导入", businessType = BusinessType.INSERT)
    @PostMapping("/import")
    public R<ReportSummaryVo> importContent(@RequestBody Map<String, String> body) {
        Long me = userContext.requireMemberId(null);
        String fileName = body.get("fileName");
        String content = body.get("content");
        String type = body.get("type");
        String major = body.get("major");
        String date = body.get("summaryDate");
        LocalDate d = date == null || date.isBlank() ? LocalDate.now() : LocalDate.parse(date.trim());
        return R.ok(summaryService.importContent(fileName, content, type, major, d, me));
    }

    /**
     * 导入 Word/TXT 文件（P10-7）：后端直接解析上传文件（.docx 走 OOXML → HTML 保留加粗/列表/表格；.txt 纯文本转 HTML）。
     */
    @SaCheckPermission("mowork:report:edit")
    @Log(title = "工作小结导入", businessType = BusinessType.INSERT)
    @PostMapping("/import/file")
    public R<ReportSummaryVo> importFile(@RequestParam("file") org.springframework.web.multipart.MultipartFile file,
                                         @RequestParam(required = false) String type,
                                         @RequestParam(required = false) String major,
                                         @RequestParam(required = false) String summaryDate) {
        Long me = userContext.requireMemberId(null);
        if (file == null || file.isEmpty()) {
            throw new org.dromara.common.core.exception.ServiceException("请选择要导入的文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String lower = name.toLowerCase();
        LocalDate d = summaryDate == null || summaryDate.isBlank() ? LocalDate.now() : LocalDate.parse(summaryDate.trim());
        try {
            if (lower.endsWith(".docx")) {
                String html = org.dromara.system.service.impl.DocxHtmlConverter.convert(file.getBytes());
                return R.ok(summaryService.importContent(name, html, type, major, d, me));
            } else if (lower.endsWith(".txt")) {
                String text = new String(file.getBytes(), java.nio.charset.StandardCharsets.UTF_8);
                return R.ok(summaryService.importContent(name, text, type, major, d, me));
            }
            throw new org.dromara.common.core.exception.ServiceException("仅支持导入 Word(.docx) 或 TXT 文件");
        } catch (java.io.IOException e) {
            throw new org.dromara.common.core.exception.ServiceException("读取文件失败：" + e.getMessage());
        }
    }
}