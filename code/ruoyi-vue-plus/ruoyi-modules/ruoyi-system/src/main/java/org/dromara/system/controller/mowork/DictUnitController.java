package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.bo.DictUnitBo;
import org.dromara.system.domain.vo.DictUnitVo;
import org.dromara.system.service.IDictUnitService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;

/**
 * 单位字典（4 类可扩展）
 * <p>
 * 权限点：mowork:unit:list / query / add / edit / remove
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/unit")
public class DictUnitController extends BaseController {

    private final IDictUnitService unitService;

    /** 列表 */
    @SaCheckPermission("mowork:unit:list")
    @GetMapping("/list")
    public R<List<DictUnitVo>> list(DictUnitBo bo) {
        return R.ok(unitService.selectList(bo));
    }

    /** 启用中的单位（下拉框用，无需专门权限以外的授权即可） */
    @SaCheckPermission("mowork:unit:list")
    @GetMapping("/enabled")
    public R<List<DictUnitVo>> enabled() {
        return R.ok(unitService.selectEnabledList());
    }

    /** 详情 */
    @SaCheckPermission("mowork:unit:query")
    @GetMapping("/{id}")
    public R<DictUnitVo> getInfo(@PathVariable Long id) {
        return R.ok(unitService.selectById(id));
    }

    /** 新增 */
    @SaCheckPermission("mowork:unit:add")
    @Log(title = "单位字典", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Long> add(@Validated @RequestBody DictUnitBo bo) {
        return R.ok(unitService.insert(bo));
    }

    /** 修改 */
    @SaCheckPermission("mowork:unit:edit")
    @Log(title = "单位字典", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@Validated @RequestBody DictUnitBo bo) {
        unitService.update(bo);
        return R.ok();
    }

    /** 删除（内置 4 类不可删） */
    @SaCheckPermission("mowork:unit:remove")
    @Log(title = "单位字典", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(@PathVariable Long[] ids) {
        unitService.deleteByIds(Arrays.asList(ids));
        return R.ok();
    }
}