package org.dromara.system.mapper;

import org.dromara.common.mybatis.core.mapper.BaseMapperPlus;
import org.dromara.system.domain.DcimAlarm;
import org.dromara.system.domain.vo.DcimAlarmVo;

/**
 * DCIM 告警 Mapper（只读镜像）
 */
public interface DcimAlarmMapper extends BaseMapperPlus<DcimAlarm, DcimAlarmVo> {
}