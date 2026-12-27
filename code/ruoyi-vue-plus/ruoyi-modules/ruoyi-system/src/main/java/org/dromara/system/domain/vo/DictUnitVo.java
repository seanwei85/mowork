package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.DictUnit;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 单位字典 视图对象 dict_unit
 */
@Data
@AutoMapper(target = DictUnit.class)
public class DictUnitVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String code;
    private String name;
    private Integer sort;
    private Integer status;
    private Integer isBuiltin;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}