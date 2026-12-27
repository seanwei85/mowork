package org.dromara.system.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.dromara.system.domain.Member;

import java.io.Serial;
import java.io.Serializable;

/**
 * 成员 业务对象 member
 */
@Data
@AutoMapper(target = Member.class, reverseConvertGenerate = false)
public class MemberBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    @Size(max = 64, message = "钉钉 userId 长度不能超过{max}个字符")
    private String dingtalkUserid;

    @Size(max = 64, message = "unionId 长度不能超过{max}个字符")
    private String unionid;

    @Size(max = 64, message = "姓名长度不能超过{max}个字符")
    private String name;

    @Size(max = 128, message = "部门长度不能超过{max}个字符")
    private String dept;

    private Long deptId;

    @Size(max = 64, message = "职位长度不能超过{max}个字符")
    private String title;

    private Long unitId;

    /** 1 超管 / 2 管理员 / 3 成员 */
    private Integer role;

    /** 1 在职 / 0 离职禁用 */
    private Integer status;
}