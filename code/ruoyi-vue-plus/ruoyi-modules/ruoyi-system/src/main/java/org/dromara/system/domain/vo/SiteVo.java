package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Site;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 机房 视图对象 site
 */
@Data
@AutoMapper(target = Site.class)
public class SiteVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String dcimId;
    private String name;
    private String building;
    private String floor;
    private LocalDateTime syncAt;
}