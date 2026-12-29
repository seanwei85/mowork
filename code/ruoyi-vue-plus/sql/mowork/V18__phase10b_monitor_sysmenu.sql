-- V18__phase10b_monitor_sysmenu.sql
-- Phase 10 B 批：若依内置能力直接复用（零开发）
--
-- B3 系统监控给运维人员：
--   角色「本部门及以下」(1761300000000000003，test/p1/p2 在用) 此前在 sys_role_menu 里只有
--   操作日志(500)/登录日志(501) 两个菜单，没有「系统监控」目录及其子菜单 → 前端菜单树里根本看不到监控入口。
--   本脚本补授 3 个真正有后端接口的节点：
--     - 系统监控目录   1761400000000000002  (monitor)
--     - 在线用户       1761400000000000109  (monitor/online/index, monitor:online:list)
--     - 缓存监控       1761400000000000113  (monitor/cache/index,  monitor:cache:list)
--   不授予以下 3 个：后端无对应控制器（Admin 监控 / 任务调度中心 / AI 控制台 是若依独立服务，
--   本部署未起），且未起服务会点开报错，故不进入运维角色菜单。超级管理员不受影响。
--
-- B4 对外联调接口文档入口：
--   springdoc 已开（/v3/api-docs 200），但 sys_menu 里没有「接口文档」菜单，运维进后台看不到入口。
--   这里按若依外链菜单约定加一个顶级菜单「接口文档」：menu_type=M + is_frame=Y + path=http 地址
--   （若依前端把 is_frame=Y 的菜单当外链，点击新窗口打开；参考 PLUS官网 菜单的写法），
--   指向 /v3/api-docs（浏览器打开即 OpenAPI JSON）。
--   注意：swagger-ui 依赖 springdoc-openapi-starter-webmvc-ui 离线仓库没有，/swagger-ui 不可用，
--   浏览器 UI 方案见验收表记录的替代路径（导入 Apifox/Postman/Import curl → OpenAPI）。
--
-- 幂等：先 DELETE 再 INSERT，重复执行无副作用。

-- ---------- B3 角色授权 ----------
DELETE FROM sys_role_menu
WHERE role_id = 1761300000000000003
  AND menu_id IN (1761400000000000002, 1761400000000000109, 1761400000000000113);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
  (1761300000000000003, 1761400000000000002),  -- 系统监控（目录）
  (1761300000000000003, 1761400000000000109),  -- 在线用户
  (1761300000000000003, 1761400000000000113);  -- 缓存监控

-- ---------- B4 接口文档菜单 ----------
DELETE FROM sys_menu WHERE menu_id = 1761400000000009001;

INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query_param, is_frame, is_cache,
   menu_type, visible, status, perms, icon, active_menu, ext,
   create_dept, create_by, create_time, update_by, update_time, remark)
VALUES
  (1761400000000009001, '接口文档', 0, 11,
   'http://127.0.0.1:8080/v3/api-docs', NULL, '', 'Y', 'Y',
   'M', '0', '0', '', 'guide', '', NULL,
   103, 1, NOW(), 1, NOW(), 'Phase10 B4：对外联调 OpenAPI 文档（springdoc /v3/api-docs）');

-- 超级管理员 + 本部门及以下（test/p1/p2）可见（admin 默认拥有全部菜单，但显式落一条以防菜单树过滤）
DELETE FROM sys_role_menu
WHERE role_id IN (1761300000000000001, 1761300000000000003) AND menu_id = 1761400000000009001;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
  (1761300000000000001, 1761400000000009001),
  (1761300000000000003, 1761400000000009001);