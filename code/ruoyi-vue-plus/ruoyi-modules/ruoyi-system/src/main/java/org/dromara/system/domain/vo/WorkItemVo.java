package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.WorkItem;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 工作项 视图对象 work_item
 */
@Data
@AutoMapper(target = WorkItem.class)
public class WorkItemVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String code;
    /** 1 待办 / 2 问题 / 3 工单 */
    private Integer type;
    private String title;
    private Integer priority;
    /** 1 在办 / 2 待验收 / 3 已闭环 */
    private Integer status;
    private Long siteId;
    private Long deviceId;
    private Long projectId;
    private Long assigneeId;
    private Long createdBy;
    private LocalDate dueDate;
    private String source;
    private String srcRef;
    private Integer ddStatus;
    private Integer isRepeat;
    private Integer repeatUnit;
    private String repeatRule;
    private Long meetingId;
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // ---- 冗余展示字段（列表/详情） ----
    private String assigneeName;
    private String createdByName;
    private String siteName;
    private String deviceName;
    private String projectName;
    /** 是否逾期：due_date < 今天 且 status != 3 且 deleted = 0 */
    private Boolean overdue;
    /** 多人协作：参与人总数 / 已完成数（无参与人时为 null） */
    private Integer assigneeTotal;
    private Integer assigneeDone;
    /** 停滞：未闭环且 updated_at 距今 >= 7 天 */
    private Boolean stalled;
    /** 当前登录人是否为该事项责任人（前端「开始下一轮」仅负责人可见，V3-6） */
    private Boolean isOwner;
}