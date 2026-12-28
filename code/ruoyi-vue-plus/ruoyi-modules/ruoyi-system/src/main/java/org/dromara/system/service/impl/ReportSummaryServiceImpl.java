package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.ReportSummary;
import org.dromara.system.domain.bo.ReportSummaryBo;
import org.dromara.system.domain.vo.ReportSummaryVo;
import org.dromara.system.mapper.MemberMapper;
import org.dromara.system.mapper.ReportSummaryMapper;
import org.dromara.system.service.IReportSummaryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 工作小结 服务实现（§10 P10-7：富文本 + Word/TXT 导入 → 转 HTML 存库）
 */
@RequiredArgsConstructor
@Service
public class ReportSummaryServiceImpl implements IReportSummaryService {

    private final ReportSummaryMapper summaryMapper;
    private final MemberMapper memberMapper;

    private static final Set<String> TYPES = Set.of("day", "week", "month", "stage");

    @Override
    public List<ReportSummaryVo> list(Long memberId, LocalDate date, String type, String keyword) {
        LambdaQueryWrapper<ReportSummary> lqw = new LambdaQueryWrapper<>();
        if (date != null) {
            lqw.eq(ReportSummary::getSummaryDate, date);
        }
        if (StringUtils.isNotBlank(type)) {
            lqw.eq(ReportSummary::getType, type.trim());
        }
        if (StringUtils.isNotBlank(keyword)) {
            String kw = keyword.trim();
            lqw.and(w -> w.like(ReportSummary::getTitle, kw).or().like(ReportSummary::getContent, kw).or().like(ReportSummary::getGain, kw));
        }
        if (memberId != null) {
            lqw.eq(ReportSummary::getOwnerId, memberId);
        }
        lqw.orderByDesc(ReportSummary::getSummaryDate).orderByDesc(ReportSummary::getId);
        Map<Long, String> names = memberMapper.selectList(null).stream()
            .collect(Collectors.toMap(Member::getId, m -> m.getName() == null ? "" : m.getName(), (a, b) -> a));
        return summaryMapper.selectList(lqw).stream().map(s -> toVo(s, names)).collect(Collectors.toList());
    }

