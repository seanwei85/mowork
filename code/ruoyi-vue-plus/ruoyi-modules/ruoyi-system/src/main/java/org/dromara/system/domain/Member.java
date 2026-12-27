package org.dromara.system.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 成员 member（钉钉通讯录同步，对应《数据库设计.md》§1）
 */
@Data
@TableName("member")
public class Member implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id")
    private Long id;

    /** 钉钉 userId（免登主键，唯一） */
    private String dingtalkUserid;

    /** 钉钉 unionId（待办接口用，唯一可空） */
    private String unionid;

    /** 姓名 */
    private String name;

    /** 部门（展示文本，钉钉同步） */
    private String dept;

    /** 组织树归属 dept.id */
    private Long deptId;

    /** 职位 */
    private String title;

    /** 所属单位 dict_unit.id */
    private Long unitId;

    /** 1 超管 / 2 管理员 / 3 成员 */
    private Integer role;

    /** 1 在职 / 0 离职禁用 */
    private Integer status;

    /** 头像 */
    private String avatar;

    /** 钉钉侧 active 标记 */
    private Integer active;

    /** 入职时间 */
    private LocalDateTime hiredDate;

    /** 关联平台账号 sys_user.user_id */
    private Long sysUserId;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}