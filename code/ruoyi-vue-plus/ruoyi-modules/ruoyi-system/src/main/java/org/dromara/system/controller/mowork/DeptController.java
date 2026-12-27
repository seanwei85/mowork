package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.bo.DeptBo;
import org.dromara.system.domain.vo.DeptVo;
import org.dromara.system.service.IDeptService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;

/**
 * 组织树（单位 → 部门/班组，自关联）
 * <p>
 * 权限点：mowork:dept:list / query / add / edit / remove
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/dept")
public class DeptController extends BaseController {

    private final IDeptService deptService;

    /** 平铺列表 */
    @SaCheckPermission("mowork:dept:list")
    @GetMapping("/list")
    public R<List<DeptVo>> list(DeptBo bo) {
        return R.ok(deptService.selectList(bo));
    }

    /** 树形（单位 → 部门 → 班组） */
    @SaCheckPermission("mowork:dept:list")
    @GetMapping("/tree")
    public R<List<DeptVo>> tree(DeptBo bo) {
        return R.ok(deptService.selectTree(bo));
    }

    /** 某节点子树（含自身，path 前缀） */
    @SaCheckPermission("mowork:dept:list")
    @GetMapping("/subtree/{id}")
    public R<List<DeptVo>> subtree(@PathVariable Long id) {
        return R.ok(deptService.selectSubtree(id));
    }

    /** 详情 */
    @SaCheckPermission("mowork:dept:query")
    @GetMapping("/{id}")
    public R<DeptVo> getInfo(@PathVariable Long id) {
        return R.ok(deptService.selectById(id));
    }

    /** 新增 */
    @SaCheckPermission("mowork:dept:add")
    @Log(title = "组织树", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Long> add(@Validated @RequestBody DeptBo bo) {
        return R.ok(deptService.insert(bo));
    }

    /** 修改（名称/负责人/排序/状态；不动上级） */
    @SaCheckPermission("mowork:dept:edit")
    @Log(title = "组织树", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@Validated @RequestBody DeptBo bo) {
        deptService.update(bo);
        return R.ok();
    }

    /** 删除（有子节点拒绝） */
    @SaCheckPermission("mowork:dept:remove")
    @Log(title = "组织树", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(@PathVariable Long[] ids) {
        deptService.deleteByIds(Arrays.asList(ids));
        return R.ok();
    }
}