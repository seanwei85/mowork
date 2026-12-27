package org.dromara.system.service;

import org.dromara.system.domain.bo.DictUnitBo;
import org.dromara.system.domain.vo.DictUnitVo;

import java.util.Collection;
import java.util.List;

/**
 * 单位字典 服务层
 */
public interface IDictUnitService {

    /** 查询全部单位（按 sort 升序） */
    List<DictUnitVo> selectList(DictUnitBo bo);

    /** 查询启用中的单位 */
    List<DictUnitVo> selectEnabledList();

    /** 按 id 查 */
    DictUnitVo selectById(Long id);

    /** 校验编码唯一（不含自身） */
    boolean checkCodeUnique(String code, Long excludeId);

    /** 新增 */
    Long insert(DictUnitBo bo);

    /** 修改（内置 4 类允许改名/停用，不允许改编码） */
    void update(DictUnitBo bo);

    /** 删除；内置 4 类不可删 */
    void deleteByIds(Collection<Long> ids);
}