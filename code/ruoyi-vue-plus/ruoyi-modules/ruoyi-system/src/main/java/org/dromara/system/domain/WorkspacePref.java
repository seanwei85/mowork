package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 工作台偏好 workspace_pref（天气设置：开关/城市/经纬度/刷新间隔/缓存）
 */
@Data
@TableName("workspace_pref")
public class WorkspacePref implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 归属人 member.id */
    private Long ownerId;

    /** 天气开关 1 开 / 0 关 */
    private Integer weatherEnabled;

    private String city;

    private BigDecimal lat;

    private BigDecimal lon;

    /** 刷新间隔（分钟）15/30/60 */
    private Integer refreshMin;

    /** 最近一次天气结果 JSON（断网时展示「离线·上次结果」） */
    private String weatherCache;

    private LocalDateTime weatherCachedAt;

    /** §13 P13-6 提醒方式：页面内弹窗 1 开 / 0 关 */
    private Integer notifyPopup;

    /** §13 P13-6 提醒方式：提示音 1 开 / 0 关 */
    private Integer notifySound;

    /** §13 P13-6 提醒方式：系统通知 1 开 / 0 关 */
    private Integer notifySystem;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}