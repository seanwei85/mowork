package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Broadcast;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 广播 视图对象 broadcast
 */
@Data
@AutoMapper(target = Broadcast.class)
public class BroadcastVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String title;
    private String content;
    private String scope;
    private String scopeTarget;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private Integer pinned;
    private Integer status;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}