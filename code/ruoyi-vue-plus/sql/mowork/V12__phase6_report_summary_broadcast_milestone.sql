-- =====================================================================
-- Phase 6：报表 + 小结 + 广播 + 大事记
--   1. report_summary  工作小结（§10 P10-7：富文本 + Word/TXT 导入）
--   2. 菜单与权限点：报表 / 工作小结 / 大事记（导航「团队」组）
--   3. milestone_rule 种子：3 条自动收录门槛（P9-10 / P9-17）
-- 约定：id 由应用侧雪花生成，不设 AUTO_INCREMENT（与 V6 一致）
-- =====================================================================

-- 1. report_summary 工作小结（§10 P10-7）
CREATE TABLE IF NOT EXISTS `report_summary` (
  `id` bigint NOT NULL,
  `title` varchar(200) NOT NULL COMMENT '标题',
  `major` varchar(32) DEFAULT NULL COMMENT '专业（暖通/电气/弱电/消防）',
  `summary_date` date NOT NULL COMMENT '日期（报表按此引用）',
  `type` varchar(8) NOT NULL DEFAULT 'day' COMMENT 'day 日 / week 周 / month 月 / stage 阶段',
  `content` longtext COMMENT '正文富文本 HTML（加粗/列表/表格）',
  `gain` text COMMENT '问题与收获',
  `owner_id` bigint DEFAULT NULL COMMENT '归属人 member.id',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_report_summary_owner` (`owner_id`),
  KEY `idx_report_summary_date` (`summary_date`),
  KEY `idx_report_summary_type` (`type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='工作小结（富文本，可被报表引用）';

-- 2. 菜单与权限点（挂在「工作」目录 1761400000000030001 下；大事记在团队看板之后 → order_num 6）
INSERT IGNORE INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  -- 报表（P10-1~P10-6）
  (1761400000000030011, '报表', 1761400000000030001, 7, 'report', 'mowork/report/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:report:view', 'chart', '', '', 103, 1, NOW(), '日报/周报/月报 + 一键复制（只读口径）'),
  -- 工作小结（P10-7）
  (1761400000000030012, '工作小结', 1761400000000030001, 8, 'summary', 'mowork/summary/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:report:view', 'documentation', '', '', 103, 1, NOW(), '富文本小结 + Word/TXT 导入'),
  -- 大事记（P9-9：导航「团队」组下、团队看板之后；先挂工作目录，团队目录由后续菜单调整）
  (1761400000000030013, '大事记', 1761400000000030001, 9, 'milestone', 'mowork/milestone/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:milestone:view', 'star', '', '', 103, 1, NOW(), '年度台账：自动收录 + 手动添加 + 时间轴 + 分布图'),
  -- 权限点
  (1761400000000020100, '报表查看', 1761400000000030011, 1, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:report:view', '#', '', '', 103, 1, NOW(), '报表 + 工作小结查看'),
  (1761400000000020101, '工作小结编辑', 1761400000000030012, 1, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:report:edit', '#', '', '', 103, 1, NOW(), '工作小结增改删 + 导入'),
  (1761400000000020102, '大事记查看', 1761400000000030013, 1, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:milestone:view', '#', '', '', 103, 1, NOW(), '大事记查看（全平台可见）'),
  (1761400000000020103, '大事记编辑', 1761400000000030013, 2, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:milestone:edit', '#', '', '', 103, 1, NOW(), '大事记手动添加/编辑/门槛规则（仅管理员）')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), component=VALUES(component), perms=VALUES(perms), update_time=NOW();

-- 3. 角色授权
-- 3.1 报表查看 + 大事记查看：test1 / test2 全给（全员可见口径）；工作小结编辑给 test1/test2（成员可写小结）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key IN ('test1', 'test2')
  AND m.menu_id IN (1761400000000030011, 1761400000000030012, 1761400000000030013,
                    1761400000000020100, 1761400000000020101, 1761400000000020102);
-- 3.2 大事记编辑（含自动收录/门槛规则）：仅 test1（管理员角色），test2 不给 → 非授权写入被拒（P9-16）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key = 'test1' AND m.menu_id = 1761400000000020103;

-- 4. milestone_rule 初始门槛（P9-10 / P9-17；改 condition 的 value 不改代码即生效）
INSERT IGNORE INTO milestone_rule (id, `type`, `condition`, `enabled`, `remark`, `updated_at`)
VALUES
  (1791000000000000001, 'alarm', '{"field":"alarm_lv","op":"=","value":"紧急"}', 1, 'DCIM 紧急级告警自动收录为大事记（P9-10）', NOW()),
  (1791000000000000002, 'milestone', '{"field":"project_stage","op":"=","value":"验收通过"}', 1, '项目阶段验收通过自动收录（P9-10）', NOW()),
  (1791000000000000003, 'milestone', '{"field":"work_item_lv","op":"=","value":"验收通过"}', 1, '事项验收通过并销项自动收录（P9-10）', NOW());
-- 5. milestone.level 扩容：原 varchar(8) 放不下 important(9 字符) → varchar(16)
ALTER TABLE milestone MODIFY COLUMN `level` varchar(16) NOT NULL DEFAULT 'normal' COMMENT 'major/important/normal';
