-- =====================================================================
-- Phase 4 数据模型：工作台相关 2 张表
--   1. workspace_pref  工作台偏好（天气设置：开关/城市/经纬度/刷新间隔/缓存）
--   2. broadcast       广播（跑马灯数据源；Phase 4 先建最小字段，Phase 6 广播中心补全）
-- 约定：id 由应用侧雪花生成，不设 AUTO_INCREMENT；created_at / updated_at datetime
-- =====================================================================

-- 1. workspace_pref 工作台偏好（按 owner 个人存；天气设置 P5-2 / P13-5）
CREATE TABLE IF NOT EXISTS `workspace_pref` (
  `id` bigint NOT NULL,
  `owner_id` bigint NOT NULL COMMENT '归属人 member.id',
  `weather_enabled` tinyint NOT NULL DEFAULT '1' COMMENT '天气开关 1 开 / 0 关',
  `city` varchar(64) DEFAULT NULL COMMENT '城市名',
  `lat` decimal(9,6) DEFAULT NULL COMMENT '纬度',
  `lon` decimal(9,6) DEFAULT NULL COMMENT '经度',
  `refresh_min` int NOT NULL DEFAULT '30' COMMENT '刷新间隔（分钟）15/30/60',
  `weather_cache` text COMMENT '最近一次天气结果 JSON（断网时展示「离线·上次结果」）',
  `weather_cached_at` datetime DEFAULT NULL COMMENT '天气缓存时间',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_workspace_pref_owner` (`owner_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='工作台偏好（天气设置）';

-- 2. broadcast 广播（P12-1~5；Phase 4 用跑马灯，字段先定死）
CREATE TABLE IF NOT EXISTS `broadcast` (
  `id` bigint NOT NULL,
  `title` varchar(200) NOT NULL COMMENT '标题',
  `content` text NOT NULL COMMENT '内容',
  `scope` varchar(16) NOT NULL DEFAULT 'all' COMMENT '范围 all 全体 / unit 本单位 / members 指定人员',
  `scope_target` varchar(500) DEFAULT NULL COMMENT 'unit=单位ID / members=memberID逗号串',
  `start_at` datetime DEFAULT NULL COMMENT '生效开始',
  `end_at` datetime DEFAULT NULL COMMENT '生效结束（NULL=长期）',
  `pinned` tinyint NOT NULL DEFAULT '0' COMMENT '置顶 1/0',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '1 生效 / 0 撤回',
  `created_by` bigint DEFAULT NULL COMMENT '发布人 member.id',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_broadcast_status` (`status`),
  KEY `idx_broadcast_time` (`start_at`, `end_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='广播（跑马灯数据源）';

-- 3. 菜单：工作台（挂在「工作」目录 1761400000000030001 下，排第 1）
INSERT IGNORE INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  (1761400000000030008, '工作台', 1761400000000030001, 0, 'workspace', 'mowork/workspace/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:workspace:view', 'dashboard', '', '', 103, 1, NOW(), '工作台首页（日期/天气/KPI/今天要做/告警卡/跑马灯）');

-- 4. 角色授权：test1 / test2 也能看工作台
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key IN ('test1','test2') AND m.menu_id = 1761400000000030008;

-- 5. 权限点：广播发布/撤回（mowork:broadcast:manage），挂在「工作台」菜单下
INSERT IGNORE INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  (1761400000000020090, '广播发布撤回', 1761400000000030008, 1, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:broadcast:manage', '#', '', '', 103, 1, NOW(), '广播发布/撤回（仅管理员）');

-- 6. 角色授权：广播管理权限仅 test1 / test2（管理员角色；test 是「成员」不给）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key IN ('test1','test2') AND m.menu_id = 1761400000000020090;
-- 7. 菜单：DCIM 异常接入（工作台告警卡下钻目标，P5-6；只读列表）
INSERT IGNORE INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  (1761400000000030009, 'DCIM 异常接入', 1761400000000030001, 8, 'alarm', 'mowork/alarm/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:workspace:view', 'warning', '', '', 103, 1, NOW(), 'DCIM 告警列表（只读镜像，工作台告警卡下钻目标）');

-- 8. 角色授权：test1 / test2 也能看 DCIM 异常接入
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key IN ('test1','test2') AND m.menu_id = 1761400000000030009;

-- 9. 业务角色（member.role 1 超管 / 2 管理员 / 3 成员）修正：Phase 1-3 建账号时未设
--    admin → 超管(1)；test → 管理员(2)；其余保持成员(3)。按 sys_user_id 精确匹配，幂等
UPDATE member SET role = 1 WHERE sys_user_id = 1761100000000000001;
UPDATE member SET role = 2 WHERE sys_user_id = 1761100000000000003;
