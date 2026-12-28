package org.dromara.system.service;

import org.dromara.system.domain.bo.ReportSummaryBo;
import org.dromara.system.domain.vo.ReportSummaryVo;

import java.time.LocalDate;
import java.util.List;

/**
 * 工作小结 服务层（§10 P10-7）
 */
public interface IReportSummaryService {

    /** 列表（可按日期/类型筛选；不传日期返回全部） */
    List<ReportSummaryVo> list(Long memberId, LocalDate date, String type, String keyword);

    /** 详情 */
    ReportSummaryVo detail(Long id);

    /** 新增 */
    Long create(ReportSummaryBo bo, Long operatorId);

    /** 编辑 */
    void update(ReportSummaryBo bo, Long operatorId);

    /** 删除 */
    void remove(Long id, Long operatorId);

    /** 引入富文本（Word/TXT 导入）内容并落库 */
    ReportSummaryVo importContent(String fileName, String content, String type, String major, LocalDate date, Long operatorId);
}