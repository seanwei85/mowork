package org.dromara.system.service;

import org.dromara.system.domain.bo.LogEntryBo;
import org.dromara.system.domain.bo.LlmConfigBo;
import org.dromara.system.domain.vo.LlmConfigVo;
import org.dromara.system.domain.vo.LogEntryVo;
import org.dromara.system.domain.vo.LogSummaryVo;

import java.time.LocalDate;
import java.util.List;

/**
 * 工作日志 服务层（§8.5 / §15.1~15.3）
 */
public interface IWorkLogService {

    /** 日志时间线（本人，按日期区间） */
    List<LogEntryVo> selectEntries(Long ownerId, LocalDate from, LocalDate to);

    /** 手动添加条目 */
    Long addManualEntry(LogEntryBo bo, Long ownerId);

    /** 删除手动条目（只能删自己的 manual） */
    void deleteManualEntry(Long id, Long ownerId);

    /** 自动记录：同人同日同事项只记一条（幂等） */
    void autoRecord(Long ownerId, LocalDate logDate, Long workItemId, String title, String content);

    /**
     * 生成总结（不落库，返回草稿）
     *
     * @param kind   day / week / month
     * @param date   基准日期（日 = 该日；周 = 该周；月 = 该月）
     * @param useLlm true = 尝试大模型，失败降级规则模板
     */
    LogSummaryVo generate(Long ownerId, String kind, LocalDate date, boolean useLlm);

    /** 保存修订（revision +1；未保存不入库） */
    LogSummaryVo saveRevision(Long ownerId, String kind, String periodKey, String content, String generatedBy);

    /** 某周期历史版本列表（revision 降序） */
    List<LogSummaryVo> listRevisions(Long ownerId, String kind, String periodKey);

    /** 读取我的大模型配置（api_key 打码） */
    LlmConfigVo getLlmConfig(Long ownerId);

    /** 保存我的大模型配置（api_key 只在保存时接收） */
    void saveLlmConfig(Long ownerId, LlmConfigBo bo);
}