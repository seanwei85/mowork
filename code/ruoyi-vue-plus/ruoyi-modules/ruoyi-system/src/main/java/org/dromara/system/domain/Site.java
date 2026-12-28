package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 机房 site（DCIM 只读镜像，对应《数据库设计.md》§2）
 */
@Data
@TableName("site")
public class Site implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** DCIM 侧机房编号 */
    private String dcimId;

    private String name;

    private String building;

    private String floor;

    private LocalDateTime syncAt;
}