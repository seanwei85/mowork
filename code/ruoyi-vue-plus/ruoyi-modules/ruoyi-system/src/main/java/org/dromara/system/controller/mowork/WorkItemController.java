package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.bo.WorkItemBo;
import org.dromara.system.domain.bo.WorkItemAssigneeBo;
import org.dromara.system.domain.vo.WorkRecordVo;
import org.dromara.system.domain.vo.WorkItemAssigneeVo;
import org.dromara.system.domain.vo.WorkItemVo;
import org.dromara.system.service.IWorkItemAssigneeService;
import org.dromara.system.service.IWorkItemService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 工作项（待办 / 问题 / 工单 三合一）
 * <p>
 * 权限点：mowork:item:list / query / add / edit / remove / assign / close
 */
@Slf4j
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/item")
public class WorkItemController extends BaseController {

    private final IWorkItemService workItemService;
    private final IWorkItemAssigneeService assigneeService;
    private final MoworkUserContext userContext;
    private final org.dromara.system.service.IDingTalkNotifyService dingTalkNotifyService;

    /** 列表（view = mine / work / issue） */
    @SaCheckPermission("mowork:item:list")
    @GetMapping("/list")
    public R<List<WorkItemVo>> list(WorkItemBo bo) {
        bo.setCurrentMemberId(userContext.currentMemberId(null));
        return R.ok(workItemService.selectList(bo));
    }

