package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大事记收录门槛 milestone_rule（§9.5 P9-17：改条件不改代码）
 * <p>condition 为 JSON 串，如 {"field":"alarm_lv","op":"=","value":"紧急"}</p>
 */
@Data
@TableName("milestone_rule")
public class MilestoneRule implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 规则所属类型（milestone/launch/alarm/incident/policy/external） */
    private String type;

    /** 触发条件 JSON 串（condition 是 MySQL 保留字，列名需反引号） */
    @com.baomidou.mybatisplus.annotation.TableField("`condition`")
    private String condition;

    /** 1 启用 / 0 停用 */
    private Integer enabled;

    /** 说明 */
    private String remark;

    private LocalDateTime updatedAt;
}