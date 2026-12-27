package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.domain.bo.MemberBo;
import org.dromara.system.domain.vo.MemberVo;
import org.dromara.system.service.IDingTalkService;
import org.dromara.system.service.IMemberService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 成员通讯录（钉钉通讯录同步）
 * <p>
 * 权限点：mowork:member:list / query / add / edit / remove / sync
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/member")
public class MemberController extends BaseController {

    private final IMemberService memberService;
    private final IDingTalkService dingTalkService;

    /** 列表 */
    @SaCheckPermission("mowork:member:list")
    @GetMapping("/list")
    public R<List<MemberVo>> list(MemberBo bo) {
        return R.ok(memberService.selectList(bo));
    }

    /** 钉钉应用是否已配置 */
    @SaCheckPermission("mowork:member:list")
    @GetMapping("/dingtalk/status")
    public R<Map<String, Object>> dingtalkStatus() {
        return R.ok(Map.of("configured", dingTalkService.isConfigured()));
    }

    /** 按单位分组计数 */
    @SaCheckPermission("mowork:member:list")
    @GetMapping("/count-by-unit")
    public R<Map<String, Long>> countByUnit() {
        return R.ok(memberService.countByUnit());
    }

    /** 详情 */
    @SaCheckPermission("mowork:member:query")
    @GetMapping("/{id}")
    public R<MemberVo> getInfo(@PathVariable Long id) {
        return R.ok(memberService.selectById(id));
    }

    /** 手工新增 */
    @SaCheckPermission("mowork:member:add")
    @Log(title = "成员通讯录", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Long> add(@Validated @RequestBody MemberBo bo) {
        return R.ok(memberService.insert(bo));
    }

    /** 修改（单位/组织节点/角色/状态/姓名/职位） */
    @SaCheckPermission("mowork:member:edit")
    @Log(title = "成员通讯录", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@Validated @RequestBody MemberBo bo) {
        memberService.update(bo);
        return R.ok();
    }

    /** 删除 */
    @SaCheckPermission("mowork:member:remove")
    @Log(title = "成员通讯录", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(@PathVariable Long[] ids) {
        memberService.deleteByIds(Arrays.asList(ids));
        return R.ok();
    }

    /** 从钉钉通讯录全量同步 */
    @SaCheckPermission("mowork:member:sync")
    @Log(title = "成员通讯录", businessType = BusinessType.UPDATE)
    @PostMapping("/sync")
    public R<Map<String, Integer>> sync() {
        if (!dingTalkService.isConfigured()) {
            throw new ServiceException("钉钉应用未配置（mowork.dingtalk），无法同步通讯录");
        }
        return R.ok(memberService.syncFromDingtalk());
    }
}