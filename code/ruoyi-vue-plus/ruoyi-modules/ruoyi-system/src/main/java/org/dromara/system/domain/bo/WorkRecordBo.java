package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.WorkRecord;

import java.io.Serial;
import java.io.Serializable;

/**
 * 处理记录 业务对象（只追加，无删除/修改接口）
 */
@Data
@AutoMapper(target = WorkRecord.class, reverseConvertGenerate = false)
public class WorkRecordBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long workItemId;
    /** 1 记录 / 2 状态变更 / 3 推送 / 4 验收 */
    private Integer type;
    private String act;
    private String note;
}