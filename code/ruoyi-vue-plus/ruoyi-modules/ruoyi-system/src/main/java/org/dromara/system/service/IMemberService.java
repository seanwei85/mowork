package org.dromara.system.service;

import org.dromara.system.domain.bo.MemberBo;
import org.dromara.system.domain.vo.MemberVo;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 成员 服务层
 */
public interface IMemberService {

    /** 列表（支持 name/dept/unitId/role/status 过滤） */
    List<MemberVo> selectList(MemberBo bo);

    /** 按 id 查 */
    MemberVo selectById(Long id);

    /** 按钉钉 userId 查 */
    MemberVo selectByDingtalkUserid(String dingtalkUserid);

    /** 新增（手工） */
    Long insert(MemberBo bo);

    /** 修改（可改单位/组织节点/角色/状态/姓名/职位） */
    void update(MemberBo bo);

    /** 删除 */
    void deleteByIds(Collection<Long> ids);

    /** 按单位分组计数（看板/统计用） */
    Map<String, Long> countByUnit();

    /** 从钉钉通讯录全量同步：返回 {created, updated, disabled, total} */
    Map<String, Integer> syncFromDingtalk();
}