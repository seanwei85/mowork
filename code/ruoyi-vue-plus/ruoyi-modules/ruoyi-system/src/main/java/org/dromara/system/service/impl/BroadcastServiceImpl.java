package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.enums.PushSourceEnum;
import org.dromara.common.core.enums.PushTypeEnum;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.api.MessageService;
import org.dromara.system.api.domain.PushPayloadDTO;
import org.dromara.system.domain.Broadcast;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.SysNotice;
import org.dromara.system.domain.bo.BroadcastBo;
import org.dromara.system.domain.vo.BroadcastVo;
import org.dromara.system.mapper.BroadcastMapper;
import org.dromara.system.mapper.MemberMapper;
import org.dromara.system.mapper.SysNoticeMapper;
import org.dromara.system.service.IBroadcastService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 广播 服务实现（§12）
 */
@RequiredArgsConstructor
@Service
public class BroadcastServiceImpl implements IBroadcastService {

    private final BroadcastMapper broadcastMapper;
    private final MemberMapper memberMapper;
    private final SysNoticeMapper noticeMapper;
    private final MessageService messageService;

    @Override
    public List<BroadcastVo> active(Long memberId) {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        List<Broadcast> list = broadcastMapper.selectList(new LambdaQueryWrapper<Broadcast>()
            .eq(Broadcast::getStatus, 1)
            .and(w -> w.isNull(Broadcast::getStartAt).or().le(Broadcast::getStartAt, now))
            .and(w -> w.isNull(Broadcast::getEndAt).or().ge(Broadcast::getEndAt, now))
            .orderByDesc(Broadcast::getPinned)
            .orderByDesc(Broadcast::getStartAt)
            .orderByDesc(Broadcast::getId));
        // 范围过滤：all 全体 / unit 本单位 / members 指定人员（按通讯录归属）
        Member me = memberId == null ? null : memberMapper.selectById(memberId);
        List<Broadcast> visible = list.stream().filter(b -> {
            String scope = b.getScope() == null ? "all" : b.getScope();
            if ("all".equals(scope)) {
                return true;
            }
            if (me == null) {
                return false;
            }
            if ("unit".equals(scope)) {
                return me.getUnitId() != null && String.valueOf(me.getUnitId()).equals(StringUtils.trimToEmpty(b.getScopeTarget()));
            }
            if ("members".equals(scope)) {
                String t = StringUtils.trimToEmpty(b.getScopeTarget());
                if (t.isEmpty()) {
                    return false;
                }
                for (String s : t.split(",")) {
                    if (s.trim().equals(String.valueOf(me.getId()))) {
                        return true;
                    }
                }
                return false;
            }
            return false;
        }).collect(Collectors.toList());
        return toVo(visible);
    }

    @Override
    public List<BroadcastVo> selectAll() {
        List<Broadcast> list = broadcastMapper.selectList(new LambdaQueryWrapper<Broadcast>()
            .orderByDesc(Broadcast::getPinned)
            .orderByDesc(Broadcast::getStartAt)
            .orderByDesc(Broadcast::getId));
        return toVo(list);
    }

