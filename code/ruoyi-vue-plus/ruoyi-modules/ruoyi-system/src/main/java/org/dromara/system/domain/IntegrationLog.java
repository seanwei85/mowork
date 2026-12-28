package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 集成日志 integration_log（§14 钉钉集成 P14-8 重试 / P14-6 配额 / 集成日志页）
 */
@Data
@TableName("integration_log")
public class IntegrationLog implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** todo / calendar / message / dcim */
    private String channel;

    /** work_item / meeting / alarm */
    private String bizType;

    private Long bizId;

    private String bizCode;

    /** 接收人（钉钉 userid 或姓名） */
    private String receiver;

    /** success / fail / merged */
    private String result;

    /** 错误码（钉钉返回码，如 400001 / Forbidden.AccessDenied...） */
    private String errCode;

    /** 错误详情 */
    private String errMsg;

    private LocalDateTime createdAt;

    /** 已重试次数 */
    private Integer retryCount;

    /** 最近重试时间 */
    private LocalDateTime lastRetryAt;
}