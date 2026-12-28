package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 项目 project（对应《数据库设计.md》§4）
 */
@Data
@TableName("project")
public class Project implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    private String name;

    /** 1 新建 / 2 改造 */
    private Integer type;

    /** 预算（万元） */
    private BigDecimal budget;

    private Long ownerId;

    private LocalDate planStart;

    private LocalDate planEnd;

    private Integer progress;

    /** 1 在建 / 2 已完工 / 0 暂停 */
    private Integer status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}