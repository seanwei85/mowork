package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.*;
import org.dromara.system.domain.bo.LlmConfigBo;
import org.dromara.system.domain.bo.LogEntryBo;
import org.dromara.system.domain.vo.*;
import org.dromara.system.mapper.*;
import org.dromara.system.service.IWorkLogService;
import org.dromara.common.json.utils.JsonUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 工作日志 服务实现（§8.5）
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class WorkLogServiceImpl implements IWorkLogService {

    private final LogEntryMapper entryMapper;
    private final LogSummaryMapper summaryMapper;
    private final LlmConfigMapper llmConfigMapper;
    private final WorkItemMapper workItemMapper;

    // ==================== 日志条目 ====================

    @Override
    public List<LogEntryVo> selectEntries(Long ownerId, LocalDate from, LocalDate to) {
        LambdaQueryWrapper<LogEntry> lqw = new LambdaQueryWrapper<LogEntry>()
            .eq(LogEntry::getOwnerId, ownerId);
        if (from != null) {
            lqw.ge(LogEntry::getLogDate, from);
        }
        if (to != null) {
            lqw.le(LogEntry::getLogDate, to);
        }
        lqw.orderByDesc(LogEntry::getLogDate).orderByDesc(LogEntry::getCreatedAt);
        List<LogEntry> list = entryMapper.selectList(lqw);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, WorkItem> wiMap = new HashMap<>();
        List<Long> wiIds = list.stream().map(LogEntry::getWorkItemId).filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (!wiIds.isEmpty()) {
            workItemMapper.selectBatchIds(wiIds).forEach(w -> wiMap.put(w.getId(), w));
        }
        return list.stream().map(e -> {
            LogEntryVo v = new LogEntryVo();
            v.setId(e.getId());
            v.setOwnerId(e.getOwnerId());
            v.setLogDate(e.getLogDate());
            v.setSource(e.getSource());
            v.setWorkItemId(e.getWorkItemId());
            v.setTitle(e.getTitle());
            v.setContent(e.getContent());
            v.setCreatedAt(e.getCreatedAt());
            v.setUpdatedAt(e.getUpdatedAt());
            WorkItem wi = wiMap.get(e.getWorkItemId());
            if (wi != null) {
                v.setWorkItemCode(wi.getCode());
                v.setWorkItemTitle(wi.getTitle());
            }
            return v;
        }).collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long addManualEntry(LogEntryBo bo, Long ownerId) {
        if (bo == null || StringUtils.isBlank(bo.getTitle())) {
            throw new ServiceException("标题不能为空");
        }
        if (bo.getLogDate() == null) {
            throw new ServiceException("日志日期不能为空");
        }
        if (bo.getLogDate().isAfter(LocalDate.now())) {
            throw new ServiceException("日志日期不能晚于今天");
        }
        LogEntry e = new LogEntry();
        e.setOwnerId(ownerId);
        e.setLogDate(bo.getLogDate());
        e.setSource("manual");
        e.setWorkItemId(bo.getWorkItemId());
        e.setTitle(bo.getTitle());
        e.setContent(bo.getContent());
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        entryMapper.insert(e);
        return e.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteManualEntry(Long id, Long ownerId) {
        LogEntry e = entryMapper.selectById(id);
        if (e == null) {
            throw new ServiceException("日志条目不存在：" + id);
        }
        if (!"manual".equals(e.getSource())) {
            throw new ServiceException("自动记录的条目不能手动删除");
        }
        if (!Objects.equals(e.getOwnerId(), ownerId)) {
            throw new ServiceException("只能删除自己的日志条目", 403);
        }
        entryMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void autoRecord(Long ownerId, LocalDate logDate, Long workItemId, String title, String content) {
        if (ownerId == null || logDate == null || workItemId == null) {
            return;
        }
        // 幂等：同人同日同事项只记一条（uk_log_entry 唯一索引，先查后插）
        Long cnt = entryMapper.selectCount(new LambdaQueryWrapper<LogEntry>()
            .eq(LogEntry::getOwnerId, ownerId)
            .eq(LogEntry::getLogDate, logDate)
            .eq(LogEntry::getSource, "auto")
            .eq(LogEntry::getWorkItemId, workItemId));
        if (cnt != null && cnt > 0) {
            return;
        }
        LogEntry e = new LogEntry();
        e.setOwnerId(ownerId);
        e.setLogDate(logDate);
        e.setSource("auto");
        e.setWorkItemId(workItemId);
        e.setTitle(title);
        e.setContent(content);
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        try {
            entryMapper.insert(e);
        } catch (Exception ex) {
            // 并发下唯一索引冲突 → 忽略（幂等）
            log.debug("log_entry auto record 幂等冲突忽略: {}", ex.getMessage());
        }
    }

    // ==================== 总结生成 ====================

    @Override
    public LogSummaryVo generate(Long ownerId, String kind, LocalDate date, boolean useLlm) {
        if (kind == null || (!"day".equals(kind) && !"week".equals(kind) && !"month".equals(kind))) {
            throw new ServiceException("kind 只能为 day / week / month");
        }
        LocalDate base = date == null ? LocalDate.now() : date;
        LocalDate from, to;
        String periodKey;
        if ("day".equals(kind)) {
            from = base;
            to = base;
            periodKey = base.toString();
        } else if ("week".equals(kind)) {
            LocalDate monday = base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            from = monday;
            to = monday.plusDays(6);
            periodKey = base.getYear() + "-W" + String.format("%02d", base.get(java.time.temporal.WeekFields.ISO.weekOfWeekBasedYear()));
        } else {
            from = base.withDayOfMonth(1);
            to = base.with(TemporalAdjusters.lastDayOfMonth());
            periodKey = String.format("%d-%02d", base.getYear(), base.getMonthValue());
        }

        List<LogEntry> entries = entryMapper.selectList(new LambdaQueryWrapper<LogEntry>()
            .eq(LogEntry::getOwnerId, ownerId)
            .ge(LogEntry::getLogDate, from)
            .le(LogEntry::getLogDate, to)
            .orderByAsc(LogEntry::getLogDate));

        // 规则模板生成
        String ruleContent = buildRuleSummary(entries, kind, from, to);
        LogSummaryVo vo = new LogSummaryVo();
        vo.setKind(kind);
        vo.setPeriodKey(periodKey);
        vo.setRevision(nextRevision(ownerId, kind, periodKey));
        vo.setGeneratedBy("rule");
        vo.setContent(ruleContent);

        if (useLlm) {
            LlmConfig cfg = getConfigEntity(ownerId);
            if (cfg == null || cfg.getEnabled() == null || cfg.getEnabled() != 1) {
                vo.setDegradeReason("未配置或未启用大模型，已使用规则模板");
                return vo;
            }
            String prompt = buildLlmPrompt(entries, kind, from, to);
            try {
                String text = callLlm(cfg, prompt);
                if (StringUtils.isNotBlank(text)) {
                    vo.setContent(text.trim());
                    vo.setGeneratedBy("llm");
                    return vo;
                }
                vo.setDegradeReason("大模型返回为空，已降级规则模板");
            } catch (Exception ex) {
                log.warn("大模型生成失败，降级规则模板: {}", ex.getMessage());
                vo.setDegradeReason("大模型调用失败（" + simplify(ex.getMessage()) + "），已降级规则模板");
            }
        }
        return vo;
    }

    private String simplify(String msg) {
        if (msg == null) {
            return "未知错误";
        }
        return msg.length() > 120 ? msg.substring(0, 120) : msg;
    }

    /** 规则模板：按「已完成 / 进行中 / 逾期风险 / 待验收 / 会议」分组 */
    private String buildRuleSummary(List<LogEntry> entries, String kind, LocalDate from, LocalDate to) {
        StringBuilder sb = new StringBuilder();
        String k = "day".equals(kind) ? "今日" : "week".equals(kind) ? "本周" : "本月";
        sb.append("## ").append(k).append("工作总结（").append(from).append(" ~ ").append(to).append("）\n\n");
        if (entries.isEmpty()) {
            sb.append("本周期暂无日志记录。\n");
            return sb.toString();
        }
        // 按事项状态分组
        Map<String, List<LogEntry>> groups = new LinkedHashMap<>();
        groups.put("已完成", new ArrayList<>());
        groups.put("进行中", new ArrayList<>());
        groups.put("待验收", new ArrayList<>());
        groups.put("逾期风险", new ArrayList<>());
        groups.put("会议", new ArrayList<>());
        groups.put("其他", new ArrayList<>());

        List<Long> wiIds = entries.stream().map(LogEntry::getWorkItemId).filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, WorkItem> wiMap = new HashMap<>();
        if (!wiIds.isEmpty()) {
            workItemMapper.selectBatchIds(wiIds).forEach(w -> wiMap.put(w.getId(), w));
        }
        LocalDate today = LocalDate.now();
        for (LogEntry e : entries) {
            WorkItem w = wiMap.get(e.getWorkItemId());
            String line = "- " + e.getTitle() + (StringUtils.isNotBlank(e.getContent()) ? "：" + e.getContent() : "");
            if (w == null) {
                groups.get("其他").add(e);
                continue;
            }
            boolean overdue = w.getDueDate() != null && w.getDueDate().isBefore(today) && w.getStatus() != null && w.getStatus() != 3;
            if (overdue) {
                groups.get("逾期风险").add(e);
            } else if (w.getStatus() != null && w.getStatus() == 3) {
                groups.get("已完成").add(e);
            } else if (w.getStatus() != null && w.getStatus() == 2) {
                groups.get("待验收").add(e);
            } else if (w.getType() != null && w.getType() == 1 && w.getMeetingId() != null) {
                groups.get("会议").add(e);
            } else {
                groups.get("进行中").add(e);
            }
        }
        for (Map.Entry<String, List<LogEntry>> g : groups.entrySet()) {
            if (g.getValue().isEmpty()) {
                continue;
            }
            sb.append("### ").append(g.getKey()).append("\n");
            for (LogEntry e : g.getValue()) {
                sb.append("- ").append(e.getTitle());
                if (StringUtils.isNotBlank(e.getContent())) {
                    sb.append("：").append(e.getContent());
                }
                sb.append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    /** 发送给大模型的请求体：只含本周期日志文本（V3-26） */
    private String buildLlmPrompt(List<LogEntry> entries, String kind, LocalDate from, LocalDate to) {
        StringBuilder sb = new StringBuilder();
        sb.append("请根据以下工作记录，写一份").append("day".equals(kind) ? "当日" : "week".equals(kind) ? "本周" : "本月")
            .append("工作总结（").append(from).append(" ~ ").append(to).append("）。\n\n");
        for (LogEntry e : entries) {
            sb.append("- ").append(e.getLogDate()).append(" ").append(e.getTitle());
            if (StringUtils.isNotBlank(e.getContent())) {
                sb.append("：").append(e.getContent());
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private String callLlm(LlmConfig cfg, String prompt) throws Exception {
        String baseUrl = cfg.getBaseUrl();
        if (StringUtils.isBlank(baseUrl)) {
            throw new IllegalStateException("baseUrl 未配置");
        }
        String url = baseUrl.endsWith("/") ? baseUrl + "chat/completions" : baseUrl + "/chat/completions";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.getModel());
        List<Map<String, String>> msgs = new ArrayList<>();
        msgs.add(Map.of("role", "user", "content", prompt));
        body.put("messages", msgs);
        body.put("stream", false);
        int timeout = cfg.getTimeoutSec() == null ? 30 : Math.max(1, cfg.getTimeoutSec());
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(Math.min(5, timeout))).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(timeout))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + (cfg.getApiKey() == null ? "" : cfg.getApiKey()))
            .POST(HttpRequest.BodyPublishers.ofString(JsonUtils.toJsonString(body)))
            .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode());
        }
        tools.jackson.databind.JsonNode root = JsonUtils.getJsonMapper().readTree(resp.body());
        tools.jackson.databind.JsonNode choices = root.path("choices");
        if (choices.isArray() && choices.size() > 0) {
            return choices.get(0).path("message").path("content").asText("");
        }
        return "";
    }

    // ==================== 修订保存 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LogSummaryVo saveRevision(Long ownerId, String kind, String periodKey, String content, String generatedBy) {
        if (StringUtils.isBlank(kind) || StringUtils.isBlank(periodKey)) {
            throw new ServiceException("kind 与 periodKey 不能为空");
        }
        if (content == null) {
            throw new ServiceException("总结内容不能为空");
        }
        int rev = nextRevision(ownerId, kind, periodKey);
        LogSummary s = new LogSummary();
        s.setOwnerId(ownerId);
        s.setKind(kind);
        s.setPeriodKey(periodKey);
        s.setContent(content);
        s.setRevision(rev);
        s.setGeneratedBy(StringUtils.isBlank(generatedBy) ? "rule" : generatedBy);
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        summaryMapper.insert(s);
        LogSummaryVo vo = new LogSummaryVo();
        vo.setId(s.getId());
        vo.setKind(kind);
        vo.setPeriodKey(periodKey);
        vo.setContent(content);
        vo.setRevision(rev);
        vo.setGeneratedBy(s.getGeneratedBy());
        return vo;
    }

    private int nextRevision(Long ownerId, String kind, String periodKey) {
        List<LogSummary> list = summaryMapper.selectList(new LambdaQueryWrapper<LogSummary>()
            .eq(LogSummary::getOwnerId, ownerId)
            .eq(LogSummary::getKind, kind)
            .eq(LogSummary::getPeriodKey, periodKey));
        if (list.isEmpty()) {
            return 1;
        }
        return list.stream().map(LogSummary::getRevision).filter(Objects::nonNull).max(Integer::compareTo).orElse(0) + 1;
    }

    @Override
    public List<LogSummaryVo> listRevisions(Long ownerId, String kind, String periodKey) {
        List<LogSummary> list = summaryMapper.selectList(new LambdaQueryWrapper<LogSummary>()
            .eq(LogSummary::getOwnerId, ownerId)
            .eq(LogSummary::getKind, kind)
            .eq(LogSummary::getPeriodKey, periodKey)
            .orderByDesc(LogSummary::getRevision));
        return list.stream().map(s -> {
            LogSummaryVo v = new LogSummaryVo();
            v.setId(s.getId());
            v.setOwnerId(s.getOwnerId());
            v.setKind(s.getKind());
            v.setPeriodKey(s.getPeriodKey());
            v.setContent(s.getContent());
            v.setRevision(s.getRevision());
            v.setGeneratedBy(s.getGeneratedBy());
            v.setCreatedAt(s.getCreatedAt());
            v.setUpdatedAt(s.getUpdatedAt());
            return v;
        }).collect(Collectors.toList());
    }

    // ==================== 大模型配置 ====================

    private LlmConfig getConfigEntity(Long ownerId) {
        List<LlmConfig> list = llmConfigMapper.selectList(new LambdaQueryWrapper<LlmConfig>()
            .eq(LlmConfig::getOwnerId, ownerId).orderByDesc(LlmConfig::getId).last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public LlmConfigVo getLlmConfig(Long ownerId) {
        LlmConfig cfg = getConfigEntity(ownerId);
        LlmConfigVo vo = new LlmConfigVo();
        if (cfg == null) {
            vo.setScope("personal");
            vo.setEnabled(0);
            vo.setTimeoutSec(30);
            vo.setApiKeyConfigured(false);
            return vo;
        }
        vo.setId(cfg.getId());
        vo.setOwnerId(cfg.getOwnerId());
        vo.setScope(cfg.getScope());
        vo.setEnabled(cfg.getEnabled());
        vo.setProvider(cfg.getProvider());
        vo.setBaseUrl(cfg.getBaseUrl());
        vo.setModel(cfg.getModel());
        vo.setTimeoutSec(cfg.getTimeoutSec());
        vo.setApiKeyConfigured(StringUtils.isNotBlank(cfg.getApiKey()));
        vo.setApiKeyMasked(maskKey(cfg.getApiKey()));
        vo.setCreatedAt(cfg.getCreatedAt());
        vo.setUpdatedAt(cfg.getUpdatedAt());
        return vo;
    }

    private String maskKey(String k) {
        if (StringUtils.isBlank(k)) {
            return null;
        }
        if (k.length() <= 8) {
            return "****";
        }
        return k.substring(0, 4) + "****" + k.substring(k.length() - 4);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveLlmConfig(Long ownerId, LlmConfigBo bo) {
        if (bo == null) {
            throw new ServiceException("配置不能为空");
        }
        LlmConfig cfg = getConfigEntity(ownerId);
        boolean isNew = cfg == null;
        if (isNew) {
            cfg = new LlmConfig();
            cfg.setOwnerId(ownerId);
            cfg.setScope("personal");
            cfg.setCreatedAt(LocalDateTime.now());
        }
        if (bo.getEnabled() != null) {
            cfg.setEnabled(bo.getEnabled());
        }
        if (bo.getProvider() != null) {
            cfg.setProvider(bo.getProvider());
        }
        if (bo.getBaseUrl() != null) {
            cfg.setBaseUrl(bo.getBaseUrl());
        }
        if (bo.getModel() != null) {
            cfg.setModel(bo.getModel());
        }
        if (bo.getTimeoutSec() != null) {
            cfg.setTimeoutSec(bo.getTimeoutSec());
        }
        // api_key：留空表示不改（避免前端回显后再提交把 key 清空）
        if (StringUtils.isNotBlank(bo.getApiKey())) {
            cfg.setApiKey(bo.getApiKey().trim());
        }
        cfg.setUpdatedAt(LocalDateTime.now());
        if (isNew) {
            llmConfigMapper.insert(cfg);
        } else if (cfg.getId() != null) {
            llmConfigMapper.updateById(cfg);
        }
    }
}