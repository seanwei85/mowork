-- Phase 1 1.4：成员通讯录菜单 + 按钮（权限 mowork:member:*）
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache, menu_type, visible, status, perms, icon, active_menu, ext, create_dept, create_by, create_time, remark)
VALUES
  (1761400000000020004, '成员通讯录', 1761400000000020001, 3, 'member', 'mowork/member/index', '', 'N', 'Y', 'C', '0', '0', 'mowork:member:list', 'people', '', '', 103, 1, NOW(), '钉钉通讯录同步'),
  (1761400000000020031, '成员查询', 1761400000000020004, 1, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:member:query', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020032, '成员新增', 1761400000000020004, 2, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:member:add', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020033, '成员修改', 1761400000000020004, 3, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:member:edit', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020034, '成员删除', 1761400000000020004, 4, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:member:remove', '#', '', '', 103, 1, NOW(), ''),
  (1761400000000020035, '钉钉通讯录同步', 1761400000000020004, 5, '', NULL, '', 'N', 'Y', 'F', '0', '0', 'mowork:member:sync', '#', '', '', 103, 1, NOW(), '')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), parent_id=VALUES(parent_id), order_num=VALUES(order_num), path=VALUES(path), component=VALUES(component), menu_type=VALUES(menu_type), perms=VALUES(perms), icon=VALUES(icon), update_time=NOW();
