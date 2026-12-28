package org.dromara.system.service;

import org.dromara.system.domain.bo.WorkItemBo;
import org.dromara.system.domain.vo.WorkRecordVo;
import org.dromara.system.domain.vo.WorkItemVo;

import java.util.Collection;
import java.util.List;

/**
 * 工作项 服务层
 */
public interface IWorkItemService {

    /** 列表（视图 / 类型 / 状态 / 逾期 / 停滞 / 关键字 筛选） */
    List<WorkItemVo> selectList(WorkItemBo bo);

    /** 详情（含冗余名称、逾期、进度） */
    WorkItemVo selectDetail(Long id);

    /** 新增（operatorMemberId 为操作人 member.id，可空） */
    Long insert(WorkItemBo bo, Long operatorMemberId);

    /** 修改 */
    void update(WorkItemBo bo, Long operatorMemberId);

    /** 删除（软删除 deleted=1） */
    void deleteByIds(Collection<Long> ids, Long operatorMemberId);

    /** 还原（撤销删除）：deleted 1 → 0，时间线留痕（P6-8） */
    void restore(Long id, Long operatorMemberId);

    /** 处理记录时间线（只读） */
    List<WorkRecordVo> selectRecords(Long workItemId);

    /** 追加记录（只追加，数据库层禁改删） */
    Long appendRecord(Long workItemId, Integer type, String act, String note, Long operatorId);

    /**
     * 手动追加一条处理记录（P6-13）：type=1 记录，写时间线 + 自动记工作日志
     *
     * @param workItemId 工作项
     * @param act        动作（可空，默认「处理记录」）
     * @param note       说明（必填）
     * @param operatorId 操作人 member.id
     */
    Long appendManualRecord(Long workItemId, String act, String note, Long operatorId);

    /**
     * 工作进展五档（P6-4 / V4-9）
     * <p>推进 / 协调 / 等待 / 受阻 / 完成 → 均写入 record 时间线；</p>
     * <p>「完成」回写待办状态（→ 待验收 2）；「受阻」**不改**状态</p>
     *
     * @param workItemId 工作项
     * @param progress   五档进展：advance / coordinate / wait / blocked / done
     * @param note       说明（可空）
     * @param operatorId 操作人
     */
    void addProgress(Long workItemId, String progress, String note, Long operatorId);

    /** 状态回写（列表状态只读，只能走这里） */
    void changeStatus(Long id, Integer status, Long operatorMemberId);

    /** 验收闭环（会校验参与人是否全部完成） */
    void close(Long id, Long operatorMemberId);

    /** 开始下一轮（周期事项） */
    void startNextRound(Long id, Long operatorMemberId);
}