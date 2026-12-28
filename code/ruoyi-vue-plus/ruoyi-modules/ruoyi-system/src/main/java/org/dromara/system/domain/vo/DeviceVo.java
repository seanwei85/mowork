package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Device;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 设备 视图对象 device
 */
@Data
@AutoMapper(target = Device.class)
public class DeviceVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String dcimId;
    private Long siteId;
    private String name;
    private String type;
    private String model;
    private Long ownerId;
    private LocalDateTime syncAt;
}