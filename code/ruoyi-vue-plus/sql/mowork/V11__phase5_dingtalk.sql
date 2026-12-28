-- =====================================================================
-- Phase 5 数据模型：钉钉集成（§14 P14-1~8）
--   1. integration_log 补列：重试次数 / 重试时间
--   2. work_item 补列：dd_source_id（钉钉待办幂等键）/ dd_pushed_at
--   3. 菜单：集成日志页 + 权限点
-- 约定：id 由应用侧雪花生成；可重复执行（幂等，MySQL 8.0 无 ADD COLUMN IF NOT EXISTS，用存储过程判断）
-- =====================================================================

DROP PROCEDURE IF EXISTS mw_add_col;
DELIMITER $$
CREATE PROCEDURE mw_add_col(IN tbl VARCHAR(64), IN col VARCHAR(64), IN ddl VARCHAR(500))
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = tbl AND column_name = col) THEN
    SET @s = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN `', col, '` ', ddl);
    PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
  END IF;
END$$
DELIMITER ;

-- 1. integration_log 补列（重试）
CALL mw_add_col('integration_log', 'retry_count', "int NOT NULL DEFAULT '0' COMMENT '已重试次数'");
CALL mw_add_col('integration_log', 'last_retry_at', "datetime DEFAULT NULL COMMENT '最近重试时间'");

-- 2. work_item 补列（钉钉待办幂等键）
CALL mw_add_col('work_item', 'dd_source_id', "varchar(128) DEFAULT NULL COMMENT '钉钉待办幂等键（业务类型_业务ID）'");
CALL mw_add_col('work_item', 'dd_pushed_at', "datetime DEFAULT NULL COMMENT '最近推送钉钉时间'");

DROP PROCEDURE IF EXISTS mw_add_col;

-- 3. 菜单：集成日志页 + 权限点
INSERT IGNORE INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  (1761400000000030010, '集成日志', 1761400000000030001, 20, 'integration', 'mowork/integration/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:integration:view', 'log', '', 'mowork', 103, 1, NOW(), '钉钉集成日志（本月调用/成功率/失败/合并 + 错误详情 + 重推）'),
  (1761400000000020091, '集成日志查看', 1761400000000030010, 1, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:integration:view', '#', '', '', 103, 1, NOW(), '集成日志查看权限'),
  (1761400000000020092, '集成推送重试', 1761400000000030010, 2, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:integration:retry', '#', '', '', 103, 1, NOW(), '钉钉推送失败重试（管理员）'),
  (1761400000000020093, '钉钉推送', 1761400000000030010, 3, '', '', '', 'N', 'Y', 'F', '0', '0', 'mowork:item:push', '#', '', '', 103, 1, NOW(), '工作项/会议推送钉钉（待办/日程）');

-- 4. 角色授权：集成日志查看 = test1/test2（管理员角色）；重试/推送同上
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id FROM sys_role r CROSS JOIN sys_menu m
WHERE r.role_key IN ('test1','test2') AND m.menu_id IN (
  1761400000000030010, 1761400000000020091, 1761400000000020092, 1761400000000020093
);