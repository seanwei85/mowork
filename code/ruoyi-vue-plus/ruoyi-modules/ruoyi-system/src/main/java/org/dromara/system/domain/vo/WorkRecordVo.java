package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.WorkRecord;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 处理记录 视图对象 record
 */
@Data
@AutoMapper(target = WorkRecord.class)
public class WorkRecordVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long workItemId;
    /** 1 记录 / 2 状态变更 / 3 推送 / 4 验收 */
    private Integer type;
    private String act;
    private String note;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createdAt;
}