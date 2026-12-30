package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.system.domain.*;
import org.dromara.system.domain.bo.MilestoneBo;
import org.dromara.system.domain.bo.MilestoneRuleBo;
import org.dromara.system.domain.vo.MilestoneRuleVo;
import org.dromara.system.domain.vo.MilestoneVo;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IMilestoneService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 大事记 服务实现（§9.5 P9-9~P9-17）
 * <p>
 * 自动收录（P9-10）：扫三类关��事件流，按 {@code milestone_rule} 的启用规则判断门槛：
 * <ul>
 *   <li>事项验收通过（work_item.status=3，验收记录 act 含「验收通过」）→ type=milestone，ref_key=事项编号</li>
 *   <li>项目阶段验收通过（project_phase 阶段名含「验收」，actual_end 非空）→ type=milestone，ref_key=项目号</li>
 *   <li>DCIM 紧急级告警（dcim_alarm.severity=1）→ type=alarm，ref_key=告警号</li>
 * </ul>
 * 去重：唯一索引 uk_milestone(source, ref_key, year)，同事件同日只收录一条（P9-12）。
 * 门槛可配置（P9-17）：改 milestone_rule.condition 的 value 即可（如 alarm_lv 紧急→重要）。
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class MilestoneServiceImpl implements IMilestoneService {

    private final MilestoneMapper milestoneMapper;
    private final MilestoneRuleMapper ruleMapper;
    private final WorkItemMapper workItemMapper;
    private final WorkRecordMapper recordMapper;
    private final ProjectMapper projectMapper;
    private final ProjectPhaseMapper projectPhaseMapper;
    private final DcimAlarmMapper dcimAlarmMapper;
    private final MemberMapper memberMapper;

    private static final Set<String> TYPES = Set.of("milestone", "launch", "alarm", "incident", "policy", "external");
    private static final Set<String> LEVELS = Set.of("major", "important", "normal");
    private static final Map<String, String> LEVEL_NAME = Map.of("major", "重大", "important", "重要", "normal", "一般");
    private static final Map<String, String> TYPE_NAME = Map.of(
        "milestone", "里程碑", "launch", "投运", "alarm", "告警",
        "incident", "违规事故", "policy", "制度人事", "external", "外事检查");

    // ==================== 查询 ====================

    @Override
    public List<MilestoneVo> list(Integer year, String type, String level, String keyword, String view) {
        LambdaQueryWrapper<Milestone> lqw = new LambdaQueryWrapper<>();
        lqw.eq(Milestone::getDeleted, 0);
        if (year != null) {
            lqw.eq(Milestone::getYear, year);
        }
        if (StringUtils.isNotBlank(type)) {
            lqw.eq(Milestone::getType, type.trim());
        }
        if (StringUtils.isNotBlank(level)) {
            lqw.eq(Milestone::getLevel, level.trim());
        }
        if (StringUtils.isNotBlank(keyword)) {
            String kw = keyword.trim();
            lqw.and(w -> w.like(Milestone::getTitle, kw).or().like(Milestone::getContent, kw));
        }
        // 列表：重大在前（P9-13 timeline 同口径）
        lqw.orderByDesc(Milestone::getEventDate).orderByAsc(Milestone::getLevel).orderByDesc(Milestone::getId);
        return milestoneMapper.selectList(lqw).stream().map(this::toVo).collect(Collectors.toList());
    }

    @Override
    public Map<String, Object> kpi(Integer year) {
        int y = year == null ? LocalDate.now().getYear() : year;
        List<Milestone> list = yearList(y);
        long auto = list.stream().filter(m -> "auto".equals(m.getSource())).count();
        long manual = list.stream().filter(m -> "manual".equals(m.getSource())).count();
        long major = list.stream().filter(m -> "major".equals(m.getLevel())).count();
        long types = list.stream().map(Milestone::getType).distinct().count();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("year", y);
        m.put("total", list.size());
        m.put("autoCount", auto);
        m.put("manualCount", manual);
        m.put("majorCount", major);
        m.put("typeCount", types);
        return m;
    }

    @Override
    public Map<String, Object> distribution(Integer year) {
        int y = year == null ? LocalDate.now().getYear() : year;
        List<Milestone> list = yearList(y);
        Map<String, Long> byType = new LinkedHashMap<>();
        for (String t : List.of("milestone", "launch", "alarm", "incident", "policy", "external")) {
            byType.put(t, 0L);
        }
        for (Milestone m : list) {
            byType.merge(m.getType(), 1L, Long::sum);
        }
        // 帕累托：按数量降序，累计占比
        List<Map<String, Object>> pareto = new ArrayList<>();
        long total = list.size();
        long cum = 0;
        List<Map.Entry<String, Long>> entries = byType.entrySet().stream()
            .sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).collect(Collectors.toList());
        for (Map.Entry<String, Long> e : entries) {
            cum += e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("type", e.getKey());
            row.put("typeName", TYPE_NAME.getOrDefault(e.getKey(), e.getKey()));
            row.put("count", e.getValue());
            row.put("percent", total == 0 ? 0 : Math.round(e.getValue() * 1000.0 / total) / 10.0);
            row.put("cumPercent", total == 0 ? 0 : Math.round(cum * 1000.0 / total) / 10.0);
            pareto.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("year", y);
        out.put("total", total);
        out.put("byType", byType);
        out.put("pareto", pareto);
        return out;
    }

    @Override
    public List<Map<String, Object>> timeline(Integer year) {
        int y = year == null ? LocalDate.now().getYear() : year;
        List<Milestone> list = yearList(y);
        // 按季度分组（Q1-Q4）；季度内重大在前
        Map<String, List<Milestone>> byQuarter = new LinkedHashMap<>();
        for (int q = 1; q <= 4; q++) {
            byQuarter.put("Q" + q, new ArrayList<>());
        }
        for (Milestone m : list) {
            if (m.getEventDate() == null) {
                continue;
            }
            int q = (m.getEventDate().getMonthValue() - 1) / 3 + 1;
            byQuarter.get("Q" + q).add(m);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (int q = 1; q <= 4; q++) {
            List<Milestone> ql = byQuarter.get("Q" + q);
            ql.sort((a, b) -> {
                int la = levelOrder(a.getLevel()), lb = levelOrder(b.getLevel());
                if (la != lb) {
                    return Integer.compare(la, lb);
                }
                long da = a.getEventDate() == null ? 0L : a.getEventDate().toEpochDay();
                long db = b.getEventDate() == null ? 0L : b.getEventDate().toEpochDay();
                return Long.compare(db, da);
            });
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("quarter", "Q" + q);
            g.put("label", y + " 年 Q" + q);
            g.put("count", ql.size());
            g.put("items", ql.stream().map(this::toVo).collect(Collectors.toList()));
            out.add(g);
        }
        return out;
    }

    @Override
    public List<Integer> years() {
        List<Milestone> all = milestoneMapper.selectList(new LambdaQueryWrapper<Milestone>()
            .eq(Milestone::getDeleted, 0));
        TreeSet<Integer> ys = all.stream().map(Milestone::getYear).filter(Objects::nonNull)
            .collect(Collectors.toCollection(TreeSet::new));
        ys.add(LocalDate.now().getYear());
        return new ArrayList<>(ys.descendingSet());
    }

    // ==================== 手动 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long addManual(MilestoneBo bo, Long operatorId) {
        validateManual(bo);
        Milestone m = new Milestone();
        m.setEventDate(bo.getEventDate());
        m.setYear(bo.getEventDate().getYear());
        m.setType(bo.getType().trim());
        m.setLevel(StringUtils.isBlank(bo.getLevel()) ? "normal" : bo.getLevel().trim());
        m.setTitle(bo.getTitle().trim());
        m.setContent(bo.getContent());
        m.setSource("manual");
        m.setRefKey(null); // manual 不参与唯一去重（MySQL 唯一索引允许多个 NULL）
        m.setWorkItemId(bo.getWorkItemId());
        m.setProjectId(bo.getProjectId());
        m.setAlarmId(bo.getAlarmId());
        m.setAttachments(normalizeAttachments(bo.getAttachments()));
        m.setCreatedBy(operatorId);
        m.setCreatedAt(LocalDateTime.now());
        m.setUpdatedAt(LocalDateTime.now());
        m.setDeleted(0);
        milestoneMapper.insert(m);
        return m.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void editManual(MilestoneBo bo, Long operatorId) {
        if (bo == null || bo.getId() == null) {
            throw new ServiceException("大事记 id 不能为空");
        }
        Milestone m = milestoneMapper.selectById(bo.getId());
        if (m == null || (m.getDeleted() != null && m.getDeleted() == 1)) {
            throw new ServiceException("大事记不存在：" + bo.getId());
        }
        // P9-11：auto 条目只读（改被拒）
        if ("auto".equals(m.getSource())) {
            throw new ServiceException("系统自动收录的大事记只读，不允许修改", 403);
        }
        validateManual(bo);
        m.setEventDate(bo.getEventDate());
        m.setYear(bo.getEventDate().getYear());
        m.setType(bo.getType().trim());
        m.setLevel(StringUtils.isBlank(bo.getLevel()) ? "normal" : bo.getLevel().trim());
        m.setTitle(bo.getTitle().trim());
        m.setContent(bo.getContent());
        m.setWorkItemId(bo.getWorkItemId());
        m.setProjectId(bo.getProjectId());
        m.setAlarmId(bo.getAlarmId());
        m.setAttachments(normalizeAttachments(bo.getAttachments()));
        m.setUpdatedAt(LocalDateTime.now());
        milestoneMapper.updateById(m);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long id, Long operatorId) {
        Milestone m = milestoneMapper.selectById(id);
        if (m == null || (m.getDeleted() != null && m.getDeleted() == 1)) {
            throw new ServiceException("大事记不存在：" + id);
        }
        if ("auto".equals(m.getSource())) {
            throw new ServiceException("系统自动收录的大事记只读，不允许删除", 403);
        }
        m.setDeleted(1);
        m.setUpdatedAt(LocalDateTime.now());
        milestoneMapper.updateById(m);
    }

    // ==================== 自动收录 ====================

    @Override
    public int collectAuto() {
        return (int) collectAutoDetail().get("created");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> collectAutoDetail() {
        List<MilestoneRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<MilestoneRule>()
            .eq(MilestoneRule::getEnabled, 1));
        List<Map<String, Object>> detail = new ArrayList<>();
        int created = 0;

        // ---- 1. 事项验收通过（work_item.status=3 且 有验收记录）----
        MilestoneRule itemRule = ruleOf(rules, "work_item_close");
        if (applyRule(itemRule, Map.of("work_item_lv", "验收通过"))) {
            List<WorkItem> closedItems = workItemMapper.selectList(new LambdaQueryWrapper<WorkItem>()
                .eq(WorkItem::getDeleted, 0).eq(WorkItem::getStatus, 3));
            for (WorkItem w : closedItems) {
                LocalDate closeDate = closeDateOf(w.getId());
                if (closeDate == null) {
                    continue;
                }
                String refKey = w.getCode() == null ? ("WO-" + w.getId()) : w.getCode();
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("source", "work_item");
                d.put("refKey", refKey);
                d.put("title", w.getTitle());
                boolean inserted = insertIfAbsent("milestone", "major", closeDate, "milestone",
                    "事项验收通过：" + w.getTitle(), "事项 " + refKey + " 验收通过并销项", "auto",
                    refKey, w.getId(), w.getProjectId(), null, "auto", detail);
                if (inserted) {
                    created++;
                }
            }
        }

        // ---- 2. 项目阶段验收通过（project_phase 阶段名含「验收」且 actual_end 非空）----
        MilestoneRule stageRule = ruleOf(rules, "project_stage");
        if (applyRule(stageRule, Map.of("project_stage", "验收通过"))) {
            List<ProjectPhase> phases = projectPhaseMapper.selectList(null);
            for (ProjectPhase p : phases) {
                if (p.getActualEnd() == null || p.getName() == null || !p.getName().contains("验收")) {
                    continue;
                }
                Project proj = projectMapper.selectById(p.getProjectId());
                String refKey = proj == null ? ("PRJ-" + p.getProjectId()) : ("P" + proj.getId());
                LocalDate d0 = p.getActualEnd().toLocalDate();
                String title = (proj == null ? p.getName() : proj.getName() + " · " + p.getName()) + "验收通过";
                boolean inserted = insertIfAbsent("milestone", "major", d0, "milestone",
                    title, "项目「" + (proj == null ? p.getProjectId() : proj.getName()) + "」阶段「" + p.getName() + "」验收通过",
                    "auto", refKey, null, p.getProjectId(), null, "auto", detail);
                if (inserted) {
                    created++;
                }
            }
        }

        // ---- 3. DCIM 紧急级告警（按规则 condition 的 value 判断；默认 紧急）----
        MilestoneRule alarmRule = ruleOf(rules, "dcim_alarm");
        String alarmLv = conditionValue(alarmRule, "alarm_lv", "紧急");
        if (alarmRule != null && alarmRule.getEnabled() != null && alarmRule.getEnabled() == 1) {
            List<DcimAlarm> alarms = dcimAlarmMapper.selectList(null);
            for (DcimAlarm a : alarms) {
                String al = a.getLevelName();
                if (al == null) {
                    al = a.getSeverity() == null ? null : a.getSeverity() == 1 ? "紧急" : a.getSeverity() == 2 ? "重要" : "提示";
                }
                if (!alarmLv.equals(al)) {
                    continue;
                }
                LocalDate d0 = a.getAlarmTime() == null ? LocalDate.now() : a.getAlarmTime().toLocalDate();
                String refKey = a.getAlarmCode() == null ? ("ALM-" + a.getId()) : a.getAlarmCode();
                boolean inserted = insertIfAbsent("alarm", "important", d0, "alarm",
                    "DCIM 告警：" + a.getTitle(), "告警号 " + refKey + " · 级别 " + al + (a.getMetric() == null ? "" : " · " + a.getMetric()),
                    "auto", refKey, null, null, a.getId(), "auto", detail);
                if (inserted) {
                    created++;
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("created", created);
        out.put("detail", detail);
        return out;
    }

    /**
     * 插入（幂等）：同 (source, ref_key, year) 已存在则跳过。
     *
     * @return true=新插入
     */
    private boolean insertIfAbsent(String type, String level, LocalDate eventDate, String legacyType,
                                   String title, String content, String source, String refKey,
                                   Long workItemId, Long projectId, Long alarmId,
                                   String createdBy, List<Map<String, Object>> detail) {
        int year = eventDate.getYear();
        // 处理 legacyType 占位（调用处第 4 参未用，保留签名兼容）
        List<Milestone> exist = milestoneMapper.selectList(new LambdaQueryWrapper<Milestone>()
            .eq(Milestone::getSource, source)
            .eq(Milestone::getRefKey, refKey)
            .eq(Milestone::getYear, year));
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("type", type);
        d.put("refKey", refKey);
        d.put("year", year);
        if (!exist.isEmpty()) {
            // 软删除过的自动条目：重新达到门槛时恢复可见（唯一索引约束下无法重建）
            Milestone dead = exist.stream().filter(x -> x.getDeleted() != null && x.getDeleted() == 1).findFirst().orElse(null);
            if (dead != null) {
                dead.setDeleted(0);
                dead.setUpdatedAt(LocalDateTime.now());
                milestoneMapper.updateById(dead);
                d.put("result", "restored");
                d.put("id", dead.getId());
                detail.add(d);
                return true;
            }
            d.put("result", "exists");
            detail.add(d);
            return false;
        }
        Milestone m = new Milestone();
        m.setYear(year);
        m.setEventDate(eventDate);
        m.setType(type);
        m.setLevel(level == null ? "normal" : level);
        m.setTitle(title.length() > 200 ? title.substring(0, 200) : title);
        m.setContent(content);
        m.setSource(source);
        m.setRefKey(refKey);
        m.setWorkItemId(workItemId);
        m.setProjectId(projectId);
        m.setAlarmId(alarmId);
        m.setCreatedBy(null); // auto 记系统账号（null 表示系统）
        m.setCreatedAt(LocalDateTime.now());
        m.setUpdatedAt(LocalDateTime.now());
        m.setDeleted(0);
        try {
            milestoneMapper.insert(m);
            d.put("result", "created");
            d.put("id", m.getId());
            detail.add(d);
            return true;
        } catch (Exception e) {
            // 并发下唯一索引兜底：视作已存在
            d.put("result", "exists");
            d.put("error", e.getMessage());
            detail.add(d);
            return false;
        }
    }

    /** 规则匹配：condition JSON 的 field/op/value 与给定的键值对比较（P9-17 改条件不改代码） */
    private boolean applyRule(MilestoneRule rule, Map<String, String> facts) {
        if (rule == null || rule.getEnabled() == null || rule.getEnabled() != 1) {
            return false;
        }
        String cond = rule.getCondition();
        if (cond == null || cond.isBlank()) {
            return true;
        }
        try {
            Map<String, Object> m = JsonUtils.parseObject(cond, Map.class);
            String field = String.valueOf(m.get("field"));
            String value = String.valueOf(m.get("value"));
            String actual = facts.get(field);
            return actual != null && actual.equals(value);
        } catch (Exception e) {
            return false;
        }
    }

    private String conditionValue(MilestoneRule rule, String field, String dft) {
        if (rule == null || rule.getCondition() == null || rule.getCondition().isBlank()) {
            return dft;
        }
        try {
            Map<String, Object> m = JsonUtils.parseObject(rule.getCondition(), Map.class);
            Object v = m.get("value");
            return v == null ? dft : String.valueOf(v);
        } catch (Exception e) {
            return dft;
        }
    }

    /** 规则定位：按 type 优先，其次按 condition JSON 里的 field 匹配（兼容历史数据两种写法） */
    private MilestoneRule ruleOf(List<MilestoneRule> rules, String field) {
        for (MilestoneRule r : rules) {
            String c = r.getCondition();
            if (c != null && c.contains("\"" + field + "\"")) {
                return r;
            }
        }
        // 兜底：type 别名（seed 规则 type 用 alarm/milestone，condition 的 field 不同）
        String typeKey = "work_item_close".equals(field) || "project_stage".equals(field) || "work_item_lv".equals(field)
            ? "milestone" : ("dcim_alarm".equals(field) || "alarm_lv".equals(field) ? "alarm" : field);
        for (MilestoneRule r : rules) {
            if (typeKey.equals(r.getType())) {
                return r;
            }
        }
        return null;
    }

    private LocalDate closeDateOf(Long workItemId) {
        List<WorkRecord> rs = recordMapper.selectList(new LambdaQueryWrapper<WorkRecord>()
            .eq(WorkRecord::getWorkItemId, workItemId)
            .eq(WorkRecord::getType, 4)
            .orderByDesc(WorkRecord::getCreatedAt));
        if (rs.isEmpty() || rs.get(0).getCreatedAt() == null) {
            return null;
        }
        return rs.get(0).getCreatedAt().toLocalDate();
    }

    // ==================== 门槛规则 ====================

    @Override
    public List<MilestoneRuleVo> listRules() {
        List<MilestoneRule> rs = ruleMapper.selectList(new LambdaQueryWrapper<MilestoneRule>()
            .orderByAsc(MilestoneRule::getId));
        List<MilestoneRuleVo> out = new ArrayList<>();
        for (MilestoneRule r : rs) {
            MilestoneRuleVo v = new MilestoneRuleVo();
            v.setId(r.getId());
            v.setType(r.getType());
            v.setCondition(r.getCondition());
            v.setEnabled(r.getEnabled());
            v.setRemark(r.getRemark());
            v.setUpdatedAt(r.getUpdatedAt());
            out.add(v);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateRule(MilestoneRuleBo bo) {
        if (bo == null || bo.getId() == null) {
            throw new ServiceException("规则 id 不能为空");
        }
        MilestoneRule r = ruleMapper.selectById(bo.getId());
        if (r == null) {
            throw new ServiceException("规则不存在：" + bo.getId());
        }
        if (StringUtils.isNotBlank(bo.getCondition())) {
            // 校验 JSON 合法
            try {
                JsonUtils.parseObject(bo.getCondition(), Map.class);
            } catch (Exception e) {
                throw new ServiceException("条件 JSON 格式非法：" + e.getMessage());
            }
            r.setCondition(bo.getCondition());
        }
        if (bo.getEnabled() != null) {
            r.setEnabled(bo.getEnabled());
        }
        if (bo.getRemark() != null) {
            r.setRemark(bo.getRemark());
        }
        r.setUpdatedAt(LocalDateTime.now());
        ruleMapper.updateById(r);
    }

    // ==================== 工具 ====================

    private List<Milestone> yearList(int year) {
        return milestoneMapper.selectList(new LambdaQueryWrapper<Milestone>()
            .eq(Milestone::getDeleted, 0).eq(Milestone::getYear, year));
    }

    private int levelOrder(String level) {
        return switch (level == null ? "normal" : level) {
            case "major" -> 0;
            case "important" -> 1;
            default -> 2;
        };
    }

    /**
     * 归一化佐证附件：Phase10 B2 接 OSS，前端传 ossId 逗号串（如 "1,2,3"），
     * 也兼容传 JSON 数组字符串（如 "[1,2,3]"）。空/空白统一返回 null。
     */
    private String normalizeAttachments(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        String s = raw.trim();
        if (s.startsWith("[")) {
            // 已是 JSON 数组串，直接保留（过滤空白）
            try {
                List<Object> arr = JsonUtils.parseObject(s, List.class);
                if (arr == null || arr.isEmpty()) {
                    return null;
                }
                return s;
            } catch (Exception e) {
                // 非合法 JSON 就按逗号串处理
            }
        }
        String joined = Arrays.stream(s.split(","))
            .map(String::trim)
            .filter(x -> !x.isEmpty())
            .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    private void validateManual(MilestoneBo bo) {
        if (bo == null) {
            throw new ServiceException("参数不能为空");
        }
        if (bo.getEventDate() == null) {
            throw new ServiceException("大事记日期不能为空");
        }
        if (StringUtils.isBlank(bo.getType()) || !TYPES.contains(bo.getType().trim())) {
            throw new ServiceException("大事记类型只能为 milestone/launch/alarm/incident/policy/external");
        }
        if (StringUtils.isNotBlank(bo.getLevel()) && !LEVELS.contains(bo.getLevel().trim())) {
            throw new ServiceException("大事记级别只能为 major/important/normal");
        }
        if (StringUtils.isBlank(bo.getTitle())) {
            throw new ServiceException("大事记标题不能为空");
        }
    }

    private MilestoneVo toVo(Milestone m) {
        MilestoneVo v = new MilestoneVo();
        v.setId(m.getId());
        v.setYear(m.getYear());
        v.setEventDate(m.getEventDate());
        v.setType(m.getType());
        v.setLevel(m.getLevel());
        v.setTitle(m.getTitle());
        v.setContent(m.getContent());
        v.setSource(m.getSource());
        v.setRefKey(m.getRefKey());
        v.setWorkItemId(m.getWorkItemId());
        v.setProjectId(m.getProjectId());
        v.setAlarmId(m.getAlarmId());
        v.setAttachments(m.getAttachments());
        v.setCreatedBy(m.getCreatedBy());
        if (m.getCreatedBy() != null) {
            Member mm = memberMapper.selectById(m.getCreatedBy());
            v.setCreatedByName(mm == null ? null : mm.getName());
        } else {
            v.setCreatedByName("系统");
        }
        v.setCreatedAt(m.getCreatedAt());
        v.setUpdatedAt(m.getUpdatedAt());
        // 引用展示（不复制业务字段，只带编号/标题）
        if (m.getWorkItemId() != null) {
            WorkItem w = workItemMapper.selectById(m.getWorkItemId());
            if (w != null) {
                v.setRefCode(w.getCode());
                v.setRefTitle(w.getTitle());
                v.setRefLabel("事项 " + w.getCode());
            }
        } else if (m.getProjectId() != null) {
            Project p = projectMapper.selectById(m.getProjectId());
            if (p != null) {
                v.setRefCode("P" + p.getId());
                v.setRefTitle(p.getName());
                v.setRefLabel("项目 " + p.getName());
            }
        } else if (m.getAlarmId() != null) {
            DcimAlarm a = dcimAlarmMapper.selectById(m.getAlarmId());
            if (a != null) {
                v.setRefCode(a.getAlarmCode());
                v.setRefTitle(a.getTitle());
                v.setRefLabel("告警 " + a.getAlarmCode());
            }
        }
        return v;
    }
}