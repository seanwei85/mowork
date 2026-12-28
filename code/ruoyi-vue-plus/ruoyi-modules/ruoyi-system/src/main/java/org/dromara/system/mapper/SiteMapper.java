package org.dromara.system.mapper;

import org.dromara.common.mybatis.core.mapper.BaseMapperPlus;
import org.dromara.system.domain.Site;
import org.dromara.system.domain.vo.SiteVo;

/**
 * 机房 Mapper（DCIM 只读镜像，平台侧不提供增删改接口）
 */
public interface SiteMapper extends BaseMapperPlus<Site, SiteVo> {
}