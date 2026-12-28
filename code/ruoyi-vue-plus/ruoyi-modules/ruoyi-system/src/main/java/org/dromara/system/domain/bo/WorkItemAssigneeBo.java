package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.WorkItemAssignee;

import java.io.Serial;
import java.io.Serializable;

/**
 * 工单参与人 业务对象
 */
@Data
@AutoMapper(target = WorkItemAssignee.class, reverseConvertGenerate = false)
public class WorkItemAssigneeBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long workItemId;
    private Long assigneeId;
    private String subtaskDesc;
    /** 1 待处理 / 2 处理中 / 3 已完成 */
    private Integer status;
    private String finishNote;
}