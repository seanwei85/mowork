package org.dromara.system.service;

import org.dromara.system.domain.vo.MoworkBackupVo;

import java.util.List;
import java.util.Map;

/**
 * 数据与设置（§13 P13-1 ~ P13-7）
 * 备份到本机 / 从备份恢复 / 导出 CSV（可往返导入）/ 自动备份 / 提醒方式设置 / 清空清除示例
 */
public interface IDataSettingsService {

    /** P13-1 导出完整 JSON 备份（脱敏：不落 llm api_key 明文） */
    Map<String, Object> exportBackup(Long memberId);

    /** P13-2 从备份恢复（payload = 完整 JSON 备份；dryRun=true 只校验不落库） */
    Map<String, Object> restoreBackup(String json, Long memberId, boolean dryRun);

    /** P13-3 导出某模块 CSV */
    String exportCsv(String module);

    /** P13-3 导入某模块 CSV（可往返；返回 成功/跳过/失败 计数） */
    Map<String, Object> importCsv(String module, String csv);

    /** P13-4 读取自动备份配置（开关 / 频率 / 保留份数） */
    Map<String, Object> autoBackupConfig();

    /** P13-4 保存自动备份配置 */
    Map<String, Object> saveAutoBackupConfig(Map<String, Object> body, Long memberId);

    /** P13-4 自动备份历史列表（新→旧） */
    List<MoworkBackupVo> backupList();

    /** P13-4 从某份自动备份历史恢复 */
    Map<String, Object> restoreBackupById(Long id, Long memberId);

    /** P13-4 删除某份备份历史 */
    void deleteBackup(Long id);

    /** P13-4 立即备份一次（手动触发） */
    Map<String, Object> runBackupNow(Long memberId, String label);

    /** P13-6 读取提醒方式设置（弹窗/提示音/系统通知） */
    Map<String, Object> notifyPref(Long memberId);

    /** P13-6 保存提醒方式设置 */
    Map<String, Object> saveNotifyPref(Long memberId, Map<String, Object> body);

    /** P13-7 清空 / 清除示例（type=clear 清空业务数据；type=restore-seed 恢复示例数据） */
    Map<String, Object> clearOrRestoreSeed(String type, Long memberId);

    /** 供前端展示的模块清单（CSV 模块） */
    List<Map<String, Object>> csvModules();
}