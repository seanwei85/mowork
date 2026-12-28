package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 工作项 work_item（待办 / 问题 / 工单 三合一，对应《数据库设计.md》§6）
 */
@Data
@TableName("work_item")
public class WorkItem implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 编号 WO- / IS- / TK- */
    private String code;

    /** 1 待办 / 2 问题 / 3 工单 */
    private Integer type;

    /** 事项描述 */
    private String title;

    /** 1 高 / 2 中 / 3 低 */
    private Integer priority;

    /** 1 在办 / 2 待验收 / 3 已闭环 */
    private Integer status;

    private Long siteId;

    private Long deviceId;

    private Long projectId;

    /** 责任人（闭环人） */
    private Long assigneeId;

    /** 派单人（业务树「我派的单」口径） */
    private Long createdBy;

    private LocalDate dueDate;

    /** 来源 */
    private String source;

    /** 来源引用（告警号等） */
    private String srcRef;

    /** 钉钉推送 0 未推 / 1 已推 / 2 失败 */
    private Integer ddStatus;

    /** 钉钉待办幂等键（业务类型_业务ID，稳定） */
    private String ddSourceId;

    /** 最近推送钉钉时间 */
    private LocalDateTime ddPushedAt;

    /** 是否周期 0 否 / 1 是（列名避开 MySQL 保留字 repeat） */
    private Integer isRepeat;

    /** 1 周 / 2 月 / 3 季度 / 4 半年 */
    private Integer repeatUnit;

    /** 周期规则，如 wd=5;time=17:00 / md=31 / q=2;md=15 */
    private String repeatRule;

    /** 由会议决议产生时回引 */
    private Long meetingId;

    /** 软删除 */
    private Integer deleted;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}