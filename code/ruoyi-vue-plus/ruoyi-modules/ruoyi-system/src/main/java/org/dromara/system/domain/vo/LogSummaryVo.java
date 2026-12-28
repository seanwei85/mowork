package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.LogSummary;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工作日志总结 视图对象
 */
@Data
@AutoMapper(target = LogSummary.class)
public class LogSummaryVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long ownerId;
    /** day / week / month */
    private String kind;
    private String periodKey;
    private String content;
    private Integer revision;
    /** rule / llm */
    private String generatedBy;
    /** 是否降级生成（llm 失败转规则模板） */
    private String degradeReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}