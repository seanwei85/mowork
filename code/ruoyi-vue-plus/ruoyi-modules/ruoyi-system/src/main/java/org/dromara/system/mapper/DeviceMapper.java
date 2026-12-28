package org.dromara.system.mapper;

import org.dromara.common.mybatis.core.mapper.BaseMapperPlus;
import org.dromara.system.domain.Device;
import org.dromara.system.domain.vo.DeviceVo;

/**
 * 设备 Mapper（DCIM 只读镜像，平台侧不提供增删改接口）
 */
public interface DeviceMapper extends BaseMapperPlus<Device, DeviceVo> {
}