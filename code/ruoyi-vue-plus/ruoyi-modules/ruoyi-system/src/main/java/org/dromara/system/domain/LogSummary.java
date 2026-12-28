package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工作日志总结 log_summary（§15.2）
 */
@Data
@TableName("log_summary")
public class LogSummary implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    private Long ownerId;

    /** day / week / month */
    private String kind;

    /** 周期键：2026-12-27 / 2026-W52 / 2026-12 */
    private String periodKey;

    /** 总结正文（Markdown） */
    private String content;

    /** 修订版本号，每次保存 +1 */
    private Integer revision;

    /** rule / llm */
    private String generatedBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}