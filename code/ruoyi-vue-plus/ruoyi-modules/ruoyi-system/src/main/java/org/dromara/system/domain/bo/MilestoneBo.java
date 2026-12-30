package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Milestone;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * 大事记 业务对象（§9.5 P9-11 手动添加）
 */
@Data
@AutoMapper(target = Milestone.class, reverseConvertGenerate = false)
public class MilestoneBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private LocalDate eventDate;
    /** milestone/launch/alarm/incident/policy/external */
    private String type;
    /** major/important/normal */
    private String level;
    private String title;
    private String content;
    private Long workItemId;
    private Long projectId;
    private Long alarmId;
    /** 佐证附件：ossId 逗号串（Phase10 B2 接 OSS） */
    private String attachments;
}