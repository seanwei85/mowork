package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 设备 device（DCIM 只读镜像，对应《数据库设计.md》§3）
 */
@Data
@TableName("device")
public class Device implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** DCIM 侧设备编号 */
    private String dcimId;

    private Long siteId;

    private String name;

    /** 设备类型（精密空调/UPS/传感器…） */
    private String type;

    /** 型号 */
    private String model;

    /** 默认责任人 */
    private Long ownerId;

    private LocalDateTime syncAt;
}