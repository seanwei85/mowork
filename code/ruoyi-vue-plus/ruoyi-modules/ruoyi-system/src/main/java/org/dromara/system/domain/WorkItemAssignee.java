package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工单参与人 work_item_assignee（多人协作，每人一行独立状态，对应《数据库设计.md》§7）
 */
@Data
@TableName("work_item_assignee")
public class WorkItemAssignee implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    private Long workItemId;

    private Long assigneeId;

    /** 分工说明 */
    private String subtaskDesc;

    /** 1 待处理 / 2 处理中 / 3 已完成 */
    private Integer status;

    private LocalDateTime finishedAt;

    private String finishNote;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}