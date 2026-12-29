package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 自动备份历史 mowork_backup（§13 P13-4：开关/频率/保留份数/历史恢复）
 */
@Data
@TableName("mowork_backup")
public class MoworkBackup implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** auto 自动 / manual 手动 */
    private String kind;

    /** 触发说明（auto: every-change / manual） */
    private String label;

    /** 备份记录条数 */
    private Integer itemCount;

    /** 完整 JSON 备份（脱敏后的全量数据） */
    private String payload;

    /** 触发人 member.id（auto 可空） */
    private Long createdBy;

    private LocalDateTime createdAt;
}