package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 大事记 milestone（§9.5 年度台账；auto 自动收录 / manual 手动添加）
 */
@Data
@TableName("milestone")
public class Milestone implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 年度（按 event_date 冗余） */
    private Integer year;

    /** 发生日期 */
    private LocalDate eventDate;

    /** milestone 里程碑 / launch 投运 / alarm 告警 / incident 违规事故 / policy 制度人事 / external 外事检查 */
    private String type;

    /** major 重大 / important 重要 / normal 一般 */
    private String level;

    /** 标题 */
    private String title;

    /** 内容 */
    private String content;

    /** auto 自动收录 / manual 手动添加 */
    private String source;

    /** auto 去重键（事项号 / 项目号 / 告警号）；manual 为 NULL */
    private String refKey;

    private Long workItemId;

    private Long projectId;

    private Long alarmId;

    /** 佐证附件（json 串） */
    private String attachments;

    private Long createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    /** 软删除 0/1 */
    private Integer deleted;
}