package org.dromara.system.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.system.domain.Member;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 成员 视图对象 member
 */
@Data
@AutoMapper(target = Member.class)
public class MemberVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String dingtalkUserid;
    private String unionid;
    private String name;
    private String dept;
    private Long deptId;
    private String title;
    private Long unitId;
    /** 冗余展示：单位名称 */
    private String unitName;
    private Integer role;
    private Integer status;
    private String avatar;
    private Integer active;
    private LocalDateTime hiredDate;
    private Long sysUserId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}