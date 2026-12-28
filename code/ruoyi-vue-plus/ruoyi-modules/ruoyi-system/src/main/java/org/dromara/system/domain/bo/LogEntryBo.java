package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.LogEntry;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * 工作日志条目 业务对象
 */
@Data
@AutoMapper(target = LogEntry.class, reverseConvertGenerate = false)
public class LogEntryBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    /** 归属人（服务端注入，不信任前端） */
    private Long ownerId;
    private LocalDate logDate;
    /** auto / manual */
    private String source;
    private Long workItemId;
    private String title;
    private String content;

    /** 查询条件：起止日期 */
    private LocalDate dateFrom;
    private LocalDate dateTo;
}