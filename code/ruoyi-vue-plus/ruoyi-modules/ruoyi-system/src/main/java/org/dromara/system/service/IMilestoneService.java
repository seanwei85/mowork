package org.dromara.system.service;

import org.dromara.system.domain.bo.MilestoneBo;
import org.dromara.system.domain.bo.MilestoneRuleBo;
import org.dromara.system.domain.vo.MilestoneRuleVo;
import org.dromara.system.domain.vo.MilestoneVo;

import java.util.List;
import java.util.Map;

/**
 * 大事记 服务层（§9.5 P9-9~P9-17）
 */
public interface IMilestoneService {

    /** 年度列表（P9-12 年份切换 + 类型/级别筛选 + 检索；P9-13 时间轴/列表同一数据） */
    List<MilestoneVo> list(Integer year, String type, String level, String keyword, String view);

    /** 年度 KPI（P9-15）：本年大事数（自动 X / 手动 Y）、涉及类型数、重大级条数 */
    Map<String, Object> kpi(Integer year);

    /** 类型分布 + 年度帕累托（P9-14） */
    Map<String, Object> distribution(Integer year);

    /** 时间轴（P9-13）：按年/季度分组，重大在前 */
    List<Map<String, Object>> timeline(Integer year);

    /** 可选年份列表 */
    List<Integer> years();

    /** 手动添加（P9-11） */
    Long addManual(MilestoneBo bo, Long operatorId);

    /** 手动编辑（P9-11；auto 条目只读） */
    void editManual(MilestoneBo bo, Long operatorId);

    /** 删除（仅 manual） */
    void remove(Long id, Long operatorId);

    /**
     * 自动收录扫描（P9-10/P9-17）：扫「事项验收通过 / 项目阶段验收通过 / 紧急级 DCIM 告警」，
     * 按 milestone_rule 的启用规则判断门槛，达标且未收录过则写入。
     *
     * @return 本次新收录条数
     */
    int collectAuto();

    /** 自动收录扫描 + 明细（验收用） */
    Map<String, Object> collectAutoDetail();

    /** 门槛规则列表（P9-17） */
    List<MilestoneRuleVo> listRules();

    /** 改门槛规则（P9-17：改条件不改代码） */
    void updateRule(MilestoneRuleBo bo);
}