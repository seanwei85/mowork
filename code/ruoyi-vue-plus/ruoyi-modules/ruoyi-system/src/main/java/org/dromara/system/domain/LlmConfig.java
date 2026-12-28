package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大模型配置 llm_config（§15.3；api_key 仅后端存，任何查询接口返回时打码）
 */
@Data
@TableName("llm_config")
public class LlmConfig implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 归属人；全局配置可空 */
    private Long ownerId;

    /** personal / global */
    private String scope;

    /** 是否启用大模型生成 */
    private Integer enabled;

    private String provider;

    private String baseUrl;

    private String model;

    /** 密钥（仅后端存，永不出接口） */
    private String apiKey;

    private Integer timeoutSec;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}