package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 会议参与人 meeting_attendee
 */
@Data
@TableName("meeting_attendee")
public class MeetingAttendee implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    private Long meetingId;

    private Long memberId;

    /** 1 待参加 / 2 已参加 / 3 已取消 */
    private Integer status;

    /** 该参与人的钉钉日程事件 ID（按人记录；改期走更新接口） */
    private String dingtalkEventId;
}