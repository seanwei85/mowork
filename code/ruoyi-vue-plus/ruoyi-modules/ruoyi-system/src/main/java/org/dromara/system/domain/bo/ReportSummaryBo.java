package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.ReportSummary;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * 工作小结 业务对象（§10 P10-7）
 */
@Data
@AutoMapper(target = ReportSummary.class, reverseConvertGenerate = false)
public class ReportSummaryBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String title;
    private String major;
    private LocalDate summaryDate;
    /** day / week / month / stage */
    private String type;
    /** 富文本 HTML */
    private String content;
    private String gain;
}