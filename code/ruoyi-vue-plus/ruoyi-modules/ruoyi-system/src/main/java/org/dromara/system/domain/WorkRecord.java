package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 处理记录 record（只追加，数据库层禁 UPDATE/DELETE，对应《数据库设计.md》§8）
 */
@Data
@TableName("record")
public class WorkRecord implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    private Long workItemId;

    /** 1 记录 / 2 状态变更 / 3 推送 / 4 验收 */
    private Integer type;

    /** 动作 */
    private String act;

    /** 说明 */
    private String note;

    private Long operatorId;

    /** 操作人姓名快照 */
    private String operatorName;

    private LocalDateTime createdAt;
}