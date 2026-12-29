-- =====================================================================
-- Phase 9 §13 数据与设置（P13-1 ~ P13-7）：备份 / 恢复 / CSV / 自动备份 / 提醒方式 / 清空
--   1. mowork_backup        自动备份历史（P13-4：开关/频率/保留份数/历史恢复）
--   2. 菜单与权限点：数据与设置（挂在「系统设置」下，独立菜单组「系统设置」）
--   3. sys_notify_pref      提醒方式设置（P13-6：弹窗 / 提示音 / 系统通知 各自开关，存 workspace_pref 扩展列）
-- 约定：id 由应用侧雪花生成，不设 AUTO_INCREMENT（与 V6 一致）
-- =====================================================================

-- 1. mowork_backup 自动备份历史（P13-4）
--    payload 保存完整 JSON 备份；仅存后端（含业务数据，不含 llm api_key 明文）
CREATE TABLE IF NOT EXISTS `mowork_backup` (
  `id` bigint NOT NULL,
  `kind` varchar(16) NOT NULL DEFAULT 'auto' COMMENT 'auto 自动 / manual 手动',
  `label` varchar(64) DEFAULT NULL COMMENT '触发说明（auto: every-change / manual）',
  `item_count` int NOT NULL DEFAULT 0 COMMENT '备份记录条数',
  `payload` longtext NOT NULL COMMENT '完整 JSON 备份（脱敏后的全量数据）',
  `created_by` bigint DEFAULT NULL COMMENT '触发人 member.id（auto 可空）',
  `created_at` datetime NOT NULL COMMENT '备份时间',
  PRIMARY KEY (`id`),
  KEY `idx_mowork_backup_created_at` (`created_at`),
  KEY `idx_mowork_backup_kind` (`kind`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='自动备份历史（§13 P13-4）';

-- 2. 提醒方式设置列（P13-6）：workspace_pref 扩展 3 个开关（弹窗/提示音/系统通知）
--    列已存在则跳过（MySQL 8 不支持 IF NOT EXISTS，用存储过程判存在后动态加）
SET @col1 = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'workspace_pref' AND column_name = 'notify_popup');
SET @sql1 = IF(@col1 = 0, 'ALTER TABLE `workspace_pref` ADD COLUMN `notify_popup` tinyint DEFAULT 1 COMMENT ''提醒方式：页面内弹窗 1/0''', 'SELECT 1');
PREPARE stmt1 FROM @sql1; EXECUTE stmt1; DEALLOCATE PREPARE stmt1;

SET @col2 = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'workspace_pref' AND column_name = 'notify_sound');
SET @sql2 = IF(@col2 = 0, 'ALTER TABLE `workspace_pref` ADD COLUMN `notify_sound` tinyint DEFAULT 1 COMMENT ''提醒方式：提示音 1/0''', 'SELECT 1');
PREPARE stmt2 FROM @sql2; EXECUTE stmt2; DEALLOCATE PREPARE stmt2;

SET @col3 = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'workspace_pref' AND column_name = 'notify_system');
SET @sql3 = IF(@col3 = 0, 'ALTER TABLE `workspace_pref` ADD COLUMN `notify_system` tinyint DEFAULT 1 COMMENT ''提醒方式：系统通知 1/0''', 'SELECT 1');
PREPARE stmt3 FROM @sql3; EXECUTE stmt3; DEALLOCATE PREPARE stmt3;

-- 3. 菜单与权限点：数据与设置（P13-1~P13-7）
--    挂在「数据与设置」一级组（系统设置）→ 与「基础数据」并列；目录 id 1761400000000020001 为「基础数据」
--    新增独立目录「系统设置」menu_id=1761400000000031000（parent_id=0, path=settings）
INSERT IGNORE INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  (1761400000000031000, '系统设置', 0, 10, '/settings', NULL, NULL, 1, 0, 'M', '0', '0', NULL, 'ep:setting', NULL, NULL, 103, 1, NOW(), '§13 数据与设置一级目录（path 必须带前导 /，否则 vue-router addRoute 抛错）'),
  (1761400000000031001, '数据与设置', 1761400000000031000, 1, 'data', 'mowork/settings/index', NULL, 1, 0, 'C', '0', '0', 'mowork:settings:view', 'ep:folder-opened', NULL, NULL, 103, 1, NOW(), '§13 P13-1~P13-7 备份/恢复/CSV/自动备份/提醒方式/清空（页面级 view；写操作由 manage 权限点控制）'),
  (1761400000000031002, '数据与设置查看', 1761400000000031001, 1, NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'mowork:settings:view', '#', NULL, NULL, 103, 1, NOW(), ''),
  (1761400000000031003, '数据与设置管理', 1761400000000031001, 2, NULL, NULL, NULL, 1, 0, 'F', '0', '0', 'mowork:settings:manage', '#', NULL, NULL, 103, 1, NOW(), '');