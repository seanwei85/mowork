package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.system.domain.Member;
import org.dromara.system.mapper.MemberMapper;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 当前登录人 → 成员（member）解析
 * <p>
 * 解析顺序：
 * 1. `member.sys_user_id = 当前 sys_user.user_id`
 * 2. `member.dingtalk_userid = 当前登录用户名`（Phase 1 免登/认领时的兜底绑定）
 * 3. 超管可显式指定（甲方管理员「以某人视角查看」，仅超管可用）
 * <p>
 * 找不到 → 返回 null（列表类接口按「无归属」处理）；需要归属的写操作抛业务异常。
 */
@RequiredArgsConstructor
@Component
public class MoworkUserContext {

    private final MemberMapper memberMapper;

    /**
     * 取当前登录人对应的 member.id，取不到返回 null。
     *
     * @param overrideForAdmin 超管显式指定的 memberId（非超管传 null，会被忽略）
     */
    public Long currentMemberId(Long overrideForAdmin) {
        Long uid = LoginHelper.getUserId();
        if (uid != null) {
            List<Member> bySys = memberMapper.selectList(new LambdaQueryWrapper<Member>()
                .eq(Member::getSysUserId, uid).last("LIMIT 1"));
            if (!bySys.isEmpty()) {
                return bySys.get(0).getId();
            }
        }
        String username = LoginHelper.getUsername();
        if (username != null && !username.isBlank()) {
            List<Member> byDing = memberMapper.selectList(new LambdaQueryWrapper<Member>()
                .eq(Member::getDingtalkUserid, username).last("LIMIT 1"));
            if (!byDing.isEmpty()) {
                return byDing.get(0).getId();
            }
        }
        if (overrideForAdmin != null && LoginHelper.isSuperAdmin()) {
            if (memberMapper.selectById(overrideForAdmin) == null) {
                throw new ServiceException("指定的成员不存在：" + overrideForAdmin);
            }
            return overrideForAdmin;
        }
        return null;
    }

    /** 必须取到 member.id，取不到抛异常 */
    public Long requireMemberId(Long overrideForAdmin) {
        Long id = currentMemberId(overrideForAdmin);
        if (id == null) {
            throw new ServiceException("当前登录账号未绑定成员档案，请联系管理员在「成员通讯录」中绑定");
        }
        return id;
    }

    /** 是否超管 */
    public boolean isSuperAdmin() {
        return LoginHelper.isSuperAdmin();
    }
}