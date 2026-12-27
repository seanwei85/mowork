package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.MapstructUtils;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.Dept;
import org.dromara.system.domain.DictUnit;
import org.dromara.system.domain.bo.DeptBo;
import org.dromara.system.domain.vo.DeptVo;
import org.dromara.system.mapper.DeptMapper;
import org.dromara.system.mapper.DictUnitMapper;
import org.dromara.system.service.IDeptService;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 组织树 服务层实现（《数据库设计.md》§14）
 * <p>
 * path：新增时按 父.path + id + "/" 生成；子树查询用 LIKE 前缀。
 * 删除：有子节点拒绝；有 leader/成员引用由上层 module 校验（Phase 1 无 member 表）。
 */
@RequiredArgsConstructor
@Service
public class DeptServiceImpl implements IDeptService {

    private final DeptMapper deptMapper;
    private final DictUnitMapper unitMapper;

    @Override
    public List<DeptVo> selectList(DeptBo bo) {
        LambdaQueryWrapper<Dept> lqw = new LambdaQueryWrapper<>();
        if (bo != null) {
            if (bo.getParentId() != null) {
                lqw.eq(Dept::getParentId, bo.getParentId());
            }
            if (bo.getUnitId() != null) {
                lqw.eq(Dept::getUnitId, bo.getUnitId());
            }
            if (StringUtils.isNotBlank(bo.getName())) {
                lqw.like(Dept::getName, bo.getName());
            }
            if (bo.getStatus() != null) {
                lqw.eq(Dept::getStatus, bo.getStatus());
            }
        }
        lqw.orderByAsc(Dept::getSort).orderByAsc(Dept::getId);
        List<DeptVo> list = deptMapper.selectVoList(lqw);
        fillUnitName(list);
        return list;
    }

    @Override
    public List<DeptVo> selectTree(DeptBo bo) {
        List<DeptVo> all = selectList(bo);
        Map<Long, DeptVo> map = new LinkedHashMap<>();
        for (DeptVo v : all) {
            v.setChildren(new ArrayList<>());
            map.put(v.getId(), v);
        }
        List<DeptVo> roots = new ArrayList<>();
        for (DeptVo v : all) {
            DeptVo p = v.getParentId() == null ? null : map.get(v.getParentId());
            if (p == null) {
                roots.add(v);
            } else {
                p.getChildren().add(v);
            }
        }
        return roots;
    }

    @Override
    public DeptVo selectById(Long id) {
        DeptVo v = deptMapper.selectVoById(id);
        if (v != null) {
            fillUnitName(List.of(v));
        }
        return v;
    }

    @Override
    public boolean checkNameUnique(Long parentId, Long unitId, String name, Long excludeId) {
        LambdaQueryWrapper<Dept> lqw = new LambdaQueryWrapper<Dept>()
            .eq(Dept::getName, name)
            .eq(Dept::getUnitId, unitId);
        if (parentId != null) {
            lqw.eq(Dept::getParentId, parentId);
        } else {
            lqw.isNull(Dept::getParentId);
        }
        if (excludeId != null) {
            lqw.ne(Dept::getId, excludeId);
        }
        return deptMapper.selectCount(lqw) == 0;
    }

    @Override
    public Long insert(DeptBo bo) {
        if (!checkNameUnique(bo.getParentId(), bo.getUnitId(), bo.getName(), null)) {
            throw new ServiceException("同一上级下已存在同名部门：" + bo.getName());
        }
        // 父节点校验
        String prefix = "/";
        if (bo.getParentId() != null) {
            Dept parent = deptMapper.selectById(bo.getParentId());
            if (parent == null) {
                throw new ServiceException("上级节点不存在：" + bo.getParentId());
            }
            if (!Objects.equals(parent.getUnitId(), bo.getUnitId())) {
                throw new ServiceException("子节点的所属单位必须与上级一致");
            }
            prefix = parent.getPath();
        } else {
            // 顶层节点所属单位必须存在且启用
            DictUnit unit = unitMapper.selectById(bo.getUnitId());
            if (unit == null) {
                throw new ServiceException("所属单位不存在：" + bo.getUnitId());
            }
        }
        Dept entity = MapstructUtils.convert(bo, Dept.class);
        if (entity.getStatus() == null) {
            entity.setStatus(1);
        }
        if (entity.getSort() == null) {
            entity.setSort(0);
        }
        entity.setId(null);
        entity.setPath(prefix); // 先占位，insert 后再补完整 path
        deptMapper.insert(entity);
        String fullPath = prefix + entity.getId() + "/";
        Dept upd = new Dept();
        upd.setId(entity.getId());
        upd.setPath(fullPath);
        deptMapper.updateById(upd);
        return entity.getId();
    }

    @Override
    public void update(DeptBo bo) {
        Dept old = deptMapper.selectById(bo.getId());
        if (old == null) {
            throw new ServiceException("部门不存在：" + bo.getId());
        }
        if (!checkNameUnique(old.getParentId(), old.getUnitId(), bo.getName(), bo.getId())) {
            throw new ServiceException("同一上级下已存在同名部门：" + bo.getName());
        }
        Dept entity = MapstructUtils.convert(bo, Dept.class);
        // 不允许通过修改接口改上级/所属单位（改上级需刻意设计路径重算，Phase 1 不做）
        entity.setParentId(old.getParentId());
        entity.setUnitId(old.getUnitId());
        entity.setPath(old.getPath());
        deptMapper.updateById(entity);
    }

    @Override
    public void deleteByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (Long id : ids) {
            Long childCount = deptMapper.selectCount(new LambdaQueryWrapper<Dept>().eq(Dept::getParentId, id));
            if (childCount > 0) {
                throw new ServiceException("存在下级节点，不能删除（id=" + id + "）");
            }
        }
        deptMapper.deleteByIds(ids);
    }

    @Override
    public List<DeptVo> selectSubtree(Long id) {
        Dept self = deptMapper.selectById(id);
        if (self == null) {
            return List.of();
        }
        LambdaQueryWrapper<Dept> lqw = new LambdaQueryWrapper<Dept>()
            .likeRight(Dept::getPath, self.getPath())
            .orderByAsc(Dept::getSort).orderByAsc(Dept::getId);
        List<DeptVo> list = deptMapper.selectVoList(lqw);
        fillUnitName(list);
        return list;
    }

    private void fillUnitName(List<DeptVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> unitIds = new HashSet<>();
        for (DeptVo v : list) {
            if (v.getUnitId() != null) {
                unitIds.add(v.getUnitId());
            }
        }
        if (unitIds.isEmpty()) {
            return;
        }
        Map<Long, String> names = new HashMap<>();
        for (DictUnit u : unitMapper.selectByIds(unitIds)) {
            names.put(u.getId(), u.getName());
        }
        for (DeptVo v : list) {
            v.setUnitName(names.get(v.getUnitId()));
        }
    }
}