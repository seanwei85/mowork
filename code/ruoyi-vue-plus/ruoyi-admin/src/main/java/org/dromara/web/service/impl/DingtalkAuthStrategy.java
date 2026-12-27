package org.dromara.web.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.hutool.core.util.ObjectUtil;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.constant.SystemConstants;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.exception.user.UserException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.system.api.model.LoginUser;
import org.dromara.system.domain.vo.MemberVo;
import org.dromara.system.domain.vo.SysClientVo;
import org.dromara.system.domain.vo.SysUserVo;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.service.IDingTalkService;
import org.dromara.system.service.IMemberService;
import org.dromara.web.domain.vo.LoginVo;
import org.dromara.web.service.IAuthStrategy;
import org.dromara.web.service.SysLoginService;
import org.springframework.stereotype.Service;

import java.io.Serial;
import java.io.Serializable;

/**
 * 钉钉免登策略（grantType=dingtalk）
 * <p>
 * 流程：前端在钉钉客户端内用 JSSDK 取 authCode → POST /auth/login
 * {clientId, grantType:"dingtalk", code:aAuthCode} → 这里 authCode → 钉钉 userId →
 * member 表按 dingtalk_userid 找对应平台账号 → 建 LoginUser 发 token。
 * <p>
 * 平台账号匹配：member.sys_user_id 优先；其次 sys_user.user_name = 钉钉 userId；
 * 都未命中 → 抛「未认领」提示（P11-4 身份认领：未匹配显示未认领）。
 */
@Slf4j
@Service("dingtalk" + IAuthStrategy.BASE_NAME)
@RequiredArgsConstructor
public class DingtalkAuthStrategy implements IAuthStrategy {

    private final SysLoginService loginService;
    private final SysUserMapper userMapper;
    private final IDingTalkService dingTalkService;
    private final IMemberService memberService;

    @Data
    public static class DingtalkLoginBody implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 钉钉 JSSDK 取到的免登 authCode */
        private String code;
        /** 兼容：钉钉 userId 直传（本地联调用） */
        private String dingtalkUserid;
    }

    @Override
    public LoginVo login(String body, SysClientVo client) {
        if (!dingTalkService.isConfigured()) {
            throw new ServiceException("钉钉应用未配置，无法免登");
        }
        DingtalkLoginBody lb = JsonUtils.parseObject(body, DingtalkLoginBody.class);
        if (lb == null) {
            throw new ServiceException("钉钉免登请求体为空");
        }
        String dingUserId = lb.getDingtalkUserid();
        if (StringUtils.isBlank(dingUserId)) {
            if (StringUtils.isBlank(lb.getCode())) {
                throw new ServiceException("钉钉免登缺少 authCode");
            }
            dingUserId = dingTalkService.getUserIdByAuthCode(lb.getCode());
        }
        if (StringUtils.isBlank(dingUserId)) {
            throw new ServiceException("钉钉免登失败：未取到 userId");
        }

        // 1. member 表找成员
        MemberVo member = memberService.selectByDingtalkUserid(dingUserId);
        Long sysUserId = null;
        if (member != null) {
            if (member.getStatus() != null && member.getStatus() == 0) {
                throw new ServiceException("该成员已离职/停用，无法登录");
            }
            sysUserId = member.getSysUserId();
            if (sysUserId == null) {
                // 兜底：按平台用户名 = 钉钉 userId 匹配
                SysUserVo u = userMapper.lambda()
                    .eq(org.dromara.system.domain.SysUser::getUserName, dingUserId)
                    .voOne();
                if (u != null) {
                    sysUserId = u.getUserId();
                }
            }
        } else {
            // member 表还没有 → 也按用户名兜底
            SysUserVo u = userMapper.lambda()
                .eq(org.dromara.system.domain.SysUser::getUserName, dingUserId)
                .voOne();
            if (u != null) {
                sysUserId = u.getUserId();
            }
        }
        if (sysUserId == null) {
            throw new ServiceException("未认领：钉钉用户 " + dingUserId + " 未绑定平台账号，请联系管理员");
        }

        SysUserVo user = userMapper.selectVoById(sysUserId);
        if (ObjectUtil.isNull(user)) {
            log.info("钉钉免登：平台账号不存在 userId={}", sysUserId);
            throw new UserException("user.not.exists", dingUserId);
        }
        if (SystemConstants.DISABLE.equals(user.getStatus())) {
            log.info("钉钉免登：平台账号已停用 userName={}", user.getUserName());
            throw new UserException("user.blocked", user.getUserName());
        }

        LoginUser loginUser = loginService.buildLoginUser(user);
        loginUser.setClientKey(client.getClientKey());
        loginUser.setDeviceType(client.getDeviceType());
        SaLoginParameter model = IAuthStrategy.buildLoginParameter(client);
        LoginHelper.login(loginUser, model);

        LoginVo loginVo = new LoginVo();
        loginVo.setAccessToken(StpUtil.getTokenValue());
        loginVo.setExpireIn(StpUtil.getTokenTimeout());
        loginVo.setClientId(client.getClientId());
        return loginVo;
    }
}