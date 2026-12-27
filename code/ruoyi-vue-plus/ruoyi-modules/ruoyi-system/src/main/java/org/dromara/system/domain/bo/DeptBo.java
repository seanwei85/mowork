package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.dromara.system.domain.Dept;

import java.io.Serial;
import java.io.Serializable;

/**
 * 组织树 业务对象 dept
 */
@Data
@AutoMapper(target = Dept.class, reverseConvertGenerate = false)
public class DeptBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 上级节点；顶层传 null 或不传 */
    private Long parentId;

    @NotNull(message = "所属单位不能为空")
    private Long unitId;

    @NotBlank(message = "部门名称不能为空")
    @Size(max = 128, message = "部门名称长度不能超过{max}个字符")
    private String name;

    /** 组长/负责人（可为空） */
    private Long leaderId;

    private Integer sort;

    /** 1 启用 / 0 停用 */
    private Integer status;
}