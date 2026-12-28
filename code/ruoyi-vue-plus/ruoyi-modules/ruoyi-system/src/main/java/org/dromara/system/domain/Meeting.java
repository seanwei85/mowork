package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 会议 meeting（§8 会议与日程；Phase 4 用于工作台提前提醒条 / 今日日程，Phase 5 接钉钉日程）
 */
@Data
@TableName("meeting")
public class Meeting implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 会议号 ME- */
    private String code;

    private String title;

    private Long projectId;

    /** 主持人 member.id */
    private Long hostId;

    private LocalDateTime startAt;

    private LocalDateTime endAt;

    private String location;

    private String dingtalkEventId;

    /** 钉钉日程事件 ID（按人记录：memberId -> eventId，JSON） */
    private String dingtalkEventIds;

    private String xClientToken;

    /** 0 未同步 / 1 已同步 / 2 失败 */
    private Integer ddSync;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}