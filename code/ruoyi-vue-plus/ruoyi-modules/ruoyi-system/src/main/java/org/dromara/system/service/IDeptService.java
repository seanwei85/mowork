package org.dromara.system.service;

import org.dromara.system.domain.bo.DeptBo;
import org.dromara.system.domain.vo.DeptVo;

import java.util.Collection;
import java.util.List;

/**
 * 组织树 服务层
 */
public interface IDeptService {

    /** 平铺列表（按 parent/unit 过滤可选） */
    List<DeptVo> selectList(DeptBo bo);

    /** 树形（顶层 children 递归，按 sort,id 排序） */
    List<DeptVo> selectTree(DeptBo bo);

    /** 按 id 查 */
    DeptVo selectById(Long id);

    /** 按 name 查（同父/同单位下重名校验用） */
    boolean checkNameUnique(Long parentId, Long unitId, String name, Long excludeId);

    /** 新增；自动算 path */
    Long insert(DeptBo bo);

    /** 修改；不动 path（path 只由新增时生成，改父级走移动接口） */
    void update(DeptBo bo);

    /** 删除；有子节点或已被成员引用时拒绝 */
    void deleteByIds(Collection<Long> ids);

    /** 某节点子树（含自身，path 前缀匹配） */
    List<DeptVo> selectSubtree(Long id);
}