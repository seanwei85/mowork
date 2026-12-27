package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.dromara.system.domain.DictUnit;

import java.io.Serial;
import java.io.Serializable;

/**
 * 单位字典 业务对象 dict_unit
 */
@Data
@AutoMapper(target = DictUnit.class, reverseConvertGenerate = false)
public class DictUnitBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    @NotBlank(message = "单位编码不能为空")
    @Size(max = 32, message = "单位编码长度不能超过{max}个字符")
    private String code;

    @NotBlank(message = "单位名称不能为空")
    @Size(max = 64, message = "单位名称长度不能超过{max}个字符")
    private String name;

    private Integer sort;

    /** 1 启用 / 0 停用 */
    private Integer status;

    @Size(max = 200, message = "说明长度不能超过{max}个字符")
    private String remark;
}