package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.vo.MoworkBackupVo;
import org.dromara.system.service.IDataSettingsService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 数据与设置（§13 P13-1 ~ P13-7）
 * <p>
 * 权限点：mowork:settings:view（查看/导出）/ mowork:settings:manage（备份/恢复/自动备份配置/清空）
 * </p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/settings")
public class DataSettingsController extends BaseController {

    private final IDataSettingsService dataSettingsService;
    private final MoworkUserContext userContext;

    /** P13-1 备份到本机：导出完整 JSON 备份 */
    @SaCheckPermission("mowork:settings:view")
    @Log(title = "数据与设置-导出备份", businessType = BusinessType.EXPORT)
    @GetMapping("/backup/export")
    public R<Map<String, Object>> exportBackup() {
        return R.ok(dataSettingsService.exportBackup(userContext.currentMemberId(null)));
    }

    /** P13-2 从备份恢复（body: {json, dryRun}） */
    @SaCheckPermission("mowork:settings:manage")
    @Log(title = "数据与设置-从备份恢复", businessType = BusinessType.IMPORT)
    @PostMapping("/backup/restore")
    public R<Map<String, Object>> restoreBackup(@RequestBody Map<String, Object> body) {
        String json = body == null ? null : (body.get("json") == null ? null : String.valueOf(body.get("json")));
        boolean dryRun = body != null && Boolean.parseBoolean(String.valueOf(body.get("dryRun")));
        return R.ok(dataSettingsService.restoreBackup(json, userContext.currentMemberId(null), dryRun));
    }

    /** P13-3 CSV 模块清单 */
    @SaCheckPermission("mowork:settings:view")
    @GetMapping("/csv/modules")
    public R<List<Map<String, Object>>> csvModules() {
        return R.ok(dataSettingsService.csvModules());
    }

    /** P13-3 导出某模块 CSV（返回 text/csv 文本） */
    @SaCheckPermission("mowork:settings:view")
    @Log(title = "数据与设置-导出CSV", businessType = BusinessType.EXPORT)
    @GetMapping(value = "/csv/export", produces = MediaType.TEXT_PLAIN_VALUE)
    public String exportCsv(@RequestParam String module) {
        return dataSettingsService.exportCsv(module);
    }

    /** P13-3 导入某模块 CSV（body: {csv}） */
    @SaCheckPermission("mowork:settings:manage")
    @Log(title = "数据与设置-导入CSV", businessType = BusinessType.IMPORT)
    @PostMapping("/csv/import")
    public R<Map<String, Object>> importCsv(@RequestParam String module, @RequestBody Map<String, Object> body) {
        String csv = body == null ? null : (body.get("csv") == null ? null : String.valueOf(body.get("csv")));
        return R.ok(dataSettingsService.importCsv(module, csv));
    }

    /** P13-4 自动备份配置（读） */
    @SaCheckPermission("mowork:settings:view")
    @GetMapping("/autobackup")
    public R<Map<String, Object>> autoBackupConfig() {
        return R.ok(dataSettingsService.autoBackupConfig());
    }

    /** P13-4 自动备份配置（写） */
    @SaCheckPermission("mowork:settings:manage")
    @Log(title = "数据与设置-自动备份配置", businessType = BusinessType.UPDATE)
    @PutMapping("/autobackup")
    public R<Map<String, Object>> saveAutoBackupConfig(@RequestBody Map<String, Object> body) {
        return R.ok(dataSettingsService.saveAutoBackupConfig(body, userContext.currentMemberId(null)));
    }

    /** P13-4 备份历史列表 */
    @SaCheckPermission("mowork:settings:view")
    @GetMapping("/autobackup/list")
    public R<List<MoworkBackupVo>> backupList() {
        return R.ok(dataSettingsService.backupList());
    }

    /** P13-4 立即备份一次 */
    @SaCheckPermission("mowork:settings:manage")
    @Log(title = "数据与设置-立即备份", businessType = BusinessType.INSERT)
    @PostMapping("/autobackup/run")
    public R<Map<String, Object>> runBackupNow() {
        return R.ok(dataSettingsService.runBackupNow(userContext.currentMemberId(null), "manual"));
    }

    /** P13-4 从某份备份历史恢复 */
    @SaCheckPermission("mowork:settings:manage")
    @Log(title = "数据与设置-备份历史恢复", businessType = BusinessType.IMPORT)
    @PostMapping("/autobackup/{id}/restore")
    public R<Map<String, Object>> restoreBackupById(@PathVariable Long id) {
        return R.ok(dataSettingsService.restoreBackupById(id, userContext.currentMemberId(null)));
    }

    /** P13-4 删除某份备份历史 */
    @SaCheckPermission("mowork:settings:manage")
    @Log(title = "数据与设置-删除备份", businessType = BusinessType.DELETE)
    @DeleteMapping("/autobackup/{id}")
    public R<Void> deleteBackup(@PathVariable Long id) {
        dataSettingsService.deleteBackup(id);
        return R.ok();
    }

    /** P13-6 提醒方式设置（读） */
    @SaCheckPermission("mowork:settings:view")
    @GetMapping("/notify")
    public R<Map<String, Object>> notifyPref() {
        return R.ok(dataSettingsService.notifyPref(userContext.currentMemberId(null)));
    }

    /** P13-6 提醒方式设置（写） */
    @SaCheckPermission("mowork:settings:view")
    @Log(title = "数据与设置-提醒方式", businessType = BusinessType.UPDATE)
    @PutMapping("/notify")
    public R<Map<String, Object>> saveNotifyPref(@RequestBody Map<String, Object> body) {
        return R.ok(dataSettingsService.saveNotifyPref(userContext.currentMemberId(null), body));
    }

    /** P13-7 清空 / 清除示例（type=clear / restore-seed）；二次确认由前端弹窗完成 */
    @SaCheckPermission("mowork:settings:manage")
    @Log(title = "数据与设置-清空", businessType = BusinessType.CLEAN)
    @PostMapping("/clear")
    public R<Map<String, Object>> clear(@RequestParam String type) {
        return R.ok(dataSettingsService.clearOrRestoreSeed(type, userContext.currentMemberId(null)));
    }
}