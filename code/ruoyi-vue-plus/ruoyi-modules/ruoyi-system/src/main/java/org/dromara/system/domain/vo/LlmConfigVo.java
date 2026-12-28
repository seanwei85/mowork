package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.LlmConfig;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大模型配置 视图对象（api_key 打码）
 */
@Data
@AutoMapper(target = LlmConfig.class)
public class LlmConfigVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long ownerId;
    /** personal / global */
    private String scope;
    private Integer enabled;
    private String provider;
    private String baseUrl;
    private String model;
    /** api_key 打码输出（永不出原文） */
    private String apiKeyMasked;
    /** 是否已配置 api_key（仅标记，不含内容） */
    private Boolean apiKeyConfigured;
    private Integer timeoutSec;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}