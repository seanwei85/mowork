-- =====================================================================
-- Phase 7 数据模型：工作台 DCIM 告警卡占位接入（§5 P5-6，1 人日）
--   1. 应用配置：mowork.dcim.enabled = false（Phase 8 接入时打开）
--   2. 菜单：DCIM 异常接入页（只读空态）已存在（30009），本阶段不新增
-- 说明：Phase 7 只搭「壳」——不真实拉取 DCIM。接入判据：
--   mowork.dcim.enabled=true（配置）且 dcim_alarm 表有数据（同步落库）才算「已接入」；
--   任一不满足 → 工作台今日告警卡显示「DCIM 未接入」占位（V7-1）。
--   告警卡口径（V7-3）：条数 = 未闭环(status!=4)条数；级别 = 未闭环中最高级别(1 紧急最高)。
-- =====================================================================

-- 配置项：Phase 8 接 DCIM 北向 API 后置为 true；不改代码
INSERT IGNORE INTO sys_config (config_id, config_name, config_key, config_value, config_type, remark, create_by, create_time)
VALUES (1761500000000000001, 'DCIM 接入开关', 'mowork.dcim.enabled', 'false', 'N',
        'Phase 8 接入 DCIM 北向 API 后设为 true；false 时工作台今日告警卡显示「DCIM 未接入」占位（P5-6）',
        1, NOW());
