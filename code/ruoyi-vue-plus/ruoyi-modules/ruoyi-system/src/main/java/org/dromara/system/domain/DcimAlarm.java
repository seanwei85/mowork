package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * DCIM 告警镜像 dcim_alarm（平台侧只读，DCIM 同步）
 */
@Data
@TableName("dcim_alarm")
public class DcimAlarm implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 告警号 AG- */
    private String alarmCode;

    /** 1 紧急 / 2 重要 / 3 提示 */
    private Integer severity;

    private String levelName;

    private String title;

    /** 实测值/阈值 */
    private String metric;

    private Long siteId;

    private Long deviceId;

    private LocalDateTime alarmTime;

    /** 1 待处理 / 2 已转工单 / 3 已合并 / 4 已恢复 */
    private Integer status;

    /** 转化出的工单 */
    private Long woId;

    private String mergedTo;

    private LocalDateTime createdAt;
}