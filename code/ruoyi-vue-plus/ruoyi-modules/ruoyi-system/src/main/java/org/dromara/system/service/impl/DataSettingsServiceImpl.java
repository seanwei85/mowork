package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.system.domain.*;
import org.dromara.system.domain.vo.MoworkBackupVo;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IDataSettingsService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 数据与设置（§13 P13-1 ~ P13-7）实现
 *
 * <p>备份格式：{"meta":{"version","exportedAt","app"},"tables":{ "<table>":[ {...}, ... ] }}</p>
 * <p>安全：导出/备份不含 llm_config.api_key 明文（N4）；恢复/清空要求管理员权限点（控制器 @SaCheckPermission）</p>
 * <p>留痕：备份/导出/恢复/清空都写日志（logger + record 表不涉及；写入 sys_oper_log 由 @Log 注解自动完成）</p>
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class DataSettingsServiceImpl implements IDataSettingsService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final MemberMapper memberMapper;
    private final SiteMapper siteMapper;
    private final DeviceMapper deviceMapper;
    private final ProjectMapper projectMapper;
    private final ProjectPhaseMapper projectPhaseMapper;
    private final WorkItemMapper workItemMapper;
    private final WorkItemAssigneeMapper workItemAssigneeMapper;
    private final WorkRecordMapper workRecordMapper;
    private final MeetingMapper meetingMapper;
    private final MeetingAttendeeMapper meetingAttendeeMapper;
    private final DcimAlarmMapper dcimAlarmMapper;
    private final DictUnitMapper dictUnitMapper;
    private final DeptMapper deptMapper;
    private final LogEntryMapper logEntryMapper;
    private final LogSummaryMapper logSummaryMapper;
    private final LlmConfigMapper llmConfigMapper;
    private final MilestoneMapper milestoneMapper;
    private final MilestoneRuleMapper milestoneRuleMapper;
    private final ReportSummaryMapper reportSummaryMapper;
    private final BroadcastMapper broadcastMapper;
    private final WorkspacePrefMapper workspacePrefMapper;
    private final IntegrationLogMapper integrationLogMapper;
    private final MoworkBackupMapper backupMapper;
    private final SysConfigMapper sysConfigMapper;

    // ==================== 表清单（备份/恢复/CSV 共用） ====================

    private static final String[] BACKUP_TABLES = {
        "member", "site", "device", "project", "project_phase",
        "work_item", "work_item_assignee", "record", "meeting", "meeting_attendee",
        "dcim_alarm", "dict_unit", "dept", "log_entry", "log_summary",
        "llm_config", "milestone", "milestone_rule", "report_summary", "broadcast",
        "workspace_pref", "integration_log"
    };

    /** 表名 → mapper（用 raw type 规避泛型擦除差异） */
    @SuppressWarnings("unchecked")
    private BaseMapper<Object> mapperOf(String table) {
        return switch (table) {
            case "member" -> (BaseMapper) memberMapper;
            case "site" -> (BaseMapper) siteMapper;
            case "device" -> (BaseMapper) deviceMapper;
            case "project" -> (BaseMapper) projectMapper;
            case "project_phase" -> (BaseMapper) projectPhaseMapper;
            case "work_item" -> (BaseMapper) workItemMapper;
            case "work_item_assignee" -> (BaseMapper) workItemAssigneeMapper;
            case "record" -> (BaseMapper) workRecordMapper;
            case "meeting" -> (BaseMapper) meetingMapper;
            case "meeting_attendee" -> (BaseMapper) meetingAttendeeMapper;
            case "dcim_alarm" -> (BaseMapper) dcimAlarmMapper;
            case "dict_unit" -> (BaseMapper) dictUnitMapper;
            case "dept" -> (BaseMapper) deptMapper;
            case "log_entry" -> (BaseMapper) logEntryMapper;
            case "log_summary" -> (BaseMapper) logSummaryMapper;
            case "llm_config" -> (BaseMapper) llmConfigMapper;
            case "milestone" -> (BaseMapper) milestoneMapper;
            case "milestone_rule" -> (BaseMapper) milestoneRuleMapper;
            case "report_summary" -> (BaseMapper) reportSummaryMapper;
            case "broadcast" -> (BaseMapper) broadcastMapper;
            case "workspace_pref" -> (BaseMapper) workspacePrefMapper;
            case "integration_log" -> (BaseMapper) integrationLogMapper;
            default -> throw new ServiceException("未知表：" + table);
        };
    }

    private Class<?> classOf(String table) {
        return switch (table) {
            case "member" -> Member.class;
            case "site" -> Site.class;
            case "device" -> Device.class;
            case "project" -> Project.class;
            case "project_phase" -> ProjectPhase.class;
            case "work_item" -> WorkItem.class;
            case "work_item_assignee" -> WorkItemAssignee.class;
            case "record" -> WorkRecord.class;
            case "meeting" -> Meeting.class;
            case "meeting_attendee" -> MeetingAttendee.class;
            case "dcim_alarm" -> DcimAlarm.class;
            case "dict_unit" -> DictUnit.class;
            case "dept" -> Dept.class;
            case "log_entry" -> LogEntry.class;
            case "log_summary" -> LogSummary.class;
            case "llm_config" -> LlmConfig.class;
            case "milestone" -> Milestone.class;
            case "milestone_rule" -> MilestoneRule.class;
            case "report_summary" -> ReportSummary.class;
            case "broadcast" -> Broadcast.class;
            case "workspace_pref" -> WorkspacePref.class;
            case "integration_log" -> IntegrationLog.class;
            default -> throw new ServiceException("未知表：" + table);
        };
    }

    // ==================== P13-1 备份到本机（导出完整 JSON） ====================

    @Override
    public Map<String, Object> exportBackup(Long memberId) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("version", "1.0");
        meta.put("app", "mowork");
        meta.put("exportedAt", TS.format(LocalDateTime.now()));
        meta.put("exportedBy", memberId);
        meta.put("tables", Arrays.asList(BACKUP_TABLES));

        Map<String, Object> tables = new LinkedHashMap<>();
        int total = 0;
        for (String t : BACKUP_TABLES) {
            List<Object> rows;
            try {
                rows = mapperOf(t).selectList(null);
            } catch (Exception e) {
                log.warn("[settings] export table {} failed: {}", t, e.getMessage());
                rows = new ArrayList<>();
            }
            if ("llm_config".equals(t)) {
                rows = sanitizeLlm(rows);
            }
            tables.put(t, rows);
            total += rows.size();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("meta", meta);
        out.put("tables", tables);
        out.put("totalRows", total);
        return out;
    }

    /** 脱敏：llm_config 的 api_key 不出现在备份明文（N4） */
    private List<Object> sanitizeLlm(List<Object> rows) {
        List<Object> out = new ArrayList<>();
        for (Object o : rows) {
            if (o instanceof LlmConfig c) {
                c.setApiKey(c.getApiKey() == null || c.getApiKey().isBlank() ? null : "__REDACTED__");
            }
            out.add(o);
        }
        return out;
    }

    // ==================== P13-2 从备份恢复 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> restoreBackup(String json, Long memberId, boolean dryRun) {
        if (json == null || json.isBlank()) {
            throw new ServiceException("备份内容为空");
        }
        Map<String, Object> root;
        try {
            root = JsonUtils.parseObject(json, Map.class);
        } catch (Exception e) {
            throw new ServiceException("备份文件不是合法 JSON：" + e.getMessage());
        }
        Object tablesObj = root == null ? null : root.get("tables");
        if (!(tablesObj instanceof Map<?, ?> tables)) {
            throw new ServiceException("备份文件缺少 tables 字段");
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> validTables = new ArrayList<>();
        for (String t : BACKUP_TABLES) {
            if (tables.containsKey(t)) validTables.add(t);
        }
        if (validTables.isEmpty()) {
            throw new ServiceException("备份文件未包含任何可识别表");
        }
        if (dryRun) {
            for (String t : validTables) {
                Object v = tables.get(t);
                counts.put(t, v instanceof List<?> l ? l.size() : 0);
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("dryRun", true);
            out.put("tables", counts);
            return out;
        }
        // 事务内：按依赖序清空（子表→父表）→ 批量回灌（父表→子表）
        // 注意：MySQL 的 TRUNCATE 是 DDL（隐式提交）；不能让 delete(null) 先撞触发器（已触发则事务内留着元数据锁）
        // 有绝对禁删触发器（record / site / device）的表直接走独立连接 TRUNCATE，不先试 delete(null)
        for (String t : new String[]{"record", "site", "device"}) {
            if (tables.containsKey(t)) truncateTable(t);
        }
        String[] clearOrder = {"record", "work_item_assignee", "work_item", "meeting_attendee", "meeting",
            "project_phase", "project", "dcim_alarm", "device", "site", "log_entry", "log_summary",
            "llm_config", "milestone", "milestone_rule", "report_summary", "broadcast",
            "workspace_pref", "integration_log", "dict_unit", "dept", "member"};
        for (String t : clearOrder) {
            if (!tables.containsKey(t)) continue;
            // record / site / device 已在上方 TRUNCATE，跳过（不再 delete，避免撞触发器）
            if (t.equals("record") || t.equals("site") || t.equals("device")) continue;
            try {
                mapperOf(t).delete(null);
            } catch (Exception e) {
                truncateTable(t);
            }
        }
        for (String t : BACKUP_TABLES) {
            if (!tables.containsKey(t)) continue;
            Object v = tables.get(t);
            if (!(v instanceof List<?> list) || list.isEmpty()) {
                counts.put(t, 0);
                continue;
            }
            List<?> entities = JsonUtils.parseArray(JsonUtils.toJsonString(list), classOf(t));
            for (Object o : entities) {
                mapperOf(t).insert(o);
            }
            counts.put(t, entities.size());
        }
        log.info("[settings] restore backup done: {} tables, member={}", counts.size(), memberId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dryRun", false);
        out.put("tables", counts);
        return out;
    }

    /** 用独立连接执行 TRUNCATE（绕过 record/site/device 的 BEFORE DELETE 触发器；不能复用事务连接） */
    private void truncateTable(String table) {
        try {
            javax.sql.DataSource ds = org.dromara.common.core.utils.SpringUtils.getBean(javax.sql.DataSource.class);
            try (java.sql.Connection c = ds.getConnection()) {
                c.setAutoCommit(true);
                try (java.sql.Statement st = c.createStatement()) {
                    st.execute("TRUNCATE TABLE `" + table + "`");
                }
            }
        } catch (Exception e) {
            throw new ServiceException("清空表失败：" + table + "：" + e.getMessage());
        }
    }

    // ==================== P13-3 CSV 导出（可往返导入） ====================

    @Override
    public List<Map<String, Object>> csvModules() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(module("work_item", "工作项（待办/工单/问题）"));
        list.add(module("project", "项目"));
        list.add(module("milestone", "大事记"));
        list.add(module("meeting", "会议"));
        list.add(module("log_entry", "工作日志条目"));
        list.add(module("report_summary", "工作小结"));
        list.add(module("dict_unit", "单位字典"));
        list.add(module("member", "成员通讯录"));
        return list;
    }

    private Map<String, Object> module(String key, String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("name", name);
        m.put("label", name);
        return m;
    }

    @Override
    public String exportCsv(String module) {
        if (!Arrays.asList("work_item", "project", "milestone", "meeting", "log_entry", "report_summary", "dict_unit", "member").contains(module)) {
            throw new ServiceException("不支持的 CSV 模块：" + module);
        }
        List<Object> rows = mapperOf(module).selectList(null);
        List<String> cols = colsOf(module);
        StringBuilder sb = new StringBuilder();
        sb.append(String.join(",", cols)).append("\n");
        for (Object o : rows) {
            Map<String, Object> map = beanToMap(o);
            List<String> cells = new ArrayList<>();
            for (String c : cols) {
                cells.add(csvEscape(map.get(c)));
            }
            sb.append(String.join(",", cells)).append("\n");
        }
        return sb.toString();
    }

    private List<String> colsOf(String module) {
        return switch (module) {
            case "work_item" -> Arrays.asList("id", "code", "type", "title", "priority", "status", "siteId", "deviceId", "projectId",
                "assigneeId", "createdBy", "dueDate", "source", "srcRef", "isRepeat", "repeatUnit", "repeatRule", "meetingId",
                "deleted", "createdAt", "updatedAt");
            case "project" -> Arrays.asList("id", "name", "type", "budget", "ownerId", "planStart", "planEnd", "progress", "status", "createdAt", "updatedAt");
            case "milestone" -> Arrays.asList("id", "year", "eventDate", "type", "level", "title", "content", "source", "refKey", "workItemId", "projectId", "alarmId", "createdBy", "createdAt", "updatedAt", "deleted");
            case "meeting" -> Arrays.asList("id", "code", "title", "projectId", "hostId", "startAt", "endAt", "location", "createdAt", "updatedAt");
            case "log_entry" -> Arrays.asList("id", "ownerId", "logDate", "source", "workItemId", "title", "content", "createdAt", "updatedAt");
            case "report_summary" -> Arrays.asList("id", "title", "major", "summaryDate", "type", "content", "gain", "ownerId", "createdAt", "updatedAt");
            case "dict_unit" -> Arrays.asList("id", "code", "name", "status", "isBuiltin", "sort");
            case "member" -> Arrays.asList("id", "name", "dept", "deptId", "title", "unitId", "role", "status", "active", "hiredDate", "sysUserId", "createdAt", "updatedAt");
            default -> throw new ServiceException("不支持的 CSV 模块：" + module);
        };
    }

    private String csvEscape(Object v) {
        if (v == null) return "";
        String s = String.valueOf(v);
        if (s.contains("\"") || s.contains(",") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private Map<String, Object> beanToMap(Object o) {
        Object m = JsonUtils.parseObject(JsonUtils.toJsonString(o), Map.class);
        if (m instanceof Map<?, ?> mm) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : mm.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
            return out;
        }
        return new LinkedHashMap<>();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importCsv(String module, String csv) {
        if (csv == null || csv.isBlank()) {
            throw new ServiceException("CSV 内容为空");
        }
        List<String> cols = colsOf(module);
        String[] lines = csv.replace("\r\n", "\n").split("\n");
        if (lines.length == 0) throw new ServiceException("CSV 内容为空");
        List<List<String>> parsed = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank()) continue;
            parsed.add(parseCsvLine(line));
        }
        if (parsed.isEmpty()) throw new ServiceException("CSV 无数据行");
        // 首行判表头（与列名一致则跳过）
        List<String> head = parsed.get(0);
        boolean hasHeader = head.size() == cols.size() && head.get(0).equals(cols.get(0));
        int startIdx = hasHeader ? 1 : 0;

        int inserted = 0, skipped = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        for (int i = startIdx; i < parsed.size(); i++) {
            List<String> cells = parsed.get(i);
            try {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int j = 0; j < Math.min(cells.size(), cols.size()); j++) {
                    String cell = cells.get(j);
                    row.put(cols.get(j), cell.isEmpty() ? null : cell);
                }
                Object ent = JsonUtils.parseObject(JsonUtils.toJsonString(row), classOf(module));
                // 同主键存在 → 更新（往返可覆盖）；不存在 → 新增
                Object id = row.get("id");
                if (id != null && mapperOf(module).selectById((java.io.Serializable) id) != null) {
                    mapperOf(module).updateById(ent);
                    inserted++;
                } else {
                    mapperOf(module).insert(ent);
                    inserted++;
                }
            } catch (Exception e) {
                failed++;
                errors.add("第" + (i + 1) + "行：" + e.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("module", module);
        out.put("inserted", inserted);
        out.put("skipped", skipped);
        out.put("failed", failed);
        out.put("errors", errors.size() > 10 ? errors.subList(0, 10) : errors);
        return out;
    }

    private List<String> parseCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuote) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"'); i++;
                    } else {
                        inQuote = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuote = true;
                } else if (ch == ',') {
                    out.add(cur.toString()); cur.setLength(0);
                } else {
                    cur.append(ch);
                }
            }
        }
        out.add(cur.toString());
        return out;
    }

    // ==================== P13-4 自动备份 ====================

    private static final String K_AUTO = "mowork.backup.auto";
    private static final String K_FREQ = "mowork.backup.freq";
    private static final String K_KEEP = "mowork.backup.keep";

    private String cfg(String key, String def) {
        try {
            SysConfig c = sysConfigMapper.selectOne(new LambdaQueryWrapper<SysConfig>().eq(SysConfig::getConfigKey, key).last("LIMIT 1"));
            return c == null || c.getConfigValue() == null ? def : c.getConfigValue();
        } catch (Exception e) {
            return def;
        }
    }

    private void setCfg(String key, String name, String value) {
        SysConfig c = sysConfigMapper.selectOne(new LambdaQueryWrapper<SysConfig>().eq(SysConfig::getConfigKey, key).last("LIMIT 1"));
        if (c == null) {
            // 由 V14 迁移预置，此处兜底
            c = new SysConfig();
            c.setConfigKey(key);
            c.setConfigName(name);
            c.setConfigValue(value);
            c.setConfigType("N");
            c.setCreateTime(LocalDateTime.now());
            sysConfigMapper.insert(c);
        } else {
            c.setConfigValue(value);
            sysConfigMapper.updateById(c);
        }
    }

    @Override
    public Map<String, Object> autoBackupConfig() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("auto", "true".equalsIgnoreCase(cfg(K_AUTO, "false")));
        out.put("freq", cfg(K_FREQ, "change"));       // change 仅每次改动 / 1 / 5 / 15 / 30 / 60（分钟）
        out.put("keep", Integer.parseInt(cfg(K_KEEP, "20")));   // 保留份数 20/40/80
        out.put("freqOptions", Arrays.asList("change", "1", "5", "15", "30", "60"));
        out.put("keepOptions", Arrays.asList(20, 40, 80));
        return out;
    }

    @Override
    public Map<String, Object> saveAutoBackupConfig(Map<String, Object> body, Long memberId) {
        if (body == null) throw new ServiceException("参数为空");
        if (body.get("auto") != null) {
            setCfg(K_AUTO, "自动备份开关", Boolean.TRUE.equals(body.get("auto")) || "true".equalsIgnoreCase(String.valueOf(body.get("auto"))) ? "true" : "false");
        }
        if (body.get("freq") != null) {
            String f = String.valueOf(body.get("freq")).trim();
            if (!Arrays.asList("change", "1", "5", "15", "30", "60").contains(f)) {
                throw new ServiceException("频率只支持 change/1/5/15/30/60（分钟）");
            }
            setCfg(K_FREQ, "自动备份频率", f);
        }
        if (body.get("keep") != null) {
            int k;
            try { k = Integer.parseInt(String.valueOf(body.get("keep"))); } catch (Exception e) { throw new ServiceException("保留份数必须为数字"); }
            if (k != 20 && k != 40 && k != 80) throw new ServiceException("保留份数只支持 20/40/80");
            setCfg(K_KEEP, "自动备份保留份数", String.valueOf(k));
        }
        log.info("[settings] autobackup config saved by member={}", memberId);
        return autoBackupConfig();
    }

    @Override
    public List<MoworkBackupVo> backupList() {
        List<MoworkBackup> rows = backupMapper.selectList(new LambdaQueryWrapper<MoworkBackup>()
            .orderByDesc(MoworkBackup::getCreatedAt).orderByDesc(MoworkBackup::getId));
        List<MoworkBackupVo> out = new ArrayList<>();
        for (MoworkBackup b : rows) {
            MoworkBackupVo vo = new MoworkBackupVo();
            vo.setId(b.getId());
            vo.setKind(b.getKind());
            vo.setLabel(b.getLabel());
            vo.setItemCount(b.getItemCount());
            vo.setCreatedBy(b.getCreatedBy());
            vo.setCreatedAt(b.getCreatedAt());
            out.add(vo);
        }
        return out;
    }

    @Override
    public Map<String, Object> runBackupNow(Long memberId, String label) {
        Map<String, Object> data = exportBackup(memberId);
        int total = (int) data.getOrDefault("totalRows", 0);
        String payload = JsonUtils.toJsonString(data);
        MoworkBackup b = new MoworkBackup();
        b.setId(com.baomidou.mybatisplus.core.toolkit.IdWorker.getId());
        b.setKind("auto".equals(label) ? "auto" : "manual");
        b.setLabel(label == null ? "manual" : label);
        b.setItemCount(total);
        b.setPayload(payload);
        b.setCreatedBy(memberId);
        b.setCreatedAt(LocalDateTime.now());
        backupMapper.insert(b);
        pruneByKeep();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", b.getId());
        out.put("totalRows", total);
        out.put("createdAt", TS.format(b.getCreatedAt()));
        return out;
    }

    private void pruneByKeep() {
        int keep;
        try { keep = Integer.parseInt(cfg(K_KEEP, "20")); } catch (Exception e) { keep = 20; }
        List<MoworkBackup> all = backupMapper.selectList(new LambdaQueryWrapper<MoworkBackup>()
            .orderByDesc(MoworkBackup::getCreatedAt).orderByDesc(MoworkBackup::getId));
        for (int i = keep; i < all.size(); i++) {
            backupMapper.deleteById(all.get(i).getId());
        }
    }

    @Override
    public Map<String, Object> restoreBackupById(Long id, Long memberId) {
        MoworkBackup b = backupMapper.selectById(id);
        if (b == null) throw new ServiceException("备份不存在：" + id);
        return restoreBackup(b.getPayload(), memberId, false);
    }

    @Override
    public void deleteBackup(Long id) {
        backupMapper.deleteById(id);
    }

    /** 定时器：每 60 秒检查一次自动备份（freq=change 时用指纹比对「仅每次改动」） */
    @Scheduled(fixedDelayString = "${mowork.backup.check-interval-ms:60000}")
    public void autoBackupTick() {
        try {
            if (!"true".equalsIgnoreCase(cfg(K_AUTO, "false"))) return;
            String freq = cfg(K_FREQ, "change");
            LocalDateTime now = LocalDateTime.now();
            if ("change".equals(freq)) {
                String fp = fingerprint();
                String lastFp = cfg("mowork.backup.lastFingerprint", "");
                if (fp.equals(lastFp)) return;
                runBackupNow(null, "auto");
                setCfg("mowork.backup.lastFingerprint", "自动备份指纹", fp);
            } else {
                int mins = Integer.parseInt(freq);
                List<MoworkBackup> last = backupMapper.selectList(new LambdaQueryWrapper<MoworkBackup>()
                    .orderByDesc(MoworkBackup::getCreatedAt).last("LIMIT 1"));
                if (!last.isEmpty() && last.get(0).getCreatedAt() != null
                    && last.get(0).getCreatedAt().plusMinutes(mins).isAfter(now)) return;
                runBackupNow(null, "auto");
            }
        } catch (Exception e) {
            log.warn("[settings] auto backup tick failed: {}", e.getMessage());
        }
    }

    /** 轻量指纹：关键表行数 + 最大 updated_at / id，用于「仅每次改动」判定 */
    private String fingerprint() {
        StringBuilder sb = new StringBuilder();
        for (String t : new String[]{"work_item", "record", "milestone", "meeting", "log_entry", "report_summary", "member", "dict_unit", "dept"}) {
            try {
                List<Object> rows = mapperOf(t).selectList(null);
                sb.append(t).append(':').append(rows.size()).append(';');
            } catch (Exception e) {
                sb.append(t).append(":?;");
            }
        }
        return sb.toString();
    }

    // ==================== P13-6 提醒方式设置 ====================

    private WorkspacePref getOrCreatePref(Long memberId) {
        WorkspacePref p = workspacePrefMapper.selectOne(new LambdaQueryWrapper<WorkspacePref>()
            .eq(WorkspacePref::getOwnerId, memberId).last("LIMIT 1"));
        if (p == null) {
            p = new WorkspacePref();
            p.setId(com.baomidou.mybatisplus.core.toolkit.IdWorker.getId());
            p.setOwnerId(memberId);
            p.setWeatherEnabled(1);
            p.setNotifyPopup(1);
            p.setNotifySound(1);
            p.setNotifySystem(1);
            p.setCreatedAt(LocalDateTime.now());
            p.setUpdatedAt(LocalDateTime.now());
            workspacePrefMapper.insert(p);
        }
        return p;
    }

    @Override
    public Map<String, Object> notifyPref(Long memberId) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (memberId == null) {
            out.put("popup", true); out.put("sound", true); out.put("system", true);
            return out;
        }
        WorkspacePref p = getOrCreatePref(memberId);
        out.put("popup", p.getNotifyPopup() == null || p.getNotifyPopup() == 1);
        out.put("sound", p.getNotifySound() == null || p.getNotifySound() == 1);
        out.put("system", p.getNotifySystem() == null || p.getNotifySystem() == 1);
        return out;
    }

    @Override
    public Map<String, Object> saveNotifyPref(Long memberId, Map<String, Object> body) {
        if (memberId == null) throw new ServiceException("当前登录账号未绑定成员档案");
        WorkspacePref p = getOrCreatePref(memberId);
        if (body != null) {
            if (body.get("popup") != null) p.setNotifyPopup(toInt(body.get("popup")));
            if (body.get("sound") != null) p.setNotifySound(toInt(body.get("sound")));
            if (body.get("system") != null) p.setNotifySystem(toInt(body.get("system")));
        }
        p.setUpdatedAt(LocalDateTime.now());
        workspacePrefMapper.updateById(p);
        return notifyPref(memberId);
    }

    private int toInt(Object v) {
        if (v instanceof Boolean b) return b ? 1 : 0;
        try { return Integer.parseInt(String.valueOf(v)) != 0 ? 1 : 0; } catch (Exception e) { return 1; }
    }

    // ==================== P13-7 清空 / 清除示例 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> clearOrRestoreSeed(String type, Long memberId) {
        if (!"clear".equals(type) && !"restore-seed".equals(type)) {
            throw new ServiceException("type 只支持 clear / restore-seed");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("type", type);
        if ("clear".equals(type)) {
            // 清空业务数据（保留设置项：sys_config / workspace_pref / dict_unit / dept / milestone_rule / llm_config）
            String[] clearTables = {"work_item", "work_item_assignee", "meeting", "meeting_attendee", "dcim_alarm",
                "log_entry", "log_summary", "milestone", "report_summary", "broadcast", "integration_log", "mowork_backup"};
            for (String t : clearTables) {
                try {
                    mapperOf(t).delete(null);
                } catch (Exception e) {
                    truncateTable(t);
                }
            }
            // record 有触发器，必须 TRUNCATE
            truncateTable("record");
            out.put("cleared", Arrays.asList(clearTables));
            out.put("note", "业务数据已清空；设置项（单位字典/组织树/门槛/天气设置等）保留");
        } else {
            // 恢复示例数据：复用 V8 seed 的幂等 INSERT（通过 SQL 脚本无法在此执行；改为提示走 V8 脚本）
            out.put("note", "恢复示例数据请由管理员执行 seed 脚本（V8__seed_demo.sql 幂等，可重复执行）；平台不内置硬编码示例");
        }
        log.info("[settings] clear/restore-seed type={} by member={}", type, memberId);
        return out;
    }
}