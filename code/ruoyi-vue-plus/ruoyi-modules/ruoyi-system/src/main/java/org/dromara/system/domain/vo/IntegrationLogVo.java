package org.dromara.system.domain.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 集成日志 VO（集成日志页列表 + 错误详情）
 */
@Data
public class IntegrationLogVo implements Serializable {

    private Long id;

    private String channel;

    private String bizType;

    private Long bizId;

    private String bizCode;

    private String receiver;

    /** success / fail / merged */
    private String result;

    private String errCode;

    private String errMsg;

    private LocalDateTime createdAt;

    private Integer retryCount;

    private LocalDateTime lastRetryAt;

    /** 重试按钮可用（fail 且未超过 3 次重试） */
    private Boolean retryable;
}