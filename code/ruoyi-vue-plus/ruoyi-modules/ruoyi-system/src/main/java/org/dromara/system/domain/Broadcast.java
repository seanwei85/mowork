package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 广播 broadcast（跑马灯数据源，需求 §12）
 */
@Data
@TableName("broadcast")
public class Broadcast implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 关联若依 sys_notice.notice_id（Phase 10 A1：公告主体在 sys_notice） */
    private Long noticeId;

    private String title;

    private String content;

    /** all 全体 / unit 本单位 / members 指定人员 */
    private String scope;

    /** unit=单位ID / members=memberID逗号串 */
    private String scopeTarget;

    /** 生效开始 */
    private LocalDateTime startAt;

    /** 生效结束（NULL = 长期） */
    private LocalDateTime endAt;

    /** 置顶 1/0 */
    private Integer pinned;

    /** 1 生效 / 0 撤回 */
    private Integer status;

    private Long createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}