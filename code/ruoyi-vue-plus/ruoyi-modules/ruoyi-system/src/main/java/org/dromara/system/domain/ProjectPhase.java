package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 项目阶段 project_phase（§7 在建项目；§15）
 */
@Data
@TableName("project_phase")
public class ProjectPhase implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    private Long projectId;

    /** 阶段名 */
    private String name;

    /** 顺序号 */
    private Integer seq;

    private LocalDate planStart;

    private LocalDate planEnd;

    private LocalDateTime actualStart;

    private LocalDateTime actualEnd;

    /** 阶段进度 % */
    private Integer progress;
}