package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.MapstructUtils;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.DictUnit;
import org.dromara.system.domain.bo.DictUnitBo;
import org.dromara.system.domain.vo.DictUnitVo;
import org.dromara.system.mapper.DictUnitMapper;
import org.dromara.system.service.IDictUnitService;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/**
 * 单位字典 服务层实现
 * <p>
 * 规则（《数据库设计.md》§13）：
 * - 预置 4 类 is_builtin=1：不可删、不可改编码；可改名/停用
 * - 新增单位 = 插一行，不改代码
 * - 停用不删，历史引用仍有效
 */
@RequiredArgsConstructor
@Service
public class DictUnitServiceImpl implements IDictUnitService {

    private final DictUnitMapper unitMapper;

    @Override
    public List<DictUnitVo> selectList(DictUnitBo bo) {
        LambdaQueryWrapper<DictUnit> lqw = new LambdaQueryWrapper<>();
        if (bo != null) {
            if (StringUtils.isNotBlank(bo.getCode())) {
                lqw.like(DictUnit::getCode, bo.getCode());
            }
            if (StringUtils.isNotBlank(bo.getName())) {
                lqw.like(DictUnit::getName, bo.getName());
            }
            if (bo.getStatus() != null) {
                lqw.eq(DictUnit::getStatus, bo.getStatus());
            }
        }
        lqw.orderByAsc(DictUnit::getSort).orderByAsc(DictUnit::getId);
        return unitMapper.selectVoList(lqw);
    }

    @Override
    public List<DictUnitVo> selectEnabledList() {
        LambdaQueryWrapper<DictUnit> lqw = new LambdaQueryWrapper<>(DictUnit.class)
            .eq(DictUnit::getStatus, 1)
            .orderByAsc(DictUnit::getSort)
            .orderByAsc(DictUnit::getId);
        return unitMapper.selectVoList(lqw);
    }

    @Override
    public DictUnitVo selectById(Long id) {
        return unitMapper.selectVoById(id);
    }

    @Override
    public boolean checkCodeUnique(String code, Long excludeId) {
        LambdaQueryWrapper<DictUnit> lqw = new LambdaQueryWrapper<>(DictUnit.class)
            .eq(DictUnit::getCode, code);
        if (excludeId != null) {
            lqw.ne(DictUnit::getId, excludeId);
        }
        return unitMapper.selectCount(lqw) == 0;
    }

    @Override
    public Long insert(DictUnitBo bo) {
        if (!checkCodeUnique(bo.getCode(), null)) {
            throw new ServiceException("单位编码已存在：" + bo.getCode());
        }
        DictUnit entity = MapstructUtils.convert(bo, DictUnit.class);
        if (entity.getStatus() == null) {
            entity.setStatus(1);
        }
        if (entity.getSort() == null) {
            entity.setSort(0);
        }
        entity.setIsBuiltin(0);
        entity.setId(null);
        unitMapper.insert(entity);
        return entity.getId();
    }

    @Override
    public void update(DictUnitBo bo) {
        DictUnit old = unitMapper.selectById(bo.getId());
        if (old == null) {
            throw new ServiceException("单位不存在：" + bo.getId());
        }
        // 内置单位不允许改编码（编码是程序约定的取值）
        if (Integer.valueOf(1).equals(old.getIsBuiltin())
            && StringUtils.isNotBlank(bo.getCode()) && !bo.getCode().equals(old.getCode())) {
            throw new ServiceException("内置单位的编码不可修改");
        }
        DictUnit entity = MapstructUtils.convert(bo, DictUnit.class);
        entity.setIsBuiltin(old.getIsBuiltin()); // 内置标记不允许通过接口改
        if (entity.getCode() == null || entity.getCode().isBlank()) {
            entity.setCode(null); // 不传编码 = 不改
        }
        unitMapper.updateById(entity);
    }

    @Override
    public void deleteByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        // 内置 4 类不可删：停用代替
        long builtin = unitMapper.selectCount(new LambdaQueryWrapper<DictUnit>()
            .in(DictUnit::getId, ids)
            .eq(DictUnit::getIsBuiltin, 1));
        if (builtin > 0) {
            throw new ServiceException("内置单位不可删除，请改为停用");
        }
        unitMapper.deleteByIds(ids);
    }
}