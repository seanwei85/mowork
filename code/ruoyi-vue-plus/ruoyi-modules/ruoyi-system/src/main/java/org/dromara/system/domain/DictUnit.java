package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 单位字典 dict_unit（4 类可扩展：设施中心 / 运维单位 / 质保单位 / 维保单位）
 * 对应《数据库设计.md》§13
 */
@Data
@TableName("dict_unit")
public class DictUnit implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id")
    private Long id;

    /** 编码（唯一） */
    private String code;

    /** 名称 */
    private String name;

    /** 排序 */
    private Integer sort;

    /** 1 启用 / 0 停用 */
    private Integer status;

    /** 1 内置 4 类（不可删）/ 0 新增 */
    private Integer isBuiltin;

    /** 说明 */
    private String remark;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}