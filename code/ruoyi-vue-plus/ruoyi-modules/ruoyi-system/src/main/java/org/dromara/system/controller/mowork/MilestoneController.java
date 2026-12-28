package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.Member;
import org.dromara.system.domain.bo.MilestoneBo;
import org.dromara.system.domain.bo.MilestoneRuleBo;
import org.dromara.system.domain.vo.MilestoneRuleVo;
import org.dromara.system.domain.vo.MilestoneVo;
import org.dromara.system.mapper.MemberMapper;
import org.dromara.system.service.IMilestoneService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 大事记（§9.5 P9-9~P9-17：年度台账，自动收录 + 手动添加，年度时间轴 + 类型分布）
 * <p>可见范围：全平台可见；仅管理员/主管可添加、编辑；他人只读（P9-16）</p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/milestone")
public class MilestoneController extends BaseController {

    private final IMilestoneService milestoneService;
    private final MoworkUserContext userContext;
    private final MemberMapper memberMapper;

    // ==================== 读（全平台可见） ====================

    /** 年度列表（年份 + 类型/级别筛选 + 检索） */
    @SaCheckPermission("mowork:milestone:view")
    @GetMapping("/list")
    public R<List<MilestoneVo>> list(@RequestParam(required = false) Integer year,
                                     @RequestParam(required = false) String type,
                                     @RequestParam(required = false) String level,
                                     @RequestParam(required = false) String keyword) {
        return R.ok(milestoneService.list(year, type, level, keyword, "list"));
    }

    /** 年度 KPI（P9-15） */
    @SaCheckPermission("mowork:milestone:view")
    @GetMapping("/kpi")
    public R<Map<String, Object>> kpi(@RequestParam(required = false) Integer year) {
        return R.ok(milestoneService.kpi(year));
    }

    /** 类型分布 + 年度帕累托（P9-14） */
    @SaCheckPermission("mowork:milestone:view")
    @GetMapping("/distribution")
    public R<Map<String, Object>> distribution(@RequestParam(required = false) Integer year) {
        return R.ok(milestoneService.distribution(year));
    }

    /** 年度时间轴（P9-13）：按季度分组，重大在前 */
    @SaCheckPermission("mowork:milestone:view")
    @GetMapping("/timeline")
    public R<List<Map<String, Object>>> timeline(@RequestParam(required = false) Integer year) {
        return R.ok(milestoneService.timeline(year));
    }

    /** 可选年份 */
    @SaCheckPermission("mowork:milestone:view")
    @GetMapping("/years")
    public R<List<Integer>> years() {
        return R.ok(milestoneService.years());
    }

    // ==================== 写（仅管理员/主管，P9-16） ====================

    /** 手动添加（P9-11） */
    @SaCheckPermission("mowork:milestone:edit")
    @Log(title = "大事记", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Long> add(@RequestBody MilestoneBo bo) {
        Long me = requireManager();
        return R.ok(milestoneService.addManual(bo, me));
    }

    /** 编辑（manual 可改；auto 只读会被拒） */
    @SaCheckPermission("mowork:milestone:edit")
    @Log(title = "大事记", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody MilestoneBo bo) {
        Long me = requireManager();
        milestoneService.editManual(bo, me);
        return R.ok();
    }

    /** 删除（仅 manual） */
    @SaCheckPermission("mowork:milestone:edit")
    @Log(title = "大事记", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}")
    public R<Void> remove(@PathVariable Long id) {
        Long me = requireManager();
        milestoneService.remove(id, me);
        return R.ok();
    }

    // ==================== 自动收录 / 门槛规则 ====================

    /** 触发一次自动收录扫描（P9-10） */
    @SaCheckPermission("mowork:milestone:edit")
    @Log(title = "大事记自动收录", businessType = BusinessType.UPDATE)
    @PostMapping("/collect")
    public R<Map<String, Object>> collect() {
        requireManager();
        return R.ok(milestoneService.collectAutoDetail());
    }

    /** 门槛规则列表（P9-17） */
    @SaCheckPermission("mowork:milestone:edit")
    @GetMapping("/rules")
    public R<List<MilestoneRuleVo>> rules() {
        return R.ok(milestoneService.listRules());
    }

    /** 改门槛规则（P9-17：改条件不改代码） */
    @SaCheckPermission("mowork:milestone:edit")
    @Log(title = "大事记门槛规则", businessType = BusinessType.UPDATE)
    @PutMapping("/rules")
    public R<Void> updateRule(@RequestBody MilestoneRuleBo bo) {
        requireManager();
        milestoneService.updateRule(bo);
        return R.ok();
    }

    /** 业务角色闸门：member.role 必须是 超管(1) 或 管理员(2) */
    private Long requireManager() {
        Long me = userContext.requireMemberId(null);
        Member m = memberMapper.selectById(me);
        if (m == null || m.getRole() == null || (m.getRole() != 1 && m.getRole() != 2)) {
            throw new ServiceException("只有管理员可以管理大事记", 403);
        }
        return me;
    }
}