package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 工作日志条目 log_entry（§15.1）
 */
@Data
@TableName("log_entry")
public class LogEntry implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    private Long ownerId;

    private LocalDate logDate;

    /** auto 系统事项自动记录 / manual 手动添加 */
    private String source;

    private Long workItemId;

    private String title;

    private String content;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}