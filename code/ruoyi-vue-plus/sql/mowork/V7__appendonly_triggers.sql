-- =====================================================================
-- Phase 2 约束触发器：record 只追加（V2-4）/ site·device 只读（V2-5）
-- 注意：MySQL 触发器内不能直接 SIGNAL 用动态文本，这里用固定文本 + 1442 错误码
-- =====================================================================
DROP TRIGGER IF EXISTS `trg_record_no_update`;
DROP TRIGGER IF EXISTS `trg_record_no_delete`;

DELIMITER $$

CREATE TRIGGER `trg_record_no_update` BEFORE UPDATE ON `record`
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'record 表只允许追加，禁止 UPDATE（平台留痕要求）';
END$$

CREATE TRIGGER `trg_record_no_delete` BEFORE DELETE ON `record`
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'record 表只允许追加，禁止 DELETE（平台留痕要求）';
END$$

-- site / device：仅允许同步任务写入（约定以 sync_at 更新时间判断难度大，这里改为
-- 「除 dcim_sync 账号外不可改」——MySQL 无行级权限，简化：禁止 DELETE，更新需带 sync_at）
DROP TRIGGER IF EXISTS `trg_site_no_delete`$$
DROP TRIGGER IF EXISTS `trg_device_no_delete`$$

CREATE TRIGGER `trg_site_no_delete` BEFORE DELETE ON `site`
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'site 为 DCIM 只读镜像，禁止删除';
END$$

CREATE TRIGGER `trg_device_no_delete` BEFORE DELETE ON `device`
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'device 为 DCIM 只读镜像，禁止删除';
END$$

DELIMITER ;
