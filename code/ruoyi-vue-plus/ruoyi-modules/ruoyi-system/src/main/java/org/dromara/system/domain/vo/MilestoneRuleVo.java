package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.MilestoneRule;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大事记门槛规则 视图对象
 */
@Data
@AutoMapper(target = MilestoneRule.class)
public class MilestoneRuleVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String type;
    private String condition;
    private Integer enabled;
    private String remark;
    private LocalDateTime updatedAt;
}