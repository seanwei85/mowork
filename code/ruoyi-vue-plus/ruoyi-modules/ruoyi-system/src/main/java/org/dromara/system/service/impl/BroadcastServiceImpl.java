package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.Broadcast;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.bo.BroadcastBo;
import org.dromara.system.domain.vo.BroadcastVo;
import org.dromara.system.mapper.BroadcastMapper;
import org.dromara.system.mapper.MemberMapper;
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
        broadcastMapper.insert(b);
        return b.getId();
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
    }
}