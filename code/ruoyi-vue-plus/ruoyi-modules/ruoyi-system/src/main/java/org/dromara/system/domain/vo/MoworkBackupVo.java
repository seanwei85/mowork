package org.dromara.system.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 自动备份历史 VO（列表不返回 payload 大字段，详情/恢复才取）
 */
@Data
public class MoworkBackupVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    private String kind;

    private String label;

    private Integer itemCount;

    private Long createdBy;

    private LocalDateTime createdAt;
}