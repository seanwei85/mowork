-- Phase 1 菜单与权限点：单位字典 + 组织树
-- 权限串与后端 @SaCheckPermission 一致：mowork:unit:* / mowork:dept:*
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  (1761400000000020001, '基础数据', 0, 5, 'mowork', NULL, '', 'N', 'Y', 'M', '0', '0', '', 'dashboard', '', '', 103, 1, NOW(), 'Mowork 基础数据目录'),
  (1761400000000020002, '单位字典', 1761400000000020001, 1, 'unit', 'mowork/unit/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:unit:list', 'dict', '', '', 103, 1, NOW(), '单位字典管理'),
  (1761400000000020003, '组织树', 1761400000000020001, 2, 'dept', 'mowork/dept/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:dept:list', 'tree', '', '', 103, 1, NOW(), '组织树管理'),
  (1761400000000020011, '单位查询', 1761400000000020002, 1, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:unit:query', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020012, '单位新增', 1761400000000020002, 2, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:unit:add', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020013, '单位修改', 1761400000000020002, 3, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:unit:edit', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020014, '单位删除', 1761400000000020002, 4, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:unit:remove', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020021, '组织树查询', 1761400000000020003, 1, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:dept:query', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020022, '组织树新增', 1761400000000020003, 2, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:dept:add', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020023, '组织树修改', 1761400000000020003, 3, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:dept:edit', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020024, '组织树删除', 1761400000000020003, 4, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:dept:remove', '#', '', '', 103, 1, NOW(), '')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), menu_type=VALUES(menu_type), perms=VALUES(perms), icon=VALUES(icon), update_time=NOW();