    private List<BroadcastVo> toVo(List<Broadcast> list) {
        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> names = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
        List<BroadcastVo> out = new ArrayList<>();
        for (Broadcast b : list) {
            BroadcastVo v = new BroadcastVo();
            v.setId(b.getId());
            v.setTitle(b.getTitle());
            v.setContent(b.getContent());
            v.setScope(b.getScope());
            v.setScopeTarget(b.getScopeTarget());
            v.setStartAt(b.getStartAt());
            v.setEndAt(b.getEndAt());
            v.setPinned(b.getPinned());
            v.setStatus(b.getStatus());
            v.setCreatedBy(b.getCreatedBy());
            v.setCreatedByName(names.get(b.getCreatedBy()));
            v.setCreatedAt(b.getCreatedAt());
            v.setUpdatedAt(b.getUpdatedAt());
            out.add(v);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long publish(BroadcastBo bo, Long operatorMemberId) {
        if (bo == null || StringUtils.isBlank(bo.getTitle())) {
            throw new ServiceException("广播标题不能为空");
        }
        if (StringUtils.isBlank(bo.getContent())) {
            throw new ServiceException("广播内容不能为空");
        }
        String scope = StringUtils.isBlank(bo.getScope()) ? "all" : bo.getScope().trim();
        if (!Objects.equals(scope, "all") && !Objects.equals(scope, "unit") && !Objects.equals(scope, "members")) {
            throw new ServiceException("广播范围只能为 all 全体 / unit 本单位 / members 指定人员");
        }
        if (!"all".equals(scope) && StringUtils.isBlank(bo.getScopeTarget())) {
            throw new ServiceException("范围为单位或指定人员时必须填写 scopeTarget");
        }
        // 截断到整秒：MySQL DATETIME 秒精度会四舍五入，若不截断可能 start_at 存成下一秒，
        // 紧接着的 active 查询(now 仍在上一秒)就查不到 → 边界竞态
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Broadcast b = new Broadcast();
        b.setTitle(bo.getTitle().trim());
        b.setContent(bo.getContent().trim());
        b.setScope(scope);
        b.setScopeTarget(StringUtils.isBlank(bo.getScopeTarget()) ? null : bo.getScopeTarget().trim());
        b.setStartAt(bo.getStartAt() == null ? now : bo.getStartAt());
        if (bo.getEndAt() != null) {
            b.setEndAt(bo.getEndAt());
        } else if (bo.getValidDays() != null && bo.getValidDays() > 0) {
            b.setEndAt(now.plusDays(bo.getValidDays()));
        } else {
            // 默认 7 天有效期（需求 P12-3：1/3/7/15/30 天 / 长期；未传视为 7 天）
            b.setEndAt(now.plusDays(7));
        }
        b.setPinned(bo.getPinned() == null ? 0 : bo.getPinned());
        b.setStatus(1);
        b.setCreatedBy(operatorMemberId);
        b.setCreatedAt(now);
        b.setUpdatedAt(now);
        // Phase 10 · A1：先把公告主体写进若依 sys_notice（标题 50 字符以内），再插 broadcast（跑马灯属性）+ 关联 noticeId
        SysNotice notice = new SysNotice();
        notice.setNoticeTitle(b.getTitle().length() > 50 ? b.getTitle().substring(0, 50) : b.getTitle());
        notice.setNoticeType("2"); // 2 = 公告（sys_notice_type 字典）
        notice.setNoticeContent(b.getContent());
        notice.setStatus("0"); // 0 正常
        notice.setRemark("Phase10 A1 广播（范围=" + scope + "）");
        notice.setCreateBy(operatorMemberId);
        notice.setCreateTime(now);
        notice.setUpdateBy(operatorMemberId);
        notice.setUpdateTime(now);
        noticeMapper.insert(notice);
        b.setNoticeId(notice.getNoticeId());
        broadcastMapper.insert(b);
        // A1 推送：走若依统一消息（SSE 实时 + 消息盒子）；范围 all→全局，unit/members→定向
        try {
            java.util.Map<String, Object> data = new java.util.HashMap<>();
            data.put("broadcastId", b.getId());
            data.put("noticeId", notice.getNoticeId());
            data.put("scope", scope);
            PushPayloadDTO payload = PushPayloadDTO.of(PushTypeEnum.NOTICE, PushSourceEnum.NOTICE,
                "[" + b.getTitle() + "] " + truncate(b.getContent(), 60), data, "/mowork/workspace");
            List<Long> targetUserIds = resolveTargetUserIds(scope, b.getScopeTarget());
            if (targetUserIds == null) {
                messageService.publishAll(payload);
            } else if (!targetUserIds.isEmpty()) {
                messageService.publishMessage(targetUserIds, payload);
            }
        } catch (Exception e) {
            // 推送失败不影响广播发布（推送是增强，发布是主流程）
            org.slf4j.LoggerFactory.getLogger(BroadcastServiceImpl.class)
                .warn("[broadcast] push failed: {}", e.getMessage());
        }
        return b.getId();
    }

    /** all → null（全局推送）；unit/members → 目标 sys_user 列表 */
    private List<Long> resolveTargetUserIds(String scope, String scopeTarget) {
        if ("all".equals(scope)) {
            return null;
        }
        List<Long> userIds = new ArrayList<>();
        if ("unit".equals(scope)) {
            try {
                Long unitId = Long.valueOf(StringUtils.trimToEmpty(scopeTarget));
                List<Member> ms = memberMapper.selectList(new LambdaQueryWrapper<Member>().eq(Member::getUnitId, unitId));
                for (Member m : ms) if (m.getSysUserId() != null) userIds.add(m.getSysUserId());
            } catch (Exception ignore) { }
        } else if ("members".equals(scope)) {
            for (String s : StringUtils.trimToEmpty(scopeTarget).split(",")) {
                try {
                    Member m = memberMapper.selectById(Long.valueOf(s.trim()));
                    if (m != null && m.getSysUserId() != null) userIds.add(m.getSysUserId());
                } catch (Exception ignore) { }
            }
        }
        return userIds;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void revoke(Long id, Long operatorMemberId) {
        Broadcast b = broadcastMapper.selectById(id);
        if (b == null) {
            throw new ServiceException("广播不存在：" + id);
        }
        if (b.getStatus() != null && b.getStatus() == 0) {
            throw new ServiceException("广播已撤回，无需重复操作");
        }
        b.setStatus(0);
        b.setUpdatedAt(LocalDateTime.now());
        broadcastMapper.updateById(b);
        // Phase 10 · A1：同步关闭 sys_notice（status=1 关闭），公告与广播状态保持一致
        if (b.getNoticeId() != null) {
            SysNotice n = noticeMapper.selectById(b.getNoticeId());
            if (n != null) {
                n.setStatus("1");
                n.setUpdateBy(operatorMemberId);
                n.setUpdateTime(LocalDateTime.now());
                noticeMapper.updateById(n);
            }
        }
    }
}