    @Override
    public ReportSummaryVo detail(Long id) {
        ReportSummary s = summaryMapper.selectById(id);
        if (s == null) {
            throw new ServiceException("工作小结不存在：" + id);
        }
        return toVo(s, Map.of());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(ReportSummaryBo bo, Long operatorId) {
        validate(bo);
        ReportSummary s = new ReportSummary();
        apply(s, bo);
        s.setOwnerId(operatorId);
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        summaryMapper.insert(s);
        return s.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(ReportSummaryBo bo, Long operatorId) {
        if (bo == null || bo.getId() == null) {
            throw new ServiceException("工作小结 id 不能为空");
        }
        ReportSummary s = summaryMapper.selectById(bo.getId());
        if (s == null) {
            throw new ServiceException("工作小结不存在：" + bo.getId());
        }
        validate(bo);
        apply(s, bo);
        s.setUpdatedAt(LocalDateTime.now());
        summaryMapper.updateById(s);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long id, Long operatorId) {
        if (summaryMapper.selectById(id) == null) {
            throw new ServiceException("工作小结不存在：" + id);
        }
        summaryMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReportSummaryVo importContent(String fileName, String content, String type, String major, LocalDate date, Long operatorId) {
        if (content == null || content.isBlank()) {
            throw new ServiceException("导入内容为空");
        }
        String html = toHtml(content, fileName);
        String title = fileName == null || fileName.isBlank() ? "导入的小结" : stripExt(fileName);
        ReportSummary s = new ReportSummary();
        s.setTitle(title);
        s.setMajor(major);
        s.setSummaryDate(date == null ? LocalDate.now() : date);
        s.setType(StringUtils.isBlank(type) ? "day" : type.trim());
        s.setContent(html);
        s.setGain("");
        s.setOwnerId(operatorId);
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        summaryMapper.insert(s);
        return toVo(s, Map.of());
    }

    // ==================== 工具 ====================

    private void validate(ReportSummaryBo bo) {
        if (bo == null) {
            throw new ServiceException("参数不能为空");
        }
        if (StringUtils.isBlank(bo.getTitle())) {
            throw new ServiceException("工作小结标题不能为空");
        }
        if (bo.getSummaryDate() == null) {
            throw new ServiceException("工作小结日期不能为空");
        }
        if (StringUtils.isNotBlank(bo.getType()) && !TYPES.contains(bo.getType().trim())) {
            throw new ServiceException("工作小结类型只能为 day / week / month / stage");
        }
    }

    private void apply(ReportSummary s, ReportSummaryBo bo) {
        s.setTitle(bo.getTitle().trim());
        s.setMajor(bo.getMajor());
        s.setSummaryDate(bo.getSummaryDate());
        s.setType(StringUtils.isBlank(bo.getType()) ? "day" : bo.getType().trim());
        s.setContent(bo.getContent());
        s.setGain(bo.getGain());
    }

    private ReportSummaryVo toVo(ReportSummary s, Map<Long, String> names) {
        ReportSummaryVo v = new ReportSummaryVo();
        v.setId(s.getId());
        v.setTitle(s.getTitle());
        v.setMajor(s.getMajor());
        v.setSummaryDate(s.getSummaryDate());
        v.setType(s.getType());
        v.setContent(s.getContent());
        v.setGain(s.getGain());
        v.setOwnerId(s.getOwnerId());
        v.setOwnerName(names.get(s.getOwnerId()));
        v.setCreatedAt(s.getCreatedAt());
        v.setUpdatedAt(s.getUpdatedAt());
        return v;
    }

    private String stripExt(String fileName) {
        int i = fileName.lastIndexOf('.');
        return i > 0 ? fileName.substring(0, i) : fileName;
    }

    /**
     * 内容 → 富文本 HTML（P10-7 排版保留：加粗 / 列表 / 表格）。
     * <p>Word(.docx) 已由前端 mammoth 转 HTML 传进来；纯文本走此转换保留换行、列表与表格。</p>
     */
    private String toHtml(String content, String fileName) {
        String c = content.trim();
        if (c.startsWith("<")) {
            // 已经是 HTML（Word 导入），原样保留
            return c;
        }
        // 纯文本：按行处理，支持 - / 1. 列表、| 表格 | 行、**加粗**
        StringBuilder sb = new StringBuilder();
        String[] lines = c.replace("\r\n", "\n").split("\n", -1);
        boolean inList = false, inTable = false;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                if (inList) {
                    sb.append("</ul>");
                    inList = false;
                }
                if (inTable) {
                    sb.append("</tbody></table>");
                    inTable = false;
                }
                sb.append("<br>");
                continue;
            }
            boolean isList = line.matches("^([-*•]|\\d+\\.)\\s+.*");
            boolean isTable = line.contains("|") && line.startsWith("|");
            if (isList && inTable) {
                sb.append("</tbody></table>");
                inTable = false;
            }
            if (isTable && inList) {
                sb.append("</ul>");
                inList = false;
            }
            if (isList) {
                if (!inList) {
                    sb.append("<ul>");
                    inList = true;
                }
                String item = line.replaceFirst("^([-*•]|\\d+\\.)\\s+", "");
                sb.append("<li>").append(bold(escape(item))).append("</li>");
                continue;
            }
            if (isTable) {
                if (!inTable) {
                    sb.append("<table><tbody>");
                    inTable = true;
                }
                String[] cells = line.replaceAll("^\\|", "").replaceAll("\\|$", "").split("\\|", -1);
                boolean sep = line.matches("^\\|[\\s:+-]+\\|?$");
                if (!sep) {
                    sb.append("<tr>");
                    for (String cell : cells) {
                        sb.append("<td>").append(bold(escape(cell.trim()))).append("</td>");
                    }
                    sb.append("</tr>");
                }
                continue;
            }
            sb.append("<p>").append(bold(escape(line))).append("</p>");
        }
        if (inList) {
            sb.append("</ul>");
        }
        if (inTable) {
            sb.append("</tbody></table>");
        }
        return sb.toString();
    }

    private String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** **加粗** → <strong> */
    private String bold(String s) {
        return s == null ? "" : s.replaceAll("\\*\\*(.+?)\\*\\*", "<strong>$1</strong>");
    }
}