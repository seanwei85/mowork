package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Dept;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 组织树 视图对象 dept
 */
@Data
@AutoMapper(target = Dept.class)
public class DeptVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long parentId;
    private Long unitId;
    /** 冗余展示：单位名称（join 填充，非表字段） */
    private String unitName;
    private String name;
    private Long leaderId;
    private String path;
    private Integer sort;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 树形结构用（非表字段） */
    private List<DeptVo> children = new ArrayList<>();
}