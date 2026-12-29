package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.DictUnit;
import org.dromara.system.domain.SysDept;
import org.dromara.system.domain.bo.DeptBo;
import org.dromara.system.domain.vo.DeptVo;
import org.dromara.system.mapper.DictUnitMapper;
import org.dromara.system.mapper.SysDeptMapper;
import org.dromara.system.service.IDeptService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 组织树 服务层实现（《数据库设计.md》§14）
 * <p>
 * Phase 10 · A3：组织树**收敛到若依 {@code sys_dept}**（一张表，不再用自建 {@code dept}）。
 * 对外仍按 {@link DeptVo} 契约返回，字段映射：
 * <ul>
 *   <li>id ← dept_id，parentId ← parent_id，name ← dept_name</li>
 *   <li>path ← "/" + ancestors + "/" + dept_id + "/"（与旧 dept.path 前缀语义一致，子树用 ancestors 前缀查）</li>
 *   <li>sort ← order_num，leaderId ← leader，status ← status（若依 '0' 正常 → 1，'1' 停用 → 0）</li>
 *   <li>unitId / unitName ← dept_category 为单位编码（facility_center…），经 dict_unit 反查 id / 名称（可选）</li>
 * </ul>
 */
@RequiredArgsConstructor
@Service
public class DeptServiceImpl implements IDeptService {

    private final SysDeptMapper sysDeptMapper;
    private final DictUnitMapper unitMapper;

    // ---------- 转换 ----------

    /** sys_dept → DeptVo */
    private DeptVo toVo(SysDept d) {
        if (d == null) return null;
        DeptVo v = new DeptVo();
        v.setId(d.getDeptId());
        v.setParentId(d.getParentId());
        v.setName(d.getDeptName());
        String ancestors = d.getAncestors() == null ? "0" : d.getAncestors();
        v.setPath("/" + ancestors + "/" + d.getDeptId() + "/");
        v.setSort(d.getOrderNum() == null ? 0 : d.getOrderNum());
        v.setLeaderId(d.getLeader());
        // 若依：0 正常 / 1 停用；Mowork：1 启用 / 0 停用
        v.setStatus("0".equals(d.getStatus()) ? 1 : 0);
        v.setCreatedAt(d.getCreateTime());
        v.setUpdatedAt(d.getUpdateTime());
        return v;
    }

    /** deptCategory（单位编码，可空）→ unitId + unitName */
    private void fillUnit(List<DeptVo> list) {
        if (list == null || list.isEmpty()) return;
        Map<String, DictUnit> units = new HashMap<>();
        for (DictUnit u : unitMapper.selectList(null)) {
            units.put(u.getCode(), u);
        }
        List<Long> ids = new ArrayList<>();
        for (DeptVo v : list) if (v.getId() != null) ids.add(v.getId());
        if (ids.isEmpty()) return;
        Map<Long, String> category = new HashMap<>();
        for (SysDept d : sysDeptMapper.selectByIds(ids)) {
            category.put(d.getDeptId(), d.getDeptCategory());
        }
        for (DeptVo v : list) {
            String code = category.get(v.getId());
            if (StringUtils.isNotBlank(code)) {
                DictUnit u = units.get(code);
                if (u != null) {
                    v.setUnitId(u.getId());
                    v.setUnitName(u.getName());
                } else {
                    v.setUnitName(code);
                }
            }
        }
    }

    // ---------- 查询 ----------

    @Override
    public List<DeptVo> selectList(DeptBo bo) {
        LambdaQueryWrapper<SysDept> lqw = new LambdaQueryWrapper<>();
        lqw.eq(SysDept::getDelFlag, "0");
        if (bo != null) {
            if (bo.getParentId() != null) {
                lqw.eq(SysDept::getParentId, bo.getParentId());
            }
            if (StringUtils.isNotBlank(bo.getName())) {
                lqw.like(SysDept::getDeptName, bo.getName());
            }
            if (bo.getStatus() != null) {
                lqw.eq(SysDept::getStatus, bo.getStatus() == 1 ? "0" : "1");
            }
            if (bo.getUnitId() != null) {
                // 单位过滤：dict_unit.id → code，再按 dept_category 过滤
                DictUnit u = unitMapper.selectById(bo.getUnitId());
                if (u == null) return List.of();
                lqw.eq(SysDept::getDeptCategory, u.getCode());
            }
        }
        lqw.orderByAsc(SysDept::getOrderNum).orderByAsc(SysDept::getDeptId);
        List<SysDept> rows = sysDeptMapper.selectList(lqw);
        List<DeptVo> list = new ArrayList<>();
        for (SysDept d : rows) list.add(toVo(d));
        fillUnit(list);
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
        SysDept d = sysDeptMapper.selectById(id);
        if (d == null) return null;
        DeptVo v = toVo(d);
        fillUnit(List.of(v));
        return v;
    }

    @Override
    public boolean checkNameUnique(Long parentId, Long unitId, String name, Long excludeId) {
        LambdaQueryWrapper<SysDept> lqw = new LambdaQueryWrapper<SysDept>()
            .eq(SysDept::getDeptName, name)
            .eq(SysDept::getDelFlag, "0");
        if (parentId != null) {
            lqw.eq(SysDept::getParentId, parentId);
        } else {
            lqw.eq(SysDept::getParentId, 0L);
        }
        if (excludeId != null) {
            lqw.ne(SysDept::getDeptId, excludeId);
        }
        return sysDeptMapper.selectCount(lqw) == 0;
    }

