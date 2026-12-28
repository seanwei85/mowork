package org.dromara.system.service;

import org.dromara.common.core.domain.PageResult;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.system.domain.vo.IntegrationLogVo;

import java.util.Map;

/**
 * 集成日志（§14 钉钉集成 P14-8 重试 / P14-6 配额 / 集成日志页）
 */
public interface IIntegrationLogService {

    /** 统计四数：本月调用 / 成功率 / 失败 / 合并 */
    Map<String, Object> stats();

    /** 分页查询（可按 channel / result / keyword 过滤） */
    PageResult<IntegrationLogVo> list(String channel, String result, String keyword, PageQuery pageQuery);

    /** 重试一条失败记录（按 channel 重调钉钉接口，重试次数+1） */
    Map<String, Object> retryOne(Long logId);

    /** 批量重试所有失败且未超次数（retry_count < 3）的记录 */
    Map<String, Object> retryAllFailed();
}