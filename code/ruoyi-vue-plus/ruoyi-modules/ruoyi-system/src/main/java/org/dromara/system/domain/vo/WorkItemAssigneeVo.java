package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.WorkItemAssignee;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工单参与人 视图对象 work_item_assignee
 */
@Data
@AutoMapper(target = WorkItemAssignee.class)
public class WorkItemAssigneeVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long workItemId;
    private Long assigneeId;
    private String subtaskDesc;
    /** 1 待处理 / 2 处理中 / 3 已完成 */
    private Integer status;
    private LocalDateTime finishedAt;
    private String finishNote;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 冗余展示 */
    private String assigneeName;
}