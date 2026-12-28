package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Project;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 项目 视图对象 project
 */
@Data
@AutoMapper(target = Project.class)
public class ProjectVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String name;
    /** 1 新建 / 2 改造 */
    private Integer type;
    private BigDecimal budget;
    private Long ownerId;
    private String ownerName;
    private LocalDate planStart;
    private LocalDate planEnd;
    private Integer progress;
    /** 1 在建 / 2 已完工 / 0 暂停 */
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}