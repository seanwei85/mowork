package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.DcimAlarm;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * DCIM 告警 视图对象
 */
@Data
@AutoMapper(target = DcimAlarm.class)
public class DcimAlarmVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String alarmCode;
    private Integer severity;
    private String levelName;
    private String title;
    private String metric;
    private Long siteId;
    private Long deviceId;
    private LocalDateTime alarmTime;
    private Integer status;
    private Long woId;
    private String mergedTo;
    private LocalDateTime createdAt;

    // 冗余展示
    private String siteName;
    private String deviceName;
}