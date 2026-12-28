package org.dromara.system.service;

import org.dromara.system.domain.bo.WorkItemAssigneeBo;
import org.dromara.system.domain.vo.WorkItemAssigneeVo;

import java.util.List;

/**
 * 工单参与人 服务层（多人协作 §6.3）
 */
public interface IWorkItemAssigneeService {

    /** 某工单的参与人列表（带姓名） */
    List<WorkItemAssigneeVo> selectByWorkItem(Long workItemId);

    /** 新增参与人（同一人重复 → 报错；工单已闭环 → 报错） */
    Long insert(WorkItemAssigneeBo bo, Long operatorMemberId);

    /** 移除参与人（留痕，不物理删） */
    void remove(Long id, Long operatorMemberId);

    /** 参与人回完成（只能改自己那行） */
    void finish(Long id, String finishNote, Long operatorMemberId);

    /** 进度：返回 {total, done, undone} */
    java.util.Map<String, Integer> progress(Long workItemId);
}