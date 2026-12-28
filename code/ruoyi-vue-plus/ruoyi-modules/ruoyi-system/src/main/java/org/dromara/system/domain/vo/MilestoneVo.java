package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Milestone;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 大事记 视图对象（引用事项不复制业务字段，仅带展示用名称）
 */
@Data
@AutoMapper(target = Milestone.class)
public class MilestoneVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Integer year;
    private LocalDate eventDate;
    private String type;
    private String level;
    private String title;
    private String content;
    private String source;
    private String refKey;
    private Long workItemId;
    private Long projectId;
    private Long alarmId;
    private String attachments;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 关联展示（只读引用） */
    private String refLabel;
    private String refCode;
    private String refTitle;
}