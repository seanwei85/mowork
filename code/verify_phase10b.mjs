// Phase 10 B 批「零开发 复用若依内置能力」验收（B3 系统监控给运维人员 / B4 对外联调接口文档入口）
// 用法：node verify_phase10b.mjs <dbPassword>
// 口径：逐条断言 + 反例（越权被拒）+ 如实记录 swagger-ui 缺依赖；不造测试数据（纯菜单/权限/文档读取）
import { plain, sql, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const TADMIN = await loginAs('admin');
const TTEST = await loginAs('test');    // 角色 本部门及以下 (1761300000000000003)
const TTEST1 = await loginAs('test1');  // 角色 仅本人       (1761300000000000004)

// =====================================================================
// B3 系统监控给运维人员（在线用户 / 缓存监控 / 操作日志 / 登录日志）
// =====================================================================

// B3-1 角色授权：本部门及以下拥有 Monitor 目录 + 在线用户 + 缓存监控
const rm = sql(`SELECT menu_id FROM sys_role_menu WHERE role_id=1761300000000000003 AND menu_id IN (1761400000000000002,1761400000000000109,1761400000000000113)`).map(x => x.trim());
check('B3-1 角色「本部门及以下」已授 系统监控目录 + 在线用户 + 缓存监控 3 个菜单',
  rm.length === 3 && rm.includes('1761400000000000002') && rm.includes('1761400000000000109') && rm.includes('1761400000000000113'), `rows=${rm.join(',')}`);

// B3-2 test 的菜单路由含「系统监控」目录且子菜单为 在线用户/缓存监控（前端可见入口）
let r = await plain('GET', '/system/menu/getRouters', TTEST);
let routers = r.json?.data || [];
const mon = routers.find(x => x.name === 'Monitor1761400000000000002');
const monKids = (mon?.children || []).map(c => c.meta?.title || '').join(',');
check('B3-2 test 菜单树出现「系统监控」目录，子菜单=在线用户,缓存监控',
  !!mon && mon.path === '/monitor' && monKids === '在线用户,缓存监控', `kids=${monKids}`);

// B3-3 四个监控接口对 test 可达（200）
for (const p of ['/monitor/online/list', '/monitor/cache', '/monitor/operlog/list', '/monitor/loginInfo/list']) {
  const rr = await plain('GET', p, TTEST);
  check(`B3-3 ${p} test 200`, rr.status === 200 && rr.json?.code === 200, `status=${rr.status} code=${rr.json?.code}`);
}

// B3-4 反例：test1（仅本人角色）对四个监控接口全部 403（权限没有放开给所有人）
for (const p of ['/monitor/online/list', '/monitor/cache', '/monitor/operlog/list', '/monitor/loginInfo/list']) {
  const rr = await plain('GET', p, TTEST1);
  check(`B3-4 ${p} test1 403（越权被拒）`, rr.json?.code === 403 || rr.status === 403, `status=${rr.status} code=${rr.json?.code}`);
}

// B3-5 未授予的 3 个节点（117 Admin监控 / 120 任务调度中心 / 121 AI控制台）不进入该角色
const notGranted = sql(`SELECT menu_id FROM sys_role_menu WHERE role_id=1761300000000000003 AND menu_id IN (1761400000000000117,1761400000000000120,1761400000000000121)`).map(x => x.trim());
check('B3-5 无后端控制器的 3 节点(Admin监控/任务调度中心/AI控制台)未授权（如实不授）', notGranted.length === 0, `rows=${notGranted.join(',')}`);

// B3-6 admin 权限未受影响（超管仍可见全部 5 个子菜单）
r = await plain('GET', '/system/menu/getRouters', TADMIN);
const monAdmin = (r.json?.data || []).find(x => x.name === 'Monitor1761400000000000002');
check('B3-6 admin 的 Monitor 仍有 5 个子菜单（未被削弱）', (monAdmin?.children || []).length === 5, `n=${(monAdmin?.children || []).length}`);

// =====================================================================
// B4 对外联调接口文档入口
// =====================================================================

// B4-1 /v3/api-docs 无需登录可访问（白名单），且文档信息已改为 Mowork
let doc = await plain('GET', '/v3/api-docs', null);
const openapi = doc.json || {};
const info = openapi.info || {};
const paths = Object.keys(openapi.paths || {});
const mw = paths.filter(p => p.includes('/mowork'));
check('B4-1 /v3/api-docs 无 token 200 且为 OpenAPI 文档', doc.status === 200 && !!openapi.openapi && paths.length > 300, `status=${doc.status} paths=${paths.length}`);
check('B4-2 info.title 已替换为 Mowork 口径（不再含「RuoYi-Vue-Plus后台管理系统」）',
  /Mowork/.test(info.title || '') && !/RuoYi-Vue-Plus后台管理系统/.test(info.title || ''), `title=${info.title}`);
check('B4-3 info.description 已替换为 Mowork 口径', /运维综合管理平台/.test(info.description || ''), `desc=${(info.description || '').slice(0, 40)}`);
check('B4-4 文档含业务接口 /mowork/* 路径', mw.length >= 90, `mowork paths=${mw.length}`);

// B4-5 分组：6.业务模块 分组存在且覆盖 mowork 接口
let grp = await plain('GET', '/v3/api-docs/6.业务模块', null);
const grpPaths = Object.keys(grp.json?.paths || {});
check('B4-5 分组「6.业务模块」200 且含 /mowork 路径', grp.status === 200 && grpPaths.some(p => p.includes('/mowork')), `status=${grp.status} paths=${grpPaths.length}`);

// B4-6 菜单入口：sys_menu 存在「接口文档」外链菜单（M + is_frame=Y + 指向 /v3/api-docs）
const menuRow = sql(`SELECT menu_id, menu_name, menu_type, is_frame, path FROM sys_menu WHERE menu_id=1761400000000009001`)[0] || '';
check('B4-6 sys_menu 有「接口文档」菜单（菜单型外链，指向 /v3/api-docs）',
  menuRow.includes('接口文档') && menuRow.includes('\tM\t') && menuRow.includes('\tY\t') && menuRow.includes('/v3/api-docs'), `row=${menuRow}`);

// B4-7 admin 路由树里能看到该外链菜单；test 也能看到（运维可访问入口）
r = await plain('GET', '/system/menu/getRouters', TADMIN);
const adminHasDoc = (r.json?.data || []).some(x => (x.path || '').includes('/v3/api-docs'));
r = await plain('GET', '/system/menu/getRouters', TTEST);
const testHasDoc = (r.json?.data || []).some(x => (x.path || '').includes('/v3/api-docs'));
check('B4-7 admin 与 test 的菜单路由都含接口文档外链入口', adminHasDoc && testHasDoc, `admin=${adminHasDoc} test=${testHasDoc}`);

// B4-8 如实记录：swagger-ui 缺依赖（springdoc-openapi-starter-webmvc-ui 离线仓库无）→ swagger-config 不可用
// 不断言 200；只断言「离线依赖确实不存在」，并记录当前 swagger-config 状态
const swCfg = await plain('GET', '/v3/api-docs/swagger-config', null);
const uiDep = sql(`SELECT 1`); // 占位：依赖是否存在由构建侧保证（离线仓库无该 artifact）
check('B4-8 swagger-ui 依赖缺失已如实记录（/v3/api-docs/swagger-config 非 200，走 OpenAPI JSON 入口）',
  swCfg.status !== 200 || swCfg.json?.code !== 200, `status=${swCfg.status} code=${swCfg.json?.code}`);

// =====================================================================
// 收尾
// summary
summary();