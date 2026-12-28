package org.dromara.system.domain.vo;

import lombok.Data;
import org.dromara.system.domain.ProjectPhase;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 项目阶段 视图对象
 */
@Data
public class ProjectPhaseVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long projectId;
    private String name;
    private Integer seq;
    private LocalDate planStart;
    private LocalDate planEnd;
    private LocalDateTime actualStart;
    private LocalDateTime actualEnd;
    private Integer progress;
}