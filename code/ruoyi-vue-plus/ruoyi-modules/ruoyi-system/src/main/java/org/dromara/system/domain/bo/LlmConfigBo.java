package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.LlmConfig;

import java.io.Serial;
import java.io.Serializable;

/**
 * 大模型配置 业务对象（保存时才带 apiKey 原文）
 */
@Data
@AutoMapper(target = LlmConfig.class, reverseConvertGenerate = false)
public class LlmConfigBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long ownerId;
    private String scope;
    private Integer enabled;
    private String provider;
    private String baseUrl;
    private String model;
    /** 密钥（只在保存时接收，不回显） */
    private String apiKey;
    private Integer timeoutSec;
}