    /** 详情（含参与人、处理记录） */
    @SaCheckPermission("mowork:item:query")
    @GetMapping("/{id}")
    public R<WorkItemVo> getInfo(@PathVariable Long id) {
        WorkItemVo v = workItemService.selectDetail(id);
        if (v == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        return R.ok(v);
    }

    /** 参与人列表 */
    @SaCheckPermission("mowork:item:query")
    @GetMapping("/{id}/assignees")
    public R<List<WorkItemAssigneeVo>> assignees(@PathVariable Long id) {
        return R.ok(assigneeService.selectByWorkItem(id));
    }

    /** 处理记录时间线（只读，接口无删改） */
    @SaCheckPermission("mowork:item:query")
    @GetMapping("/{id}/records")
    public R<List<WorkRecordVo>> records(@PathVariable Long id) {
        return R.ok(workItemService.selectRecords(id));
    }

    /** 新增 */
    @SaCheckPermission("mowork:item:add")
    @Log(title = "工作项", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Long> add(@RequestBody WorkItemBo bo) {
        Long me = userContext.currentMemberId(null);
        if (me == null) {
            // 实在没有成员档案：至少要有明确的派单人/责任人，否则拒绝（不造假）
            throw new ServiceException("当前账号未绑定成员档案，无法派单；请联系管理员在「成员通讯录」中绑定");
        }
        return R.ok(workItemService.insert(bo, me));
    }

    /** 修改（列表状态只读；状态回写走状态接口） */
    @SaCheckPermission("mowork:item:edit")
    @Log(title = "工作项", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody WorkItemBo bo) {
        workItemService.update(bo, userContext.currentMemberId(null));
        return R.ok();
    }

    /** 删除（软删除，前端二次确认） */
    @SaCheckPermission("mowork:item:remove")
    @Log(title = "工作项", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(@PathVariable Long[] ids) {
        workItemService.deleteByIds(Arrays.asList(ids), userContext.currentMemberId(null));
        return R.ok();
    }

    /** 还原（撤销删除，P6-8） */
    @SaCheckPermission("mowork:item:remove")
    @Log(title = "工作项", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/restore")
    public R<Void> restore(@PathVariable Long id) {
        workItemService.restore(id, userContext.currentMemberId(null));
        return R.ok();
    }

    /** 状态回写（由进展/验收触发；列表状态列不可直接编辑） */
    @SaCheckPermission("mowork:item:edit")
    @Log(title = "工作项", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}/status")
    public R<Void> changeStatus(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        Integer status = body == null ? null : body.get("status");
        workItemService.changeStatus(id, status, userContext.currentMemberId(null));
        return R.ok();
    }

    /** 验收闭环（仅责任人 / 甲方管理员；参与人未全完成会被拒） */
    @SaCheckPermission("mowork:item:close")
    @Log(title = "工作项", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/close")
    public R<Void> close(@PathVariable Long id) {
        Long me = userContext.requireMemberId(null);
        WorkItemVo w = workItemService.selectDetail(id);
        if (w == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        // P6-21：只有责任人（assignee_id）或甲方管理员（超管）可闭环
        boolean isAssignee = me.equals(w.getAssigneeId());
        if (!isAssignee && !userContext.isSuperAdmin()) {
            throw new ServiceException("只有责任人或甲方管理员可以验收闭环", 403);
        }
        workItemService.close(id, me);
        return R.ok();
    }

    /** 开始下一轮（周期事项；仅责任人） */
    @SaCheckPermission("mowork:item:edit")
    @Log(title = "工作项", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/next-round")
    public R<Void> nextRound(@PathVariable Long id) {
        Long me = userContext.requireMemberId(null);
        WorkItemVo w = workItemService.selectDetail(id);
        if (w == null) {
            throw new ServiceException("工作项不存在：" + id);
        }
        if (!me.equals(w.getAssigneeId())) {
            throw new ServiceException("只有负责人可以开始下一轮", 403);
        }
        workItemService.startNextRound(id, me);
        return R.ok();
    }

    // ============ 多人协作（§6.3） ============

    /** 新增参与人（在办期间可增；闭环后不可） */
    @SaCheckPermission("mowork:item:assign")
    @Log(title = "工作项参与人", businessType = BusinessType.INSERT)
    @PostMapping("/{id}/assignees")
    public R<Long> addAssignee(@PathVariable Long id, @RequestBody WorkItemAssigneeBo bo) {
        bo.setWorkItemId(id);
        return R.ok(assigneeService.insert(bo, userContext.currentMemberId(null)));
    }

    /** 移除参与人（留痕） */
    @SaCheckPermission("mowork:item:assign")
    @Log(title = "工作项参与人", businessType = BusinessType.DELETE)
    @DeleteMapping("/assignees/{id}")
    public R<Void> removeAssignee(@PathVariable Long id) {
        assigneeService.remove(id, userContext.currentMemberId(null));
        return R.ok();
    }

    /** 参与人回完成（只能改自己那行） */
    @SaCheckPermission("mowork:item:edit")
    @Log(title = "工作项参与人", businessType = BusinessType.UPDATE)
    @PostMapping("/assignees/{id}/finish")
    public R<Void> finishAssignee(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        Long me = userContext.requireMemberId(null);
        String note = body == null ? null : body.get("finishNote");
        assigneeService.finish(id, note, me);
        return R.ok();
    }

    /** 进度（完成 2/4） */
    @SaCheckPermission("mowork:item:query")
    @GetMapping("/{id}/progress")
    public R<Map<String, Integer>> progress(@PathVariable Long id) {
        return R.ok(assigneeService.progress(id));
    }

    // ============ Phase 4：处理记录只追加 + 工作进展五档 ============

    /** 追加处理记录（P6-13，只追加不可删改；body: {act, note}） */
    @SaCheckPermission("mowork:item:edit")
    @Log(title = "工作项处理记录", businessType = BusinessType.INSERT)
    @PostMapping("/{id}/records")
    public R<Long> appendRecord(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long me = userContext.requireMemberId(null);
        String act = body == null ? null : body.get("act");
        String note = body == null ? null : body.get("note");
        return R.ok(workItemService.appendManualRecord(id, act, note, me));
    }

    /** 工作进展五档（V4-9；body: {progress, note}；完成→回写状态，受阻→不改） */
    @SaCheckPermission("mowork:item:edit")
    @Log(title = "工作项进展", businessType = BusinessType.INSERT)
    @PostMapping("/{id}/progress")
    public R<Void> addProgress(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long me = userContext.requireMemberId(null);
        String progress = body == null ? null : body.get("progress");
        String note = body == null ? null : body.get("note");
        workItemService.addProgress(id, progress, note, me);
        return R.ok();
    }

    // ============ Phase 5：钉钉推送（P14-2 待办 / P6-23 多人按人推） ============

    /** 推送工作项到钉钉待办（责任人 + 参与人逐个按人推；sourceId 稳定幂等） */
    @SaCheckPermission("mowork:item:push")
    @Log(title = "钉钉推送工作项", businessType = BusinessType.INSERT)
    @PostMapping("/{id}/push")
    public R<Map<String, Object>> pushDingtalk(@PathVariable Long id) {
        Long me = userContext.currentMemberId(null);
        return R.ok(dingTalkNotifyService.pushWorkItem(id, me));
    }
}