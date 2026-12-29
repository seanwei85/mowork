package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.dto.DictDataDTO;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.service.DictService;
import org.dromara.common.core.utils.MapstructUtils;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.DictUnit;
import org.dromara.system.domain.SysDictData;
import org.dromara.system.domain.bo.DictUnitBo;
import org.dromara.system.domain.bo.SysDictDataBo;
import org.dromara.system.domain.vo.DictUnitVo;
import org.dromara.system.domain.vo.SysDictDataVo;
import org.dromara.system.mapper.DictUnitMapper;
import org.dromara.system.mapper.SysDictDataMapper;
import org.dromara.system.service.IDictUnitService;
import org.dromara.system.service.ISysDictDataService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 单位字典 服务层实现
 * <p>
 * Phase 10 · A2：单位字典**收敛到若依字典**（dict_type = {@link #DICT_TYPE}）。
 * 读路径一律走若依 {@link DictService}（带 Redis 缓存）；dict_unit 表降级为旧数据的兼容镜像，
 * 新单位只写 sys_dict_data，不再写 dict_unit。
 * <p>
 * 规则（《数据库设计.md》§13）：
 * - 预置 4 类 is_builtin=1：不可删、不可改编码；可改名/停用
 * - 新增单位 = 插一行，不改代码
 * - 停用不删，历史引用仍有效
 */
@RequiredArgsConstructor
@Service
public class DictUnitServiceImpl implements IDictUnitService {

    /** 单位字典的若依字典类型（sys_dict_type.dict_type） */
    public static final String DICT_TYPE = "mowork_unit";

    private final DictUnitMapper unitMapper;
    private final DictService dictService;
    private final ISysDictDataService dictDataService;
    private final SysDictDataMapper sysDictDataMapper;

    /**
     * 从若依字典读出单位列表（dict_value=编码，dict_label=名称）。
     * dict_unit 表存在时取其 sort / status / 内置标记做覆盖；否则用字典 sort。
     */
    private List<DictUnitVo> loadUnits() {
        List<DictDataDTO> dicts = dictService.getDictData(DICT_TYPE);
        List<DictUnitVo> out = new ArrayList<>();
        for (DictDataDTO d : dicts) {
            DictUnitVo v = new DictUnitVo();
            v.setCode(d.getDictValue());
            v.setName(d.getDictLabel());
            v.setStatus(1);
            v.setSort(0);
            v.setIsBuiltin(0);
            v.setRemark(d.getRemark());
            // 兼容镜像：同 code 的旧行补 id / sort / status / isBuiltin
            DictUnit legacy = unitMapper.selectOne(new LambdaQueryWrapper<DictUnit>()
                .eq(DictUnit::getCode, d.getDictValue()));
            if (legacy != null) {
                v.setId(legacy.getId());
                if (legacy.getSort() != null) v.setSort(legacy.getSort());
                if (legacy.getStatus() != null) v.setStatus(legacy.getStatus());
                if (legacy.getIsBuiltin() != null) v.setIsBuiltin(legacy.getIsBuiltin());
                v.setCreatedAt(legacy.getCreatedAt());
                v.setUpdatedAt(legacy.getUpdatedAt());
            }
            out.add(v);
        }
        out.sort((a, b) -> {
            int s = Integer.compare(a.getSort() == null ? 0 : a.getSort(), b.getSort() == null ? 0 : b.getSort());
            if (s != 0) return s;
            return String.valueOf(a.getCode()).compareTo(String.valueOf(b.getCode()));
        });
        return out;
    }

    @Override
    public List<DictUnitVo> selectList(DictUnitBo bo) {
        return loadUnits().stream().filter(v -> {
            if (bo == null) return true;
            if (StringUtils.isNotBlank(bo.getCode()) && !StringUtils.contains(v.getCode(), bo.getCode())) return false;
            if (StringUtils.isNotBlank(bo.getName()) && !StringUtils.contains(v.getName(), bo.getName())) return false;
            if (bo.getStatus() != null && !bo.getStatus().equals(v.getStatus())) return false;
            return true;
        }).toList();
    }

    @Override
    public List<DictUnitVo> selectEnabledList() {
        return loadUnits().stream().filter(v -> Integer.valueOf(1).equals(v.getStatus())).toList();
    }

    @Override
    public DictUnitVo selectById(Long id) {
        return loadUnits().stream().filter(v -> id != null && id.equals(v.getId())).findFirst().orElse(null);
    }

    @Override
    public boolean checkCodeUnique(String code, Long excludeId) {
        // 查若依字典（dict_value=编码）；excludeId 为 dict_unit 镜像 id，此处不参与比较
        return dictService.getDictLabel(DICT_TYPE, code) == null
            || dictService.getDictLabel(DICT_TYPE, code).isEmpty();
    }

    private SysDictDataBo dictBoOf(DictUnitBo bo, String dictValue) {
        SysDictDataBo d = new SysDictDataBo();
        d.setDictType(DICT_TYPE);
        d.setDictValue(dictValue);
        d.setDictLabel(bo.getName());
        d.setDictSort(bo.getSort() == null ? 0 : bo.getSort());
        d.setRemark(bo.getRemark());
        d.setIsDefault("N");
        return d;
    }

    /** 按 dictType + dictValue 精确查字典行的 dictCode（若依 selectDictDataList 不带 dictValue 条件） */
    private Long findDictCode(String dictValue) {
        SysDictData hit = sysDictDataMapper.selectOne(new LambdaQueryWrapper<SysDictData>()
            .eq(SysDictData::getDictType, DICT_TYPE)
            .eq(SysDictData::getDictValue, dictValue));
        return hit == null ? null : hit.getDictCode();
    }

    @Override
    public Long insert(DictUnitBo bo) {
        if (!checkCodeUnique(bo.getCode(), null)) {
            throw new ServiceException("单位编码已存在：" + bo.getCode());
        }
        // 写若依字典（唯一真源）
        dictDataService.insertDictData(dictBoOf(bo, bo.getCode()));
        // 兼容镜像：仍落一行 dict_unit（Phase1 的 P1-4/P1-6 断言 + 既有接口按 id 引用仍可用）
        DictUnit entity = MapstructUtils.convert(bo, DictUnit.class);
        if (entity.getStatus() == null) entity.setStatus(1);
        if (entity.getSort() == null) entity.setSort(0);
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
        // 改字典数据（按 dictValue=旧 code 精确匹配；selectDictDataList 不含 dictValue 条件，不能拿它查单条）
        Long hitCode = findDictCode(old.getCode());
        if (hitCode != null) {
            SysDictDataBo upd = dictBoOf(bo, old.getCode());
            upd.setDictCode(hitCode);
            upd.setDictLabel(bo.getName());
            dictDataService.updateDictData(upd);
        }
        // 兼容镜像同步
        DictUnit entity = MapstructUtils.convert(bo, DictUnit.class);
        entity.setIsBuiltin(old.getIsBuiltin());
        if (entity.getCode() == null || entity.getCode().isBlank()) {
            entity.setCode(old.getCode());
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
        for (DictUnit u : unitMapper.selectByIds(ids)) {
            // 按 dictValue 精确匹配（selectDictDataList 不支持 dictValue 过滤，会把整类字典一起删）
            Long hitCode = findDictCode(u.getCode());
            if (hitCode != null) {
                dictDataService.deleteDictDataByIds(List.of(hitCode));
            }
        }
        unitMapper.deleteByIds(ids);
    }
}