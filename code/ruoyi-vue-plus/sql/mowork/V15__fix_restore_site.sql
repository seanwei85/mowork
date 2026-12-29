-- =====================================================================
-- Phase 9 修复：补齐 site 只读镜像的 4 条种子（V8 幂等，ON DUPLICATE KEY UPDATE）
-- 背景：§13「从备份恢复」调试过程中 site 表被 TRUNCATE 后未回灌（事务回滚后 DDL 不回滚），
--       site 只读镜像禁止 DELETE，用 V8 的幂等 INSERT 补回。
-- 幂等：可重复执行。
-- =====================================================================
INSERT INTO `site` (id, dcim_id, name, building, floor, sync_at) VALUES
 (2001, 'DCIM-SITE-A3', 'A栋 3F 主机房', 'A栋', '3F', NOW()),
 (2002, 'DCIM-SITE-B2', 'B栋 2F 电力室', 'B栋', '2F', NOW()),
 (2003, 'DCIM-SITE-C1', 'C栋 1F 主机房', 'C栋', '1F', NOW()),
 (2004, 'DCIM-SITE-C3', 'C栋 3F 主机房', 'C栋', '3F', NOW())
ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 校验
SELECT id, dcim_id, name FROM `site` ORDER BY id;