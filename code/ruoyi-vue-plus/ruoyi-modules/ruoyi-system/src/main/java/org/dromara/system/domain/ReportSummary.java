package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 工作小结 report_summary（§10 P10-7）
 * <p>富文本（加粗/列表/表格），可被报表引用；字段：标题 / 专业 / 日期 / 类型（日/周/月/阶段）/ 正文 / 问题与收获</p>
 */
@Data
@TableName("report_summary")
public class ReportSummary implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 标题 */
    private String title;

    /** 专业（暖通/电气/弱电/消防 等，可为空） */
    private String major;

    /** 日期（归属日，报表按此引用） */
    private LocalDate summaryDate;

    /** 类型：day 日 / week 周 / month 月 / stage 阶段 */
    private String type;

    /** 正文富文本 HTML */
    private String content;

    /** 问题与收获 */
    private String gain;

    /** 归属人 member.id */
    private Long ownerId;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}