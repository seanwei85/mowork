package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Broadcast;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 广播 业务对象
 */
@Data
@AutoMapper(target = Broadcast.class, reverseConvertGenerate = false)
public class BroadcastBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String title;
    private String content;
    /** all / unit / members */
    private String scope;
    private String scopeTarget;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private Integer pinned;
    /** 有效期天数（1/3/7/15/30），传入时自动推算 endAt */
    private Integer validDays;
}