    // ---------- 写 ----------

    @Override
    public Long insert(DeptBo bo) {
        if (StringUtils.isBlank(bo.getName())) {
            throw new ServiceException("部门名称不能为空");
        }
        if (!checkNameUnique(bo.getParentId(), bo.getUnitId(), bo.getName(), null)) {
            throw new ServiceException("同一上级下已存在同名部门：" + bo.getName());
        }
        String unitCode = null;
        if (bo.getUnitId() != null) {
            DictUnit unit = unitMapper.selectById(bo.getUnitId());
            if (unit != null) unitCode = unit.getCode();
            // 单位未命中 dict_unit 时按空处理：A3 之后新组织不强制单位
        }
        String parentAncestors;
        if (bo.getParentId() != null && bo.getParentId() != 0L) {
            SysDept parent = sysDeptMapper.selectById(bo.getParentId());
            if (parent == null) {
                throw new ServiceException("上级节点不存在：" + bo.getParentId());
            }
            if (unitCode != null && StringUtils.isNotBlank(parent.getDeptCategory())
                && !unitCode.equals(parent.getDeptCategory())) {
                throw new ServiceException("子节点的所属单位必须与上级一致");
            }
            parentAncestors = parent.getAncestors() == null ? "0" : parent.getAncestors();
        } else {
            parentAncestors = "0";
        }
        SysDept entity = new SysDept();
        entity.setParentId(bo.getParentId() == null ? 0L : bo.getParentId());
        entity.setDeptName(bo.getName());
        entity.setDeptCategory(unitCode);
        entity.setOrderNum(bo.getSort() == null ? 0 : bo.getSort());
        entity.setLeader(bo.getLeaderId());
        entity.setStatus(bo.getStatus() != null && bo.getStatus() == 0 ? "1" : "0");
        entity.setDelFlag("0");
        entity.setCreateTime(LocalDateTime.now());
        entity.setCreateBy(1L);
        entity.setAncestors(parentAncestors);
        sysDeptMapper.insert(entity);
        // 补真 ancestors（含自身）：父链 + "," + 自身
        SysDept upd = new SysDept();
        upd.setDeptId(entity.getDeptId());
        upd.setAncestors(parentAncestors + "," + entity.getDeptId());
        sysDeptMapper.updateById(upd);
        return entity.getDeptId();
    }

    @Override
    public void update(DeptBo bo) {
        if (bo.getId() == null) {
            throw new ServiceException("部门 id 不能为空");
        }
        SysDept old = sysDeptMapper.selectById(bo.getId());
        if (old == null) {
            throw new ServiceException("部门不存在：" + bo.getId());
        }
        if (StringUtils.isNotBlank(bo.getName()) && !checkNameUnique(old.getParentId(), null, bo.getName(), bo.getId())) {
            throw new ServiceException("同一上级下已存在同名部门：" + bo.getName());
        }
        SysDept entity = new SysDept();
        entity.setDeptId(old.getDeptId());
        if (StringUtils.isNotBlank(bo.getName())) entity.setDeptName(bo.getName());
        if (bo.getSort() != null) entity.setOrderNum(bo.getSort());
        if (bo.getLeaderId() != null) entity.setLeader(bo.getLeaderId());
        if (bo.getStatus() != null) entity.setStatus(bo.getStatus() == 0 ? "1" : "0");
        // 不动 parent / ancestors / dept_category（改上级需重算子树，Phase 1 不做）
        sysDeptMapper.updateById(entity);
    }

    @Override
    public void deleteByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        for (Long id : ids) {
            Long childCount = sysDeptMapper.selectCount(new LambdaQueryWrapper<SysDept>()
                .eq(SysDept::getParentId, id));
            if (childCount > 0) {
                throw new ServiceException("存在下级节点，不能删除（id=" + id + "）");
            }
        }
        // 若依 SysDept.delFlag 带 @TableLogic：deleteById 即逻辑删除（UPDATE del_flag=1），不物理删
        sysDeptMapper.deleteByIds(ids);
    }

    @Override
    public List<DeptVo> selectSubtree(Long id) {
        SysDept self = sysDeptMapper.selectById(id);
        if (self == null) return List.of();
        // 子树 = ancestors 以 self.ancestors 为前缀（含自身 ancestors），或自身
        // （self.ancestors 形如 "0,d1"，子节点 ancestors 形如 "0,d1,d2" → likeRight("0,d1") 命中）
        String prefix = self.getAncestors() == null ? "0" : self.getAncestors();
        LambdaQueryWrapper<SysDept> lqw = new LambdaQueryWrapper<SysDept>()
            .and(w -> w.eq(SysDept::getDeptId, id).or().likeRight(SysDept::getAncestors, prefix))
            .orderByAsc(SysDept::getOrderNum).orderByAsc(SysDept::getDeptId);
        List<SysDept> rows = sysDeptMapper.selectList(lqw);
        List<DeptVo> list = new ArrayList<>();
        for (SysDept d : rows) list.add(toVo(d));
        fillUnit(list);
        return list;
    }
}