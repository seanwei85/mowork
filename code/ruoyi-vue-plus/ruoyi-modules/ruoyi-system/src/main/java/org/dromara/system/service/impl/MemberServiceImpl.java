package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.vo.MemberVo;
import org.dromara.system.mapper.MemberMapper;
import org.dromara.system.mapper.DictUnitMapper;
import org.dromara.system.service.IDingTalkService;
import org.dromara.system.service.IMemberService;
import org.dromara.system.domain.bo.MemberBo;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 成员 服务实现（含钉钉通讯录同步）
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class MemberServiceImpl implements IMemberService {

    private final MemberMapper memberMapper;
    private final DictUnitMapper unitMapper;
    private final IDingTalkService dingTalkService;

    @Override
    public List<MemberVo> selectList(MemberBo bo) {
        LambdaQueryWrapper<Member> lqw = new LambdaQueryWrapper<>();
        if (bo != null) {
            if (StringUtils.isNotBlank(bo.getName())) {
                lqw.like(Member::getName, bo.getName());
            }
            if (StringUtils.isNotBlank(bo.getDept())) {
                lqw.like(Member::getDept, bo.getDept());
            }
            if (bo.getUnitId() != null) {
                lqw.eq(Member::getUnitId, bo.getUnitId());
            }
            if (bo.getRole() != null) {
                lqw.eq(Member::getRole, bo.getRole());
            }
            if (bo.getStatus() != null) {
                lqw.eq(Member::getStatus, bo.getStatus());
            }
            if (bo.getDeptId() != null) {
                lqw.eq(Member::getDeptId, bo.getDeptId());
            }
        }
        lqw.orderByAsc(Member::getId);
        List<MemberVo> list = memberMapper.selectVoList(lqw);
        fillUnitName(list);
        return list;
    }

    @Override
    public MemberVo selectById(Long id) {
        MemberVo v = memberMapper.selectVoById(id);
        if (v != null) {
            fillUnitName(List.of(v));
        }
        return v;
    }

    @Override
    public MemberVo selectByDingtalkUserid(String dingtalkUserid) {
        LambdaQueryWrapper<Member> lqw = new LambdaQueryWrapper<Member>()
            .eq(Member::getDingtalkUserid, dingtalkUserid);
        List<MemberVo> list = memberMapper.selectVoList(lqw);
        if (list.isEmpty()) {
            return null;
        }
        MemberVo v = list.get(0);
        fillUnitName(List.of(v));
        return v;
    }

    @Override
    public Long insert(MemberBo bo) {
        if (StringUtils.isBlank(bo.getDingtalkUserid())) {
            throw new ServiceException("钉钉 userId 不能为空");
        }
        if (StringUtils.isBlank(bo.getName())) {
            throw new ServiceException("姓名不能为空");
        }
        if (bo.getUnitId() == null || unitMapper.selectById(bo.getUnitId()) == null) {
            throw new ServiceException("所属单位不存在：" + bo.getUnitId());
        }
        if (selectByDingtalkUserid(bo.getDingtalkUserid()) != null) {
            throw new ServiceException("钉钉 userId 已存在：" + bo.getDingtalkUserid());
        }
        Member m = new Member();
        m.setDingtalkUserid(bo.getDingtalkUserid());
        m.setUnionid(bo.getUnionid());
        m.setName(bo.getName());
        m.setDept(bo.getDept());
        m.setDeptId(bo.getDeptId());
        m.setTitle(bo.getTitle());
        m.setUnitId(bo.getUnitId());
        m.setRole(bo.getRole() == null ? 3 : bo.getRole());
        m.setStatus(bo.getStatus() == null ? 1 : bo.getStatus());
        m.setCreatedAt(LocalDateTime.now());
        m.setUpdatedAt(LocalDateTime.now());
        memberMapper.insert(m);
        return m.getId();
    }

    @Override
    public void update(MemberBo bo) {
        Member m = memberMapper.selectById(bo.getId());
        if (m == null) {
            throw new ServiceException("成员不存在：" + bo.getId());
        }
        if (bo.getUnitId() != null) {
            if (unitMapper.selectById(bo.getUnitId()) == null) {
                throw new ServiceException("所属单位不存在：" + bo.getUnitId());
            }
            m.setUnitId(bo.getUnitId());
        }
        if (bo.getName() != null) {
            m.setName(bo.getName());
        }
        if (bo.getDept() != null) {
            m.setDept(bo.getDept());
        }
        if (bo.getDeptId() != null) {
            m.setDeptId(bo.getDeptId());
        }
        if (bo.getTitle() != null) {
            m.setTitle(bo.getTitle());
        }
        if (bo.getRole() != null) {
            m.setRole(bo.getRole());
        }
        if (bo.getStatus() != null) {
            m.setStatus(bo.getStatus());
        }
        m.setUpdatedAt(LocalDateTime.now());
        memberMapper.updateById(m);
    }

    @Override
    public void deleteByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        memberMapper.deleteByIds(ids);
    }

    @Override
    public Map<String, Long> countByUnit() {
        List<MemberVo> all = memberMapper.selectVoList();
        Map<Long, String> unitNames = new LinkedHashMap<>();
        unitMapper.selectList(null).forEach(u -> unitNames.put(u.getId(), u.getName()));
        Map<String, Long> out = new LinkedHashMap<>();
        for (MemberVo m : all) {
            String name = unitNames.getOrDefault(m.getUnitId(), "未分配(" + m.getUnitId() + ")");
            out.merge(name, 1L, Long::sum);
        }
        return out;
    }

    /**
     * 从钉钉通讯录全量同步。
     * <p>
     * 口径：人与 dent_id_list → 落 dept 文本列；单部门结构（当前企业 56 人全在根部门）→
     * dept 文本取根部门名，dept_id 暂空（组织树 dept_id 由管理端再挂）。
     * 离职（active=false 或接口查不到）→ status=0 禁用，不删除历史。
     * 其余接口未下发字段（title 等）留空，不造假数据。
     */
    @Override
    public Map<String, Integer> syncFromDingtalk() {
        if (!dingTalkService.isConfigured()) {
            throw new ServiceException("钉钉应用未配置，无法同步通讯录");
        }
        // 1. 部门：从根部门向下 BFS 收集
        Map<Long, String> deptNames = new LinkedHashMap<>();
        List<Long> deptQueue = new ArrayList<>();
        List<Long> deptIds = new ArrayList<>();
        long rootId = 1L;
        deptQueue.add(rootId);
        Set<Long> seen = new HashSet<>();
        while (!deptQueue.isEmpty()) {
            Long cur = deptQueue.remove(0);
            if (!seen.add(cur)) {
                continue;
            }
            deptIds.add(cur);
            Map<String, Object> d = dingTalkService.getDept(cur);
            deptNames.put(cur, d.get("name") == null ? ("部门" + cur) : String.valueOf(d.get("name")));
            for (Map<String, Object> sub : dingTalkService.listSubDepts(cur)) {
                Object id = sub.get("dept_id");
                if (id instanceof Number n) {
                    deptQueue.add(n.longValue());
                }
            }
        }

        // 2. 每个部门下的人（按 userid 去重，保留 dept_id_list）
        Map<String, Map<String, Object>> users = new LinkedHashMap<>();
        for (Long deptId : deptIds) {
            for (Map<String, Object> u : dingTalkService.listDeptUsers(deptId)) {
                String uid = u.get("userid") == null ? null : String.valueOf(u.get("userid"));
                if (uid != null) {
                    users.put(uid, u);
                }
            }
        }

        // 3. 落库
        int created = 0, updated = 0, disabled = 0;
        Long defaultUnitId = defaultUnitId();
        Set<String> seenUids = new HashSet<>();
        LocalDateTime now = LocalDateTime.now();

        for (Map.Entry<String, Map<String, Object>> e : users.entrySet()) {
            String uid = e.getKey();
            Map<String, Object> u = e.getValue();
            seenUids.add(uid);

            String name = str(u.get("name"));
            String unionid = str(u.get("unionid"));
            String avatar = str(u.get("avatar"));
            boolean active = !Boolean.FALSE.equals(u.get("active"));
            // 部门文本：取 dept_id_list 里第一个部门的名称（null 安全）
            String deptText = null;
            Object dlist = u.get("dept_id_list");
            if (dlist instanceof List<?> l && !l.isEmpty()) {
                Object first = l.get(0);
                if (first instanceof Number n) {
                    deptText = deptNames.getOrDefault(n.longValue(), deptNames.get(rootId));
                }
            }
            if (deptText == null) {
                deptText = deptNames.get(rootId);
            }
            LocalDateTime hiredDate = toDateTime(u.get("hired_date"));

            LambdaQueryWrapper<Member> q = new LambdaQueryWrapper<Member>()
                .eq(Member::getDingtalkUserid, uid);
            List<Member> exist = memberMapper.selectList(q);
            if (exist.isEmpty()) {
                Member m = new Member();
                m.setDingtalkUserid(uid);
                m.setUnionid(unionid);
                m.setName(name == null ? uid : name);
                m.setDept(deptText);
                m.setUnitId(defaultUnitId);
                m.setRole(3);
                m.setStatus(active ? 1 : 0);
                m.setAvatar(avatar);
                m.setActive(active ? 1 : 0);
                m.setHiredDate(hiredDate);
                m.setCreatedAt(now);
                m.setUpdatedAt(now);
                memberMapper.insert(m);
                created++;
            } else {
                Member m = exist.get(0);
                m.setUnionid(unionid);
                m.setName(name == null ? m.getName() : name);
                m.setDept(deptText);
                m.setAvatar(avatar);
                m.setActive(active ? 1 : 0);
                m.setHiredDate(hiredDate);
                if (!active) {
                    m.setStatus(0);
                }
                m.setUpdatedAt(now);
                memberMapper.updateById(m);
                updated++;
            }
        }

        // 4. 钉钉侧查不到的人 → 标记离职禁用（不删）
        List<Member> all = memberMapper.selectList(new LambdaQueryWrapper<Member>());
        for (Member m : all) {
            if (m.getDingtalkUserid() != null && !seenUids.contains(m.getDingtalkUserid())
                && (m.getStatus() == null || m.getStatus() != 0)) {
                m.setStatus(0);
                m.setActive(0);
                m.setUpdatedAt(now);
                memberMapper.updateById(m);
                disabled++;
            }
        }

        Map<String, Integer> out = new LinkedHashMap<>();
        out.put("created", created);
        out.put("updated", updated);
        out.put("disabled", disabled);
        out.put("total", users.size());
        log.info("钉钉通讯录同步完成：created={} updated={} disabled={} total={}", created, updated, disabled, users.size());
        return out;
    }

    private Long defaultUnitId() {
        // 默认归「设施中心」；管理员可在页面改
        return unitMapper.selectList(new LambdaQueryWrapper<org.dromara.system.domain.DictUnit>()
                .eq(org.dromara.system.domain.DictUnit::getCode, "facility_center"))
            .stream().map(org.dromara.system.domain.DictUnit::getId).findFirst().orElse(null);
    }

    private void fillUnitName(List<MemberVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> ids = list.stream().map(MemberVo::getUnitId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, String> names = new HashMap<>();
        unitMapper.selectByIds(ids).forEach(u -> names.put(u.getId(), u.getName()));
        for (MemberVo v : list) {
            v.setUnitName(names.get(v.getUnitId()));
        }
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private LocalDateTime toDateTime(Object o) {
        try {
            if (o instanceof Number n) {
                long v = n.longValue();
                // hired_date 有时是毫秒时间戳，有时是日期字符串
                if (v > 0) {
                    return LocalDateTime.ofInstant(Instant.ofEpochMilli(v), ZoneId.systemDefault());
                }
            } else if (o instanceof String s && !s.isBlank()) {
                return LocalDateTime.parse(s.substring(0, Math.min(s.length(), 19)).replace('T', ' ').replace(' ', 'T'));
            }
        } catch (Exception ignore) {
            // 解析失败留空，不阻断同步
        }
        return null;
    }
}