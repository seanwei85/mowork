package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 组织树 dept（单位 → 部门/班组，自关联）
 * 对应《数据库设计.md》§14
 */
@Data
@TableName("dept")
public class Dept implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id")
    private Long id;

    /** 上级节点；顶层为 NULL */
    private Long parentId;

    /** 所属单位 FK -> dict_unit.id */
    private Long unitId;

    /** 部门/班组名 */
    private String name;

    /** 组长/负责人 FK -> member.id（member 表 Phase 2 建，先可空） */
    private Long leaderId;

    /** 物化路径，如 /1/5/12/ ；子树查询用 LIKE 前缀 */
    private String path;

    /** 排序 */
    private Integer sort;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}