package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.WorkItem;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * 工作项 业务对象 work_item（列表筛选 + 增改共用）
 */
@Data
@AutoMapper(target = WorkItem.class, reverseConvertGenerate = false)
public class WorkItemBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 编号（新增时为空 → 服务端生成） */
    private String code;

    /** 1 待办 / 2 问题 / 3 工单 */
    private Integer type;

    private String title;

    private Integer priority;

    /** 1 在办 / 2 待验收 / 3 已闭环 */
    private Integer status;

    private Long siteId;

    private Long deviceId;

    private Long projectId;

    private Long assigneeId;

    private Long createdBy;

    private LocalDate dueDate;

    private String source;

    private String srcRef;

    private Integer ddStatus;

    private Integer isRepeat;

    private Integer repeatUnit;

    private String repeatRule;

    private Long meetingId;

    private Integer deleted;

    // ---- 筛选专用（不落库） ----
    /** 业务视图：mine 我的待办 / work 工单中心 / issue 问题销项 */
    private String view;
    /** 当前登录人 member.id（服务端注入，不信任前端） */
    private Long currentMemberId;
    /** 逾期筛选：true 只看逾期 */
    private Boolean overdueOnly;
    /** 停滞筛选：true 只看停滞 7 天+ */
    private Boolean stalledOnly;
    /** 未闭环筛选：true 只看未闭环（status != 3），看板 KPI「进行中」下钻用 */
    private Boolean openOnly;

    /** 只看今天到期（工作台「今日待办」下钻） */
    private Boolean dueTodayOnly;

    /** 只看今天有会议来源（工作台「今日日程」下钻） */
    private Boolean meetingTodayOnly;
    /** 关键字（编号/标题/来源） */
    private String keyword;
    /** 需要排除的关闭态（我的待办默认排除已闭环） */
    private Boolean includeClosed;
    /** 参与人视角：我的待办里包含我作为参与人的工单 */
    private Boolean withParticipation;
}