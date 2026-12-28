package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.LogEntry;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 工作日志条目 视图对象
 */
@Data
@AutoMapper(target = LogEntry.class)
public class LogEntryVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long ownerId;
    private LocalDate logDate;
    /** auto / manual */
    private String source;
    private Long workItemId;
    private String title;
    private String content;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 冗余展示：关联事项编号/标题 */
    private String workItemCode;
    private String workItemTitle;
}