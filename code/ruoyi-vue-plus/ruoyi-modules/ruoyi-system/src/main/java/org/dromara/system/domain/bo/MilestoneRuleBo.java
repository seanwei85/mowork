package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.MilestoneRule;

import java.io.Serial;
import java.io.Serializable;

/**
 * 大事记门槛规则 业务对象（§9.5 P9-17）
 */
@Data
@AutoMapper(target = MilestoneRule.class, reverseConvertGenerate = false)
public class MilestoneRuleBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String type;
    /** 条件 JSON 串，如 {"field":"alarm_lv","op":"=","value":"紧急"} */
    private String condition;
    private Integer enabled;
    private String remark;
}